package com.yourname.donation.donation.api;

import com.yourname.donation.donation.PaymentMethod;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class DonationRequests {

    private DonationRequests() {
    }

    /** Khoảng số tiền hợp lệ do miền quyết định (DONATION_AMOUNT_TOO_LOW/HIGH), DTO chỉ yêu cầu phải có. */
    public record CreateDonationRequest(
            @NotNull Long amount,
            @Size(max = 500) @Pattern(regexp = "^[^<>]*$", message = "Không được chứa ký tự < hoặc >") String message,
            boolean anonymous,
            PaymentMethod paymentMethod,
            @Size(max = 150) @Pattern(regexp = "^[^<>]*$", message = "Không được chứa ký tự < hoặc >") String donorName,
            @Email @Size(max = 255) String donorEmail) {
    }

    public record ReasonRequest(@NotBlank @Size(max = 500) String reason) {
    }

    public record SimulateRequest(@NotBlank String ref, boolean success) {
    }
}
