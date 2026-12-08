package com.yourname.donation.volunteer.api;

import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.shared.dto.PageResponse;
import com.yourname.donation.volunteer.application.VolunteerService;
import com.yourname.donation.volunteer.application.VolunteerService.PositionCommand;
import com.yourname.donation.volunteer.application.VolunteerViews.PositionView;
import com.yourname.donation.volunteer.application.VolunteerViews.RegistrationView;
import com.yourname.donation.volunteer.application.VolunteerViews.Summary;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Volunteers", description = "Tình nguyện viên (VL-01..11)")
public class VolunteerController {

    private static final String NO_HTML = "^[^<>]*$";

    public record PositionRequest(
            @NotBlank @Size(max = 150) @Pattern(regexp = NO_HTML, message = "Không được chứa ký tự < hoặc >") String title,
            @Size(max = 5000) String description,
            @Size(max = 500) @Pattern(regexp = NO_HTML, message = "Không được chứa ký tự < hoặc >") String requirements,
            @NotNull @Min(1) @Max(10_000) Integer quantity,
            @NotNull Instant startTime,
            @NotNull Instant endTime,
            @Size(max = 300) @Pattern(regexp = NO_HTML, message = "Không được chứa ký tự < hoặc >") String location) {
    }

    public record RegisterRequest(
            @NotBlank @Size(max = 20) @Pattern(regexp = "^[0-9+ .()-]+$", message = "Số điện thoại không hợp lệ") String contactPhone,
            @Size(max = 500) String introduction) {
    }

    public record RejectRequest(@NotBlank @Size(max = 300) String reason) {
    }

    public record CheckInRequest(@NotNull Boolean attended,
                                 @DecimalMin("0") @DecimalMax("24") BigDecimal hours) {
    }

    private final VolunteerService service;

    public VolunteerController(VolunteerService service) {
        this.service = service;
    }

    @PostMapping("/campaigns/{campaignId}/positions")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Tạo vị trí tình nguyện (VL-01)")
    public ResponseEntity<PositionView> createPosition(@PathVariable UUID campaignId, @AuthenticationPrincipal AuthPrincipal user,
                                                       @Valid @RequestBody PositionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createPosition(user, campaignId, new PositionCommand(
                request.title(), request.description(), request.requirements(), request.quantity(), request.startTime(),
                request.endTime(), request.location())));
    }

    @GetMapping("/campaigns/{campaignId}/positions")
    @Operation(summary = "Các vị trí tình nguyện của chiến dịch (công khai)")
    public List<PositionView> positions(@PathVariable UUID campaignId, @AuthenticationPrincipal AuthPrincipal viewer) {
        return service.listPositions(campaignId, viewer);
    }

    @PostMapping("/positions/{positionId}/register")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Đăng ký tình nguyện (VL-02): chặn đăng ký trùng và trùng khung giờ")
    public ResponseEntity<RegistrationView> register(@PathVariable long positionId, @AuthenticationPrincipal AuthPrincipal user,
                                                     @Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.register(user, positionId, request.contactPhone(), request.introduction()));
    }

    @DeleteMapping("/registrations/{id}")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Hủy đăng ký (VL-05); hủy trong 24 giờ cuối bị ghi nhận hủy muộn")
    public RegistrationView cancel(@PathVariable long id, @AuthenticationPrincipal AuthPrincipal user) {
        return service.cancel(user, id);
    }

    @GetMapping("/volunteers/me/registrations")
    @SecurityRequirement(name = "bearerAuth")
    public PageResponse<RegistrationView> mine(@AuthenticationPrincipal AuthPrincipal user,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        return PageResponse.from(service.mine(user, page, size), Function.identity());
    }

    @GetMapping("/volunteers/me/summary")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Hồ sơ tình nguyện: tổng giờ, số hoạt động đã tham gia (VL-08)")
    public Summary summary(@AuthenticationPrincipal AuthPrincipal user) {
        return service.summary(user);
    }

    @GetMapping("/positions/{positionId}/registrations")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Danh sách đơn đăng ký của một vị trí (chủ chiến dịch/Admin)")
    public List<RegistrationView> registrations(@PathVariable long positionId, @AuthenticationPrincipal AuthPrincipal user) {
        return service.listRegistrations(user, positionId);
    }

    @GetMapping("/positions/{positionId}/registrations/export.csv")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Xuất danh sách TNV ra CSV (VL-11)")
    public ResponseEntity<byte[]> export(@PathVariable long positionId, @AuthenticationPrincipal AuthPrincipal user) {
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"tinh-nguyen-vien.csv\"")
                .body(service.exportCsv(user, positionId).getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/registrations/{id}/approve")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Duyệt đơn và giữ chỗ nguyên tử, không vượt số lượng (VL-03, BR-VL-3)")
    public RegistrationView approve(@PathVariable long id, @AuthenticationPrincipal AuthPrincipal user) {
        return service.approve(user, id);
    }

    @PostMapping("/registrations/{id}/reject")
    @SecurityRequirement(name = "bearerAuth")
    public RegistrationView reject(@PathVariable long id, @Valid @RequestBody RejectRequest request,
                                   @AuthenticationPrincipal AuthPrincipal user) {
        return service.reject(user, id, request.reason());
    }

    @PostMapping("/registrations/{id}/check-in")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Điểm danh có mặt/vắng và ghi giờ tình nguyện (VL-07, VL-08)")
    public RegistrationView checkIn(@PathVariable long id, @Valid @RequestBody CheckInRequest request,
                                    @AuthenticationPrincipal AuthPrincipal user) {
        return service.checkIn(user, id, request.attended(), request.hours());
    }
}
