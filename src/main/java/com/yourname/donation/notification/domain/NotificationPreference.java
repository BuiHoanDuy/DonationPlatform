package com.yourname.donation.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Cài đặt bật/tắt email theo loại thông báo (NT-02). Chưa có bản ghi thì dùng mặc định. */
@Entity
@Table(name = "notification_preferences")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationPreference {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "email_campaign_updates", nullable = false)
    private boolean emailCampaignUpdates = true;

    @Column(name = "email_volunteer_reminders", nullable = false)
    private boolean emailVolunteerReminders = true;

    @Column(name = "email_donation_receipts", nullable = false)
    private boolean emailDonationReceipts = true;

    @Column(name = "email_marketing", nullable = false)
    private boolean emailMarketing = false;

    public static NotificationPreference defaults(Long userId) {
        NotificationPreference p = new NotificationPreference();
        p.userId = userId;
        return p;
    }

    public void update(boolean campaignUpdates, boolean volunteerReminders, boolean donationReceipts, boolean marketing) {
        this.emailCampaignUpdates = campaignUpdates;
        this.emailVolunteerReminders = volunteerReminders;
        this.emailDonationReceipts = donationReceipts;
        this.emailMarketing = marketing;
    }
}
