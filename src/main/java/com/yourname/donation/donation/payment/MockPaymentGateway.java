package com.yourname.donation.donation.payment;

import com.yourname.donation.donation.PaymentMethod;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

/** Cổng thanh toán giả lập để học/dev. Webhook được ký HMAC-SHA256 như cổng thật nên luồng xác minh được thử đầy đủ. */
@Component
public class MockPaymentGateway implements PaymentGateway {

    private final boolean enabled;
    private final byte[] secret;
    private final String baseUrl;

    public MockPaymentGateway(PaymentProperties properties, @Value("${app.public-base-url:http://localhost:8080}") String baseUrl) {
        this.enabled = properties.mockEnabled();
        this.baseUrl = baseUrl;
        if (properties.mockSecret() == null || properties.mockSecret().isBlank()) {
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            this.secret = random;       // không ai ngoài tiến trình này tạo được chữ ký hợp lệ
        } else {
            this.secret = properties.mockSecret().getBytes(StandardCharsets.UTF_8);
        }
    }

    @Override
    public PaymentMethod supports() {
        return PaymentMethod.MOCK_GATEWAY;
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    @Override
    public PaymentInitResult initiate(PaymentRequest request) {
        return new PaymentInitResult(baseUrl + "/api/v1/payments/mock/checkout?ref=" + request.transactionRef(), null);
    }

    @Override
    public PaymentCallbackResult handleCallback(Map<String, String> params, String signature) {
        String ref = params.get("ref");
        String status = params.get("status");
        String amountText = params.get("amount");
        if (ref == null || status == null || amountText == null || signature == null
                || !MessageDigest.isEqual(sign(ref, status, amountText).getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8))) {
            return new PaymentCallbackResult(false, ref, false, 0, null);
        }
        long amount;
        try {
            amount = Long.parseLong(amountText);
        } catch (NumberFormatException e) {
            return new PaymentCallbackResult(false, ref, false, 0, null);
        }
        return new PaymentCallbackResult(true, ref, "SUCCESS".equals(status), amount, params.get("gatewayTransactionNo"));
    }

    @Override
    public RefundResult refund(RefundRequest request) {
        return new RefundResult(true, "MOCK-RF-" + UUID.randomUUID().toString().substring(0, 8));
    }

    /** HMAC-SHA256(ref|status|amount) dạng hex; dùng chung cho kiểm tra webhook và cho công cụ mô phỏng. */
    public String sign(String ref, String status, String amount) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((ref + "|" + status + "|" + amount).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
