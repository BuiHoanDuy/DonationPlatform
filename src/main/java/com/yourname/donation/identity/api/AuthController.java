package com.yourname.donation.identity.api;

import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.identity.application.AccountService;
import com.yourname.donation.identity.application.AuthService;
import com.yourname.donation.identity.application.ClientInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Auth", description = "Đăng ký, đăng nhập, làm mới và thu hồi phiên")
public class AuthController {

    private final AuthService authService;
    private final AccountService accountService;
    private final UserMapper mapper;

    public AuthController(AuthService authService, AccountService accountService, UserMapper mapper) {
        this.authService = authService;
        this.accountService = accountService;
        this.mapper = mapper;
    }

    @PostMapping("/register")
    @Operation(summary = "Đăng ký tài khoản (ID-01)")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
        var user = authService.register(request.email(), request.password(), request.fullName(), request.phone());
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toResponse(user));
    }

    @PostMapping("/login")
    @Operation(summary = "Đăng nhập, nhận access token + refresh token (ID-03)")
    public TokenResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        return TokenResponse.from(authService.login(request.email(), request.password(), clientOf(http)));
    }

    @PostMapping("/refresh")
    @Operation(summary = "Làm mới token, refresh token cũ bị thu hồi (ID-04)")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request, HttpServletRequest http) {
        return TokenResponse.from(authService.refresh(request.refreshToken(), clientOf(http)));
    }

    @GetMapping("/verify-email")
    @Operation(summary = "Xác thực email bằng token trong link (ID-02)")
    public ResponseEntity<Void> verifyEmail(@RequestParam String token) {
        accountService.verifyEmail(token);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Yêu cầu đặt lại mật khẩu; luôn trả 202 dù email có tồn tại hay không (ID-05)")
    public ResponseEntity<Void> forgotPassword(@Valid @RequestBody AccountRequests.ForgotPasswordRequest request) {
        accountService.requestPasswordReset(request.email());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Đặt lại mật khẩu bằng token dùng một lần, hiệu lực 30 phút (ID-05)")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody AccountRequests.ResetPasswordRequest request) {
        accountService.resetPassword(request.token(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/logout")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Đăng xuất, thu hồi refresh token (ID-04)")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal AuthPrincipal principal,
                                       @Valid @RequestBody RefreshRequest request) {
        authService.logout(principal.userId(), request.refreshToken());
        return ResponseEntity.noContent().build();
    }

    private ClientInfo clientOf(HttpServletRequest http) {
        return new ClientInfo(http.getHeader("User-Agent"), http.getRemoteAddr());
    }
}
