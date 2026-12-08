package com.yourname.donation.organizer;

import java.util.UUID;

public record OrganizerRejectedEvent(UUID organizerPublicId, long userId, String reason) {
}
