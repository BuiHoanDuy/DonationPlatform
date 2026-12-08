package com.yourname.donation.expense;

import com.fasterxml.jackson.databind.JsonNode;
import com.yourname.donation.support.ApiTestBase;
import com.yourname.donation.support.TestFiles;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ExpenseFlowIT extends ApiTestBase {

    private String expensesUrl(ActiveCampaign c) {
        return "/api/v1/campaigns/" + c.publicId() + "/expenses";
    }

    private Map<String, Object> expenseBody(String title, long amount, List<String> proofs) {
        var body = new HashMap<String, Object>();
        body.put("category", "FOOD");
        body.put("title", title);
        body.put("amount", amount);
        body.put("expenseDate", LocalDate.now().minusDays(1).toString());
        body.put("vendorName", "Cửa hàng An Phát");
        body.put("attachmentFileIds", proofs);
        return body;
    }

    private String proof(ActiveCampaign c) throws Exception {
        return uploadOk(c.ownerToken(), TestFiles.png(), "EXPENSE_PROOF");
    }

    /** Tạo khoản chi hợp lệ, trả về publicId. */
    private String expense(ActiveCampaign c, String title, long amount) throws Exception {
        return body(postJson(expensesUrl(c), expenseBody(title, amount, List.of(proof(c))), c.ownerToken())
                .andExpect(status().isCreated())).get("publicId").asText();
    }

    // ------------------------------------------------------------------ EX-01 chứng từ

    @Test
    void create_requiresBetweenOneAndTenDistinctProofFilesOwnedByTheOrganizer() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        List<String> eleven = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            eleven.add(proof(c));
        }
        String one = proof(c);

        postJson(expensesUrl(c), expenseBody("Không chứng từ", 50_000, List.of()), c.ownerToken())
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EXPENSE_PROOF_REQUIRED"));
        var missing = expenseBody("Thiếu trường", 50_000, null);
        missing.remove("attachmentFileIds");
        postJson(expensesUrl(c), missing, c.ownerToken()).andExpect(jsonPath("$.code").value("EXPENSE_PROOF_REQUIRED"));
        postJson(expensesUrl(c), expenseBody("11 tệp", 50_000, eleven), c.ownerToken())
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EXPENSE_PROOF_REQUIRED"));
        postJson(expensesUrl(c), expenseBody("Trùng tệp", 50_000, List.of(one, one)), c.ownerToken())
                .andExpect(status().isBadRequest());
        postJson(expensesUrl(c), expenseBody("10 tệp", 50_000, eleven.subList(0, 10)), c.ownerToken())
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.attachmentFileIds.length()").value(10));
    }

    @Test
    void create_cannotUseSomeoneElsesFileOrAWrongKindOfFile() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        String others = uploadOk(newAccount().token(), TestFiles.png(), "EXPENSE_PROOF");
        String wrongType = uploadOk(c.ownerToken(), TestFiles.png(), "AVATAR");

        postJson(expensesUrl(c), expenseBody("File người khác", 50_000, List.of(others)), c.ownerToken())
                .andExpect(status().isNotFound());
        postJson(expensesUrl(c), expenseBody("Sai loại tệp", 50_000, List.of(wrongType)), c.ownerToken())
                .andExpect(status().isNotFound());
    }

    @Test
    void create_onlyTheCampaignOwner_notForFutureDates_notForCampaignsThatNeverStarted() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        OrganizerAccount other = newApprovedOrganizer();
        String otherProof = uploadOk(other.token(), TestFiles.png(), "EXPENSE_PROOF");

        postJson(expensesUrl(c), expenseBody("Của người khác", 50_000, List.of(otherProof)), other.token())
                .andExpect(status().isForbidden());
        postJson(expensesUrl(c), expenseBody("Ẩn danh", 50_000, List.of(proof(c))), null).andExpect(status().isUnauthorized());

        var future = expenseBody("Tương lai", 50_000, List.of(proof(c)));
        future.put("expenseDate", LocalDate.now().plusDays(3).toString());
        postJson(expensesUrl(c), future, c.ownerToken()).andExpect(status().isBadRequest());

        setCampaignStatus(c.publicId(), "DRAFT");
        postJson(expensesUrl(c), expenseBody("Chưa chạy", 50_000, List.of(proof(c))), c.ownerToken())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CAMPAIGN_NOT_REPORTABLE"));
    }

    // ------------------------------------------------------------------ EX-02/03 duyệt, BR-EX-1 số dư

    @Test
    void approve_writesANegativeLedgerEntry_onlyOnce_andOnlyForAdmins() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        fund(c, 1_000_000);
        String id = expense(c, "Mua gạo", 400_000);

        postJson("/api/v1/admin/expenses/" + id + "/approve", null, c.ownerToken()).andExpect(status().isForbidden());
        postJson("/api/v1/admin/expenses/" + id + "/approve", null, adminToken())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
        postJson("/api/v1/admin/expenses/" + id + "/approve", null, adminToken())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));

        assertThat(ledgerBalance(c.publicId())).isEqualTo(600_000);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ledger_entries WHERE entry_type = 'EXPENSE' AND expense_id = "
                + "(SELECT id FROM expenses WHERE public_id = ?::uuid)", Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'EXPENSE_APPROVED' AND entity_id = ?",
                Integer.class, id)).isEqualTo(1);
        assertThat(events.stream(ExpenseEvents.ExpenseApprovedEvent.class)).anyMatch(e -> e.expensePublicId().toString().equals(id));
    }

    @Test
    void approve_cannotSpendMoreThanTheBalance_withTheExactBalanceAccepted() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        fund(c, 500_000);
        String tooMuch = expense(c, "Vượt 1 đồng", 500_001);
        String exact = expense(c, "Đúng số dư", 500_000);
        String afterwards = expense(c, "Một đồng nữa", 1);

        postJson("/api/v1/admin/expenses/" + tooMuch + "/approve", null, adminToken())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"));
        postJson("/api/v1/admin/expenses/" + exact + "/approve", null, adminToken()).andExpect(status().isOk());
        postJson("/api/v1/admin/expenses/" + afterwards + "/approve", null, adminToken()).andExpect(status().isConflict());

        assertThat(ledgerBalance(c.publicId())).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM expenses WHERE public_id = ?::uuid", String.class, tooMuch))
                .isEqualTo("PENDING_APPROVAL");                                 // lỗi không làm đổi trạng thái
    }

    @Test
    void approve_twoExpensesAtTheSameTime_cannotTogetherExceedTheBalance() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        fund(c, 500_000);
        String first = expense(c, "Khoản A", 300_000);
        String second = expense(c, "Khoản B", 300_000);
        String admin = adminToken();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        for (String id : List.of(first, second)) {
            futures.add(pool.submit(() -> {
                start.await();
                return postJson("/api/v1/admin/expenses/" + id + "/approve", null, admin).andReturn().getResponse().getStatus();
            }));
        }
        start.countDown();
        List<Integer> statuses = new ArrayList<>(List.of(futures.get(0).get(), futures.get(1).get()));
        pool.shutdown();
        Collections.sort(statuses);

        assertThat(statuses).containsExactly(200, 409);
        assertThat(ledgerBalance(c.publicId())).isEqualTo(200_000);               // không bao giờ âm
    }

    @Test
    void reject_needsAReason_andLeavesTheLedgerUntouched() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        fund(c, 300_000);
        String id = expense(c, "Khoản bị từ chối", 100_000);

        postJson("/api/v1/admin/expenses/" + id + "/reject", Map.of("reason", " "), adminToken()).andExpect(status().isBadRequest());
        postJson("/api/v1/admin/expenses/" + id + "/reject", Map.of("reason", "Hóa đơn không rõ"), adminToken())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectReason").value("Hóa đơn không rõ"));
        postJson("/api/v1/admin/expenses/" + id + "/approve", null, adminToken()).andExpect(status().isConflict());

        assertThat(ledgerBalance(c.publicId())).isEqualTo(300_000);
    }

    // ------------------------------------------------------------------ EX-04 sao kê công khai

    @Test
    void transparency_showsTotalsAndCategoryBreakdown_andPublicSeesOnlyApprovedExpenses() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        fund(c, 1_000_000);
        String approved = expense(c, "Đã duyệt", 250_000);
        expense(c, "Còn chờ", 100_000);
        postJson("/api/v1/admin/expenses/" + approved + "/approve", null, adminToken());
        String url = "/api/v1/campaigns/" + c.publicId();

        getJson(url + "/transparency", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalIn").value(1_000_000))
                .andExpect(jsonPath("$.totalOut").value(250_000))
                .andExpect(jsonPath("$.balance").value(750_000))
                .andExpect(jsonPath("$.expensesByCategory[0].category").value("FOOD"))
                .andExpect(jsonPath("$.expensesByCategory[0].amount").value(250_000));
        getJson(url + "/expenses", null)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Đã duyệt"));
        getJson(url + "/expenses", c.ownerToken()).andExpect(jsonPath("$.totalElements").value(2));
        getJson(url + "/expenses?status=PENDING_APPROVAL", c.ownerToken()).andExpect(jsonPath("$.totalElements").value(1));
        getJson(url + "/ledger", null)
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[*].type", hasItem("EXPENSE")))
                .andExpect(jsonPath("$.content[*].type", hasItem("DONATION")));
    }

    @Test
    void transparency_isHiddenForCampaignsThatAreNotPublic() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        setCampaignStatus(c.publicId(), "DRAFT");
        String url = "/api/v1/campaigns/" + c.publicId();

        getJson(url + "/transparency", null).andExpect(status().isNotFound());
        getJson(url + "/ledger", null).andExpect(status().isNotFound());
        getJson(url + "/transparency", c.ownerToken()).andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ BR-EX-2 điều chỉnh

    @Test
    void adjustments_areNewLedgerEntriesWithAReason_neverEditsToOldOnes() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        fund(c, 500_000);
        String url = "/api/v1/admin/campaigns/" + c.publicId() + "/adjustments";

        postJson(url, Map.of("amount", -100_000, "reason", "Sửa nhầm"), c.ownerToken()).andExpect(status().isForbidden());
        postJson(url, Map.of("amount", 0, "reason", "x"), adminToken()).andExpect(status().isBadRequest());
        postJson(url, Map.of("amount", -100_000, "reason", " "), adminToken()).andExpect(status().isBadRequest());
        postJson(url, Map.of("amount", -600_000, "reason", "Quá số dư"), adminToken())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"));
        postJson(url, Map.of("amount", -100_000, "reason", "Trừ khoản ghi nhầm"), adminToken()).andExpect(status().isNoContent());
        postJson(url, Map.of("amount", 50_000, "reason", "Bù khoản thiếu"), adminToken()).andExpect(status().isNoContent());

        assertThat(ledgerBalance(c.publicId())).isEqualTo(450_000);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ledger_entries l JOIN campaigns c ON c.id = l.campaign_id "
                + "WHERE c.public_id = ?::uuid AND l.entry_type = 'ADJUSTMENT'", Integer.class, c.publicId())).isEqualTo(2);
    }

    // ------------------------------------------------------------------ EX-06 giải ngân

    @Test
    void disbursement_cannotExceedWhatWasRaised_includingPendingRequests_andBankInfoIsEncryptedAtRest() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        fund(c, 1_000_000);
        String url = "/api/v1/campaigns/" + c.publicId() + "/disbursements";
        var request = Map.<String, Object>of("amount", 600_000, "purpose", "Mua dụng cụ học tập", "bankAccountInfo", "VCB 0123456789 NGUYEN VAN A");

        JsonNode created = body(postJson(url, request, c.ownerToken()).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("REQUESTED")).andExpect(jsonPath("$.bankAccountInfo").value("VCB 0123456789 NGUYEN VAN A")));
        postJson(url, Map.of("amount", 400_001, "purpose", "Vượt", "bankAccountInfo", "x"), c.ownerToken())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"));
        postJson(url, Map.of("amount", 400_000, "purpose", "Vừa đủ", "bankAccountInfo", "x"), c.ownerToken()).andExpect(status().isCreated());

        String stored = jdbc.queryForObject("SELECT bank_account_info FROM disbursements WHERE id = ?", String.class, created.get("id").asLong());
        assertThat(stored).doesNotContain("0123456789").doesNotContain("VCB");
        postJson(url, request, newAccount().token()).andExpect(status().isForbidden());
        getJson(url, newAccount().token()).andExpect(status().isForbidden());
        getJson(url, adminToken()).andExpect(status().isOk());
    }

    @Test
    void disbursement_adminApprovesThenMarksPaid_updatingTheCampaignsDisbursedAmount() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        fund(c, 1_000_000);
        long id = body(postJson("/api/v1/campaigns/" + c.publicId() + "/disbursements",
                Map.of("amount", 700_000, "purpose", "Xây phòng học", "bankAccountInfo", "ACB 999"), c.ownerToken())
                .andExpect(status().isCreated())).get("id").asLong();
        String admin = adminToken();

        postJson("/api/v1/admin/disbursements/" + id + "/pay", null, admin).andExpect(status().isConflict());   // chưa duyệt
        postJson("/api/v1/admin/disbursements/" + id + "/approve", null, c.ownerToken()).andExpect(status().isForbidden());
        postJson("/api/v1/admin/disbursements/" + id + "/approve", null, admin).andExpect(jsonPath("$.status").value("APPROVED"));
        String proofFile = uploadOk(admin, TestFiles.pdf(), "TRANSFER_PROOF");
        postJson("/api/v1/admin/disbursements/" + id + "/pay", Map.of("transferProofFileId", proofFile), admin)
                .andExpect(jsonPath("$.status").value("PAID"));
        postJson("/api/v1/admin/disbursements/" + id + "/pay", null, admin).andExpect(status().isConflict());

        assertThat(jdbc.queryForObject("SELECT disbursed_amount FROM campaigns WHERE public_id = ?::uuid", Long.class, c.publicId()))
                .isEqualTo(700_000);
    }

    @Test
    void disbursement_rejectedRequestsReleaseTheirShare() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        fund(c, 500_000);
        String url = "/api/v1/campaigns/" + c.publicId() + "/disbursements";
        long id = body(postJson(url, Map.of("amount", 500_000, "purpose", "Toàn bộ", "bankAccountInfo", "x"), c.ownerToken())
                .andExpect(status().isCreated())).get("id").asLong();
        postJson(url, Map.of("amount", 1, "purpose", "Thêm", "bankAccountInfo", "x"), c.ownerToken()).andExpect(status().isConflict());

        postJson("/api/v1/admin/disbursements/" + id + "/reject", null, adminToken()).andExpect(jsonPath("$.status").value("REJECTED"));
        postJson(url, Map.of("amount", 500_000, "purpose", "Làm lại", "bankAccountInfo", "x"), c.ownerToken()).andExpect(status().isCreated());
    }

    // ------------------------------------------------------------------ EX-07 báo cáo tổng kết (BR-EX-4)

    @Test
    void finalReport_closesAnEndedCampaign_onlyWhenNothingIsPending_andOnlyForTheOwner() throws Exception {
        ActiveCampaign c = newActiveCampaign();
        fund(c, 300_000);
        String pending = expense(c, "Chờ duyệt", 50_000);
        String url = "/api/v1/campaigns/" + c.publicId() + "/final-report";
        var report = Map.of("summary", "Đã trao 300 phần quà cho các em học sinh.");

        postJson(url, report, c.ownerToken()).andExpect(status().isConflict());             // chưa ENDED
        postJson("/api/v1/campaigns/" + c.publicId() + "/close", null, c.ownerToken()).andExpect(status().isOk());
        postJson(url, report, c.ownerToken()).andExpect(status().isBadRequest());           // còn khoản chờ duyệt
        postJson("/api/v1/admin/expenses/" + pending + "/approve", null, adminToken());
        postJson(url, report, newApprovedOrganizer().token()).andExpect(status().isForbidden());
        postJson(url, Map.of("summary", " "), c.ownerToken()).andExpect(status().isBadRequest());
        postJson(url, report, c.ownerToken()).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT status FROM campaigns WHERE public_id = ?::uuid", String.class, c.publicId()))
                .isEqualTo("CLOSED");
        assertThat(jdbc.queryForObject("SELECT final_report_submitted_at IS NOT NULL FROM campaigns WHERE public_id = ?::uuid",
                Boolean.class, c.publicId())).isTrue();
        getJson("/api/v1/campaigns/" + c.slug(), null).andExpect(jsonPath("$.finalReportSubmitted").value(true));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'FINAL_REPORT_SUBMITTED' AND entity_id = ?",
                Integer.class, c.publicId())).isEqualTo(1);
        postJson("/api/v1/campaigns/" + c.publicId() + "/donations",
                Map.of("amount", 50_000, "donorName", "A", "donorEmail", "a@x.com")).andExpect(status().isConflict());
    }
}
