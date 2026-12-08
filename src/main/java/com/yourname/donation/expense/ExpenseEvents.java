package com.yourname.donation.expense;

import java.util.UUID;

public final class ExpenseEvents {

    private ExpenseEvents() {
    }

    public record ExpenseApprovedEvent(UUID expensePublicId, UUID campaignPublicId, long campaignId,
                                       long organizerUserId, String title, long amount) {
    }

    public record ExpenseRejectedEvent(UUID expensePublicId, UUID campaignPublicId, long organizerUserId,
                                       String title, String reason) {
    }
}
