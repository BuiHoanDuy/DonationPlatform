package com.yourname.donation.campaign.infrastructure;

import com.yourname.donation.campaign.domain.CampaignUpdate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CampaignUpdateRepository extends JpaRepository<CampaignUpdate, Long> {

    Page<CampaignUpdate> findByCampaignId(Long campaignId, Pageable pageable);
}
