package com.yourname.donation.campaign.application;

import com.yourname.donation.campaign.CampaignEvents.CampaignApprovedEvent;
import com.yourname.donation.campaign.CampaignEvents.CampaignChangesRequestedEvent;
import com.yourname.donation.campaign.CampaignEvents.CampaignRejectedEvent;
import com.yourname.donation.campaign.CampaignEvents.CampaignSuspendedEvent;
import com.yourname.donation.campaign.CampaignStatus;
import com.yourname.donation.campaign.domain.Campaign;
import com.yourname.donation.campaign.domain.CampaignReview;
import com.yourname.donation.campaign.domain.ReviewDecision;
import com.yourname.donation.campaign.infrastructure.CampaignRepository;
import com.yourname.donation.campaign.infrastructure.CampaignReviewRepository;
import com.yourname.donation.organizer.OrganizerApi;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

/** Kiểm duyệt của Admin: CP-04, đình chỉ/gỡ đình chỉ, ghim chiến dịch nổi bật (CP-12). */
@Service
public class CampaignAdminService {

    private final CampaignRepository campaigns;
    private final CampaignReviewRepository reviews;
    private final OrganizerApi organizers;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public CampaignAdminService(CampaignRepository campaigns, CampaignReviewRepository reviews, OrganizerApi organizers,
                                ApplicationEventPublisher events, Clock clock) {
        this.campaigns = campaigns;
        this.reviews = reviews;
        this.organizers = organizers;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<Campaign> list(CampaignStatus status, Pageable pageable) {
        return status == null ? campaigns.findByDeletedAtIsNull(pageable)
                : campaigns.findByStatusAndDeletedAtIsNull(status, pageable);
    }

    @Transactional
    public Campaign approve(UUID publicId, long adminId) {
        Campaign campaign = find(publicId);
        campaign.approve();
        reviews.save(CampaignReview.of(campaign.getId(), adminId, ReviewDecision.APPROVED, null, clock.instant()));
        events.publishEvent(new CampaignApprovedEvent(publicId, ownerOf(campaign), campaign.getTitle()));
        return campaign;
    }

    @Transactional
    public Campaign reject(UUID publicId, long adminId, String reason) {
        Campaign campaign = find(publicId);
        campaign.reject();
        reviews.save(CampaignReview.of(campaign.getId(), adminId, ReviewDecision.REJECTED, requireReason(reason), clock.instant()));
        events.publishEvent(new CampaignRejectedEvent(publicId, ownerOf(campaign), campaign.getTitle(), reason.trim()));
        return campaign;
    }

    @Transactional
    public Campaign requestChanges(UUID publicId, long adminId, String comment) {
        Campaign campaign = find(publicId);
        campaign.requestChanges();
        reviews.save(CampaignReview.of(campaign.getId(), adminId, ReviewDecision.CHANGES_REQUESTED,
                requireReason(comment), clock.instant()));
        events.publishEvent(new CampaignChangesRequestedEvent(publicId, ownerOf(campaign), campaign.getTitle(), comment.trim()));
        return campaign;
    }

    @org.springframework.cache.annotation.CacheEvict(value = "featured", allEntries = true)
    @Transactional
    public Campaign suspend(UUID publicId, String reason) {
        Campaign campaign = find(publicId);
        campaign.suspend();
        events.publishEvent(new CampaignSuspendedEvent(publicId, ownerOf(campaign), campaign.getTitle(), requireReason(reason)));
        return campaign;
    }

    @org.springframework.cache.annotation.CacheEvict(value = "featured", allEntries = true)
    @Transactional
    public Campaign unsuspend(UUID publicId) {
        Campaign campaign = find(publicId);
        campaign.unsuspend();
        return campaign;
    }

    @org.springframework.cache.annotation.CacheEvict(value = "featured", allEntries = true)
    @Transactional
    public Campaign feature(UUID publicId, boolean featured) {
        Campaign campaign = find(publicId);
        if (featured && !campaign.getStatus().acceptsContributions()) {
            throw new BusinessException(ErrorCode.INVALID_STATE_TRANSITION, "Chỉ ghim được chiến dịch đang hoạt động");
        }
        campaign.feature(featured);
        return campaign;
    }

    private Campaign find(UUID publicId) {
        return campaigns.findByPublicIdAndDeletedAtIsNull(publicId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private long ownerOf(Campaign campaign) {
        return organizers.findById(campaign.getOrganizerId()).map(OrganizerApi.OrganizerInfo::userId).orElse(0L);
    }

    private static String requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Bắt buộc nhập lý do");
        }
        return reason.trim();
    }
}
