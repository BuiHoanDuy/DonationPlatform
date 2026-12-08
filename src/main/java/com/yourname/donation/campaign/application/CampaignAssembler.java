package com.yourname.donation.campaign.application;

import com.yourname.donation.campaign.application.CampaignViews.CampaignView;
import com.yourname.donation.campaign.application.CampaignViews.ReviewView;
import com.yourname.donation.campaign.domain.Campaign;
import com.yourname.donation.campaign.domain.Category;
import com.yourname.donation.campaign.infrastructure.CampaignReviewRepository;
import com.yourname.donation.campaign.infrastructure.CategoryRepository;
import com.yourname.donation.organizer.OrganizerApi;
import com.yourname.donation.organizer.OrganizerApi.OrganizerInfo;
import com.yourname.donation.shared.util.BusinessCalendar;
import com.yourname.donation.storage.FileInfo;
import com.yourname.donation.storage.StorageApi;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Ghép chiến dịch với danh mục, người tổ chức, ảnh bìa để trả ra ngoài. Có bộ nhớ đệm trong phạm vi một lần gọi. */
@Component
public class CampaignAssembler {

    private final CategoryRepository categories;
    private final OrganizerApi organizers;
    private final StorageApi storage;
    private final CampaignReviewRepository reviews;
    private final BusinessCalendar calendar;

    public CampaignAssembler(CategoryRepository categories, OrganizerApi organizers, StorageApi storage,
                             CampaignReviewRepository reviews, BusinessCalendar calendar) {
        this.categories = categories;
        this.organizers = organizers;
        this.storage = storage;
        this.reviews = reviews;
        this.calendar = calendar;
    }

    public List<CampaignView> views(List<Campaign> campaigns, boolean detail, boolean includeReview) {
        Map<Long, Category> categoryCache = new HashMap<>();
        categories.findAll().forEach(c -> categoryCache.put(c.getId(), c));
        Map<Long, OrganizerInfo> organizerCache = new HashMap<>();
        Map<Long, UUID> coverCache = new HashMap<>();
        LocalDate today = calendar.today();

        return campaigns.stream().map(c -> {
            Category category = categoryCache.get(c.getCategoryId());
            OrganizerInfo organizer = organizerCache.computeIfAbsent(c.getOrganizerId(),
                    id -> organizers.findById(id).orElse(null));
            UUID cover = c.getCoverFileId() == null ? null : coverCache.computeIfAbsent(c.getCoverFileId(),
                    id -> storage.findById(id).map(FileInfo::publicId).orElse(null));
            return build(c, category, organizer, cover, today, detail, includeReview);
        }).toList();
    }

    public CampaignView view(Campaign campaign, boolean detail, boolean includeReview) {
        return views(List.of(campaign), detail, includeReview).get(0);
    }

    private CampaignView build(Campaign c, Category category, OrganizerInfo organizer, UUID cover, LocalDate today,
                               boolean detail, boolean includeReview) {
        Long progress = c.getGoalAmount() != null && c.getGoalAmount() > 0
                ? c.getRaisedAmount() * 100 / c.getGoalAmount() : null;       // không chặn ở 100%: "vượt mục tiêu" (BR-CP-7)
        boolean running = c.getStatus().acceptsContributions() || c.getStatus() == com.yourname.donation.campaign.CampaignStatus.PAUSED;
        Long daysLeft = running ? Math.max(0, ChronoUnit.DAYS.between(today, c.getEndDate())) : null;
        ReviewView review = includeReview
                ? reviews.findFirstByCampaignIdOrderByCreatedAtDescIdDesc(c.getId())
                .map(r -> new ReviewView(r.getDecision().name(), r.getComment(), r.getCreatedAt())).orElse(null)
                : null;
        return new CampaignView(c.getPublicId(), c.getSlug(), c.getTitle(), c.getShortDescription(), c.getType().name(),
                c.getStatus().name(), category == null ? null : category.getName(), category == null ? null : category.getSlug(),
                c.getProvince(), cover, c.getGoalAmount(), c.getRaisedAmount(), progress, c.getDonationCount(),
                c.getStartDate(), c.getEndDate(), daysLeft,
                organizer == null ? null : organizer.publicId(), organizer == null ? null : organizer.organizationName(),
                c.isFeatured(),
                detail ? c.getDescription() : null, detail ? c.getBeneficiaryInfo() : null, detail ? c.getAddress() : null,
                detail ? c.getViewCount() : null, detail ? c.getReportDeadline() : null,
                detail ? c.getFinalReportSubmittedAt() != null : null, review, null);
    }
}
