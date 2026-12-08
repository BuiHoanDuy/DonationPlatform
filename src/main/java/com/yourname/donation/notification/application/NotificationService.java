package com.yourname.donation.notification.application;

import com.yourname.donation.notification.domain.Notification;
import com.yourname.donation.notification.domain.NotificationPreference;
import com.yourname.donation.notification.domain.OutboxEvent;
import com.yourname.donation.notification.infrastructure.NotificationPreferenceRepository;
import com.yourname.donation.notification.infrastructure.NotificationRepository;
import com.yourname.donation.notification.infrastructure.OutboxRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Ghi thông báo in-app và tin email cần gửi (Outbox) vào DB. MANDATORY: luôn chạy trong transaction của nghiệp vụ gây ra
 * sự kiện, nên nếu nghiệp vụ rollback thì thông báo cũng không tồn tại (không gửi thông báo cho việc chưa xảy ra).
 */
@Service
public class NotificationService {

    /** Loại email để đối chiếu với cài đặt của người dùng (NT-02). */
    public enum EmailKind {
        ALWAYS(p -> true),
        DONATION_RECEIPT(NotificationPreference::isEmailDonationReceipts),
        CAMPAIGN_UPDATE(NotificationPreference::isEmailCampaignUpdates),
        VOLUNTEER_REMINDER(NotificationPreference::isEmailVolunteerReminders);

        private final Predicate<NotificationPreference> allowed;

        EmailKind(Predicate<NotificationPreference> allowed) {
            this.allowed = allowed;
        }
    }

    private final NotificationRepository notifications;
    private final NotificationPreferenceRepository preferences;
    private final OutboxRepository outbox;
    private final Clock clock;

    public NotificationService(NotificationRepository notifications, NotificationPreferenceRepository preferences,
                               OutboxRepository outbox, Clock clock) {
        this.notifications = notifications;
        this.preferences = preferences;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void inApp(long userId, String type, String title, String content, String linkUrl) {
        notifications.save(Notification.of(userId, type, title, content, linkUrl, clock.instant()));
    }

    /** Xếp email vào Outbox nếu người nhận (nếu là thành viên) không tắt loại email này. userId = null cho khách. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean email(Long userId, EmailKind kind, String to, EmailTemplates.Mail mail, String aggregateType,
                         String aggregateId) {
        if (userId != null) {
            NotificationPreference preference = preferences.findById(userId).orElseGet(() -> NotificationPreference.defaults(userId));
            if (!kind.allowed.test(preference)) {
                return false;
            }
        }
        outbox.save(OutboxEvent.pending(aggregateType, aggregateId, "EMAIL",
                Map.of("to", to, "subject", mail.subject(), "body", mail.body()), clock.instant()));
        return true;
    }
}
