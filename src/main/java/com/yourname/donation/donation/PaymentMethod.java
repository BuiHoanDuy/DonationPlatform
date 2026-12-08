package com.yourname.donation.donation;

/** Phương thức thanh toán (spec §3.4). gatewayCode khớp cột payment_transactions.gateway, urlCode dùng trong URL webhook. */
public enum PaymentMethod {
    MOCK_GATEWAY("MOCK", "mock"),
    BANK_TRANSFER("BANK_TRANSFER", "bank-transfer"),
    VNPAY_SANDBOX("VNPAY", "vnpay"),
    MOMO_SANDBOX("MOMO", "momo");

    private final String gatewayCode;
    private final String urlCode;

    PaymentMethod(String gatewayCode, String urlCode) {
        this.gatewayCode = gatewayCode;
        this.urlCode = urlCode;
    }

    public String gatewayCode() {
        return gatewayCode;
    }

    public String urlCode() {
        return urlCode;
    }

    public static PaymentMethod fromUrlCode(String code) {
        for (PaymentMethod method : values()) {
            if (method.urlCode.equalsIgnoreCase(code)) {
                return method;
            }
        }
        return null;
    }
}
