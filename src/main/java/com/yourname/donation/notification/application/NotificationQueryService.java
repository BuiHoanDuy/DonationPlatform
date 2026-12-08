package com.yourname.donation.notification.application;

import com.yourname.donation.notification.domain.Notification;
import com.yourname.donation.notification.domain.NotificationPreference;
import com.yourname.donation.notification.infrastructure.NotificationPreferenceRepository;
import com.yourname.donation.notification.infrastructure.NotificationRepository;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/** NT-01, NT-02: đọc/đánh dấu đã đọc thông báo và cài đặt nhận email. */
@Service
public class NotificationQueryService {

    public record NotificationView(Long id, String type, String title, String content, String linkUrl, boolean read,
                                   Instant createdAt) {
    }

    public record PreferenceView(boolean emailCampaignUpdates, boolean emailVolunteerReminders,
                                 boolean emailDonationReceipts, boolean emailMarketing) {
    }

    private final NotificationRepository notifications;
    private final NotificationPreferenceRepository preferences;
    private final Clock clock;

    public NotificationQueryService(NotificationRepository notifications, NotificationPreferenceRepository preferences, Clock clock) {
        this.notifications = notifications;
        this.preferences = preferences;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<NotificationView> list(long userId, int page, int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 50),
                Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        return notifications.findByUserId(userId, pageable).map(NotificationQueryService::view);
    }

    @Transactional(readOnly = true)
    public long unreadCount(long userId) {
        return notifications.countByUserIdAndReadFalse(userId);
    }

    /** Chỉ đánh dấu được thông báo của chính mình; của người khác trả 404. */
    @Transactional
    public void markRead(long userId, long id) {
        notifications.findByIdAndUserId(id, userId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND))
                .markRead(clock.instant());
    }

    @Transactional
    public int markAllRead(long userId) {
        return notifications.markAllRead(userId, clock.instant());
    }

    @Transactional(readOnly = true)
    public PreferenceView preferences(long userId) {
        return toView(preferences.findById(userId).orElseGet(() -> NotificationPreference.defaults(userId)));
    }

    @Transactional
    public PreferenceView updatePreferences(long userId, PreferenceView request) {
        NotificationPreference preference = preferences.findById(userId).orElseGet(() -> NotificationPreference.defaults(userId));
        preference.update(request.emailCampaignUpdates(), request.emailVolunteerReminders(),
                request.emailDonationReceipts(), request.emailMarketing());
        return toView(preferences.save(preference));
    }

    private static PreferenceView toView(NotificationPreference p) {
        return new PreferenceView(p.isEmailCampaignUpdates(), p.isEmailVolunteerReminders(), p.isEmailDonationReceipts(),
                p.isEmailMarketing());
    }

    private static NotificationView view(Notification n) {
        return new NotificationView(n.getId(), n.getType(), n.getTitle(), n.getContent(), n.getLinkUrl(), n.isRead(), n.getCreatedAt());
    }
}
