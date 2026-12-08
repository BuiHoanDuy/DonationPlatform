package com.yourname.donation.donation.application;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;

/** DN-05: mỗi 5 phút hủy giao dịch PENDING quá 15 phút. */
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class DonationExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(DonationExpiryJob.class);

    private final DonationService donations;
    private final Clock clock;

    public DonationExpiryJob(DonationService donations, Clock clock) {
        this.donations = donations;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "PT5M", initialDelayString = "PT1M")
    @SchedulerLock(name = "donation-expiry", lockAtMostFor = "PT4M", lockAtLeastFor = "PT30S")
    public void run() {
        int expired = donations.expirePending(clock.instant());
        if (expired > 0) {
            log.info("Đã hết hạn {} khoản quyên góp chưa thanh toán", expired);
        }
    }
}
