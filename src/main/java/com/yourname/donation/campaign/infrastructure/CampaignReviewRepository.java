package com.yourname.donation.campaign.infrastructure;

import com.yourname.donation.campaign.domain.CampaignReview;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CampaignReviewRepository extends JpaRepository<CampaignReview, Long> {

    Optional<CampaignReview> findFirstByCampaignIdOrderByCreatedAtDescIdDesc(Long campaignId);

    List<CampaignReview> findByCampaignIdOrderByCreatedAtAscIdAsc(Long campaignId);
}
