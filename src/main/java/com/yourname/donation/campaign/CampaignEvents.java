package com.yourname.donation.campaign;

import java.time.LocalDate;
import java.util.UUID;

/** Các sự kiện miền của module Campaign (spec §6.5); Notification/Report/Audit lắng nghe. */
public final class CampaignEvents {

    private CampaignEvents() {
    }

    public record CampaignSubmittedEvent(UUID campaignPublicId, long organizerUserId, String title) {
    }

    public record CampaignApprovedEvent(UUID campaignPublicId, long organizerUserId, String title) {
    }

    public record CampaignRejectedEvent(UUID campaignPublicId, long organizerUserId, String title, String reason) {
    }

    public record CampaignChangesRequestedEvent(UUID campaignPublicId, long organizerUserId, String title, String comment) {
    }

    public record CampaignSuspendedEvent(UUID campaignPublicId, long organizerUserId, String title, String reason) {
    }

    public record CampaignEndedEvent(UUID campaignPublicId, long organizerUserId, String title, LocalDate reportDeadline) {
    }

    public record CampaignUpdatePostedEvent(UUID campaignPublicId, String campaignTitle, String updateTitle) {
    }
}
