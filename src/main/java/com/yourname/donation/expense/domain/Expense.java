package com.yourname.donation.expense.domain;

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

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Khoản chi của chiến dịch. Đã APPROVED thì không sửa/xóa (BR-EX-2): class này không có phương thức sửa nội dung;
 * sai sót xử lý bằng bút toán điều chỉnh trong sổ cái.
 */
@Entity
@Table(name = "expenses")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Expense extends BaseEntity {

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @Column(name = "campaign_id", nullable = false, updatable = false)
    private Long campaignId;

    @Column(name = "created_by", nullable = false, updatable = false)
    private Long createdBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private ExpenseCategory category;

    @Column(nullable = false, updatable = false)
    private String title;

    @Column(updatable = false)
    private String description;

    @Column(nullable = false, updatable = false)
    private long amount;

    @Column(name = "expense_date", nullable = false, updatable = false)
    private LocalDate expenseDate;

    @Column(name = "vendor_name", updatable = false)
    private String vendorName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ExpenseStatus status = ExpenseStatus.PENDING_APPROVAL;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "reject_reason")
    private String rejectReason;

    public static Expense create(Long campaignId, Long createdBy, ExpenseCategory category, String title,
                                 String description, long amount, LocalDate expenseDate, String vendorName) {
        if (amount <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Số tiền chi phải lớn hơn 0");
        }
        Expense expense = new Expense();
        expense.campaignId = campaignId;
        expense.createdBy = createdBy;
        expense.category = category;
        expense.title = title;
        expense.description = description;
        expense.amount = amount;
        expense.expenseDate = expenseDate;
        expense.vendorName = vendorName;
        return expense;
    }

    public void approve(Long adminId, Instant now) {
        requirePending();
        status = ExpenseStatus.APPROVED;
        reviewedBy = adminId;
        reviewedAt = now;
    }

    public void reject(Long adminId, String reason, Instant now) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Từ chối khoản chi bắt buộc có lý do");
        }
        requirePending();
        status = ExpenseStatus.REJECTED;
        reviewedBy = adminId;
        reviewedAt = now;
        rejectReason = reason.trim();
    }

    private void requirePending() {
        if (status != ExpenseStatus.PENDING_APPROVAL) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "Khoản chi đã ở trạng thái " + status);
        }
    }
}
