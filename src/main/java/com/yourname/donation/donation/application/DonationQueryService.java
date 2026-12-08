package com.yourname.donation.donation.application;

import com.yourname.donation.campaign.CampaignApi;
import com.yourname.donation.campaign.CampaignInfo;
import com.yourname.donation.donation.DonationStatus;
import com.yourname.donation.donation.application.DonationViews.MockCheckout;
import com.yourname.donation.donation.application.DonationViews.MyDonation;
import com.yourname.donation.donation.application.DonationViews.PublicDonation;
import com.yourname.donation.donation.application.DonationViews.Receipt;
import com.yourname.donation.donation.application.DonationViews.TopDonor;
import com.yourname.donation.donation.domain.Donation;
import com.yourname.donation.donation.infrastructure.DonationRepository;
import com.yourname.donation.donation.infrastructure.PaymentTransactionRepository;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class DonationQueryService {

    private final DonationRepository donations;
    private final PaymentTransactionRepository transactions;
    private final CampaignApi campaigns;

    public DonationQueryService(DonationRepository donations, PaymentTransactionRepository transactions, CampaignApi campaigns) {
        this.donations = donations;
        this.transactions = transactions;
        this.campaigns = campaigns;
    }

    /** DN-08: chỉ khoản SUCCESS; ẩn danh thì hiển thị "Nhà hảo tâm ẩn danh". */
    public Page<PublicDonation> publicList(UUID campaignPublicId, Pageable pageable) {
        CampaignInfo campaign = visibleCampaign(campaignPublicId);
        Pageable sorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "paidAt", "id"));
        return donations.findByCampaignIdAndStatus(campaign.id(), DonationStatus.SUCCESS, sorted)
                .map(d -> new PublicDonation(d.publicName(), d.getAmount(), d.getMessage(), d.getPaidAt()));
    }

    /** DN-09 */
    public List<TopDonor> top(UUID campaignPublicId, int limit) {
        CampaignInfo campaign = visibleCampaign(campaignPublicId);
        return donations.topDonors(campaign.id(), Math.min(Math.max(limit, 1), 50)).stream()
                .map(row -> new TopDonor(row.getName(), row.getTotal(), row.getCount())).toList();
    }

    /** DN-07 */
    public Page<MyDonation> mine(long userId, UUID campaignPublicId, Instant from, Instant to, Pageable pageable) {
        Long campaignId = null;
        if (campaignPublicId != null) {
            var campaign = campaigns.findByPublicId(campaignPublicId);
            if (campaign.isEmpty()) {
                return new PageImpl<>(List.of(), pageable, 0);
            }
            campaignId = campaign.get().id();
        }
        Long finalCampaignId = campaignId;
        Specification<Donation> spec = (root, query, cb) -> cb.equal(root.get("userId"), userId);
        if (finalCampaignId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("campaignId"), finalCampaignId));
        }
        if (from != null) {
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), from));
        }
        if (to != null) {
            spec = spec.and((root, query, cb) -> cb.lessThan(root.get("createdAt"), to));
        }
        Pageable sorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        return donations.findAll(spec, sorted).map(d -> {
            CampaignInfo campaign = campaigns.findById(d.getCampaignId()).orElse(null);
            return new MyDonation(d.getPublicId(), campaign == null ? null : campaign.publicId(),
                    campaign == null ? null : campaign.title(), d.getAmount(), d.getStatus().name(), d.isAnonymous(),
                    d.getPaymentMethod().name(), d.getCreatedAt(), d.getPaidAt(), d.getReceiptNo());
        });
    }

    /** DN-06: biên nhận chỉ của chính người quyên góp, và chỉ khi đã thành công. */
    public Receipt receipt(long userId, UUID donationPublicId) {
        Donation donation = donations.findByPublicId(donationPublicId)
                .filter(d -> d.getUserId() != null && d.getUserId() == userId)
                .filter(d -> d.getStatus() == DonationStatus.SUCCESS || d.getStatus() == DonationStatus.REFUNDED)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        String title = campaigns.findById(donation.getCampaignId()).map(CampaignInfo::title).orElse("");
        return new Receipt(donation.getReceiptNo(), donation.getDonorName(), donation.getDonorEmail(), donation.getAmount(),
                title, donation.getStatus().name(), donation.getPaidAt());
    }

    public MockCheckout mockCheckout(String transactionRef) {
        var txn = transactions.findByTransactionRef(transactionRef)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        return new MockCheckout(txn.getTransactionRef(), txn.getAmount(), txn.getStatus(), "POST /api/v1/payments/mock/simulate");
    }

    private CampaignInfo visibleCampaign(UUID publicId) {
        return campaigns.findByPublicId(publicId).filter(c -> c.status().isPubliclyVisible())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }
}
