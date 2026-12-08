package com.yourname.donation.donation.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;

/** Một lần thử thanh toán của khoản quyên góp. transaction_ref duy nhất là khóa chống xử lý trùng (BR-DN-4). */
@Entity
@Table(name = "payment_transactions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentTransaction {

    public static final String INITIATED = "INITIATED";
    public static final String SUCCESS = "SUCCESS";
    public static final String FAILED = "FAILED";
    public static final String REFUNDED = "REFUNDED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "donation_id", nullable = false, updatable = false)
    private Long donationId;

    @Column(nullable = false, updatable = false)
    private String gateway;

    @Column(name = "transaction_ref", nullable = false, updatable = false)
    private String transactionRef;

    @Column(name = "gateway_transaction_no")
    private String gatewayTransactionNo;

    @Column(nullable = false, updatable = false)
    private long amount;

    @Column(nullable = false)
    private String status = INITIATED;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "raw_response")
    private Map<String, String> rawResponse;

    @Column(name = "error_code")
    private String errorCode;

    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static PaymentTransaction initiate(Long donationId, String gateway, String transactionRef, long amount, Instant now) {
        PaymentTransaction txn = new PaymentTransaction();
        txn.donationId = donationId;
        txn.gateway = gateway;
        txn.transactionRef = transactionRef;
        txn.amount = amount;
        txn.createdAt = now;
        txn.updatedAt = now;
        return txn;
    }

    public boolean isSuccessful() {
        return SUCCESS.equals(status);
    }

    public void recordRaw(Map<String, String> params, Instant now) {
        this.rawResponse = params;
        this.updatedAt = now;
    }

    public void succeed(String gatewayTransactionNo, Instant now) {
        this.status = SUCCESS;
        this.gatewayTransactionNo = gatewayTransactionNo;
        this.errorCode = null;
        this.errorMessage = null;
        this.updatedAt = now;
    }

    public void fail(String errorCode, String errorMessage, Instant now) {
        this.status = FAILED;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
        this.updatedAt = now;
    }

    public void markRefunded(Instant now) {
        this.status = REFUNDED;
        this.updatedAt = now;
    }
}
