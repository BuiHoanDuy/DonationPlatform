package com.yourname.donation.expense.domain;

import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Yêu cầu giải ngân từ quỹ chiến dịch cho người tổ chức (EX-06): REQUESTED -> APPROVED/REJECTED -> PAID. */
@Entity
@Table(name = "disbursements")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Disbursement {

    public static final String REQUESTED = "REQUESTED";
    public static final String APPROVED = "APPROVED";
    public static final String REJECTED = "REJECTED";
    public static final String PAID = "PAID";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "campaign_id", nullable = false, updatable = false)
    private Long campaignId;

    @Column(name = "requested_by", nullable = false, updatable = false)
    private Long requestedBy;

    @Column(nullable = false, updatable = false)
    private long amount;

    @Column(nullable = false, updatable = false)
    private String purpose;

    @Column(nullable = false)
    private String status = REQUESTED;

    @Column(name = "approved_by")
    private Long approvedBy;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    /** Thông tin tài khoản nhận tiền, lưu dạng đã mã hóa AES-GCM. */
    @Column(name = "bank_account_info", updatable = false)
    private String bankAccountInfoEncrypted;

    @Column(name = "transfer_proof_file_id")
    private Long transferProofFileId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static Disbursement request(Long campaignId, Long requestedBy, long amount, String purpose,
                                       String encryptedBankInfo, Instant now) {
        if (amount <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Số tiền giải ngân phải lớn hơn 0");
        }
        Disbursement d = new Disbursement();
        d.campaignId = campaignId;
        d.requestedBy = requestedBy;
        d.amount = amount;
        d.purpose = purpose;
        d.bankAccountInfoEncrypted = encryptedBankInfo;
        d.createdAt = now;
        return d;
    }

    public void approve(Long adminId, Instant now) {
        require(REQUESTED);
        status = APPROVED;
        approvedBy = adminId;
        approvedAt = now;
    }

    public void reject(Long adminId, Instant now) {
        require(REQUESTED);
        status = REJECTED;
        approvedBy = adminId;
        approvedAt = now;
    }

    public void markPaid(Long proofFileId, Instant now) {
        require(APPROVED);
        status = PAID;
        paidAt = now;
        transferProofFileId = proofFileId;
    }

    private void require(String expected) {
        if (!expected.equals(status)) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "Yêu cầu giải ngân đang ở trạng thái " + status);
        }
    }
}
