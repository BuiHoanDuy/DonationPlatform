package com.yourname.donation.donation.application;

import com.yourname.donation.donation.DonationStatus;
import com.yourname.donation.donation.PaymentMethod;
import com.yourname.donation.donation.domain.Donation;
import com.yourname.donation.donation.domain.PaymentTransaction;
import com.yourname.donation.donation.infrastructure.DonationRepository;
import com.yourname.donation.donation.infrastructure.PaymentTransactionRepository;
import com.yourname.donation.donation.payment.MockPaymentGateway;
import com.yourname.donation.donation.payment.PaymentGateway;
import com.yourname.donation.donation.payment.PaymentGatewayFactory;
import com.yourname.donation.shared.audit.AuditLogService;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Nhận kết quả thanh toán từ cổng (webhook). Bất biến quan trọng:
 * chữ ký sai hoặc số tiền lệch thì KHÔNG đổi trạng thái khoản quyên góp; gửi lặp/đồng thời chỉ ghi nhận một lần
 * (khóa dòng giao dịch + trạng thái); thanh toán thành công đến muộn không bị bỏ qua âm thầm.
 */
@Service
public class PaymentCallbackService {

    private final PaymentGatewayFactory gateways;
    private final PaymentTransactionRepository transactions;
    private final DonationRepository donations;
    private final DonationSettlement settlement;
    private final AuditLogService audit;
    private final Clock clock;

    public PaymentCallbackService(PaymentGatewayFactory gateways, PaymentTransactionRepository transactions,
                                  DonationRepository donations, DonationSettlement settlement, AuditLogService audit, Clock clock) {
        this.gateways = gateways;
        this.transactions = transactions;
        this.donations = donations;
        this.settlement = settlement;
        this.audit = audit;
        this.clock = clock;
    }

    public enum Outcome {PROCESSED, ALREADY_PROCESSED}

    /** noRollbackFor: dấu vết kiểm toán và trạng thái giao dịch lỗi vẫn phải được lưu dù trả lỗi cho cổng. */
    @Transactional(noRollbackFor = BusinessException.class)
    public Outcome handle(String gatewayUrlCode, Map<String, String> params, String signature) {
        PaymentMethod method = PaymentMethod.fromUrlCode(gatewayUrlCode);
        PaymentGateway gateway = gateways.get(method);
        PaymentGateway.PaymentCallbackResult result = gateway.handleCallback(params, signature);

        if (!result.signatureValid()) {
            audit.record(null, "PAYMENT_CALLBACK_INVALID_SIGNATURE", "PAYMENT_TRANSACTION",
                    String.valueOf(result.transactionRef()), null, Map.of("gateway", gatewayUrlCode));
            throw new BusinessException(ErrorCode.INVALID_SIGNATURE);
        }
        PaymentTransaction txn = transactions.findByTransactionRefForUpdate(result.transactionRef())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        Instant now = clock.instant();
        Donation donation = donations.findById(txn.getDonationId()).orElseThrow();

        if (txn.isSuccessful()) {
            return Outcome.ALREADY_PROCESSED;                                    // webhook gửi lặp (BR-DN-4)
        }
        txn.recordRaw(new HashMap<>(params), now);

        if (!result.success()) {
            txn.fail("GATEWAY_FAILED", "Cổng thanh toán báo thất bại", now);
            donation.markFailed();
            return Outcome.PROCESSED;
        }
        if (result.amount() != txn.getAmount()) {
            txn.fail("AMOUNT_MISMATCH", "Cổng báo " + result.amount() + ", cần " + txn.getAmount(), now);
            audit.record(null, "PAYMENT_AMOUNT_MISMATCH", "DONATION", donation.getPublicId().toString(), null,
                    Map.of("expected", txn.getAmount(), "received", result.amount(), "ref", txn.getTransactionRef()));
            throw new BusinessException(ErrorCode.PAYMENT_AMOUNT_MISMATCH);
        }

        txn.succeed(result.gatewayTransactionNo(), now);
        DonationStatus status = donation.getStatus();
        if (status == DonationStatus.PENDING) {
            settlement.credit(donation, null, null);
        } else if (status == DonationStatus.EXPIRED) {
            settlement.credit(donation, "LATE_PAYMENT_ACCEPTED", null);        // người quyên góp đã trả tiền thật: ghi nhận và gắn cờ cho Admin
        } else {
            audit.record(null, "UNEXPECTED_PAYMENT", "DONATION", donation.getPublicId().toString(), null,
                    Map.of("donationStatus", status.name(), "amount", txn.getAmount(), "ref", txn.getTransactionRef()));
        }
        return Outcome.PROCESSED;
    }

    /** Công cụ dev: tự "thanh toán" bằng cổng giả lập (ký server-side). Chỉ hoạt động khi cổng giả lập được bật. */
    @Transactional(noRollbackFor = BusinessException.class)
    public Outcome simulateMock(String transactionRef, boolean success) {
        PaymentGateway gateway = gateways.get(PaymentMethod.MOCK_GATEWAY);
        PaymentTransaction txn = transactions.findByTransactionRef(transactionRef)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        String status = success ? "SUCCESS" : "FAILED";
        String amount = String.valueOf(txn.getAmount());
        Map<String, String> params = new HashMap<>(Map.of("ref", transactionRef, "status", status, "amount", amount,
                "gatewayTransactionNo", "MOCK-" + System.nanoTime()));
        return handle(PaymentMethod.MOCK_GATEWAY.urlCode(), params, ((MockPaymentGateway) gateway).sign(transactionRef, status, amount));
    }
}
