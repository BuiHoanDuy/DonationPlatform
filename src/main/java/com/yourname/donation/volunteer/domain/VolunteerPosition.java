package com.yourname.donation.volunteer.domain;

import com.yourname.donation.shared.audit.BaseEntity;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;

/**
 * Vị trí tình nguyện của chiến dịch. approved_count và status chỉ đổi bằng UPDATE có điều kiện ở DB
 * (xem VolunteerPositionRepository) nên không bao giờ duyệt vượt số lượng dù nhiều người cùng lúc (BR-VL-3).
 */
@Entity
@Table(name = "volunteer_positions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class VolunteerPosition extends BaseEntity {

    @Column(name = "campaign_id", nullable = false, updatable = false)
    private Long campaignId;

    @Column(nullable = false)
    private String title;

    private String description;
    private String requirements;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "approved_count", insertable = false, updatable = false)
    private int approvedCount;

    @Column(name = "start_time", nullable = false)
    private Instant startTime;

    @Column(name = "end_time", nullable = false)
    private Instant endTime;

    private String location;

    @Column(insertable = false, updatable = false)
    private String status;

    public static VolunteerPosition create(Long campaignId, String title, String description, String requirements,
                                           int quantity, Instant startTime, Instant endTime, String location, Instant now) {
        if (quantity <= 0) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Số lượng cần tuyển phải lớn hơn 0");
        }
        if (!endTime.isAfter(startTime)) {
            throw new BusinessException(ErrorCode.INVALID_CAMPAIGN_SCHEDULE, "Giờ kết thúc phải sau giờ bắt đầu");
        }
        if (!startTime.isAfter(now)) {
            throw new BusinessException(ErrorCode.INVALID_CAMPAIGN_SCHEDULE, "Giờ bắt đầu phải ở tương lai");
        }
        VolunteerPosition position = new VolunteerPosition();
        position.campaignId = campaignId;
        position.title = title;
        position.description = description;
        position.requirements = requirements;
        position.quantity = quantity;
        position.startTime = startTime;
        position.endTime = endTime;
        position.location = location;
        return position;
    }

    public Duration duration() {
        return Duration.between(startTime, endTime);
    }
}
