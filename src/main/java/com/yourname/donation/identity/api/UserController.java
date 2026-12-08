package com.yourname.donation.identity.api;

import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.identity.application.AccountService;
import com.yourname.donation.identity.application.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Users", description = "Hồ sơ cá nhân")
public class UserController {

    private final UserService userService;
    private final AccountService accountService;
    private final UserMapper mapper;

    public UserController(UserService userService, AccountService accountService, UserMapper mapper) {
        this.userService = userService;
        this.accountService = accountService;
        this.mapper = mapper;
    }

    @GetMapping
    @Operation(summary = "Xem hồ sơ của tôi (ID-06)")
    public UserResponse me(@AuthenticationPrincipal AuthPrincipal principal) {
        return mapper.toResponse(userService.getById(principal.userId()));
    }

    @PutMapping("/password")
    @Operation(summary = "Đổi mật khẩu; mọi phiên đăng nhập cũ bị thu hồi (ID-07)")
    public org.springframework.http.ResponseEntity<Void> changePassword(
            @AuthenticationPrincipal AuthPrincipal principal,
            @Valid @RequestBody AccountRequests.ChangePasswordRequest request) {
        accountService.changePassword(principal.userId(), request.currentPassword(), request.newPassword());
        return org.springframework.http.ResponseEntity.noContent().build();
    }

    @PutMapping
    @Operation(summary = "Cập nhật tên và số điện thoại (ID-06)")
    public UserResponse update(@AuthenticationPrincipal AuthPrincipal principal,
                               @Valid @RequestBody UpdateProfileRequest request) {
        return mapper.toResponse(userService.updateProfile(principal.userId(), request.fullName(), request.phone()));
    }
}
