package com.yourname.donation.identity.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Chỉ cho sửa tên và số điện thoại; email và vai trò không nằm trong request nên không thể bị ghi đè. */
public record UpdateProfileRequest(
        @NotBlank @Size(max = 150) String fullName,
        @Size(max = 20) @Pattern(regexp = "^[0-9+ .()-]*$", message = "Số điện thoại không hợp lệ") String phone) {
}
