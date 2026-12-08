package com.yourname.donation.donation.payment;

import com.yourname.donation.donation.PaymentMethod;

import java.util.Map;
import java.util.UUID;

/** Cổng thanh toán (Strategy + Adapter): thêm cổng mới chỉ cần thêm một @Component, không sửa code hiện có. */
public interface PaymentGateway {

    PaymentMethod supports();

    /** false: cổng bị tắt theo cấu hình (ví dụ cổng giả lập ở production). */
    default boolean enabled() {
        return true;
    }

    PaymentInitResult initiate(PaymentRequest request);

    /** Kiểm tra chữ ký rồi trích kết quả từ dữ liệu cổng gửi về. Chữ ký sai thì signatureValid = false. */
    PaymentCallbackResult handleCallback(Map<String, String> params, String signature);

    RefundResult refund(RefundRequest request);

    record PaymentRequest(String transactionRef, long amount, String description, UUID donationPublicId) {
    }

    record PaymentInitResult(String paymentUrl, String instructions) {
    }

    record PaymentCallbackResult(boolean signatureValid, String transactionRef, boolean success, long amount,
                                 String gatewayTransactionNo) {
    }

    record RefundRequest(String transactionRef, long amount, String reason) {
    }

    record RefundResult(boolean success, String refundRef) {
    }
}
