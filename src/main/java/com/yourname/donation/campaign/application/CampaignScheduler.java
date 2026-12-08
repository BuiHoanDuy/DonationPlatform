package com.yourname.donation.campaign.application;

import com.yourname.donation.shared.util.BusinessCalendar;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** CP-05/07: mỗi giờ kích hoạt chiến dịch tới ngày bắt đầu và kết thúc chiến dịch quá hạn. */
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class CampaignScheduler {

    private static final Logger log = LoggerFactory.getLogger(CampaignScheduler.class);

    private final CampaignLifecycleService lifecycle;
    private final BusinessCalendar calendar;

    public CampaignScheduler(CampaignLifecycleService lifecycle, BusinessCalendar calendar) {
        this.lifecycle = lifecycle;
        this.calendar = calendar;
    }

    @Scheduled(cron = "0 0 * * * *")
    @SchedulerLock(name = "campaign-lifecycle", lockAtMostFor = "PT10M", lockAtLeastFor = "PT1M")
    public void run() {
        var today = calendar.today();
        int activated = lifecycle.activateDue(today);
        int ended = lifecycle.endExpired(today);
        if (activated + ended > 0) {
            log.info("Vòng đời chiến dịch: kích hoạt {}, kết thúc {}", activated, ended);
        }
    }
}
