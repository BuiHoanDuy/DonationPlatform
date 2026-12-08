package com.yourname.donation.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * Transactional Outbox: tin cần gửi đi được ghi vào DB CÙNG transaction với nghiệp vụ, rồi một job riêng mới gửi.
 * Nhờ vậy không có chuyện "ghi DB thành công nhưng mất tin" hay ngược lại. Gửi theo kiểu at-least-once có thử lại.
 */
@Entity
@Table(name = "outbox_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OutboxEvent {

    public static final String PENDING = "PENDING";
    public static final String SENT = "SENT";
    public static final String FAILED = "FAILED";
    public static final int MAX_RETRIES = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "aggregate_type", nullable = false, updatable = false)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false, updatable = false)
    private String aggregateId;

    @Column(name = "event_type", nullable = false, updatable = false)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false)
    private Map<String, Object> payload;

    @Column(nullable = false)
    private String status = PENDING;

    @Column(name = "retry_count", nullable = false)
    private int retryCount;

    @Column(name = "next_retry_at", nullable = false)
    private Instant nextRetryAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    public static OutboxEvent pending(String aggregateType, String aggregateId, String eventType,
                                      Map<String, Object> payload, Instant now) {
        OutboxEvent e = new OutboxEvent();
        e.aggregateType = aggregateType;
        e.aggregateId = aggregateId;
        e.eventType = eventType;
        e.payload = payload;
        e.nextRetryAt = now;
        e.createdAt = now;
        return e;
    }

    public void markSent(Instant now) {
        status = SENT;
        sentAt = now;
    }

    /** Lỗi: thử lại với độ trễ tăng dần (30s, 60s, 2p, 4p...) tối đa 1 giờ; quá số lần thì FAILED để người vận hành xử lý. */
    public void markFailedAttempt(Instant now) {
        retryCount++;
        if (retryCount >= MAX_RETRIES) {
            status = FAILED;
            return;
        }
        long seconds = Math.min(30L << (retryCount - 1), 3600);
        nextRetryAt = now.plus(Duration.ofSeconds(seconds));
    }
}
