package com.yourname.donation.donation.domain;

import com.yourname.donation.donation.DonationStatus;
import com.yourname.donation.donation.PaymentMethod;
import com.yourname.donation.shared.audit.BaseEntity;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Khoản quyên góp. Tiền là số nguyên VND (BR-DN-2). Chỉ khi SUCCESS mới được tính vào tiến độ (BR-DN-3);
 * khoản đã thành công không sửa/xóa, hoàn tiền chuyển sang REFUNDED và có bút toán đảo (BR-DN-5).
 */
@Entity
@Table(name = "donations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Donation extends BaseEntity {

    public static final long MIN_AMOUNT = 10_000L;               // BR-DN-1
    public static final long MAX_AMOUNT = 500_000_000L;
    public static final Duration PENDING_TTL = Duration.ofMinutes(15);   // DN-05

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @Column(name = "campaign_id", nullable = false, updatable = false)
    private Long campaignId;

    @Column(name = "user_id", updatable = false)
    private Long userId;

    @Column(name = "donor_name", nullable = false)
    private String donorName;

    @Column(name = "donor_email", nullable = false)
    private String donorEmail;

    @Column(nullable = false, updatable = false)
    private long amount;

    private String message;

    @Column(name = "is_anonymous", nullable = false)
    private boolean anonymous;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DonationStatus status = DonationStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, updatable = false)
    private PaymentMethod paymentMethod;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "receipt_no")
    private String receiptNo;

    public static Donation create(Long campaignId, Long userId, String donorName, String donorEmail, long amount,
                                  String message, boolean anonymous, PaymentMethod method, Instant now) {
        if (amount < MIN_AMOUNT) {
            throw new BusinessException(ErrorCode.DONATION_AMOUNT_TOO_LOW);
        }
        if (amount > MAX_AMOUNT) {
            throw new BusinessException(ErrorCode.DONATION_AMOUNT_TOO_HIGH);
        }
        Donation donation = new Donation();
        donation.campaignId = campaignId;
        donation.userId = userId;
        donation.donorName = donorName;
        donation.donorEmail = donorEmail;
        donation.amount = amount;
        donation.message = message;
        donation.anonymous = anonymous;
        donation.paymentMethod = method;
        donation.expiresAt = now.plus(PENDING_TTL);
        return donation;
    }

    /** Chấp nhận cả khi đã EXPIRED: người quyên góp đã thật sự trả tiền, không được bỏ qua âm thầm. */
    public void markSuccess(Instant now, String receiptNo) {
        if (status != DonationStatus.PENDING && status != DonationStatus.EXPIRED) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "Khoản quyên góp đang " + status);
        }
        this.status = DonationStatus.SUCCESS;
        this.paidAt = now;
        this.receiptNo = receiptNo;
    }

    public void markFailed() {
        if (status == DonationStatus.PENDING) {
            status = DonationStatus.FAILED;
        }
    }

    public void expire() {
        if (status == DonationStatus.PENDING) {
            status = DonationStatus.EXPIRED;
        }
    }

    public void refund() {
        if (status != DonationStatus.SUCCESS) {
            throw new BusinessException(ErrorCode.REFUND_NOT_ALLOWED);
        }
        status = DonationStatus.REFUNDED;
    }

    /** Tên hiển thị công khai (BR-DN-6): ẩn danh thì không lộ tên. */
    public String publicName() {
        return anonymous ? "Nhà hảo tâm ẩn danh" : donorName;
    }
}
