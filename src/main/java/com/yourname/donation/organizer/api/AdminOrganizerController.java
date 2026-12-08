package com.yourname.donation.organizer.api;

import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.organizer.api.OrganizerRequests.RejectRequest;
import com.yourname.donation.organizer.api.OrganizerResponses.OrganizerResponse;
import com.yourname.donation.organizer.application.OrganizerService;
import com.yourname.donation.organizer.domain.OrganizerStatus;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/organizers")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin - Organizers", description = "Duyệt hồ sơ người tổ chức (OR-02)")
public class AdminOrganizerController {

    private final OrganizerService service;

    public AdminOrganizerController(OrganizerService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Danh sách hồ sơ, lọc theo trạng thái (mặc định mới nhất trước)")
    public PageResponse<OrganizerResponse> list(@RequestParam(required = false) OrganizerStatus status,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageResponse.from(service.list(status, pageable),
                profile -> OrganizerResponse.from(service.getForAdmin(profile.getPublicId())));
    }

    @GetMapping("/{publicId}")
    public OrganizerResponse get(@PathVariable UUID publicId) {
        return OrganizerResponse.from(service.getForAdmin(publicId));
    }

    @PostMapping("/{publicId}/approve")
    @Operation(summary = "Duyệt hồ sơ: gán vai trò ORGANIZER cho người nộp")
    public OrganizerResponse approve(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal admin) {
        return OrganizerResponse.from(service.approve(publicId, admin.userId()));
    }

    @PostMapping("/{publicId}/reject")
    @Operation(summary = "Từ chối hồ sơ, bắt buộc có lý do")
    public OrganizerResponse reject(@PathVariable UUID publicId, @Valid @RequestBody RejectRequest request,
                                    @AuthenticationPrincipal AuthPrincipal admin) {
        return OrganizerResponse.from(service.reject(publicId, admin.userId(), request.reason()));
    }

    @PostMapping("/{publicId}/suspend")
    @Operation(summary = "Tạm ngưng người tổ chức: thu hồi vai trò ORGANIZER")
    public OrganizerResponse suspend(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal admin) {
        return OrganizerResponse.from(service.suspend(publicId, admin.userId()));
    }
}
