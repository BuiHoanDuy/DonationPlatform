package com.yourname.donation.campaign.application;

import com.yourname.donation.campaign.CampaignEvents.CampaignEndedEvent;
import com.yourname.donation.campaign.CampaignStatus;
import com.yourname.donation.campaign.domain.Campaign;
import com.yourname.donation.campaign.infrastructure.CampaignRepository;
import com.yourname.donation.organizer.OrganizerApi;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * CP-05 / CP-07: tự động kích hoạt và kết thúc chiến dịch theo ngày. Các hàm nhận "hôm nay" làm tham số để test được;
 * Task 5 gọi định kỳ bằng @Scheduled + ShedLock.
 */
@Service
public class CampaignLifecycleService {

    private final CampaignRepository campaigns;
    private final OrganizerApi organizers;
    private final ApplicationEventPublisher events;

    public CampaignLifecycleService(CampaignRepository campaigns, OrganizerApi organizers, ApplicationEventPublisher events) {
        this.campaigns = campaigns;
        this.organizers = organizers;
        this.events = events;
    }

    /** APPROVED đã tới ngày bắt đầu -> ACTIVE. Trả về số chiến dịch được kích hoạt. */
    @Transactional
    public int activateDue(LocalDate today) {
        List<Campaign> due = campaigns.findByStatusAndStartDateLessThanEqualAndDeletedAtIsNull(CampaignStatus.APPROVED, today);
        due.forEach(Campaign::activate);
        return due.size();
    }

    /** ACTIVE/PAUSED đã quá ngày kết thúc -> ENDED (ngày kết thúc được tính trọn ngày). Trả về số chiến dịch kết thúc. */
    @org.springframework.cache.annotation.CacheEvict(value = "featured", allEntries = true)
    @Transactional
    public int endExpired(LocalDate today) {
        List<Campaign> expired = campaigns.findByStatusInAndEndDateBeforeAndDeletedAtIsNull(
                List.of(CampaignStatus.ACTIVE, CampaignStatus.PAUSED), today);
        for (Campaign campaign : expired) {
            campaign.end(today);
            long ownerUserId = organizers.findById(campaign.getOrganizerId()).map(OrganizerApi.OrganizerInfo::userId).orElse(0L);
            events.publishEvent(new CampaignEndedEvent(campaign.getPublicId(), ownerUserId, campaign.getTitle(),
                    campaign.getReportDeadline()));
        }
        return expired.size();
    }
}
