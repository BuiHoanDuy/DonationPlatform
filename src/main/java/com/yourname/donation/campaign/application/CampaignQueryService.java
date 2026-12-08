package com.yourname.donation.campaign.application;

import com.yourname.donation.campaign.CampaignSort;
import com.yourname.donation.campaign.CampaignStatus;
import com.yourname.donation.campaign.CampaignType;
import com.yourname.donation.campaign.application.CampaignViews.CampaignView;
import com.yourname.donation.campaign.domain.Campaign;
import com.yourname.donation.campaign.infrastructure.CampaignRepository;
import com.yourname.donation.campaign.infrastructure.CampaignSearchRepository;
import com.yourname.donation.campaign.infrastructure.CampaignSearchRepository.Criteria;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Đọc dữ liệu chiến dịch: danh sách/tìm kiếm công khai (CP-09), chi tiết (CP-10), nổi bật, của tôi, của Admin. */
@Service
public class CampaignQueryService {

    private static final Set<CampaignStatus> PUBLIC_STATUSES = EnumSet.of(CampaignStatus.APPROVED, CampaignStatus.ACTIVE,
            CampaignStatus.PAUSED, CampaignStatus.ENDED, CampaignStatus.CLOSED);

    private final CampaignRepository campaigns;
    private final CampaignSearchRepository search;
    private final CampaignAssembler assembler;
    private final CampaignAccess access;

    private final com.yourname.donation.campaign.infrastructure.CampaignFollowStore follows;

    public CampaignQueryService(CampaignRepository campaigns, CampaignSearchRepository search,
                                CampaignAssembler assembler, CampaignAccess access,
                                com.yourname.donation.campaign.infrastructure.CampaignFollowStore follows) {
        this.campaigns = campaigns;
        this.search = search;
        this.assembler = assembler;
        this.access = access;
        this.follows = follows;
    }

    public record SearchParams(String keyword, Long categoryId, String province, CampaignStatus status, CampaignType type,
                               CampaignSort sort) {
    }

    @Transactional(readOnly = true)
    public Page<CampaignView> search(SearchParams params, Pageable pageable) {
        if (params.status() != null && !params.status().isPubliclyVisible()) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Trạng thái không hợp lệ cho danh sách công khai");
        }
        Page<Long> ids = search.searchIds(new Criteria(params.keyword(), params.categoryId(), params.province(),
                params.status(), params.type(), params.sort() == null ? CampaignSort.NEWEST : params.sort(),
                PUBLIC_STATUSES), pageable);
        Map<Long, Campaign> byId = campaigns.findAllById(ids.getContent()).stream()
                .collect(Collectors.toMap(Campaign::getId, Function.identity()));
        List<Campaign> ordered = ids.getContent().stream().map(byId::get).toList();
        return new PageImpl<>(assembler.views(ordered, false, false), pageable, ids.getTotalElements());
    }

    /** Người lạ chỉ xem được chiến dịch công khai; chủ chiến dịch và Admin xem được mọi trạng thái. */
    @Transactional
    public CampaignView detail(String slug, AuthPrincipal viewer) {
        Campaign campaign = campaigns.findBySlugAndDeletedAtIsNull(slug)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        boolean privileged = access.isPrivileged(viewer, campaign);
        if (!campaign.getStatus().isPubliclyVisible() && !privileged) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        if (!privileged) {
            campaigns.incrementViewCount(campaign.getId());
        }
        CampaignView view = assembler.view(campaign, true, privileged);
        return viewer == null ? view : view.withFollowing(follows.isFollowing(viewer.userId(), campaign.getId()));
    }

    @org.springframework.cache.annotation.Cacheable(value = "featured", key = "#limit")
    @Transactional(readOnly = true)
    public List<CampaignView> featured(int limit) {
        List<Campaign> items = campaigns.findByFeaturedTrueAndStatusAndDeletedAtIsNull(CampaignStatus.ACTIVE,
                PageRequest.of(0, Math.min(Math.max(limit, 1), 20), Sort.by(Sort.Direction.DESC, "id"))).getContent();
        return assembler.views(items, false, false);
    }

    @Transactional(readOnly = true)
    public Page<CampaignView> toViews(Page<Campaign> page, boolean includeReview) {
        return new PageImpl<>(assembler.views(page.getContent(), false, includeReview), page.getPageable(),
                page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public CampaignView viewOf(Campaign campaign, boolean includeReview) {
        return assembler.view(campaign, true, includeReview);
    }
}
