package com.yourname.donation.expense.domain;

import com.yourname.donation.expense.LedgerEntryType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Một bút toán trong sổ cái. Không có phương thức sửa: sai sót được xử lý bằng bút toán ADJUSTMENT mới. */
@Entity
@Table(name = "ledger_entries")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "campaign_id", nullable = false, updatable = false)
    private Long campaignId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, updatable = false)
    private LedgerEntryType entryType;

    @Column(nullable = false, updatable = false)
    private long amount;

    @Column(name = "donation_id", updatable = false)
    private Long donationId;

    @Column(name = "expense_id", updatable = false)
    private Long expenseId;

    @Column(updatable = false)
    private String description;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static LedgerEntry of(long campaignId, LedgerEntryType type, long amount, Long donationId, Long expenseId,
                                 String description, Long createdBy, Instant now) {
        LedgerEntry entry = new LedgerEntry();
        entry.campaignId = campaignId;
        entry.entryType = type;
        entry.amount = amount;
        entry.donationId = donationId;
        entry.expenseId = expenseId;
        entry.description = description;
        entry.createdBy = createdBy;
        entry.createdAt = now;
        return entry;
    }
}
