package com.yourname.donation.expense.application;

import com.yourname.donation.expense.LedgerApi;
import com.yourname.donation.expense.LedgerEntryType;
import com.yourname.donation.expense.domain.LedgerEntry;
import com.yourname.donation.expense.infrastructure.LedgerEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Service
public class LedgerService implements LedgerApi {

    private final LedgerEntryRepository entries;
    private final Clock clock;

    public LedgerService(LedgerEntryRepository entries, Clock clock) {
        this.entries = entries;
        this.clock = clock;
    }

    /** MANDATORY: bút toán luôn nằm cùng transaction với nghiệp vụ gây ra nó, không bao giờ ghi lẻ. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(long campaignId, LedgerEntryType type, long signedAmount, Long donationId, Long expenseId,
                       String description, Long createdBy) {
        entries.saveAndFlush(LedgerEntry.of(campaignId, type, signedAmount, donationId, expenseId, description,
                createdBy, clock.instant()));
    }

    @Override
    @Transactional(readOnly = true)
    public long balance(long campaignId) {
        return entries.balance(campaignId);
    }

    @Override
    @Transactional(readOnly = true)
    public long totalIn(long campaignId) {
        return entries.totalIn(campaignId);
    }

    @Override
    @Transactional(readOnly = true)
    public long netRaised(long campaignId) {
        return entries.netRaised(campaignId);
    }

    @Override
    @Transactional(readOnly = true)
    public long totalOut(long campaignId) {
        return -entries.totalOut(campaignId);
    }
}
