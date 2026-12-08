package com.yourname.donation.identity.api;

import java.util.List;
import java.util.UUID;

public record UserResponse(
        UUID publicId,
        String email,
        String fullName,
        String phone,
        String status,
        boolean emailVerified,
        List<String> roles) {
}
