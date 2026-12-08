package com.yourname.donation.notification.application;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;

/** Gửi các tin trong Outbox mỗi vài giây; dọn tin đã gửi quá 7 ngày mỗi ngày. */
@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxJob {

    private final OutboxPublisher publisher;
    private final Clock clock;

    public OutboxJob(OutboxPublisher publisher, Clock clock) {
        this.publisher = publisher;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "PT5S", initialDelayString = "PT10S")
    @SchedulerLock(name = "outbox-publisher", lockAtMostFor = "PT2M", lockAtLeastFor = "PT1S")
    public void publish() {
        publisher.processBatch(clock.instant());
    }

    @Scheduled(cron = "0 30 3 * * *")
    @SchedulerLock(name = "outbox-purge", lockAtMostFor = "PT10M")
    public void purge() {
        publisher.purgeSent(Duration.ofDays(7));
    }
}
