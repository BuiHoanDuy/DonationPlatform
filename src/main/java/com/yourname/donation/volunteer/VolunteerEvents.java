package com.yourname.donation.volunteer;

import java.time.Instant;

/** Sự kiện của module Volunteer; Notification lắng nghe để thông báo cho tình nguyện viên. */
public final class VolunteerEvents {

    private VolunteerEvents() {
    }

    public record VolunteerApprovedEvent(long volunteerUserId, String positionTitle, Instant startTime) {
    }

    public record VolunteerRejectedEvent(long volunteerUserId, String positionTitle, String reason) {
    }

    /** Nhắc lịch trước 24 giờ (VL-10). */
    public record VolunteerReminderEvent(long volunteerUserId, String positionTitle, Instant startTime, String location) {
    }
}
