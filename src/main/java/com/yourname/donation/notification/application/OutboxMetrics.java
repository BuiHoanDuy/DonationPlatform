package com.yourname.donation.notification.application;

import com.yourname.donation.notification.domain.OutboxEvent;
import com.yourname.donation.notification.infrastructure.OutboxRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.stereotype.Component;

/** Số tin Outbox đang chờ/lỗi: tăng bất thường nghĩa là gửi email đang kẹt (dùng cho cảnh báo). */
@Component
public class OutboxMetrics implements MeterBinder {

    private final OutboxRepository outbox;

    public OutboxMetrics(OutboxRepository outbox) {
        this.outbox = outbox;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder("outbox.pending", outbox, o -> o.countByStatus(OutboxEvent.PENDING)).register(registry);
        Gauge.builder("outbox.failed", outbox, o -> o.countByStatus(OutboxEvent.FAILED)).register(registry);
    }
}
