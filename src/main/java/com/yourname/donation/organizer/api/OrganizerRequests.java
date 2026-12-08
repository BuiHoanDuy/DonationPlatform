package com.yourname.donation.organizer.api;

import com.yourname.donation.organizer.domain.DocumentType;
import com.yourname.donation.organizer.domain.OrganizerProfile;
import com.yourname.donation.organizer.domain.OrganizerType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public final class OrganizerRequests {

    private OrganizerRequests() {
    }

    public record DocumentRequest(@NotNull DocumentType docType, @NotNull UUID fileId) {
    }

    /** Dùng cho cả nộp hồ sơ (documents bắt buộc) và cập nhật hồ sơ (documents để trống = giữ nguyên). */
    public record OrganizerRequest(
            @NotBlank @Size(max = 200) String organizationName,
            @NotNull OrganizerType organizationType,
            @Size(max = 5000) String description,
            @Size(max = 300) String address,
            @NotBlank @Size(max = 150) String representativeName,
            @NotBlank @Size(max = 20) @Pattern(regexp = "^[0-9+ .()-]+$", message = "Số điện thoại không hợp lệ") String contactPhone,
            @Email @Size(max = 255) String contactEmail,
            @Size(max = 300) @Pattern(regexp = "^https?://.+$", message = "Website phải bắt đầu bằng http:// hoặc https://") String websiteUrl,
            @Valid List<DocumentRequest> documents) {

        public OrganizerProfile.Details toDetails() {
            return new OrganizerProfile.Details(organizationName, organizationType, blankToNull(description),
                    blankToNull(address), representativeName, contactPhone, blankToNull(contactEmail),
                    blankToNull(websiteUrl));
        }

        private static String blankToNull(String value) {
            return value == null || value.isBlank() ? null : value.trim();
        }
    }

    public record RejectRequest(@NotBlank @Size(max = 500) String reason) {
    }
}
