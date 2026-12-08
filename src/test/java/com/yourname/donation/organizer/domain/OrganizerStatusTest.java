package com.yourname.donation.organizer.domain;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static com.yourname.donation.organizer.domain.OrganizerStatus.APPROVED;
import static com.yourname.donation.organizer.domain.OrganizerStatus.PENDING;
import static com.yourname.donation.organizer.domain.OrganizerStatus.REJECTED;
import static com.yourname.donation.organizer.domain.OrganizerStatus.SUSPENDED;
import static org.assertj.core.api.Assertions.assertThat;

class OrganizerStatusTest {

    private static final Set<String> VALID = Set.of(
            "PENDING->APPROVED", "PENDING->REJECTED",
            "APPROVED->SUSPENDED", "APPROVED->PENDING",
            "SUSPENDED->APPROVED",
            "REJECTED->PENDING");

    @Test
    void everyPairOfStatuses_isAllowedExactlyWhenListedInTheStateMachine() {
        for (OrganizerStatus from : OrganizerStatus.values()) {
            for (OrganizerStatus to : OrganizerStatus.values()) {
                boolean expected = VALID.contains(from + "->" + to);
                assertThat(from.canTransitionTo(to)).as("%s -> %s", from, to).isEqualTo(expected);
            }
        }
    }

    @Test
    void onlyApprovedOrganizersMayCreateCampaigns() {
        assertThat(APPROVED.canCreateCampaigns()).isTrue();
        assertThat(Set.of(PENDING, REJECTED, SUSPENDED)).noneMatch(OrganizerStatus::canCreateCampaigns);
    }
}
