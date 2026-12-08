package com.yourname.donation.expense.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ExpenseViews {

    private ExpenseViews() {
    }

    public record ExpenseView(UUID publicId, UUID campaignPublicId, String category, String title, String description,
                              long amount, LocalDate expenseDate, String vendorName, String status, String rejectReason,
                              List<UUID> attachmentFileIds, Instant createdAt) {
    }

    public record CategoryTotal(String category, long amount) {
    }

    /** Sao kê công khai của chiến dịch (EX-04, EX-05). */
    public record TransparencyView(UUID campaignPublicId, long totalIn, long totalOut, long balance, long netRaised,
                                   long disbursementsCommitted, List<CategoryTotal> expensesByCategory) {
    }

    public record LedgerEntryView(String type, long amount, String description, Instant createdAt) {
    }

    public record DisbursementView(Long id, UUID campaignPublicId, long amount, String purpose, String status,
                                   String bankAccountInfo, Instant createdAt, Instant paidAt) {
    }
}
