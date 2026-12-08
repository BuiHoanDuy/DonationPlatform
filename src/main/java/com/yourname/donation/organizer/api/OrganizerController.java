package com.yourname.donation.organizer.api;

import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.organizer.api.OrganizerRequests.DocumentRequest;
import com.yourname.donation.organizer.api.OrganizerRequests.OrganizerRequest;
import com.yourname.donation.organizer.api.OrganizerResponses.OrganizerResponse;
import com.yourname.donation.organizer.api.OrganizerResponses.PublicOrganizerResponse;
import com.yourname.donation.organizer.application.OrganizerService;
import com.yourname.donation.organizer.application.OrganizerService.DocumentRef;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizers")
@Tag(name = "Organizers", description = "Hồ sơ người tổ chức (OR-01, OR-03, OR-04)")
public class OrganizerController {

    private final OrganizerService service;

    public OrganizerController(OrganizerService service) {
        this.service = service;
    }

    @PostMapping("/apply")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Nộp hồ sơ xin làm người tổ chức, kèm giấy tờ đã tải lên (loại ORGANIZER_DOC)")
    public ResponseEntity<OrganizerResponse> apply(@AuthenticationPrincipal AuthPrincipal principal,
                                                   @Valid @RequestBody OrganizerRequest request) {
        var view = service.apply(principal.userId(), request.toDetails(), refs(request.documents()));
        return ResponseEntity.status(HttpStatus.CREATED).body(OrganizerResponse.from(view));
    }

    @GetMapping("/me")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Xem hồ sơ của tôi")
    public OrganizerResponse mine(@AuthenticationPrincipal AuthPrincipal principal) {
        return OrganizerResponse.from(service.getMine(principal.userId()));
    }

    @PutMapping("/me")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Cập nhật hồ sơ; đổi tên/loại hình/người đại diện/giấy tờ thì phải được duyệt lại")
    public OrganizerResponse update(@AuthenticationPrincipal AuthPrincipal principal,
                                    @Valid @RequestBody OrganizerRequest request) {
        return OrganizerResponse.from(
                service.updateMine(principal.userId(), request.toDetails(), refs(request.documents())));
    }

    @GetMapping("/{publicId}")
    @Operation(summary = "Hồ sơ công khai của người tổ chức đã được duyệt")
    public PublicOrganizerResponse publicProfile(@PathVariable UUID publicId) {
        return PublicOrganizerResponse.from(service.getPublic(publicId));
    }

    private static List<DocumentRef> refs(List<DocumentRequest> documents) {
        return documents == null ? List.of()
                : documents.stream().map(d -> new DocumentRef(d.docType(), d.fileId())).toList();
    }
}
