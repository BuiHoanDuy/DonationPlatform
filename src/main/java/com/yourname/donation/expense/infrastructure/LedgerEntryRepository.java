package com.yourname.donation.expense.infrastructure;

import com.yourname.donation.expense.domain.LedgerEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    @Query("select coalesce(sum(e.amount), 0) from LedgerEntry e where e.campaignId = :campaignId")
    long balance(@Param("campaignId") long campaignId);

    @Query("select coalesce(sum(e.amount), 0) from LedgerEntry e where e.campaignId = :campaignId and e.amount > 0")
    long totalIn(@Param("campaignId") long campaignId);

    @Query("select coalesce(sum(e.amount), 0) from LedgerEntry e where e.campaignId = :campaignId and e.amount < 0")
    long totalOut(@Param("campaignId") long campaignId);

    @Query("select coalesce(sum(e.amount), 0) from LedgerEntry e where e.campaignId = :campaignId and e.entryType <> com.yourname.donation.expense.LedgerEntryType.EXPENSE")
    long netRaised(@Param("campaignId") long campaignId);

    Page<LedgerEntry> findByCampaignId(Long campaignId, Pageable pageable);
}
