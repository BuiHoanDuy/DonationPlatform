package com.yourname.donation.interaction.application;

import com.yourname.donation.campaign.CampaignApi;
import com.yourname.donation.campaign.CampaignInfo;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.interaction.InteractionEvents.CampaignAutoFlaggedEvent;
import com.yourname.donation.interaction.domain.Report;
import com.yourname.donation.interaction.infrastructure.CommentRepository;
import com.yourname.donation.interaction.infrastructure.ReportRepository;
import com.yourname.donation.shared.audit.AuditLogService;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;

/** IN-03/04: báo cáo vi phạm, tự gắn cờ khi đủ 5 người khác nhau báo cáo (BR-IN-3), Admin xử lý. */
@Service
public class ReportService {

    public static final int AUTO_FLAG_THRESHOLD = 5;

    public enum TargetType {CAMPAIGN, COMMENT}

    public enum Action {DISMISS, HIDE_COMMENT, SUSPEND_CAMPAIGN}

    private final ReportRepository reports;
    private final CommentRepository comments;
    private final CommentService commentService;
    private final CampaignApi campaigns;
    private final AuditLogService audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public ReportService(ReportRepository reports, CommentRepository comments, CommentService commentService,
                         CampaignApi campaigns, AuditLogService audit, ApplicationEventPublisher events, Clock clock) {
        this.reports = reports;
        this.comments = comments;
        this.commentService = commentService;
        this.campaigns = campaigns;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    /** @param targetRef publicId của chiến dịch, hoặc id của bình luận */
    @Transactional
    public Report create(AuthPrincipal reporter, TargetType type, String targetRef, String reason, String description) {
        long targetId = resolve(type, targetRef);
        Report saved;
        try {
            saved = reports.saveAndFlush(Report.open(reporter.userId(), type.name(), targetId, reason,
                    description == null || description.isBlank() ? null : description.trim(), clock.instant()));
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.DUPLICATE_RESOURCE, "Bạn đã báo cáo nội dung này rồi");
        }
        if (type == TargetType.CAMPAIGN) {
            long count = reports.countByTargetTypeAndTargetId(type.name(), targetId);
            if (count == AUTO_FLAG_THRESHOLD) {
                UUID publicId = campaigns.findById(targetId).map(CampaignInfo::publicId).orElseThrow();
                audit.record(null, "CAMPAIGN_AUTO_FLAGGED", "CAMPAIGN", publicId.toString(), null, Map.of("reportCount", count));
                events.publishEvent(new CampaignAutoFlaggedEvent(publicId, count));
            }
        }
        return saved;
    }

    @Transactional(readOnly = true)
    public Page<Report> list(String status, int page, int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(Sort.Direction.ASC, "createdAt", "id"));
        return reports.findByStatus(status == null || status.isBlank() ? Report.OPEN : status, pageable);
    }

    /** Admin xử lý: bỏ qua, ẩn bình luận hoặc đình chỉ chiến dịch. Hành động phải khớp loại đối tượng bị báo cáo. */
    @Transactional
    public Report resolve(long adminId, long reportId, Action action, String note) {
        Report report = reports.findById(reportId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        boolean dismissed = action == Action.DISMISS;
        report.resolve(adminId, dismissed, note, clock.instant());
        switch (action) {
            case HIDE_COMMENT -> {
                requireType(report, TargetType.COMMENT);
                commentService.hide(adminId, report.getTargetId());
            }
            case SUSPEND_CAMPAIGN -> {
                requireType(report, TargetType.CAMPAIGN);
                campaigns.suspend(report.getTargetId());
            }
            case DISMISS -> {
            }
        }
        audit.record(adminId, "REPORT_" + action.name(), "REPORT", String.valueOf(reportId), null,
                Map.of("target", report.getTargetType() + ":" + report.getTargetId(), "note", note.trim()));
        return report;
    }

    private long resolve(TargetType type, String ref) {
        try {
            return switch (type) {
                case CAMPAIGN -> campaigns.findByPublicId(UUID.fromString(ref)).filter(c -> c.status().isPubliclyVisible())
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND)).id();
                case COMMENT -> comments.findById(Long.parseLong(ref)).filter(c -> !c.isDeleted())
                        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND)).getId();
            };
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Mã đối tượng báo cáo không hợp lệ");
        }
    }

    private static void requireType(Report report, TargetType expected) {
        if (!expected.name().equals(report.getTargetType())) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Hành động này chỉ áp dụng cho " + expected);
        }
    }
}
