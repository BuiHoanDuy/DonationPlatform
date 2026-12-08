package com.yourname.donation.campaign.application;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Dữ liệu chiến dịch trả ra ngoài. Trường rỗng (null) bị bỏ khỏi JSON nên danh sách gọn hơn trang chi tiết. */
public final class CampaignViews {

    private CampaignViews() {
    }

    public record ReviewView(String decision, String comment, Instant createdAt) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CampaignView(
            UUID publicId,
            String slug,
            String title,
            String shortDescription,
            String type,
            String status,
            String categoryName,
            String categorySlug,
            String province,
            UUID coverFileId,
            Long goalAmount,
            long raisedAmount,
            Long progressPercent,
            int donationCount,
            LocalDate startDate,
            LocalDate endDate,
            Long daysLeft,
            UUID organizerPublicId,
            String organizerName,
            boolean featured,
            // chỉ có ở trang chi tiết
            String description,
            String beneficiaryInfo,
            String address,
            Long viewCount,
            LocalDate reportDeadline,
            Boolean finalReportSubmitted,
            // chỉ chủ chiến dịch và Admin thấy
            ReviewView lastReview,
            // chỉ có khi người xem đã đăng nhập, ở trang chi tiết (vắng với khách)
            Boolean following) {

        public CampaignView withFollowing(boolean value) {
            return new CampaignView(publicId, slug, title, shortDescription, type, status, categoryName, categorySlug,
                    province, coverFileId, goalAmount, raisedAmount, progressPercent, donationCount, startDate, endDate,
                    daysLeft, organizerPublicId, organizerName, featured, description, beneficiaryInfo, address,
                    viewCount, reportDeadline, finalReportSubmitted, lastReview, value);
        }
    }

    public record UpdateView(Long id, String title, String content, Instant createdAt) {
    }

    public record CategoryView(Long id, String name, String slug, String description, String icon, int sortOrder,
                               boolean active) {
    }
}
