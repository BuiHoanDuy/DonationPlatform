package com.yourname.donation.campaign;

import java.time.LocalDate;
import java.util.UUID;

/** Thông tin chiến dịch mà module khác (Donation, Expense, Volunteer...) được biết. */
public record CampaignInfo(
        long id,
        UUID publicId,
        long organizerId,
        long organizerUserId,
        String title,
        String slug,
        CampaignStatus status,
        CampaignType type,
        Long goalAmount,
        long raisedAmount,
        LocalDate startDate,
        LocalDate endDate) {
}
