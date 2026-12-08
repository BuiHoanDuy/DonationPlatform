package com.yourname.donation.donation.api;

import com.yourname.donation.donation.api.DonationRequests.CreateDonationRequest;
import com.yourname.donation.donation.application.DonationQueryService;
import com.yourname.donation.donation.application.DonationService;
import com.yourname.donation.donation.application.DonationService.CreateCommand;
import com.yourname.donation.donation.application.DonationService.Initiated;
import com.yourname.donation.donation.application.DonationViews.MyDonation;
import com.yourname.donation.donation.application.DonationViews.PublicDonation;
import com.yourname.donation.donation.application.DonationViews.Receipt;
import com.yourname.donation.donation.application.DonationViews.TopDonor;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.shared.dto.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Donations", description = "Quyên góp (DN-01..09)")
public class DonationController {

    private final DonationService service;
    private final DonationQueryService queries;

    public DonationController(DonationService service, DonationQueryService queries) {
        this.service = service;
        this.queries = queries;
    }

    @PostMapping("/campaigns/{campaignId}/donations")
    @Operation(summary = "Quyên góp: khách (ẩn danh hoặc nhập tên + email) hoặc thành viên; trả về link thanh toán")
    public ResponseEntity<Initiated> create(@PathVariable UUID campaignId, @AuthenticationPrincipal AuthPrincipal user,
                                            @Valid @RequestBody CreateDonationRequest request) {
        Initiated initiated = service.create(user, campaignId, new CreateCommand(request.amount(), request.message(),
                request.anonymous(), request.paymentMethod(), request.donorName(), request.donorEmail()));
        return ResponseEntity.status(HttpStatus.CREATED).body(initiated);
    }

    @GetMapping("/campaigns/{campaignId}/donations")
    @Operation(summary = "Danh sách quyên góp công khai (khoản ẩn danh không lộ tên)")
    public PageResponse<PublicDonation> publicList(@PathVariable UUID campaignId,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size) {
        return PageResponse.from(queries.publicList(campaignId,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 50))), Function.identity());
    }

    @GetMapping("/campaigns/{campaignId}/donations/top")
    @Operation(summary = "Bảng vinh danh nhà hảo tâm (không tính khoản ẩn danh)")
    public List<TopDonor> top(@PathVariable UUID campaignId, @RequestParam(defaultValue = "10") int limit) {
        return queries.top(campaignId, limit);
    }

    @GetMapping("/donations/me")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Lịch sử quyên góp của tôi, lọc theo chiến dịch/thời gian")
    public PageResponse<MyDonation> mine(@AuthenticationPrincipal AuthPrincipal user,
                                         @RequestParam(required = false) UUID campaignId,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "20") int size) {
        return PageResponse.from(queries.mine(user.userId(), campaignId, from, to,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 50))), Function.identity());
    }

    @GetMapping("/donations/{publicId}/receipt")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Biên nhận điện tử của khoản quyên góp đã thành công")
    public Receipt receipt(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal user) {
        return queries.receipt(user.userId(), publicId);
    }

    @PostMapping("/donations/{publicId}/confirm-transfer")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Chủ chiến dịch/Admin xác nhận đã nhận chuyển khoản")
    public ResponseEntity<Void> confirmTransfer(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal user) {
        service.confirmTransfer(user, publicId);
        return ResponseEntity.noContent().build();
    }
}
