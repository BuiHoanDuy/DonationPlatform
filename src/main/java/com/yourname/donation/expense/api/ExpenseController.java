package com.yourname.donation.expense.api;

import com.yourname.donation.expense.api.ExpenseRequests.AdjustmentRequest;
import com.yourname.donation.expense.api.ExpenseRequests.DisbursementRequest;
import com.yourname.donation.expense.api.ExpenseRequests.ExpenseRequest;
import com.yourname.donation.expense.api.ExpenseRequests.FinalReportRequest;
import com.yourname.donation.expense.api.ExpenseRequests.PaidRequest;
import com.yourname.donation.expense.api.ExpenseRequests.ReasonRequest;
import com.yourname.donation.expense.application.ExpenseService;
import com.yourname.donation.expense.application.ExpenseViews.DisbursementView;
import com.yourname.donation.expense.application.ExpenseViews.ExpenseView;
import com.yourname.donation.expense.application.ExpenseViews.LedgerEntryView;
import com.yourname.donation.expense.application.ExpenseViews.TransparencyView;
import com.yourname.donation.expense.application.FinanceService;
import com.yourname.donation.expense.application.TransparencyQueryService;
import com.yourname.donation.expense.domain.ExpenseStatus;
import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.shared.dto.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Transparency", description = "Thu chi minh bạch (EX-01..07)")
public class ExpenseController {

    private final ExpenseService expenses;
    private final TransparencyQueryService queries;
    private final FinanceService finance;

    public ExpenseController(ExpenseService expenses, TransparencyQueryService queries, FinanceService finance) {
        this.expenses = expenses;
        this.queries = queries;
        this.finance = finance;
    }

    // ------------------------------------------------------------------ công khai

    @GetMapping("/campaigns/{campaignId}/transparency")
    @Operation(summary = "Sao kê công khai: tổng thu, tổng chi, số dư, cơ cấu chi theo hạng mục")
    public TransparencyView transparency(@PathVariable UUID campaignId, @AuthenticationPrincipal AuthPrincipal viewer) {
        return queries.transparency(campaignId, viewer);
    }

    @GetMapping("/campaigns/{campaignId}/ledger")
    @Operation(summary = "Sổ cái công khai của chiến dịch (chỉ thêm, không sửa)")
    public PageResponse<LedgerEntryView> ledger(@PathVariable UUID campaignId, @AuthenticationPrincipal AuthPrincipal viewer,
                                                @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "50") int size) {
        return PageResponse.from(queries.ledger(campaignId, viewer, page, size), Function.identity());
    }

    @GetMapping("/campaigns/{campaignId}/expenses")
    @Operation(summary = "Các khoản chi: người ngoài chỉ thấy khoản đã duyệt, chủ chiến dịch và Admin thấy tất cả")
    public PageResponse<ExpenseView> list(@PathVariable UUID campaignId, @AuthenticationPrincipal AuthPrincipal viewer,
                                          @RequestParam(required = false) ExpenseStatus status,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "20") int size) {
        return PageResponse.from(queries.expenses(campaignId, viewer, status, page, size), Function.identity());
    }

    // ------------------------------------------------------------------ chủ chiến dịch

    @PostMapping("/campaigns/{campaignId}/expenses")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Ghi nhận khoản chi, bắt buộc đính kèm 1-10 chứng từ (EXPENSE_PROOF) (EX-01)")
    public ResponseEntity<ExpenseView> create(@PathVariable UUID campaignId, @AuthenticationPrincipal AuthPrincipal user,
                                              @Valid @RequestBody ExpenseRequest request) {
        var expense = expenses.create(user, campaignId, new ExpenseService.CreateCommand(request.category(), request.title(),
                request.description(), request.amount(), request.expenseDate(), request.vendorName(), request.attachmentFileIds()));
        return ResponseEntity.status(HttpStatus.CREATED).body(queries.viewOf(expense));
    }

    @PostMapping("/campaigns/{campaignId}/disbursements")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Yêu cầu giải ngân từ quỹ chiến dịch (EX-06)")
    public ResponseEntity<DisbursementView> requestDisbursement(@PathVariable UUID campaignId,
                                                                @AuthenticationPrincipal AuthPrincipal user,
                                                                @Valid @RequestBody DisbursementRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                finance.requestDisbursement(user, campaignId, request.amount(), request.purpose(), request.bankAccountInfo()));
    }

    @GetMapping("/campaigns/{campaignId}/disbursements")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Các yêu cầu giải ngân (chủ chiến dịch hoặc Admin)")
    public List<DisbursementView> disbursements(@PathVariable UUID campaignId, @AuthenticationPrincipal AuthPrincipal user) {
        return finance.listDisbursements(user, campaignId);
    }

    @PostMapping("/campaigns/{campaignId}/final-report")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Nộp báo cáo tổng kết: chiến dịch ENDED chuyển sang CLOSED (BR-EX-4)")
    public ResponseEntity<Void> finalReport(@PathVariable UUID campaignId, @AuthenticationPrincipal AuthPrincipal user,
                                            @Valid @RequestBody FinalReportRequest request) {
        finance.submitFinalReport(user, campaignId, request.summary());
        return ResponseEntity.noContent().build();
    }

    // ------------------------------------------------------------------ Admin

    @GetMapping("/admin/expenses")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Hàng chờ duyệt chi (mặc định PENDING_APPROVAL)")
    public PageResponse<ExpenseView> queue(@RequestParam(required = false) ExpenseStatus status,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.ASC, "createdAt", "id"));
        return PageResponse.from(expenses.pendingQueue(status, pageable), queries::viewOf);
    }

    @PostMapping("/admin/expenses/{publicId}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Duyệt khoản chi: ghi bút toán chi, không cho chi vượt số dư (BR-EX-1)")
    public ExpenseView approve(@PathVariable UUID publicId, @AuthenticationPrincipal AuthPrincipal admin) {
        return queries.viewOf(expenses.approve(admin.userId(), publicId));
    }

    @PostMapping("/admin/expenses/{publicId}/reject")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    public ExpenseView reject(@PathVariable UUID publicId, @Valid @RequestBody ReasonRequest request,
                              @AuthenticationPrincipal AuthPrincipal admin) {
        return queries.viewOf(expenses.reject(admin.userId(), publicId, request.reason()));
    }

    @PostMapping("/admin/disbursements/{id}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    public DisbursementView approveDisbursement(@PathVariable long id, @AuthenticationPrincipal AuthPrincipal admin) {
        return finance.approveDisbursement(admin.userId(), id);
    }

    @PostMapping("/admin/disbursements/{id}/reject")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    public DisbursementView rejectDisbursement(@PathVariable long id, @AuthenticationPrincipal AuthPrincipal admin) {
        return finance.rejectDisbursement(admin.userId(), id);
    }

    @PostMapping("/admin/disbursements/{id}/pay")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Đánh dấu đã chuyển tiền cho người tổ chức, kèm bằng chứng chuyển khoản (TRANSFER_PROOF)")
    public DisbursementView pay(@PathVariable long id, @RequestBody(required = false) PaidRequest request,
                                @AuthenticationPrincipal AuthPrincipal admin) {
        return finance.markPaid(admin.userId(), id, request == null ? null : request.transferProofFileId());
    }

    @PostMapping("/admin/campaigns/{campaignId}/adjustments")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Bút toán điều chỉnh sổ cái có lý do (BR-EX-2)")
    public ResponseEntity<Void> adjust(@PathVariable UUID campaignId, @Valid @RequestBody AdjustmentRequest request,
                                       @AuthenticationPrincipal AuthPrincipal admin) {
        finance.adjust(admin.userId(), campaignId, request.amount(), request.reason());
        return ResponseEntity.noContent().build();
    }
}
