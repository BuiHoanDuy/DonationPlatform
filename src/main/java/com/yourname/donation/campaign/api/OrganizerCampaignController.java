package com.yourname.donation.campaign.api;

import com.yourname.donation.campaign.application.CampaignQueryService;
import com.yourname.donation.campaign.application.CampaignService;
import com.yourname.donation.campaign.application.CampaignViews.CampaignView;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.shared.dto.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.function.Function;

@RestController
@RequestMapping("/api/v1/organizers/me/campaigns")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Campaigns", description = "Chiến dịch của người tổ chức")
public class OrganizerCampaignController {

    private final CampaignService service;
    private final CampaignQueryService queries;

    public OrganizerCampaignController(CampaignService service, CampaignQueryService queries) {
        this.service = service;
        this.queries = queries;
    }

    @GetMapping
    @Operation(summary = "Chiến dịch của tôi ở mọi trạng thái, kèm kết quả kiểm duyệt gần nhất")
    public PageResponse<CampaignView> mine(@AuthenticationPrincipal AuthPrincipal user,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 50),
                Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        return PageResponse.from(queries.toViews(service.mine(user, pageable), true), Function.identity());
    }
}
