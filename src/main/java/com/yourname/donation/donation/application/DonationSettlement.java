package com.yourname.donation.donation.application;

import com.yourname.donation.campaign.CampaignApi;
import com.yourname.donation.campaign.CampaignInfo;
import com.yourname.donation.donation.DonationEvents.DonationSucceededEvent;
import com.yourname.donation.donation.domain.Donation;
import com.yourname.donation.expense.LedgerApi;
import com.yourname.donation.expense.LedgerEntryType;
import com.yourname.donation.shared.audit.AuditLogService;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;

/**
 * Ghi nhận một khoản quyên góp thành công — mọi thứ trong MỘT transaction (spec §6.6):
 * donation SUCCESS + bút toán sổ cái + tăng tiến độ chiến dịch (UPDATE nguyên tử) + sự kiện.
 */
@Component
public class DonationSettlement {

    private static final String RECEIPT_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final CampaignApi campaigns;
    private final LedgerApi ledger;
    private final AuditLogService audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final MeterRegistry metrics;

    public DonationSettlement(CampaignApi campaigns, LedgerApi ledger, AuditLogService audit,
                              ApplicationEventPublisher events, Clock clock, MeterRegistry metrics) {
        this.metrics = metrics;
        this.campaigns = campaigns;
        this.ledger = ledger;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    /** @param auditAction nếu khác null: ghi nhật ký kiểm toán (ví dụ LATE_PAYMENT_ACCEPTED để Admin rà soát) */
    @Transactional(propagation = Propagation.MANDATORY)
    public void credit(Donation donation, String auditAction, Long actorId) {
        Instant now = clock.instant();
        String receiptNo = newReceiptNo();
        donation.markSuccess(now, receiptNo);
        CampaignInfo campaign = campaigns.findById(donation.getCampaignId()).orElseThrow();
        campaigns.addRaised(donation.getCampaignId(), donation.getAmount(), 1);
        ledger.record(donation.getCampaignId(), LedgerEntryType.DONATION, donation.getAmount(), donation.getId(), null,
                "Quyên góp " + receiptNo, actorId);
        if (auditAction != null) {
            audit.record(actorId, auditAction, "DONATION", donation.getPublicId().toString(), null,
                    Map.of("amount", donation.getAmount(), "receiptNo", receiptNo, "campaignStatus", campaign.status().name()));
        }
        metrics.counter("donation.success").increment();                       // số quyên góp thành công
        metrics.counter("donation.amount.vnd").increment(donation.getAmount());   // tổng tiền (VND)
        events.publishEvent(new DonationSucceededEvent(donation.getPublicId(), campaign.publicId(), campaign.id(),
                campaign.organizerUserId(), donation.getUserId(), donation.getDonorName(), donation.getDonorEmail(),
                donation.getAmount(), donation.isAnonymous(), receiptNo));
    }

    private static String newReceiptNo() {
        StringBuilder id = new StringBuilder("RCT-");
        for (int i = 0; i < 10; i++) {
            id.append(RECEIPT_ALPHABET.charAt(RANDOM.nextInt(RECEIPT_ALPHABET.length())));
        }
        return id.toString();
    }
}
