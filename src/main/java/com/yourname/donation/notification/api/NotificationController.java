package com.yourname.donation.notification.api;

import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.notification.application.NotificationQueryService;
import com.yourname.donation.notification.application.NotificationQueryService.NotificationView;
import com.yourname.donation.notification.application.NotificationQueryService.PreferenceView;
import com.yourname.donation.shared.dto.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.function.Function;

@RestController
@RequestMapping("/api/v1/notifications")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Notifications", description = "Thông báo trong ứng dụng và cài đặt email (NT-01, NT-02)")
public class NotificationController {

    private final NotificationQueryService service;

    public NotificationController(NotificationQueryService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<NotificationView> list(@AuthenticationPrincipal AuthPrincipal user,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        return PageResponse.from(service.list(user.userId(), page, size), Function.identity());
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unreadCount(@AuthenticationPrincipal AuthPrincipal user) {
        return Map.of("count", service.unreadCount(user.userId()));
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<Void> markRead(@PathVariable long id, @AuthenticationPrincipal AuthPrincipal user) {
        service.markRead(user.userId(), id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/read-all")
    public Map<String, Integer> markAllRead(@AuthenticationPrincipal AuthPrincipal user) {
        return Map.of("updated", service.markAllRead(user.userId()));
    }

    @GetMapping("/preferences")
    @Operation(summary = "Cài đặt nhận email theo loại thông báo")
    public PreferenceView preferences(@AuthenticationPrincipal AuthPrincipal user) {
        return service.preferences(user.userId());
    }

    @PutMapping("/preferences")
    public PreferenceView updatePreferences(@AuthenticationPrincipal AuthPrincipal user, @RequestBody PreferenceView request) {
        return service.updatePreferences(user.userId(), request);
    }
}
