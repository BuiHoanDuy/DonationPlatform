package com.yourname.donation.campaign.api;

import com.yourname.donation.campaign.CampaignStatus;
import com.yourname.donation.campaign.api.CampaignRequests.FeatureRequest;
import com.yourname.donation.campaign.api.CampaignRequests.ReasonRequest;
import com.yourname.donation.campaign.application.CampaignAdminService;
import com.yourname.donation.campaign.application.CampaignQueryService;
import com.yourname.donation.campaign.application.CampaignViews.CampaignView;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.shared.dto.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;
import java.util.function.Function;

@RestController
@RequestMapping("/api/v1/admin/campaigns")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin - Campaigns", description = "Kiểm duyệt chiến dịch (CP-04, CP-12)")
public class AdminCampaignController {

    private final CampaignAdminService service;
    private final CampaignQueryService queries;

    public AdminCampaignController(CampaignAdminService service, CampaignQueryService queries) {
        this.service = service;
        this.queries = queries;
    }

    @GetMapping
    @Operation(summary = "Danh sách chiến dịch theo trạng thái (ví dụ PENDING_REVIEW)")
    public PageResponse<CampaignView> list(@RequestParam(required = false) CampaignStatus status,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        return PageResponse.from(queries.toViews(service.list(status, pageable), true), Function.identity());
    }

    @PostMapping("/{publicId}/approve")
    @Operation(summary = "Duyệt chiến dịch")
    public CampaignView approve(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal admin) {
        return queries.viewOf(service.approve(publicId, admin.userId()), true);
    }

    @PostMapping("/{publicId}/reject")
    @Operation(summary = "Từ chối chiến dịch, bắt buộc có lý do")
    public CampaignView reject(@PathVariable UUID publicId, @Valid @RequestBody ReasonRequest request,
                               @AuthenticationPrincipal AuthPrincipal admin) {
        return queries.viewOf(service.reject(publicId, admin.userId(), request.reason()), true);
    }

    @PostMapping("/{publicId}/request-changes")
    @Operation(summary = "Yêu cầu chỉnh sửa, chiến dịch quay về nháp")
    public CampaignView requestChanges(@PathVariable UUID publicId, @Valid @RequestBody ReasonRequest request,
                                       @AuthenticationPrincipal AuthPrincipal admin) {
        return queries.viewOf(service.requestChanges(publicId, admin.userId(), request.reason()), true);
    }

    @PostMapping("/{publicId}/suspend")
    @Operation(summary = "Đình chỉ chiến dịch vi phạm")
    public CampaignView suspend(@PathVariable UUID publicId, @Valid @RequestBody ReasonRequest request) {
        return queries.viewOf(service.suspend(publicId, request.reason()), true);
    }

    @PostMapping("/{publicId}/unsuspend")
    @Operation(summary = "Gỡ đình chỉ")
    public CampaignView unsuspend(@PathVariable UUID publicId) {
        return queries.viewOf(service.unsuspend(publicId), true);
    }

    @PatchMapping("/{publicId}/featured")
    @Operation(summary = "Ghim / bỏ ghim chiến dịch nổi bật")
    public CampaignView feature(@PathVariable UUID publicId, @Valid @RequestBody FeatureRequest request) {
        return queries.viewOf(service.feature(publicId, request.featured()), true);
    }
}
