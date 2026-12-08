package com.yourname.donation.expense.application;

import com.yourname.donation.campaign.CampaignApi;
import com.yourname.donation.campaign.CampaignInfo;
import com.yourname.donation.expense.LedgerApi;
import com.yourname.donation.expense.application.ExpenseViews.CategoryTotal;
import com.yourname.donation.expense.application.ExpenseViews.ExpenseView;
import com.yourname.donation.expense.application.ExpenseViews.LedgerEntryView;
import com.yourname.donation.expense.application.ExpenseViews.TransparencyView;
import com.yourname.donation.expense.domain.Expense;
import com.yourname.donation.expense.domain.ExpenseStatus;
import com.yourname.donation.expense.infrastructure.DisbursementRepository;
import com.yourname.donation.expense.infrastructure.ExpenseAttachmentRepository;
import com.yourname.donation.expense.infrastructure.ExpenseRepository;
import com.yourname.donation.expense.infrastructure.LedgerEntryRepository;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import com.yourname.donation.storage.FileInfo;
import com.yourname.donation.storage.StorageApi;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** EX-04/05: sao kê thu chi công khai. Khoản chi chưa được duyệt chỉ chủ chiến dịch và Admin thấy. */
@Service
@Transactional(readOnly = true)
public class TransparencyQueryService {

    private final CampaignApi campaigns;
    private final LedgerApi ledger;
    private final LedgerEntryRepository ledgerEntries;
    private final ExpenseRepository expenses;
    private final ExpenseAttachmentRepository attachments;
    private final DisbursementRepository disbursements;
    private final StorageApi storage;

    public TransparencyQueryService(CampaignApi campaigns, LedgerApi ledger, LedgerEntryRepository ledgerEntries,
                                    ExpenseRepository expenses, ExpenseAttachmentRepository attachments,
                                    DisbursementRepository disbursements, StorageApi storage) {
        this.campaigns = campaigns;
        this.ledger = ledger;
        this.ledgerEntries = ledgerEntries;
        this.expenses = expenses;
        this.attachments = attachments;
        this.disbursements = disbursements;
        this.storage = storage;
    }

    public TransparencyView transparency(UUID campaignPublicId, AuthPrincipal viewer) {
        CampaignInfo campaign = visible(campaignPublicId, viewer);
        List<CategoryTotal> byCategory = expenses.approvedTotalsByCategory(campaign.id()).stream()
                .map(row -> new CategoryTotal(row.getCategory(), row.getTotal())).toList();
        return new TransparencyView(campaign.publicId(), ledger.totalIn(campaign.id()), ledger.totalOut(campaign.id()),
                ledger.balance(campaign.id()), ledger.netRaised(campaign.id()),
                disbursements.committedAmount(campaign.id()), byCategory);
    }

    public Page<LedgerEntryView> ledger(UUID campaignPublicId, AuthPrincipal viewer, int page, int size) {
        CampaignInfo campaign = visible(campaignPublicId, viewer);
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        return ledgerEntries.findByCampaignId(campaign.id(), pageable)
                .map(e -> new LedgerEntryView(e.getEntryType().name(), e.getAmount(), e.getDescription(), e.getCreatedAt()));
    }

    public Page<ExpenseView> expenses(UUID campaignPublicId, AuthPrincipal viewer, ExpenseStatus status, int page, int size) {
        CampaignInfo campaign = visible(campaignPublicId, viewer);
        boolean privileged = viewer != null && (viewer.hasRole("ADMIN") || viewer.userId() == campaign.organizerUserId());
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        Page<Expense> result;
        if (!privileged) {
            result = expenses.findByCampaignIdAndStatus(campaign.id(), ExpenseStatus.APPROVED, pageable);   // người ngoài chỉ thấy khoản đã duyệt
        } else if (status != null) {
            result = expenses.findByCampaignIdAndStatus(campaign.id(), status, pageable);
        } else {
            result = expenses.findByCampaignId(campaign.id(), pageable);
        }
        return result.map(e -> toView(e, campaign.publicId()));
    }

    public ExpenseView viewOf(Expense e) {
        UUID campaignPublicId = campaigns.findById(e.getCampaignId()).map(CampaignInfo::publicId).orElse(null);
        return toView(e, campaignPublicId);
    }

    public ExpenseView toView(Expense e, UUID campaignPublicId) {
        List<UUID> files = attachments.findByExpenseId(e.getId()).stream()
                .map(a -> storage.findById(a.getFileId()).map(FileInfo::publicId).orElse(null))
                .filter(java.util.Objects::nonNull).toList();
        return new ExpenseView(e.getPublicId(), campaignPublicId, e.getCategory().name(), e.getTitle(), e.getDescription(),
                e.getAmount(), e.getExpenseDate(), e.getVendorName(), e.getStatus().name(), e.getRejectReason(), files,
                e.getCreatedAt());
    }

    private CampaignInfo visible(UUID campaignPublicId, AuthPrincipal viewer) {
        CampaignInfo campaign = campaigns.findByPublicId(campaignPublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        boolean privileged = viewer != null && (viewer.hasRole("ADMIN") || viewer.userId() == campaign.organizerUserId());
        if (!campaign.status().isPubliclyVisible() && !privileged) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return campaign;
    }
}
