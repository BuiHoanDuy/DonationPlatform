package com.yourname.donation.donation.application;

import com.yourname.donation.campaign.CampaignApi;
import com.yourname.donation.campaign.CampaignInfo;
import com.yourname.donation.donation.DonationEvents.DonationRefundedEvent;
import com.yourname.donation.donation.DonationStatus;
import com.yourname.donation.donation.PaymentMethod;
import com.yourname.donation.donation.domain.Donation;
import com.yourname.donation.donation.domain.PaymentTransaction;
import com.yourname.donation.donation.infrastructure.DonationRepository;
import com.yourname.donation.donation.infrastructure.PaymentTransactionRepository;
import com.yourname.donation.donation.payment.PaymentGateway;
import com.yourname.donation.donation.payment.PaymentGatewayFactory;
import com.yourname.donation.expense.LedgerApi;
import com.yourname.donation.expense.LedgerEntryType;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.identity.IdentityApi;
import com.yourname.donation.shared.audit.AuditLogService;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class DonationService {

    private final DonationRepository donations;
    private final PaymentTransactionRepository transactions;
    private final PaymentGatewayFactory gateways;
    private final CampaignApi campaigns;
    private final IdentityApi identity;
    private final LedgerApi ledger;
    private final DonationSettlement settlement;
    private final AuditLogService audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public DonationService(DonationRepository donations, PaymentTransactionRepository transactions,
                           PaymentGatewayFactory gateways, CampaignApi campaigns, IdentityApi identity, LedgerApi ledger,
                           DonationSettlement settlement, AuditLogService audit, ApplicationEventPublisher events, Clock clock) {
        this.donations = donations;
        this.transactions = transactions;
        this.gateways = gateways;
        this.campaigns = campaigns;
        this.identity = identity;
        this.ledger = ledger;
        this.settlement = settlement;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    public record CreateCommand(Long amount, String message, boolean anonymous, PaymentMethod paymentMethod,
                                String donorName, String donorEmail) {
    }

    public record Initiated(UUID donationPublicId, DonationStatus status, String transactionRef, String paymentUrl,
                            String instructions, Instant expiresAt) {
    }

    /** DN-01/02/03. Khách không cần đăng nhập (ẩn danh hoặc nhập tên + email). */
    @Transactional
    public Initiated create(AuthPrincipal user, UUID campaignPublicId, CreateCommand command) {
        CampaignInfo campaign = campaigns.findByPublicId(campaignPublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (!campaign.status().acceptsContributions() || !campaign.type().acceptsDonations()) {
            throw new BusinessException(ErrorCode.CAMPAIGN_NOT_ACCEPTING);          // BR-CP-6
        }
        PaymentMethod method = command.paymentMethod() == null ? PaymentMethod.MOCK_GATEWAY : command.paymentMethod();
        PaymentGateway gateway = gateways.get(method);
        if (command.amount() == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Thiếu số tiền quyên góp");
        }

        String donorName;
        String donorEmail;
        Long userId = null;
        if (user != null) {
            IdentityApi.UserSummary account = identity.findUser(user.userId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
            if (!command.anonymous() && !account.emailVerified()) {              // BR-ID-3
                throw new BusinessException(ErrorCode.EMAIL_NOT_VERIFIED);
            }
            userId = account.id();
            donorName = account.fullName();
            donorEmail = account.email();
        } else {
            donorName = command.donorName() == null ? "" : command.donorName().trim();
            donorEmail = command.donorEmail() == null ? "" : command.donorEmail().trim();
            if (donorName.isEmpty() || donorEmail.isEmpty()) {                   // DN-02: để gửi biên nhận
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Khách cần nhập họ tên và email để nhận biên nhận");
            }
        }

        Instant now = clock.instant();
        Donation donation = donations.saveAndFlush(Donation.create(campaign.id(), userId, donorName, donorEmail,
                command.amount(), blankToNull(command.message()), command.anonymous(), method, now));
        String ref = "DN" + UUID.randomUUID().toString().replace("-", "").substring(0, 18).toUpperCase();
        PaymentGateway.PaymentInitResult init = gateway.initiate(new PaymentGateway.PaymentRequest(
                ref, donation.getAmount(), "Quyên góp cho " + campaign.title(), donation.getPublicId()));
        transactions.save(PaymentTransaction.initiate(donation.getId(), method.gatewayCode(), ref, donation.getAmount(), now));
        return new Initiated(donation.getPublicId(), donation.getStatus(), ref, init.paymentUrl(), init.instructions(),
                donation.getExpiresAt());
    }

    /** Chuyển khoản: chủ chiến dịch hoặc Admin xác nhận đã thấy tiền về. */
    @Transactional
    public void confirmTransfer(AuthPrincipal actor, UUID donationPublicId) {
        Donation donation = donations.findByPublicId(donationPublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        CampaignInfo campaign = campaigns.findById(donation.getCampaignId()).orElseThrow();
        if (!actor.hasRole("ADMIN") && actor.userId() != campaign.organizerUserId()) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        if (donation.getPaymentMethod() != PaymentMethod.BANK_TRANSFER) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "Chỉ xác nhận thủ công khoản chuyển khoản");
        }
        PaymentTransaction txn = transactions.findByDonationId(donation.getId()).stream().findFirst().orElseThrow();
        txn = transactions.findByTransactionRefForUpdate(txn.getTransactionRef()).orElseThrow();
        if (txn.isSuccessful()) {
            return;                                                              // idempotent
        }
        txn.succeed("MANUAL-" + actor.userId(), clock.instant());
        settlement.credit(donation, "TRANSFER_CONFIRMED", actor.userId());
    }

    /** DN-11 (Admin): hoàn tiền bằng bút toán đảo, không sửa/xóa bản ghi cũ (BR-DN-5). */
    @Transactional
    public void refund(long adminId, UUID donationPublicId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Bắt buộc nhập lý do hoàn tiền");
        }
        Donation donation = donations.findByPublicId(donationPublicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (donation.getStatus() != DonationStatus.SUCCESS) {
            throw new BusinessException(ErrorCode.REFUND_NOT_ALLOWED);
        }
        CampaignInfo campaign = campaigns.findById(donation.getCampaignId()).orElseThrow();
        campaigns.lockForUpdate(campaign.id());                                   // tuần tự với duyệt chi/giải ngân cùng chiến dịch
        if (ledger.balance(campaign.id()) < donation.getAmount()) {              // số dư đã chi tiêu, không còn để hoàn
            throw new BusinessException(ErrorCode.INSUFFICIENT_BALANCE);
        }
        List<PaymentTransaction> txns = transactions.findByDonationId(donation.getId());
        PaymentTransaction paid = txns.stream().filter(PaymentTransaction::isSuccessful).findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.REFUND_NOT_ALLOWED));
        PaymentGateway.RefundResult result = gateways.get(donation.getPaymentMethod()).refund(
                new PaymentGateway.RefundRequest(paid.getTransactionRef(), donation.getAmount(), reason));
        if (!result.success()) {
            throw new BusinessException(ErrorCode.REFUND_NOT_ALLOWED, "Cổng thanh toán từ chối hoàn tiền");
        }
        Instant now = clock.instant();
        donation.refund();
        paid.markRefunded(now);
        campaigns.addRaised(campaign.id(), -donation.getAmount(), -1);
        ledger.record(campaign.id(), LedgerEntryType.REFUND, -donation.getAmount(), donation.getId(), null,
                "Hoàn tiền: " + reason.trim(), adminId);
        audit.record(adminId, "DONATION_REFUNDED", "DONATION", donation.getPublicId().toString(),
                Map.of("status", "SUCCESS"), Map.of("status", "REFUNDED", "reason", reason.trim(), "refundRef", result.refundRef()));
        events.publishEvent(new DonationRefundedEvent(donation.getPublicId(), campaign.publicId(), campaign.id(),
                donation.getDonorEmail(), donation.getAmount(), reason.trim()));
    }

    /** DN-05: hủy giao dịch PENDING quá hạn (Task 5 gọi định kỳ). Trả về số khoản đã hết hạn. */
    @Transactional
    public int expirePending(Instant now) {
        List<Donation> overdue = donations.findByStatusAndExpiresAtBefore(DonationStatus.PENDING, now);
        overdue.forEach(Donation::expire);
        return overdue.size();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
