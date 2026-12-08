package com.yourname.donation.volunteer.application;

import com.yourname.donation.volunteer.VolunteerEvents.VolunteerReminderEvent;
import com.yourname.donation.volunteer.domain.VolunteerRegistration;
import com.yourname.donation.volunteer.infrastructure.VolunteerPositionRepository;
import com.yourname.donation.volunteer.infrastructure.VolunteerRegistrationRepository;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** VL-10: nhắc lịch tình nguyện trước 24 giờ, mỗi đơn chỉ nhắc một lần. */
@Service
public class VolunteerReminderService {

    private final VolunteerRegistrationRepository registrations;
    private final VolunteerPositionRepository positions;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public VolunteerReminderService(VolunteerRegistrationRepository registrations, VolunteerPositionRepository positions,
                                    ApplicationEventPublisher events, Clock clock) {
        this.registrations = registrations;
        this.positions = positions;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public int remindUpcoming(Instant now) {
        List<VolunteerRegistration> due = registrations.findDueForReminder(now, now.plus(Duration.ofHours(24)));
        for (VolunteerRegistration reg : due) {
            var position = positions.findById(reg.getPositionId()).orElseThrow();
            reg.markReminded(clock.instant());
            events.publishEvent(new VolunteerReminderEvent(reg.getUserId(), position.getTitle(), position.getStartTime(),
                    position.getLocation()));
        }
        return due.size();
    }

    @Service
    @ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
    static class Job {
        private final VolunteerReminderService service;
        private final Clock clock;

        Job(VolunteerReminderService service, Clock clock) {
            this.service = service;
            this.clock = clock;
        }

        @Scheduled(cron = "0 5 * * * *")
        @SchedulerLock(name = "volunteer-reminder", lockAtMostFor = "PT10M", lockAtLeastFor = "PT1M")
        void run() {
            service.remindUpcoming(clock.instant());
        }
    }
}
