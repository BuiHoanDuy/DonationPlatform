package com.yourname.donation.campaign.domain;

import com.yourname.donation.campaign.CampaignStatus;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CampaignStatusTest {

    /** Sơ đồ trạng thái ở spec §3.3, mỗi cặp hợp lệ một dòng. */
    private static final Set<String> VALID = Set.of(
            "DRAFT->PENDING_REVIEW",
            "PENDING_REVIEW->APPROVED", "PENDING_REVIEW->REJECTED", "PENDING_REVIEW->DRAFT",
            "REJECTED->DRAFT",
            "APPROVED->ACTIVE",
            "ACTIVE->PAUSED", "ACTIVE->ENDED", "ACTIVE->SUSPENDED",
            "PAUSED->ACTIVE", "PAUSED->ENDED", "PAUSED->SUSPENDED",
            "ENDED->CLOSED",
            "SUSPENDED->ACTIVE");

    @Test
    void everyPairOfStatuses_isAllowedExactlyWhenListedInTheStateMachine() {
        for (CampaignStatus from : CampaignStatus.values()) {
            for (CampaignStatus to : CampaignStatus.values()) {
                assertThat(from.canTransitionTo(to)).as("%s -> %s", from, to).isEqualTo(VALID.contains(from + "->" + to));
            }
        }
    }

    @Test
    void publicVisibility_coversApprovedThroughClosed_butNotDraftsReviewsRejectedOrSuspended() {
        assertThat(EnumSet.allOf(CampaignStatus.class).stream().filter(CampaignStatus::isPubliclyVisible))
                .containsExactlyInAnyOrder(CampaignStatus.APPROVED, CampaignStatus.ACTIVE, CampaignStatus.PAUSED,
                        CampaignStatus.ENDED, CampaignStatus.CLOSED);
    }

    @Test
    void onlyActiveCampaignsAcceptDonationsAndVolunteers() {
        assertThat(EnumSet.allOf(CampaignStatus.class).stream().filter(CampaignStatus::acceptsContributions))
                .containsExactly(CampaignStatus.ACTIVE);          // BR-CP-6
    }
}
