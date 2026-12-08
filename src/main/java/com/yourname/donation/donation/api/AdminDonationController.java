package com.yourname.donation.donation.api;

import com.yourname.donation.donation.api.DonationRequests.ReasonRequest;
import com.yourname.donation.donation.application.DonationService;
import com.yourname.donation.identity.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/donations")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin - Donations")
public class AdminDonationController {

    private final DonationService service;

    public AdminDonationController(DonationService service) {
        this.service = service;
    }

    @PostMapping("/{publicId}/refund")
    @Operation(summary = "Hoàn tiền trường hợp đặc biệt: bút toán đảo, không sửa/xóa bản ghi cũ (DN-11)")
    public ResponseEntity<Void> refund(@PathVariable UUID publicId, @Valid @RequestBody ReasonRequest request,
                                       @AuthenticationPrincipal AuthPrincipal admin) {
        service.refund(admin.userId(), publicId, request.reason());
        return ResponseEntity.noContent().build();
    }
}
