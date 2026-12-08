package com.yourname.donation.campaign.api;

import com.yourname.donation.campaign.CampaignSort;
import com.yourname.donation.campaign.CampaignStatus;
import com.yourname.donation.campaign.CampaignType;
import com.yourname.donation.campaign.api.CampaignRequests.CampaignRequest;
import com.yourname.donation.campaign.api.CampaignRequests.UpdatePostRequest;
import com.yourname.donation.campaign.application.CampaignQueryService;
import com.yourname.donation.campaign.application.CampaignQueryService.SearchParams;
import com.yourname.donation.campaign.application.CampaignService;
import com.yourname.donation.campaign.application.CampaignViews.CampaignView;
import com.yourname.donation.campaign.application.CampaignViews.UpdateView;
import com.yourname.donation.campaign.domain.Campaign;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.shared.dto.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

@RestController
@RequestMapping("/api/v1/campaigns")
@Tag(name = "Campaigns", description = "Chiến dịch gây quỹ / tình nguyện")
public class CampaignController {

    private static final int MAX_PAGE_SIZE = 50;

    private final CampaignService service;
    private final CampaignQueryService queries;

    public CampaignController(CampaignService service, CampaignQueryService queries) {
        this.service = service;
        this.queries = queries;
    }

    // ------------------------------------------------------------------ công khai

    @GetMapping
    @Operation(summary = "Danh sách công khai: lọc theo danh mục/tỉnh/trạng thái/loại, tìm theo từ khóa (không cần dấu), sắp xếp (CP-09)")
    public PageResponse<CampaignView> list(@RequestParam(required = false) String q,
                                           @RequestParam(required = false) Long categoryId,
                                           @RequestParam(required = false) String province,
                                           @RequestParam(required = false) CampaignStatus status,
                                           @RequestParam(required = false) CampaignType type,
                                           @RequestParam(required = false) CampaignSort sort,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE));
        return PageResponse.from(queries.search(new SearchParams(q, categoryId, province, status, type, sort), pageable),
                Function.identity());
    }

    @GetMapping("/featured")
    @Operation(summary = "Chiến dịch nổi bật do Admin ghim (CP-12)")
    public List<CampaignView> featured(@RequestParam(defaultValue = "6") int limit) {
        return queries.featured(limit);
    }

    @GetMapping("/{slug}")
    @Operation(summary = "Chi tiết chiến dịch theo slug (CP-10); chiến dịch chưa công khai chỉ chủ và Admin xem được")
    public CampaignView detail(@PathVariable String slug, @AuthenticationPrincipal AuthPrincipal viewer) {
        return queries.detail(slug, viewer);
    }

    @GetMapping("/{publicId}/updates")
    @Operation(summary = "Timeline cập nhật tiến độ (CP-08)")
    public PageResponse<UpdateView> updates(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal viewer,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        return PageResponse.from(service.listUpdates(publicId, viewer, pageable), Function.identity());
    }

    // ------------------------------------------------------------------ người tổ chức

    @PostMapping
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Tạo chiến dịch (nháp) (CP-01)")
    public ResponseEntity<CampaignView> create(@AuthenticationPrincipal AuthPrincipal user,
                                               @Valid @RequestBody CampaignRequest request) {
        Campaign campaign = service.create(user, request.toCommand());
        return ResponseEntity.status(HttpStatus.CREATED).body(queries.viewOf(campaign, true));
    }

    @PutMapping("/{publicId}")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Sửa chiến dịch; phạm vi được sửa phụ thuộc trạng thái (CP-02)")
    public CampaignView update(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal user,
                               @Valid @RequestBody CampaignRequest request) {
        return queries.viewOf(service.update(user, publicId, request.toCommand()), true);
    }

    @DeleteMapping("/{publicId}")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Xóa chiến dịch nháp/bị từ chối chưa có tiền (BR-CP-8)")
    public ResponseEntity<Void> delete(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal user) {
        service.delete(user, publicId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{publicId}/submit")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Gửi duyệt (CP-03)")
    public CampaignView submit(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal user) {
        return queries.viewOf(service.submit(user, publicId), true);
    }

    @PostMapping("/{publicId}/pause")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Tạm dừng nhận quyên góp (CP-06)")
    public CampaignView pause(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal user) {
        return queries.viewOf(service.pause(user, publicId), true);
    }

    @PostMapping("/{publicId}/resume")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Tiếp tục chiến dịch (CP-06)")
    public CampaignView resume(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal user) {
        return queries.viewOf(service.resume(user, publicId), true);
    }

    @PostMapping("/{publicId}/close")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Đóng sớm chiến dịch, bắt đầu tính hạn nộp báo cáo chi tiêu (CP-06)")
    public CampaignView close(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal user) {
        return queries.viewOf(service.close(user, publicId), true);
    }

    @PostMapping("/{publicId}/updates")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Đăng cập nhật tiến độ (CP-08)")
    public ResponseEntity<UpdateView> postUpdate(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal user,
                                                 @Valid @RequestBody UpdatePostRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.postUpdate(user, publicId, request.title(), request.content()));
    }

    // ------------------------------------------------------------------ người dùng

    @PostMapping("/{publicId}/follow")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Theo dõi chiến dịch (CP-11)")
    public ResponseEntity<Void> follow(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal user) {
        service.follow(user, publicId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{publicId}/follow")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Bỏ theo dõi chiến dịch (CP-11)")
    public ResponseEntity<Void> unfollow(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal user) {
        service.unfollow(user, publicId);
        return ResponseEntity.noContent().build();
    }
}
