package com.yourname.donation.interaction;

import java.util.UUID;

public final class InteractionEvents {

    private InteractionEvents() {
    }

    /** Chiến dịch nhận đủ số báo cáo từ các người dùng khác nhau nên được gắn cờ cho Admin xem xét (BR-IN-3). */
    public record CampaignAutoFlaggedEvent(UUID campaignPublicId, long reportCount) {
    }
}
