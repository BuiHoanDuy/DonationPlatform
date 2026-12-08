package com.yourname.donation.interaction.domain;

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

/** Báo cáo vi phạm (IN-03). Mỗi người chỉ báo cáo một đối tượng một lần (ràng buộc duy nhất ở DB). */
@Entity
@Table(name = "reports")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Report {

    public static final String OPEN = "OPEN";
    public static final String RESOLVED = "RESOLVED";
    public static final String DISMISSED = "DISMISSED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "reporter_id", nullable = false, updatable = false)
    private Long reporterId;

    @Column(name = "target_type", nullable = false, updatable = false)
    private String targetType;

    @Column(name = "target_id", nullable = false, updatable = false)
    private Long targetId;

    @Column(nullable = false, updatable = false)
    private String reason;

    @Column(updatable = false)
    private String description;

    @Column(nullable = false)
    private String status = OPEN;

    @Column(name = "resolved_by")
    private Long resolvedBy;

    @Column(name = "resolution_note")
    private String resolutionNote;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static Report open(Long reporterId, String targetType, Long targetId, String reason, String description, Instant now) {
        Report r = new Report();
        r.reporterId = reporterId;
        r.targetType = targetType;
        r.targetId = targetId;
        r.reason = reason;
        r.description = description;
        r.createdAt = now;
        return r;
    }

    public void resolve(Long adminId, boolean dismissed, String note, Instant now) {
        if (!OPEN.equals(status)) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "Báo cáo đã được xử lý");
        }
        if (note == null || note.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Bắt buộc ghi chú xử lý");
        }
        status = dismissed ? DISMISSED : RESOLVED;
        resolvedBy = adminId;
        resolutionNote = note.trim();
        resolvedAt = now;
    }
}
