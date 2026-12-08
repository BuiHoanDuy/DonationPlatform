package com.yourname.donation.expense.api;

import com.yourname.donation.expense.domain.ExpenseCategory;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ExpenseRequests {

    private static final String NO_HTML = "^[^<>]*$";

    private ExpenseRequests() {
    }

    public record ExpenseRequest(
            @NotNull ExpenseCategory category,
            @NotBlank @Size(max = 200) @Pattern(regexp = NO_HTML, message = "Không được chứa ký tự < hoặc >") String title,
            @Size(max = 5000) String description,
            @NotNull @Positive @Max(100_000_000_000L) Long amount,
            @NotNull LocalDate expenseDate,
            @Size(max = 200) @Pattern(regexp = NO_HTML, message = "Không được chứa ký tự < hoặc >") String vendorName,
            List<UUID> attachmentFileIds) {
    }

    public record ReasonRequest(@NotBlank @Size(max = 500) String reason) {
    }

    public record DisbursementRequest(
            @NotNull @Positive @Max(100_000_000_000L) Long amount,
            @NotBlank @Size(max = 500) String purpose,
            @NotBlank @Size(max = 500) String bankAccountInfo) {
    }

    public record PaidRequest(UUID transferProofFileId) {
    }

    public record FinalReportRequest(@NotBlank @Size(max = 10_000) String summary) {
    }

    public record AdjustmentRequest(@NotNull Long amount, @NotBlank @Size(max = 300) String reason) {
    }
}
