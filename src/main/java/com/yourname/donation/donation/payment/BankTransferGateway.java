package com.yourname.donation.donation.payment;

import com.yourname.donation.donation.PaymentMethod;
import org.springframework.stereotype.Component;

import java.util.Map;

/** Chuyển khoản ngân hàng: không có webhook; người tổ chức/Admin xác nhận thủ công khi thấy tiền về. */
@Component
public class BankTransferGateway implements PaymentGateway {

    @Override
    public PaymentMethod supports() {
        return PaymentMethod.BANK_TRANSFER;
    }

    @Override
    public PaymentInitResult initiate(PaymentRequest request) {
        return new PaymentInitResult(null, "Chuyển khoản số tiền " + request.amount()
                + " VND, nội dung chuyển khoản: " + request.transactionRef());
    }

    @Override
    public PaymentCallbackResult handleCallback(Map<String, String> params, String signature) {
        return new PaymentCallbackResult(false, params.get("ref"), false, 0, null);   // không nhận webhook
    }

    @Override
    public RefundResult refund(RefundRequest request) {
        return new RefundResult(true, "BANK-RF-" + request.transactionRef());          // hoàn thủ công ngoài hệ thống
    }
}
