package com.yourname.donation.volunteer.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class VolunteerViews {

    private VolunteerViews() {
    }

    public record PositionView(Long id, UUID campaignPublicId, String title, String description, String requirements,
                               int quantity, int approvedCount, Instant startTime, Instant endTime, String location,
                               String status) {
    }

    public record RegistrationView(Long id, Long positionId, String positionTitle, UUID campaignPublicId,
                                   String volunteerName, String volunteerEmail, String contactPhone, String introduction,
                                   String status, String rejectReason, boolean lateCancelled, BigDecimal volunteerHours,
                                   Instant startTime, Instant createdAt) {
    }

    public record Summary(BigDecimal totalHours, long attendedActivities, long upcomingApproved) {
    }
}
