package com.yourname.donation.interaction.api;

import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.interaction.application.CommentService;
import com.yourname.donation.interaction.application.CommentService.CommentView;
import com.yourname.donation.interaction.application.ReportService;
import com.yourname.donation.interaction.domain.Report;
import com.yourname.donation.shared.dto.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Function;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Interaction", description = "Bình luận và báo cáo vi phạm (IN-01..04)")
public class InteractionController {

    private static final String NO_HTML = "^[^<>]*$";

    public record CommentRequest(
            @NotBlank @Size(max = 1000) @Pattern(regexp = NO_HTML, message = "Không được chứa ký tự < hoặc >") String content,
            Long parentId) {
    }

    public record EditCommentRequest(
            @NotBlank @Size(max = 1000) @Pattern(regexp = NO_HTML, message = "Không được chứa ký tự < hoặc >") String content) {
    }

    public record ReportRequest(@NotNull ReportService.TargetType targetType, @NotBlank @Size(max = 64) String targetId,
                                @NotBlank @Pattern(regexp = "FRAUD|SPAM|INAPPROPRIATE|MISLEADING|OTHER") String reason,
                                @Size(max = 1000) String description) {
    }

    public record ResolveRequest(@NotNull ReportService.Action action, @NotBlank @Size(max = 1000) String note) {
    }

    public record ReportResponse(Long id, String targetType, Long targetId, String reason, String description, String status,
                                 String resolutionNote, Instant createdAt) {
        static ReportResponse from(Report r) {
            return new ReportResponse(r.getId(), r.getTargetType(), r.getTargetId(), r.getReason(), r.getDescription(),
                    r.getStatus(), r.getResolutionNote(), r.getCreatedAt());
        }
    }

    private final CommentService comments;
    private final ReportService reports;

    public InteractionController(CommentService comments, ReportService reports) {
        this.comments = comments;
        this.reports = reports;
    }

    @GetMapping("/campaigns/{campaignId}/comments")
    @Operation(summary = "Bình luận của chiến dịch (kèm trả lời một cấp; bình luận bị ẩn hiển thị thông báo)")
    public PageResponse<CommentView> list(@PathVariable UUID campaignId, @AuthenticationPrincipal AuthPrincipal viewer,
                                          @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return PageResponse.from(comments.list(campaignId, viewer, page, size), Function.identity());
    }

    @PostMapping("/campaigns/{campaignId}/comments")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Bình luận hoặc trả lời; tối đa 5 bình luận mỗi phút")
    public ResponseEntity<CommentView> create(@PathVariable UUID campaignId, @AuthenticationPrincipal AuthPrincipal user,
                                              @Valid @RequestBody CommentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(comments.create(user, campaignId, request.content(), request.parentId()));
    }

    @PutMapping("/comments/{id}")
    @SecurityRequirement(name = "bearerAuth")
    public CommentView edit(@PathVariable long id, @AuthenticationPrincipal AuthPrincipal user,
                            @Valid @RequestBody EditCommentRequest request) {
        return comments.edit(user, id, request.content());
    }

    @DeleteMapping("/comments/{id}")
    @SecurityRequirement(name = "bearerAuth")
    public ResponseEntity<Void> delete(@PathVariable long id, @AuthenticationPrincipal AuthPrincipal user) {
        comments.delete(user, id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/reports")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Báo cáo vi phạm chiến dịch hoặc bình luận; mỗi người báo cáo một đối tượng một lần")
    public ResponseEntity<ReportResponse> report(@AuthenticationPrincipal AuthPrincipal user, @Valid @RequestBody ReportRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ReportResponse.from(
                reports.create(user, request.targetType(), request.targetId(), request.reason(), request.description())));
    }

    @GetMapping("/admin/reports")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    public PageResponse<ReportResponse> adminList(@RequestParam(required = false) String status,
                                                  @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return PageResponse.from(reports.list(status, page, size), ReportResponse::from);
    }

    @PatchMapping("/admin/reports/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Xử lý báo cáo: DISMISS, HIDE_COMMENT hoặc SUSPEND_CAMPAIGN (IN-04)")
    public ReportResponse resolve(@PathVariable long id, @AuthenticationPrincipal AuthPrincipal admin,
                                  @Valid @RequestBody ResolveRequest request) {
        return ReportResponse.from(reports.resolve(admin.userId(), id, request.action(), request.note()));
    }
}
