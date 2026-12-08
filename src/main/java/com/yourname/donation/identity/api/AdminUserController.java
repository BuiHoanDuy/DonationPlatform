package com.yourname.donation.identity.api;

import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.identity.api.AccountRequests.RoleRequest;
import com.yourname.donation.identity.api.AccountRequests.StatusRequest;
import com.yourname.donation.identity.application.AdminUserService;
import com.yourname.donation.identity.RoleName;
import com.yourname.donation.identity.domain.UserStatus;
import com.yourname.donation.shared.dto.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/users")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin - Users", description = "Quản trị người dùng (ID-08)")
public class AdminUserController {

    private static final int MAX_PAGE_SIZE = 100;

    private final AdminUserService service;
    private final UserMapper mapper;

    public AdminUserController(AdminUserService service, UserMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @GetMapping
    @Operation(summary = "Danh sách người dùng, lọc theo trạng thái và từ khóa (email/họ tên)")
    public PageResponse<AdminUserResponse> list(@RequestParam(required = false) UserStatus status,
                                                @RequestParam(required = false) String q,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageResponse.from(service.list(status, q, pageable), mapper::toAdminResponse);
    }

    @PatchMapping("/{publicId}/status")
    @Operation(summary = "Khóa (LOCKED) hoặc mở khóa (ACTIVE) tài khoản")
    public AdminUserResponse setStatus(@PathVariable UUID publicId, @Valid @RequestBody StatusRequest request,
                                       @AuthenticationPrincipal AuthPrincipal actor) {
        return mapper.toAdminResponse(service.setStatus(publicId, request.status(), actor.publicId()));
    }

    @PostMapping("/{publicId}/roles")
    @Operation(summary = "Gán vai trò")
    public AdminUserResponse grantRole(@PathVariable UUID publicId, @Valid @RequestBody RoleRequest request) {
        return mapper.toAdminResponse(service.grantRole(publicId, request.role()));
    }

    @DeleteMapping("/{publicId}/roles/{role}")
    @Operation(summary = "Gỡ vai trò (không gỡ được USER, không tự gỡ ADMIN của mình)")
    public AdminUserResponse revokeRole(@PathVariable UUID publicId, @PathVariable RoleName role,
                                        @AuthenticationPrincipal AuthPrincipal actor) {
        return mapper.toAdminResponse(service.revokeRole(publicId, role, actor.publicId()));
    }
}
