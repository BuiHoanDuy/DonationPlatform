package com.yourname.donation.campaign.application;

import com.yourname.donation.campaign.CampaignApi;
import com.yourname.donation.campaign.CampaignInfo;
import com.yourname.donation.campaign.domain.Campaign;
import com.yourname.donation.campaign.infrastructure.CampaignRepository;
import com.yourname.donation.organizer.OrganizerApi;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class CampaignApiService implements CampaignApi {

    private final CampaignRepository campaigns;
    private final OrganizerApi organizers;
    private final com.yourname.donation.campaign.infrastructure.CampaignFollowStore follows;

    public CampaignApiService(CampaignRepository campaigns, OrganizerApi organizers,
                              com.yourname.donation.campaign.infrastructure.CampaignFollowStore follows) {
        this.campaigns = campaigns;
        this.organizers = organizers;
        this.follows = follows;
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.List<Long> followerUserIds(UUID campaignPublicId) {
        return campaigns.findByPublicIdAndDeletedAtIsNull(campaignPublicId).map(c -> follows.followerIds(c.getId())).orElse(java.util.List.of());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CampaignInfo> findByPublicId(UUID publicId) {
        return campaigns.findByPublicIdAndDeletedAtIsNull(publicId).map(this::toInfo);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CampaignInfo> findById(long campaignId) {
        return campaigns.findById(campaignId).filter(c -> !c.isDeleted()).map(this::toInfo);
    }

    @Override
    @Transactional
    public void addRaised(long campaignId, long amount, int donationCountDelta) {
        if (campaigns.addRaised(campaignId, amount, donationCountDelta) != 1) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
    }

    @Override
    @Transactional
    public void addDisbursed(long campaignId, long amount) {
        if (campaigns.addDisbursed(campaignId, amount) != 1) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
    }

    @Override
    @org.springframework.cache.annotation.CacheEvict(value = "featured", allEntries = true)
    @Transactional
    public void suspend(long campaignId) {
        campaigns.findById(campaignId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND)).suspend();
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void lockForUpdate(long campaignId) {
        campaigns.lockById(campaignId);
    }

    @Override
    @Transactional
    public void completeFinalReport(long campaignId, Instant now) {
        campaigns.findById(campaignId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND))
                .submitFinalReport(now);
    }

    private CampaignInfo toInfo(Campaign c) {
        long ownerUserId = organizers.findById(c.getOrganizerId()).map(OrganizerApi.OrganizerInfo::userId).orElse(0L);
        return new CampaignInfo(c.getId(), c.getPublicId(), c.getOrganizerId(), ownerUserId, c.getTitle(), c.getSlug(),
                c.getStatus(), c.getType(), c.getGoalAmount(), c.getRaisedAmount(), c.getStartDate(), c.getEndDate());
    }
}
