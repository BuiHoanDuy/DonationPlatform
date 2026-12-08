package com.yourname.donation.organizer.domain;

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
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "organizer_profiles")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrganizerProfile extends BaseEntity {

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "organization_name", nullable = false)
    private String organizationName;

    @Enumerated(EnumType.STRING)
    @Column(name = "organization_type", nullable = false)
    private OrganizerType organizationType;

    private String description;
    private String address;

    @Column(name = "representative_name", nullable = false)
    private String representativeName;

    @Column(name = "contact_phone", nullable = false)
    private String contactPhone;

    @Column(name = "contact_email")
    private String contactEmail;

    @Column(name = "website_url")
    private String websiteUrl;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrganizerStatus status = OrganizerStatus.PENDING;

    @Column(name = "reject_reason")
    private String rejectReason;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "trust_score", nullable = false)
    private BigDecimal trustScore = BigDecimal.ZERO;

    /** Dữ liệu người dùng nhập khi nộp/sửa hồ sơ. */
    public record Details(String organizationName, OrganizerType organizationType, String description, String address,
                          String representativeName, String contactPhone, String contactEmail, String websiteUrl) {
    }

    public static OrganizerProfile apply(Long userId, Details details) {
        OrganizerProfile profile = new OrganizerProfile();
        profile.userId = userId;
        profile.copy(details);
        return profile;
    }

    /** Nộp lại sau khi bị từ chối: quay về PENDING và xóa lý do cũ. */
    public void resubmit(Details details) {
        transitionTo(OrganizerStatus.PENDING);
        copy(details);
        rejectReason = null;
        reviewedBy = null;
        reviewedAt = null;
    }

    public void approve(Long adminId, Instant now) {
        transitionTo(OrganizerStatus.APPROVED);
        review(adminId, now);
        rejectReason = null;
    }

    public void reject(Long adminId, String reason, Instant now) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Từ chối hồ sơ bắt buộc có lý do");   // BR-OR-2
        }
        transitionTo(OrganizerStatus.REJECTED);
        review(adminId, now);
        rejectReason = reason.trim();
    }

    public void suspend(Long adminId, Instant now) {
        transitionTo(OrganizerStatus.SUSPENDED);
        review(adminId, now);
    }

    /**
     * OR-03: sửa thông tin. Đổi tên tổ chức, loại hình, người đại diện hoặc giấy tờ là thay đổi quan trọng:
     * hồ sơ đang APPROVED phải được duyệt lại. Trả về true nếu hồ sơ bị đưa về PENDING.
     */
    public boolean update(Details details, boolean documentsChanged) {
        boolean important = documentsChanged
                || !Objects.equals(organizationName, details.organizationName())
                || organizationType != details.organizationType()
                || !Objects.equals(representativeName, details.representativeName());
        copy(details);
        if (status == OrganizerStatus.APPROVED && important) {
            transitionTo(OrganizerStatus.PENDING);
            return true;
        }
        return false;
    }

    private void copy(Details details) {
        organizationName = details.organizationName().trim();
        organizationType = details.organizationType();
        description = details.description();
        address = details.address();
        representativeName = details.representativeName().trim();
        contactPhone = details.contactPhone().trim();
        contactEmail = details.contactEmail();
        websiteUrl = details.websiteUrl();
    }

    private void review(Long adminId, Instant now) {
        reviewedBy = adminId;
        reviewedAt = now;
    }

    private void transitionTo(OrganizerStatus target) {
        if (!status.canTransitionTo(target)) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION,
                    "Không thể chuyển hồ sơ từ " + status + " sang " + target);
        }
        status = target;
    }
}
