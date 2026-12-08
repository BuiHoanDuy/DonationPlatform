package com.yourname.donation.expense.application;

import com.yourname.donation.campaign.CampaignApi;
import com.yourname.donation.campaign.CampaignInfo;
import com.yourname.donation.campaign.CampaignStatus;
import com.yourname.donation.expense.ExpenseEvents.ExpenseApprovedEvent;
import com.yourname.donation.expense.ExpenseEvents.ExpenseRejectedEvent;
import com.yourname.donation.expense.LedgerApi;
import com.yourname.donation.expense.LedgerEntryType;
import com.yourname.donation.expense.domain.Expense;
import com.yourname.donation.expense.domain.ExpenseAttachment;
import com.yourname.donation.expense.domain.ExpenseCategory;
import com.yourname.donation.expense.domain.ExpenseStatus;
import com.yourname.donation.expense.infrastructure.ExpenseAttachmentRepository;
import com.yourname.donation.expense.infrastructure.ExpenseRepository;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.shared.audit.AuditLogService;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import com.yourname.donation.shared.util.BusinessCalendar;
import com.yourname.donation.shared.util.HtmlSanitizer;
import com.yourname.donation.storage.FileRefType;
import com.yourname.donation.storage.StorageApi;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** EX-01..03: ghi nhận khoản chi có chứng từ, Admin duyệt/từ chối, chặn chi vượt số dư (BR-EX-1). */
@Service
public class ExpenseService {

    private static final int MAX_ATTACHMENTS = 10;                       // BR-EX-3

    private final ExpenseRepository expenses;
    private final ExpenseAttachmentRepository attachments;
    private final CampaignApi campaigns;
    private final LedgerApi ledger;
    private final StorageApi storage;
    private final AuditLogService audit;
    private final ApplicationEventPublisher events;
    private final BusinessCalendar calendar;
    private final Clock clock;

    public ExpenseService(ExpenseRepository expenses, ExpenseAttachmentRepository attachments, CampaignApi campaigns,
                          LedgerApi ledger, StorageApi storage, AuditLogService audit, ApplicationEventPublisher events,
                          BusinessCalendar calendar, Clock clock) {
        this.expenses = expenses;
        this.attachments = attachments;
        this.campaigns = campaigns;
        this.ledger = ledger;
        this.storage = storage;
        this.audit = audit;
        this.events = events;
        this.calendar = calendar;
        this.clock = clock;
    }

    public record CreateCommand(ExpenseCategory category, String title, String description, Long amount,
                                LocalDate expenseDate, String vendorName, List<UUID> attachmentFileIds) {
    }

    @Transactional
    public Expense create(AuthPrincipal user, UUID campaignPublicId, CreateCommand cmd) {
        CampaignInfo campaign = campaigns.findByPublicId(campaignPublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        requireOwner(user, campaign);
        CampaignStatus status = campaign.status();
        if (status != CampaignStatus.ACTIVE && status != CampaignStatus.PAUSED && status != CampaignStatus.ENDED) {
            throw new BusinessException(ErrorCode.CAMPAIGN_NOT_REPORTABLE);
        }
        if (cmd.expenseDate().isAfter(calendar.today())) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Ngày chi không được ở tương lai");
        }
        Set<UUID> proofIds = cmd.attachmentFileIds() == null ? Set.of() : Set.copyOf(cmd.attachmentFileIds());
        if (proofIds.isEmpty() || proofIds.size() > MAX_ATTACHMENTS
                || (cmd.attachmentFileIds() != null && proofIds.size() != cmd.attachmentFileIds().size())) {
            throw new BusinessException(ErrorCode.EXPENSE_PROOF_REQUIRED);
        }
        List<Long> fileIds = proofIds.stream()
                .map(id -> storage.requireOwnedFile(id, user.userId(), FileRefType.EXPENSE_PROOF).id()).toList();

        Expense expense = expenses.saveAndFlush(Expense.create(campaign.id(), user.userId(), cmd.category(), cmd.title().trim(),
                cmd.description() == null ? null : HtmlSanitizer.sanitize(cmd.description()), cmd.amount(),
                cmd.expenseDate(), cmd.vendorName() == null || cmd.vendorName().isBlank() ? null : cmd.vendorName().trim()));
        Instant now = clock.instant();
        fileIds.forEach(fileId -> attachments.save(ExpenseAttachment.of(expense.getId(), fileId, now)));
        audit.record(user.userId(), "EXPENSE_CREATED", "EXPENSE", expense.getPublicId().toString(), null,
                Map.of("amount", expense.getAmount(), "campaign", campaign.publicId().toString()));
        return expense;
    }

    /**
     * Duyệt khoản chi: khóa chiến dịch rồi mới kiểm tra số dư, để hai khoản chi duyệt đồng thời không cùng "lọt"
     * qua kiểm tra rồi chi vượt tổng số dư.
     */
    @Transactional
    public Expense approve(long adminId, UUID expensePublicId) {
        Long campaignId = expenses.findCampaignIdByPublicId(expensePublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        campaigns.lockForUpdate(campaignId);
        Expense expense = expenses.findByPublicIdForUpdate(expensePublicId).orElseThrow();
        if (expense.getStatus() != ExpenseStatus.PENDING_APPROVAL) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "Khoản chi đã ở trạng thái " + expense.getStatus());
        }
        if (expense.getAmount() > ledger.balance(campaignId)) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE);                         // BR-EX-1
        }
        expense.approve(adminId, clock.instant());
        ledger.record(campaignId, LedgerEntryType.EXPENSE, -expense.getAmount(), null, expense.getId(),
                "Chi: " + expense.getTitle(), adminId);
        audit.record(adminId, "EXPENSE_APPROVED", "EXPENSE", expensePublicId.toString(),
                Map.of("status", "PENDING_APPROVAL"), Map.of("status", "APPROVED", "amount", expense.getAmount()));
        CampaignInfo campaign = campaigns.findById(campaignId).orElseThrow();
        events.publishEvent(new ExpenseApprovedEvent(expensePublicId, campaign.publicId(), campaignId,
                campaign.organizerUserId(), expense.getTitle(), expense.getAmount()));
        return expense;
    }

    @Transactional
    public Expense reject(long adminId, UUID expensePublicId, String reason) {
        Expense expense = expenses.findByPublicIdForUpdate(expensePublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        expense.reject(adminId, reason, clock.instant());
        audit.record(adminId, "EXPENSE_REJECTED", "EXPENSE", expensePublicId.toString(), null, Map.of("reason", reason.trim()));
        CampaignInfo campaign = campaigns.findById(expense.getCampaignId()).orElseThrow();
        events.publishEvent(new ExpenseRejectedEvent(expensePublicId, campaign.publicId(), campaign.organizerUserId(),
                expense.getTitle(), reason.trim()));
        return expense;
    }

    @Transactional(readOnly = true)
    public Page<Expense> pendingQueue(ExpenseStatus status, Pageable pageable) {
        return expenses.findByStatus(status == null ? ExpenseStatus.PENDING_APPROVAL : status, pageable);
    }

    static void requireOwner(AuthPrincipal user, CampaignInfo campaign) {
        if (user == null || user.userId() != campaign.organizerUserId()) {
            throw new BusinessException(campaign.status().isPubliclyVisible() ? ErrorCode.FORBIDDEN : ErrorCode.NOT_FOUND);
        }
    }

    static Set<Long> toIdSet(List<com.yourname.donation.expense.domain.ExpenseAttachment> list) {
        return list.stream().map(ExpenseAttachment::getFileId).collect(Collectors.toSet());
    }
}
