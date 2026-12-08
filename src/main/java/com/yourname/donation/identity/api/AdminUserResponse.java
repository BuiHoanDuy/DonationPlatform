package com.yourname.donation.identity.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AdminUserResponse(
        UUID publicId,
        String email,
        String fullName,
        String phone,
        String status,
        boolean emailVerified,
        List<String> roles,
        Instant createdAt,
        Instant lastLoginAt) {
}
