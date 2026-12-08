package com.yourname.donation.admin.api;

import com.yourname.donation.admin.application.AuditLogQueryService;
import com.yourname.donation.admin.application.AuditLogQueryService.AuditLogView;
import com.yourname.donation.admin.application.DashboardService;
import com.yourname.donation.admin.application.DashboardService.Summary;
import com.yourname.donation.shared.dto.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.function.Function;

@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin - Dashboard & Audit")
public class AdminController {

    private final DashboardService dashboard;
    private final AuditLogQueryService auditLogs;

    public AdminController(DashboardService dashboard, AuditLogQueryService auditLogs) {
        this.dashboard = dashboard;
        this.auditLogs = auditLogs;
    }

    @GetMapping("/dashboard/summary")
    @Operation(summary = "Tổng quan, xu hướng theo ngày, theo danh mục, top chiến dịch, hàng chờ xử lý")
    public Summary summary(@RequestParam(defaultValue = "30") int days) {
        return dashboard.summary(days);
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "Nhật ký kiểm toán, lọc theo đối tượng/hành động/người thực hiện")
    public PageResponse<AuditLogView> auditLogs(@RequestParam(required = false) String entityType,
                                                @RequestParam(required = false) String entityId,
                                                @RequestParam(required = false) String action,
                                                @RequestParam(required = false) Long actorId,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "50") int size) {
        return PageResponse.from(auditLogs.search(entityType, entityId, action, actorId, page, size), Function.identity());
    }
}
