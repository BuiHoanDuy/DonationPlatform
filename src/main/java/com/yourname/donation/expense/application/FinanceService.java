package com.yourname.donation.expense.application;

import com.yourname.donation.campaign.CampaignApi;
import com.yourname.donation.campaign.CampaignInfo;
import com.yourname.donation.campaign.CampaignStatus;
import com.yourname.donation.expense.LedgerApi;
import com.yourname.donation.expense.LedgerEntryType;
import com.yourname.donation.expense.application.ExpenseViews.DisbursementView;
import com.yourname.donation.expense.domain.Disbursement;
import com.yourname.donation.expense.domain.ExpenseStatus;
import com.yourname.donation.expense.infrastructure.DisbursementRepository;
import com.yourname.donation.expense.infrastructure.ExpenseRepository;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.shared.audit.AuditLogService;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import com.yourname.donation.shared.util.FieldEncryptor;
import com.yourname.donation.storage.FileInfo;
import com.yourname.donation.storage.FileRefType;
import com.yourname.donation.storage.StorageApi;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Giải ngân (EX-06), báo cáo tổng kết (EX-07, BR-EX-4) và bút toán điều chỉnh của Admin (BR-EX-2). */
@Service
public class FinanceService {

    private final DisbursementRepository disbursements;
    private final ExpenseRepository expenses;
    private final CampaignApi campaigns;
    private final LedgerApi ledger;
    private final StorageApi storage;
    private final FieldEncryptor encryptor;
    private final AuditLogService audit;
    private final Clock clock;

    public FinanceService(DisbursementRepository disbursements, ExpenseRepository expenses, CampaignApi campaigns,
                          LedgerApi ledger, StorageApi storage, FieldEncryptor encryptor, AuditLogService audit, Clock clock) {
        this.disbursements = disbursements;
        this.expenses = expenses;
        this.campaigns = campaigns;
        this.ledger = ledger;
        this.storage = storage;
        this.encryptor = encryptor;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ giải ngân

    /** Phần được giải ngân = tiền đã thu ròng - các yêu cầu giải ngân chưa bị từ chối. Khóa chiến dịch để không yêu cầu vượt. */
    @Transactional
    public DisbursementView requestDisbursement(AuthPrincipal user, UUID campaignPublicId, long amount, String purpose,
                                                String bankAccountInfo) {
        CampaignInfo campaign = campaigns.findByPublicId(campaignPublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        ExpenseService.requireOwner(user, campaign);
        if (campaign.status() != CampaignStatus.ACTIVE && campaign.status() != CampaignStatus.PAUSED
                && campaign.status() != CampaignStatus.ENDED) {
            throw new BusinessException(ErrorCode.CAMPAIGN_NOT_REPORTABLE);
        }
        campaigns.lockForUpdate(campaign.id());
        long available = ledger.netRaised(campaign.id()) - disbursements.committedAmount(campaign.id());
        if (amount > available) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE);
        }
        Disbursement saved = disbursements.saveAndFlush(Disbursement.request(campaign.id(), user.userId(), amount,
                purpose.trim(), encryptor.encrypt(bankAccountInfo), clock.instant()));
        audit.record(user.userId(), "DISBURSEMENT_REQUESTED", "DISBURSEMENT", String.valueOf(saved.getId()), null,
                Map.of("amount", amount, "campaign", campaignPublicId.toString()));
        return view(saved, campaign.publicId());
    }

    @Transactional(readOnly = true)
    public List<DisbursementView> listDisbursements(AuthPrincipal user, UUID campaignPublicId) {
        CampaignInfo campaign = campaigns.findByPublicId(campaignPublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (!user.hasRole("ADMIN")) {
            ExpenseService.requireOwner(user, campaign);
        }
        return disbursements.findByCampaignId(campaign.id(),
                PageRequest.of(0, 100, Sort.by(Sort.Direction.DESC, "id"))).map(d -> view(d, campaign.publicId())).getContent();
    }

    @Transactional
    public DisbursementView approveDisbursement(long adminId, long id) {
        Disbursement d = find(id);
        d.approve(adminId, clock.instant());
        audit.record(adminId, "DISBURSEMENT_APPROVED", "DISBURSEMENT", String.valueOf(id), null, Map.of("amount", d.getAmount()));
        return view(d, publicIdOf(d));
    }

    @Transactional
    public DisbursementView rejectDisbursement(long adminId, long id) {
        Disbursement d = find(id);
        d.reject(adminId, clock.instant());
        audit.record(adminId, "DISBURSEMENT_REJECTED", "DISBURSEMENT", String.valueOf(id), null, Map.of("amount", d.getAmount()));
        return view(d, publicIdOf(d));
    }

    /** Đã chuyển tiền cho người tổ chức: ghi nhận vào disbursed_amount của chiến dịch, kèm bằng chứng chuyển khoản (Admin tải lên). */
    @Transactional
    public DisbursementView markPaid(long adminId, long id, UUID transferProofFileId) {
        Disbursement d = find(id);
        Long proofId = null;
        if (transferProofFileId != null) {
            FileInfo proof = storage.find(transferProofFileId).filter(f -> f.refType() == FileRefType.TRANSFER_PROOF)
                    .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Không tìm thấy bằng chứng chuyển khoản"));
            proofId = proof.id();
        }
        d.markPaid(proofId, clock.instant());
        campaigns.addDisbursed(d.getCampaignId(), d.getAmount());
        audit.record(adminId, "DISBURSEMENT_PAID", "DISBURSEMENT", String.valueOf(id), null, Map.of("amount", d.getAmount()));
        return view(d, publicIdOf(d));
    }

    // ------------------------------------------------------------------ báo cáo tổng kết, điều chỉnh

    /** BR-EX-4: nộp báo cáo tổng kết là điều kiện để ENDED -> CLOSED; còn khoản chi chờ duyệt thì chưa được nộp. */
    @Transactional
    public void submitFinalReport(AuthPrincipal user, UUID campaignPublicId, String summary) {
        CampaignInfo campaign = campaigns.findByPublicId(campaignPublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        ExpenseService.requireOwner(user, campaign);
        if (campaign.status() != CampaignStatus.ENDED) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "Chỉ nộp báo cáo tổng kết khi chiến dịch đã kết thúc");
        }
        campaigns.lockForUpdate(campaign.id());
        if (expenses.existsByCampaignIdAndStatus(campaign.id(), ExpenseStatus.PENDING_APPROVAL)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Còn khoản chi đang chờ duyệt, hãy hoàn tất trước khi nộp báo cáo");
        }
        campaigns.completeFinalReport(campaign.id(), clock.instant());
        audit.record(user.userId(), "FINAL_REPORT_SUBMITTED", "CAMPAIGN", campaignPublicId.toString(), null,
                Map.of("summary", summary.trim(), "totalIn", ledger.totalIn(campaign.id()), "totalOut", ledger.totalOut(campaign.id()),
                        "balance", ledger.balance(campaign.id())));
    }

    /** Sửa sai sót bằng bút toán điều chỉnh mới (không bao giờ sửa/xóa bút toán cũ). Điều chỉnh âm không được vượt số dư. */
    @Transactional
    public void adjust(long adminId, UUID campaignPublicId, long amount, String reason) {
        if (amount == 0 || reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Điều chỉnh cần số tiền khác 0 và lý do");
        }
        CampaignInfo campaign = campaigns.findByPublicId(campaignPublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        campaigns.lockForUpdate(campaign.id());
        if (amount < 0 && -amount > ledger.balance(campaign.id())) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE);
        }
        ledger.record(campaign.id(), LedgerEntryType.ADJUSTMENT, amount, null, null, "Điều chỉnh: " + reason.trim(), adminId);
        audit.record(adminId, "LEDGER_ADJUSTED", "CAMPAIGN", campaignPublicId.toString(), null,
                Map.of("amount", amount, "reason", reason.trim()));
    }

    private Disbursement find(long id) {
        return disbursements.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private UUID publicIdOf(Disbursement d) {
        return campaigns.findById(d.getCampaignId()).map(CampaignInfo::publicId).orElse(null);
    }

    private DisbursementView view(Disbursement d, UUID campaignPublicId) {
        return new DisbursementView(d.getId(), campaignPublicId, d.getAmount(), d.getPurpose(), d.getStatus(),
                encryptor.decrypt(d.getBankAccountInfoEncrypted()), d.getCreatedAt(), d.getPaidAt());
    }
}
