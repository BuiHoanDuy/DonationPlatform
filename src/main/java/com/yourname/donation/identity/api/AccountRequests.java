package com.yourname.donation.identity.api;

import com.yourname.donation.identity.RoleName;
import com.yourname.donation.identity.domain.UserStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Các request của ID-05, ID-07, ID-08 gom một chỗ vì đều rất nhỏ. */
public final class AccountRequests {

    private AccountRequests() {
    }

    public record ForgotPasswordRequest(@NotBlank @Size(max = 255) String email) {
    }

    public record ResetPasswordRequest(@NotBlank @Size(max = 200) String token,
                                       @NotBlank @StrongPassword String newPassword) {
    }

    public record ChangePasswordRequest(@NotBlank @Size(max = 200) String currentPassword,
                                        @NotBlank @StrongPassword String newPassword) {
    }

    public record StatusRequest(@NotNull UserStatus status) {
    }

    public record RoleRequest(@NotNull RoleName role) {
    }
}
