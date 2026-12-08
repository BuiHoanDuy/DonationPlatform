package com.yourname.donation.admin.application;

import com.yourname.donation.campaign.CampaignEvents.CampaignApprovedEvent;
import com.yourname.donation.campaign.CampaignEvents.CampaignChangesRequestedEvent;
import com.yourname.donation.campaign.CampaignEvents.CampaignRejectedEvent;
import com.yourname.donation.campaign.CampaignEvents.CampaignSuspendedEvent;
import com.yourname.donation.organizer.OrganizerApprovedEvent;
import com.yourname.donation.organizer.OrganizerRejectedEvent;
import com.yourname.donation.shared.audit.AuditLogService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Ghi nhật ký kiểm toán cho các quyết định kiểm duyệt (spec §3.10). Chạy đồng bộ trong transaction của quyết định,
 * người thực hiện được lấy từ người dùng đang đăng nhập.
 */
@Component
public class AuditEventListener {

    private final AuditLogService audit;

    public AuditEventListener(AuditLogService audit) {
        this.audit = audit;
    }

    @EventListener
    void onCampaignApproved(CampaignApprovedEvent e) {
        audit.record(null, "CAMPAIGN_APPROVED", "CAMPAIGN", e.campaignPublicId().toString(), null, Map.of("title", e.title()));
    }

    @EventListener
    void onCampaignRejected(CampaignRejectedEvent e) {
        audit.record(null, "CAMPAIGN_REJECTED", "CAMPAIGN", e.campaignPublicId().toString(), null, Map.of("reason", e.reason()));
    }

    @EventListener
    void onChangesRequested(CampaignChangesRequestedEvent e) {
        audit.record(null, "CAMPAIGN_CHANGES_REQUESTED", "CAMPAIGN", e.campaignPublicId().toString(), null, Map.of("comment", e.comment()));
    }

    @EventListener
    void onCampaignSuspended(CampaignSuspendedEvent e) {
        audit.record(null, "CAMPAIGN_SUSPENDED", "CAMPAIGN", e.campaignPublicId().toString(), null, Map.of("reason", e.reason()));
    }

    @EventListener
    void onOrganizerApproved(OrganizerApprovedEvent e) {
        audit.record(null, "ORGANIZER_APPROVED", "ORGANIZER", e.organizerPublicId().toString(), null, Map.of("userId", e.userId()));
    }

    @EventListener
    void onOrganizerRejected(OrganizerRejectedEvent e) {
        audit.record(null, "ORGANIZER_REJECTED", "ORGANIZER", e.organizerPublicId().toString(), null, Map.of("reason", e.reason()));
    }
}
