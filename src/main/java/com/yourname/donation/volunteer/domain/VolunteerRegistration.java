package com.yourname.donation.volunteer.domain;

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

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

/** Đơn đăng ký tình nguyện: PENDING -> APPROVED/REJECTED/CANCELLED, APPROVED -> ATTENDED/ABSENT/CANCELLED. */
@Entity
@Table(name = "volunteer_registrations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class VolunteerRegistration extends BaseEntity {

    private static final Duration LATE_CANCEL_WINDOW = Duration.ofHours(24);     // BR-VL-4

    @Column(name = "position_id", nullable = false, updatable = false)
    private Long positionId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "contact_phone", nullable = false)
    private String contactPhone;

    private String introduction;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RegistrationStatus status = RegistrationStatus.PENDING;

    @Column(name = "reject_reason")
    private String rejectReason;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "checked_in_at")
    private Instant checkedInAt;

    @Column(name = "volunteer_hours")
    private BigDecimal volunteerHours;

    @Column(name = "late_cancelled", nullable = false)
    private boolean lateCancelled;

    @Column(name = "reminded_at")
    private Instant remindedAt;

    public static VolunteerRegistration create(Long positionId, Long userId, String phone, String introduction) {
        VolunteerRegistration r = new VolunteerRegistration();
        r.positionId = positionId;
        r.userId = userId;
        r.contactPhone = phone;
        r.introduction = introduction;
        return r;
    }

    public void approve(Long reviewerId, Instant now) {
        require(RegistrationStatus.PENDING, "duyệt");
        status = RegistrationStatus.APPROVED;
        reviewedBy = reviewerId;
        reviewedAt = now;
    }

    public void reject(Long reviewerId, String reason, Instant now) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Từ chối đơn bắt buộc có lý do");
        }
        require(RegistrationStatus.PENDING, "từ chối");
        status = RegistrationStatus.REJECTED;
        rejectReason = reason.trim();
        reviewedBy = reviewerId;
        reviewedAt = now;
    }

    /** Hủy trước giờ bắt đầu thì được; hủy trong vòng 24 giờ trước giờ bắt đầu bị ghi nhận là hủy muộn (BR-VL-4). */
    public void cancel(Instant positionStart, Instant now) {
        if (status != RegistrationStatus.PENDING && status != RegistrationStatus.APPROVED) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "Đơn đang ở trạng thái " + status);
        }
        if (!now.isBefore(positionStart)) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "Hoạt động đã bắt đầu, không thể hủy");
        }
        lateCancelled = Duration.between(now, positionStart).compareTo(LATE_CANCEL_WINDOW) < 0;
        status = RegistrationStatus.CANCELLED;
    }

    /** BR-VL-5: chỉ đơn đã duyệt mới được điểm danh; không điểm danh trước giờ bắt đầu. */
    public void checkIn(boolean attended, BigDecimal hours, Instant positionStart, Instant now) {
        require(RegistrationStatus.APPROVED, "điểm danh");
        if (now.isBefore(positionStart)) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "Hoạt động chưa bắt đầu");
        }
        if (attended) {
            status = RegistrationStatus.ATTENDED;
            volunteerHours = hours;
            checkedInAt = now;
        } else {
            status = RegistrationStatus.ABSENT;
        }
    }

    public void markReminded(Instant now) {
        remindedAt = now;
    }

    private void require(RegistrationStatus expected, String action) {
        if (status != expected) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION,
                    "Không thể " + action + " đơn đang ở trạng thái " + status);
        }
    }
}
