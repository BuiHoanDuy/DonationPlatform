package com.yourname.donation.donation;

import java.util.UUID;

/** Sự kiện miền của Donation (spec §6.5): Notification gửi biên nhận, Audit/Report lắng nghe. */
public final class DonationEvents {

    private DonationEvents() {
    }

    public record DonationSucceededEvent(UUID donationPublicId, UUID campaignPublicId, long campaignId,
                                         long organizerUserId, Long donorUserId, String donorName, String donorEmail,
                                         long amount, boolean anonymous, String receiptNo) {
    }

    public record DonationRefundedEvent(UUID donationPublicId, UUID campaignPublicId, long campaignId,
                                        String donorEmail, long amount, String reason) {
    }
}
