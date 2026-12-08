package com.yourname.donation.campaign.domain;

import com.yourname.donation.campaign.CampaignStatus;
import com.yourname.donation.campaign.CampaignType;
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
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Chiến dịch (module trung tâm). Mọi quy tắc BR-CP-* nằm ở đây (Tell, Don't Ask).
 * raised_amount, donation_count, disbursed_amount, view_count chỉ đổi bằng câu UPDATE nguyên tử
 * (insertable/updatable = false) để một lần lưu thông tin chiến dịch không bao giờ ghi đè số tiền mới nhận.
 */
@Entity
@Table(name = "campaigns")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Campaign extends BaseEntity {

    private static final int MAX_DURATION_DAYS = 180;                 // BR-CP-2
    private static final long MIN_GOAL = 1_000_000L;                  // BR-CP-3
    private static final int REPORT_DEADLINE_DAYS = 30;               // BR-CP-9

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @Column(name = "organizer_id", nullable = false, updatable = false)
    private Long organizerId;

    @Column(name = "category_id", nullable = false)
    private Long categoryId;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, updatable = false)
    private String slug;

    @Column(name = "short_description", nullable = false)
    private String shortDescription;

    @Column(nullable = false)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CampaignType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CampaignStatus status = CampaignStatus.DRAFT;

    @Column(name = "cover_file_id")
    private Long coverFileId;

    private String province;
    private String address;

    @Column(name = "goal_amount")
    private Long goalAmount;

    @Column(name = "raised_amount", insertable = false, updatable = false)
    private long raisedAmount;

    @Column(name = "donation_count", insertable = false, updatable = false)
    private int donationCount;

    @Column(name = "disbursed_amount", insertable = false, updatable = false)
    private long disbursedAmount;

    @Column(name = "view_count", insertable = false, updatable = false)
    private long viewCount;

    @Column(name = "beneficiary_info")
    private String beneficiaryInfo;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "is_featured", nullable = false)
    private boolean featured;

    @Column(name = "report_deadline")
    private LocalDate reportDeadline;

    @Column(name = "final_report_submitted_at")
    private Instant finalReportSubmittedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** Nội dung chiến dịch do người tổ chức nhập (mô tả đã được làm sạch HTML ở tầng ứng dụng). */
    public record Content(String title, String shortDescription, String description, Long categoryId, CampaignType type,
                          Long coverFileId, String province, String address, Long goalAmount, String beneficiaryInfo,
                          LocalDate startDate, LocalDate endDate) {
    }

    public static Campaign create(Long organizerId, String slug, Content content) {
        validate(content);
        Campaign campaign = new Campaign();
        campaign.organizerId = organizerId;
        campaign.slug = slug;
        campaign.applyAll(content);
        return campaign;
    }

    // ------------------------------------------------------------------ sửa nội dung

    /** BR-CP-4/5: phạm vi được sửa phụ thuộc trạng thái. */
    public void edit(Content content) {
        switch (status) {
            case DRAFT -> {
                validate(content);
                applyAll(content);
            }
            case REJECTED -> {
                validate(content);
                applyAll(content);
                status = CampaignStatus.DRAFT;                    // sửa xong quay về nháp để gửi duyệt lại
            }
            case APPROVED, ACTIVE, PAUSED -> editLimited(content);
            default -> throw new BusinessException(ErrorCode.CAMPAIGN_NOT_EDITABLE,
                    "Chiến dịch đang ở trạng thái " + status + " nên không thể sửa");
        }
    }

    private void editLimited(Content c) {
        requireUnchanged("tiêu đề", title, c.title());
        requireUnchanged("loại chiến dịch", type, c.type());
        requireUnchanged("danh mục", categoryId, c.categoryId());
        requireUnchanged("ngày bắt đầu", startDate, c.startDate());
        requireUnchanged("ngày kết thúc", endDate, c.endDate());
        Long newGoal = type.acceptsDonations() ? c.goalAmount() : null;
        if (type.acceptsDonations()) {
            if (newGoal == null || newGoal < MIN_GOAL) {
                throw new BusinessException(ErrorCode.GOAL_TOO_LOW);
            }
            if (newGoal < raisedAmount) {
                throw new BusinessException(ErrorCode.GOAL_BELOW_RAISED);
            }
        }
        shortDescription = c.shortDescription();
        description = c.description();
        coverFileId = c.coverFileId();
        province = c.province();
        address = c.address();
        beneficiaryInfo = c.beneficiaryInfo();
        goalAmount = newGoal;
    }

    private void requireUnchanged(String field, Object current, Object requested) {
        if (!Objects.equals(current, requested)) {
            throw new BusinessException(ErrorCode.CAMPAIGN_NOT_EDITABLE,
                    "Không thể đổi " + field + " khi chiến dịch đang " + status);
        }
    }

    private static void validate(Content c) {
        if (!c.endDate().isAfter(c.startDate())) {
            throw new BusinessException(ErrorCode.INVALID_CAMPAIGN_SCHEDULE, "Ngày kết thúc phải sau ngày bắt đầu");
        }
        if (ChronoUnit.DAYS.between(c.startDate(), c.endDate()) > MAX_DURATION_DAYS) {
            throw new BusinessException(ErrorCode.INVALID_CAMPAIGN_SCHEDULE,
                    "Thời hạn chiến dịch tối đa " + MAX_DURATION_DAYS + " ngày");
        }
        if (c.type().acceptsDonations() && (c.goalAmount() == null || c.goalAmount() < MIN_GOAL)) {
            throw new BusinessException(ErrorCode.GOAL_TOO_LOW);
        }
    }

    private void applyAll(Content c) {
        title = c.title();
        shortDescription = c.shortDescription();
        description = c.description();
        categoryId = c.categoryId();
        type = c.type();
        coverFileId = c.coverFileId();
        province = c.province();
        address = c.address();
        goalAmount = c.type().acceptsDonations() ? c.goalAmount() : null;
        beneficiaryInfo = c.beneficiaryInfo();
        startDate = c.startDate();
        endDate = c.endDate();
    }

    // ------------------------------------------------------------------ chuyển trạng thái

    public void submit() {
        transitionTo(CampaignStatus.PENDING_REVIEW);
    }

    public void approve() {
        transitionTo(CampaignStatus.APPROVED);
    }

    public void reject() {
        transitionTo(CampaignStatus.REJECTED);
    }

    public void requestChanges() {
        transitionTo(CampaignStatus.DRAFT);
    }

    public void activate() {
        transitionTo(CampaignStatus.ACTIVE);
    }

    public void pause() {
        if (status != CampaignStatus.ACTIVE) {
            throw invalid(CampaignStatus.PAUSED);
        }
        transitionTo(CampaignStatus.PAUSED);
    }

    public void resume() {
        if (status != CampaignStatus.PAUSED) {
            throw invalid(CampaignStatus.ACTIVE);
        }
        transitionTo(CampaignStatus.ACTIVE);
    }

    /** Hết hạn hoặc đóng sớm. BR-CP-9: có 30 ngày kể từ hôm nay để hoàn tất báo cáo chi tiêu. */
    public void end(LocalDate today) {
        transitionTo(CampaignStatus.ENDED);
        reportDeadline = today.plusDays(REPORT_DEADLINE_DAYS);
    }

    public void suspend() {
        transitionTo(CampaignStatus.SUSPENDED);
    }

    public void unsuspend() {
        if (status != CampaignStatus.SUSPENDED) {
            throw invalid(CampaignStatus.ACTIVE);
        }
        transitionTo(CampaignStatus.ACTIVE);
    }

    /** ENDED -> CLOSED khi đã hoàn tất báo cáo tổng kết (BR-EX-4). */
    public void close() {
        transitionTo(CampaignStatus.CLOSED);
    }

    public void submitFinalReport(Instant now) {
        close();
        finalReportSubmittedAt = now;
    }

    public void feature(boolean value) {
        featured = value;
    }

    /** BR-CP-8: chiến dịch đã có tiền quyên góp (hoặc đã công khai) không được xóa, chỉ được đóng. */
    public void softDelete() {
        if (raisedAmount > 0 || (status != CampaignStatus.DRAFT && status != CampaignStatus.REJECTED)) {
            throw new BusinessException(ErrorCode.CAMPAIGN_NOT_EDITABLE, "Chiến dịch này không thể xóa, chỉ có thể đóng");
        }
        deletedAt = Instant.now();
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    private void transitionTo(CampaignStatus target) {
        if (!status.canTransitionTo(target)) {
            throw invalid(target);
        }
        status = target;
    }

    private BusinessException invalid(CampaignStatus target) {
        return new BusinessException(ErrorCode.INVALID_STATE_TRANSITION,
                "Không thể chuyển chiến dịch từ " + status + " sang " + target);
    }
}
