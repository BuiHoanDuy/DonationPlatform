package com.yourname.donation.report.api;

import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.report.application.AbstractReportGenerator;
import com.yourname.donation.report.application.DonationCsvGenerator;
import com.yourname.donation.report.application.StatementPdfGenerator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/campaigns/{campaignId}/reports")
@Tag(name = "Reports", description = "Xuất báo cáo (RP-01, RP-02)")
public class ReportController {

    private final StatementPdfGenerator statement;
    private final DonationCsvGenerator donations;

    public ReportController(StatementPdfGenerator statement, DonationCsvGenerator donations) {
        this.statement = statement;
        this.donations = donations;
    }

    @GetMapping("/statement.pdf")
    @Operation(summary = "Sao kê thu chi PDF, công khai cho chiến dịch đã công khai (RP-01)")
    public ResponseEntity<byte[]> statement(@PathVariable UUID campaignId, @AuthenticationPrincipal AuthPrincipal viewer) {
        return download(statement, campaignId, viewer);
    }

    @GetMapping("/donations.csv")
    @Operation(summary = "Danh sách quyên góp CSV cho chủ chiến dịch/Admin (RP-02)")
    public ResponseEntity<byte[]> donations(@PathVariable UUID campaignId, @AuthenticationPrincipal AuthPrincipal viewer) {
        return download(donations, campaignId, viewer);
    }

    private ResponseEntity<byte[]> download(AbstractReportGenerator<?> generator, UUID campaignId, AuthPrincipal viewer) {
        byte[] content = generator.generate(campaignId, viewer);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(generator.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + generator.fileName() + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .body(content);
    }
}
