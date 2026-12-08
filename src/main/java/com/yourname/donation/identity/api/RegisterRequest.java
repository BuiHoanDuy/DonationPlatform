package com.yourname.donation.identity.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @StrongPassword String password,
        @NotBlank @Size(max = 150) String fullName,
        @Size(max = 20) @Pattern(regexp = "^[0-9+ .()-]*$", message = "Số điện thoại không hợp lệ") String phone) {
}
