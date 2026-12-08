package com.yourname.donation.organizer.api;

import com.yourname.donation.organizer.application.OrganizerService.ProfileView;
import com.yourname.donation.organizer.domain.OrganizerProfile;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class OrganizerResponses {

    private OrganizerResponses() {
    }

    public record DocumentResponse(String docType, UUID fileId) {
    }

    /** Dành cho chủ hồ sơ và Admin. */
    public record OrganizerResponse(UUID publicId, String organizationName, String organizationType, String description,
                                    String address, String representativeName, String contactPhone, String contactEmail,
                                    String websiteUrl, String status, String rejectReason, BigDecimal trustScore,
                                    List<DocumentResponse> documents, Instant createdAt, Instant reviewedAt) {

        public static OrganizerResponse from(ProfileView view) {
            OrganizerProfile p = view.profile();
            return new OrganizerResponse(p.getPublicId(), p.getOrganizationName(), p.getOrganizationType().name(),
                    p.getDescription(), p.getAddress(), p.getRepresentativeName(), p.getContactPhone(),
                    p.getContactEmail(), p.getWebsiteUrl(), p.getStatus().name(), p.getRejectReason(), p.getTrustScore(),
                    view.documents().stream().map(d -> new DocumentResponse(d.type().name(), d.fileId())).toList(),
                    p.getCreatedAt(), p.getReviewedAt());
        }
    }

    /** Hồ sơ công khai: không có số điện thoại, email, người đại diện, giấy tờ. */
    public record PublicOrganizerResponse(UUID publicId, String organizationName, String organizationType,
                                          String description, String address, String websiteUrl, BigDecimal trustScore) {

        public static PublicOrganizerResponse from(OrganizerProfile p) {
            return new PublicOrganizerResponse(p.getPublicId(), p.getOrganizationName(), p.getOrganizationType().name(),
                    p.getDescription(), p.getAddress(), p.getWebsiteUrl(), p.getTrustScore());
        }
    }
}
