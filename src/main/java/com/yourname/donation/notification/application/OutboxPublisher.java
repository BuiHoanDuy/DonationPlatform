package com.yourname.donation.notification.application;

import com.yourname.donation.notification.domain.OutboxEvent;
import com.yourname.donation.notification.infrastructure.EmailSender;
import com.yourname.donation.notification.infrastructure.OutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Lấy tin PENDING đến hạn từ Outbox và gửi đi; lỗi thì thử lại với độ trễ tăng dần, quá số lần thì FAILED.
 * Gọi định kỳ bởi OutboxJob (có ShedLock để chỉ một instance chạy tại một thời điểm).
 */
@Service
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final int BATCH_SIZE = 50;

    private final OutboxRepository outbox;
    private final EmailSender emailSender;
    private final Clock clock;

    public OutboxPublisher(OutboxRepository outbox, EmailSender emailSender, Clock clock) {
        this.outbox = outbox;
        this.emailSender = emailSender;
        this.clock = clock;
    }

    /** @return số tin gửi thành công trong lượt này */
    @Transactional
    public int processBatch(Instant now) {
        List<OutboxEvent> due = outbox.lockDue(now, BATCH_SIZE);
        int sent = 0;
        for (OutboxEvent event : due) {
            try {
                dispatch(event);
                event.markSent(clock.instant());
                sent++;
            } catch (RuntimeException e) {
                event.markFailedAttempt(now);
                log.warn("Gửi tin outbox #{} lỗi (lần {}): {}", event.getId(), event.getRetryCount(), e.getMessage());
            }
        }
        return sent;
    }

    @Transactional
    public int purgeSent(Duration olderThan) {
        return outbox.deleteSentBefore(clock.instant().minus(olderThan));
    }

    private void dispatch(OutboxEvent event) {
        if (!"EMAIL".equals(event.getEventType())) {
            throw new IllegalStateException("Loại tin chưa được hỗ trợ: " + event.getEventType());
        }
        Map<String, Object> p = event.getPayload();
        emailSender.send((String) p.get("to"), (String) p.get("subject"), (String) p.get("body"));
    }
}
