package com.yourname.donation.notification.application;

import com.yourname.donation.campaign.CampaignApi;
import com.yourname.donation.campaign.CampaignEvents.CampaignApprovedEvent;
import com.yourname.donation.campaign.CampaignEvents.CampaignChangesRequestedEvent;
import com.yourname.donation.campaign.CampaignEvents.CampaignEndedEvent;
import com.yourname.donation.campaign.CampaignEvents.CampaignRejectedEvent;
import com.yourname.donation.campaign.CampaignEvents.CampaignUpdatePostedEvent;
import com.yourname.donation.donation.DonationEvents.DonationSucceededEvent;
import com.yourname.donation.expense.ExpenseEvents.ExpenseApprovedEvent;
import com.yourname.donation.expense.ExpenseEvents.ExpenseRejectedEvent;
import com.yourname.donation.identity.EmailVerificationRequestedEvent;
import com.yourname.donation.identity.IdentityApi;
import com.yourname.donation.identity.PasswordResetRequestedEvent;
import com.yourname.donation.notification.application.NotificationService.EmailKind;
import com.yourname.donation.organizer.OrganizerApprovedEvent;
import com.yourname.donation.volunteer.VolunteerEvents.VolunteerApprovedEvent;
import com.yourname.donation.volunteer.VolunteerEvents.VolunteerRejectedEvent;
import com.yourname.donation.volunteer.VolunteerEvents.VolunteerReminderEvent;
import com.yourname.donation.organizer.OrganizerRejectedEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Chuyển sự kiện miền thành thông báo. Dùng @EventListener ĐỒNG BỘ (không AFTER_COMMIT) để chạy trong transaction của nghiệp vụ:
 * thông báo/Outbox được ghi cùng transaction nên không thể mất khi hệ thống lỗi giữa chừng (Transactional Outbox).
 */
@Component
public class NotificationEventListener {

    private final NotificationService notifications;
    private final IdentityApi identity;
    private final CampaignApi campaigns;
    private final String webBaseUrl;

    /** Link trong email trỏ vào TRANG WEB (Next.js), không phải API: trang web sẽ gọi API giúp người dùng. */
    public NotificationEventListener(NotificationService notifications, IdentityApi identity, CampaignApi campaigns,
                                     @Value("${app.web-base-url:http://localhost:3000}") String webBaseUrl) {
        this.notifications = notifications;
        this.identity = identity;
        this.campaigns = campaigns;
        this.webBaseUrl = webBaseUrl.endsWith("/") ? webBaseUrl.substring(0, webBaseUrl.length() - 1) : webBaseUrl;
    }

    @EventListener
    void onEmailVerification(EmailVerificationRequestedEvent e) {
        notifications.email(null, EmailKind.ALWAYS, e.email(),
                EmailTemplates.verifyEmail(webBaseUrl + "/verify-email?token=" + e.token()), "USER", e.userPublicId().toString());
    }

    @EventListener
    void onPasswordReset(PasswordResetRequestedEvent e) {
        notifications.email(null, EmailKind.ALWAYS, e.email(),
                EmailTemplates.resetPassword(webBaseUrl + "/reset-password?token=" + e.token()),
                "USER", e.userPublicId().toString());
    }

    @EventListener
    void onDonationSucceeded(DonationSucceededEvent e) {
        notifications.email(e.donorUserId(), EmailKind.DONATION_RECEIPT, e.donorEmail(),
                EmailTemplates.donationReceipt(e.donorName(), e.amount(), titleOf(e.campaignPublicId()), e.receiptNo()),
                "DONATION", e.donationPublicId().toString());
        if (e.donorUserId() != null) {
            notifications.inApp(e.donorUserId(), "DONATION_SUCCESS", "Quyên góp thành công",
                    "Biên nhận " + e.receiptNo() + " - " + EmailTemplates.vnd(e.amount()), "/donations/" + e.donationPublicId());
        }
        if (e.organizerUserId() > 0) {
            String who = e.anonymous() ? "Một nhà hảo tâm ẩn danh" : e.donorName();
            notifications.inApp(e.organizerUserId(), "DONATION_RECEIVED", "Có người quyên góp mới",
                    who + " vừa quyên góp " + EmailTemplates.vnd(e.amount()), "/campaigns/" + e.campaignPublicId());
        }
    }

    @EventListener
    void onCampaignApproved(CampaignApprovedEvent e) {
        toUser(e.organizerUserId(), "CAMPAIGN_APPROVED", "Chiến dịch đã được duyệt",
                "Chiến dịch \"" + e.title() + "\" đã được duyệt và sẽ hiển thị công khai.", "/campaigns/" + e.campaignPublicId());
    }

    @EventListener
    void onCampaignRejected(CampaignRejectedEvent e) {
        toUser(e.organizerUserId(), "CAMPAIGN_REJECTED", "Chiến dịch bị từ chối",
                "Chiến dịch \"" + e.title() + "\" bị từ chối. Lý do: " + e.reason(), "/campaigns/" + e.campaignPublicId());
    }

    @EventListener
    void onChangesRequested(CampaignChangesRequestedEvent e) {
        toUser(e.organizerUserId(), "CAMPAIGN_CHANGES_REQUESTED", "Chiến dịch cần chỉnh sửa",
                "Chiến dịch \"" + e.title() + "\" cần chỉnh sửa: " + e.comment(), "/campaigns/" + e.campaignPublicId());
    }

    @EventListener
    void onCampaignEnded(CampaignEndedEvent e) {
        toUser(e.organizerUserId(), "CAMPAIGN_ENDED", "Chiến dịch đã kết thúc - cần nộp báo cáo",
                "Chiến dịch \"" + e.title() + "\" đã kết thúc. Hãy hoàn tất báo cáo thu chi trước ngày " + e.reportDeadline() + ".",
                "/campaigns/" + e.campaignPublicId());
    }

    @EventListener
    void onOrganizerApproved(OrganizerApprovedEvent e) {
        toUser(e.userId(), "ORGANIZER_APPROVED", "Hồ sơ người tổ chức đã được duyệt",
                "Bạn có thể tạo chiến dịch gây quỹ và tuyển tình nguyện viên.", "/organizers/me");
    }

    @EventListener
    void onOrganizerRejected(OrganizerRejectedEvent e) {
        toUser(e.userId(), "ORGANIZER_REJECTED", "Hồ sơ người tổ chức bị từ chối",
                "Lý do: " + e.reason() + ". Bạn có thể bổ sung và nộp lại.", "/organizers/me");
    }

    @EventListener
    void onExpenseApproved(ExpenseApprovedEvent e) {
        if (e.organizerUserId() > 0) {
            notifications.inApp(e.organizerUserId(), "EXPENSE_APPROVED", "Khoản chi đã được duyệt",
                    "\"" + e.title() + "\" - " + EmailTemplates.vnd(e.amount()), "/campaigns/" + e.campaignPublicId());
        }
    }

    @EventListener
    void onExpenseRejected(ExpenseRejectedEvent e) {
        if (e.organizerUserId() > 0) {
            notifications.inApp(e.organizerUserId(), "EXPENSE_REJECTED", "Khoản chi bị từ chối",
                    "\"" + e.title() + "\": " + e.reason(), "/campaigns/" + e.campaignPublicId());
        }
    }

    @EventListener
    void onVolunteerApproved(VolunteerApprovedEvent e) {
        toUser(e.volunteerUserId(), "VOLUNTEER_APPROVED", "Đơn tình nguyện được duyệt",
                "Bạn đã được nhận vào vị trí \"" + e.positionTitle() + "\", bắt đầu lúc " + e.startTime() + ".", "/volunteers/me");
    }

    @EventListener
    void onVolunteerRejected(VolunteerRejectedEvent e) {
        toUser(e.volunteerUserId(), "VOLUNTEER_REJECTED", "Đơn tình nguyện chưa được chấp nhận",
                "Vị trí \"" + e.positionTitle() + "\": " + e.reason(), "/volunteers/me");
    }

    @EventListener
    void onVolunteerReminder(VolunteerReminderEvent e) {
        String content = "Nhắc lịch: \"" + e.positionTitle() + "\" bắt đầu lúc " + e.startTime()
                + (e.location() == null ? "" : " tại " + e.location()) + ".";
        notifications.inApp(e.volunteerUserId(), "VOLUNTEER_REMINDER", "Sắp tới giờ hoạt động tình nguyện", content, "/volunteers/me");
        identity.findUser(e.volunteerUserId()).ifPresent(user -> notifications.email(e.volunteerUserId(),
                EmailKind.VOLUNTEER_REMINDER, user.email(), EmailTemplates.simple("Nhắc lịch tình nguyện", content),
                "VOLUNTEER", e.positionTitle()));
    }

    @EventListener
    void onCampaignUpdatePosted(CampaignUpdatePostedEvent e) {
        for (Long followerId : campaigns.followerUserIds(e.campaignPublicId())) {
            notifications.inApp(followerId, "CAMPAIGN_UPDATE", "Cập nhật mới từ \"" + e.campaignTitle() + "\"",
                    e.updateTitle(), "/campaigns/" + e.campaignPublicId());
            identity.findUser(followerId).ifPresent(user -> notifications.email(followerId, EmailKind.CAMPAIGN_UPDATE,
                    user.email(), EmailTemplates.simple("Cập nhật mới: " + e.campaignTitle(), e.updateTitle()),
                    "CAMPAIGN", e.campaignPublicId().toString()));
        }
    }

    /** In-app + email cho một người dùng thành viên (email không phụ thuộc cài đặt vì là thông báo quan trọng về chính họ). */
    private void toUser(long userId, String type, String title, String content, String link) {
        if (userId <= 0) {
            return;
        }
        notifications.inApp(userId, type, title, content, link);
        identity.findUser(userId).ifPresent(user -> notifications.email(userId, EmailKind.ALWAYS, user.email(),
                EmailTemplates.simple(title, content), "USER", UUID.nameUUIDFromBytes(String.valueOf(userId).getBytes()).toString()));
    }

    private String titleOf(UUID campaignPublicId) {
        return campaigns.findByPublicId(campaignPublicId).map(c -> c.title()).orElse("");
    }
}
