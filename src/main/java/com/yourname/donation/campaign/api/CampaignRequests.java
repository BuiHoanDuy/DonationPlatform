package com.yourname.donation.campaign.api;

import com.yourname.donation.campaign.CampaignType;
import com.yourname.donation.campaign.application.CampaignCommand;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

public final class CampaignRequests {

    private static final String NO_HTML = "^[^<>]*$";
    private static final String NO_HTML_MESSAGE = "Không được chứa ký tự < hoặc >";

    private CampaignRequests() {
    }

    public record CampaignRequest(
            @NotBlank @Size(max = 200) @Pattern(regexp = NO_HTML, message = NO_HTML_MESSAGE) String title,
            @NotBlank @Size(max = 500) @Pattern(regexp = NO_HTML, message = NO_HTML_MESSAGE) String shortDescription,
            @NotBlank @Size(max = 50_000) String description,
            @NotNull Long categoryId,
            @NotNull CampaignType type,
            UUID coverFileId,
            @Size(max = 100) @Pattern(regexp = NO_HTML, message = NO_HTML_MESSAGE) String province,
            @Size(max = 300) @Pattern(regexp = NO_HTML, message = NO_HTML_MESSAGE) String address,
            @PositiveOrZero @Max(100_000_000_000L) Long goalAmount,
            @Size(max = 5000) String beneficiaryInfo,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate) {

        public CampaignCommand toCommand() {
            return new CampaignCommand(title, shortDescription, description, categoryId, type, coverFileId, province,
                    address, goalAmount, beneficiaryInfo, startDate, endDate);
        }
    }

    public record UpdatePostRequest(
            @NotBlank @Size(max = 200) @Pattern(regexp = NO_HTML, message = NO_HTML_MESSAGE) String title,
            @NotBlank @Size(max = 20_000) String content) {
    }

    public record ReasonRequest(@NotBlank @Size(max = 1000) String reason) {
    }

    public record FeatureRequest(@NotNull Boolean featured) {
    }

    public record CategoryRequest(
            @NotBlank @Size(max = 100) String name,
            @Size(max = 300) String description,
            @Size(max = 50) String icon,
            int sortOrder,
            Boolean active) {
    }
}
