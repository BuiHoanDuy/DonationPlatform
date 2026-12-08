package com.yourname.donation.donation;

import com.fasterxml.jackson.databind.JsonNode;
import com.yourname.donation.donation.application.DonationService;
import com.yourname.donation.donation.payment.MockPaymentGateway;
import com.yourname.donation.support.ApiTestBase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DonationFlowIT extends ApiTestBase {

    @Autowired
    MockPaymentGateway gateway;
    @Autowired
    DonationService donationService;

    // ------------------------------------------------------------------ helpers

    private Map<String, Object> guestBody(long amount, boolean anonymous) {
        var body = new HashMap<String, Object>();
        body.put("amount", amount);
        body.put("anonymous", anonymous);
        body.put("donorName", "Khách Hảo Tâm");
        body.put("donorEmail", "khach@example.com");
        body.put("message", "Chúc chiến dịch thành công");
        return body;
    }

    private String donationsUrl(ActiveCampaign campaign) {
        return "/api/v1/campaigns/" + campaign.publicId() + "/donations";
    }

    /** Quyên góp (khách) và trả về JSON khởi tạo (có transactionRef). */
    private JsonNode donate(ActiveCampaign campaign, long amount, boolean anonymous) throws Exception {
        return body(postJson(donationsUrl(campaign), guestBody(amount, anonymous)).andExpect(status().isCreated()));
    }

    private JsonNode donateAndPay(ActiveCampaign campaign, long amount, boolean anonymous) throws Exception {
        JsonNode created = donate(campaign, amount, anonymous);
        postJson("/api/v1/payments/mock/simulate", Map.of("ref", created.get("transactionRef").asText(), "success", true))
                .andExpect(status().isOk());
        return created;
    }

    private Map<String, String> callbackParams(String ref, String status, long amount) {
        var params = new HashMap<String, String>();
        params.put("ref", ref);
        params.put("status", status);
        params.put("amount", String.valueOf(amount));
        params.put("gatewayTransactionNo", "GW-" + ref);
        params.put("signature", gateway.sign(ref, status, String.valueOf(amount)));
        return params;
    }

    private long raised(ActiveCampaign c) {
        return jdbc.queryForObject("SELECT raised_amount FROM campaigns WHERE public_id = ?::uuid", Long.class, c.publicId());
    }

    private long donationCount(ActiveCampaign c) {
        return jdbc.queryForObject("SELECT donation_count FROM campaigns WHERE public_id = ?::uuid", Long.class, c.publicId());
    }

    private long ledgerSum(ActiveCampaign c) {
        return jdbc.queryForObject("SELECT coalesce(sum(l.amount),0) FROM ledger_entries l JOIN campaigns c ON c.id = l.campaign_id "
                + "WHERE c.public_id = ?::uuid", Long.class, c.publicId());
    }

    private String donationStatus(String donationId) {
        return jdbc.queryForObject("SELECT status FROM donations WHERE public_id = ?::uuid", String.class, donationId);
    }

    private int auditCount(String action, String donationId) {
        return jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = ? AND entity_id = ?", Integer.class, action, donationId);
    }

    // ------------------------------------------------------------------ DN-01: số tiền (BR-DN-1, BR-DN-2)

    @ParameterizedTest
    @CsvSource({"9999,400,DONATION_AMOUNT_TOO_LOW", "0,400,DONATION_AMOUNT_TOO_LOW", "-1,400,DONATION_AMOUNT_TOO_LOW",
            "10000,201,", "500000000,201,", "500000001,400,DONATION_AMOUNT_TOO_HIGH"})
    void create_amountBoundaries(long amount, int expectedStatus, String expectedCode) throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        int before = jdbc.queryForObject("SELECT count(*) FROM donations", Integer.class);

        var result = postJson(donationsUrl(campaign), guestBody(amount, false)).andExpect(status().is(expectedStatus));
        if (expectedStatus == 400) {
            result.andExpect(jsonPath("$.code").value(expectedCode));
            assertThat(jdbc.queryForObject("SELECT count(*) FROM donations", Integer.class)).isEqualTo(before);   // không tạo bản ghi
        } else {
            result.andExpect(jsonPath("$.status").value("PENDING")).andExpect(jsonPath("$.paymentUrl").isNotEmpty());
        }
    }

    @Test
    void create_decimalOrMissingAmount_isRejectedNotRounded() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        int before = jdbc.queryForObject("SELECT count(*) FROM donations", Integer.class);

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(donationsUrl(campaign))
                        .contentType("application/json")
                        .content("{\"amount\": 10000.5, \"donorName\":\"A\", \"donorEmail\":\"a@x.com\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        postJson(donationsUrl(campaign), Map.of("donorName", "A", "donorEmail", "a@x.com")).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM donations", Integer.class)).isEqualTo(before);
    }

    @Test
    void create_onlyForActiveCampaignsThatTakeDonations() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        postJson("/api/v1/campaigns/00000000-0000-0000-0000-000000000000/donations", guestBody(50_000, false))
                .andExpect(status().isNotFound());

        for (String blocked : List.of("PAUSED", "ENDED", "CLOSED", "SUSPENDED", "DRAFT")) {
            setCampaignStatus(campaign.publicId(), blocked);
            postJson(donationsUrl(campaign), guestBody(50_000, false))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CAMPAIGN_NOT_ACCEPTING"));      // BR-CP-6
        }
        setCampaignStatus(campaign.publicId(), "ACTIVE");
        jdbc.update("UPDATE campaigns SET type = 'VOLUNTEER', goal_amount = NULL WHERE public_id = ?::uuid", campaign.publicId());
        postJson(donationsUrl(campaign), guestBody(50_000, false)).andExpect(status().isConflict());
    }

    @Test
    void create_guestMustGiveNameAndEmail_memberUsesTheProfile_unverifiedMemberMayOnlyGiveAnonymously() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();

        postJson(donationsUrl(campaign), Map.of("amount", 50_000)).andExpect(status().isBadRequest());
        postJson(donationsUrl(campaign), Map.of("amount", 50_000, "anonymous", true)).andExpect(status().isBadRequest());

        Account member = newAccount();                                          // chưa xác thực email
        postJson(donationsUrl(campaign), Map.of("amount", 50_000, "anonymous", false), member.token())
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));
        postJson(donationsUrl(campaign), Map.of("amount", 50_000, "anonymous", true), member.token()).andExpect(status().isCreated());

        verifyEmailInDb(member.email());
        postJson(donationsUrl(campaign), Map.of("amount", 50_000, "anonymous", false), member.token()).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("SELECT donor_email FROM donations d JOIN users u ON u.id = d.user_id WHERE u.email = ? LIMIT 1",
                String.class, member.email())).isEqualTo(member.email());
    }

    @Test
    void create_unsupportedPaymentMethod_isRejected_bankTransferReturnsInstructions() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        var vnpay = guestBody(50_000, false);
        vnpay.put("paymentMethod", "VNPAY_SANDBOX");
        postJson(donationsUrl(campaign), vnpay).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAYMENT_METHOD_NOT_SUPPORTED"));

        var transfer = guestBody(50_000, false);
        transfer.put("paymentMethod", "BANK_TRANSFER");
        postJson(donationsUrl(campaign), transfer).andExpect(status().isCreated())
                .andExpect(jsonPath("$.instructions").value(containsString("50000")));
    }

    // ------------------------------------------------------------------ DN-03/04: webhook

    @Test
    void payment_success_creditsDonationLedgerAndCampaignProgressTogether_andPublishesAnEvent() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();

        JsonNode created = donateAndPay(campaign, 200_000, false);

        String donationId = created.get("donationPublicId").asText();
        assertThat(donationStatus(donationId)).isEqualTo("SUCCESS");
        assertThat(raised(campaign)).isEqualTo(200_000);
        assertThat(donationCount(campaign)).isEqualTo(1);
        assertThat(ledgerSum(campaign)).isEqualTo(200_000);
        assertThat(jdbc.queryForObject("SELECT receipt_no FROM donations WHERE public_id = ?::uuid", String.class, donationId))
                .startsWith("RCT-");
        assertThat(events.stream(DonationEvents.DonationSucceededEvent.class))
                .anyMatch(e -> e.donationPublicId().toString().equals(donationId) && e.amount() == 200_000);
    }

    @Test
    void payment_pendingDonationDoesNotCountTowardsProgress() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        donate(campaign, 300_000, false);

        assertThat(raised(campaign)).isZero();                                  // BR-DN-3
        assertThat(ledgerSum(campaign)).isZero();
    }

    @Test
    void callback_invalidSignature_changesNothing_andIsAudited() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        JsonNode created = donate(campaign, 100_000, false);
        String ref = created.get("transactionRef").asText();

        var forged = callbackParams(ref, "SUCCESS", 100_000);
        forged.put("signature", "0".repeat(64));
        postJson("/api/v1/payments/mock/callback", forged)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_SIGNATURE"));
        var tampered = callbackParams(ref, "SUCCESS", 100_000);
        tampered.put("amount", "1");                                            // đổi số tiền nhưng giữ chữ ký cũ
        postJson("/api/v1/payments/mock/callback", tampered).andExpect(status().isBadRequest());
        var unsigned = callbackParams(ref, "SUCCESS", 100_000);
        unsigned.remove("signature");
        postJson("/api/v1/payments/mock/callback", unsigned).andExpect(status().isBadRequest());

        assertThat(donationStatus(created.get("donationPublicId").asText())).isEqualTo("PENDING");
        assertThat(raised(campaign)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'PAYMENT_CALLBACK_INVALID_SIGNATURE' AND entity_id = ?",
                Integer.class, ref)).isEqualTo(3);
    }

    @Test
    void callback_amountDifferentFromTheDonation_isRejected_donationStaysPending_andFlaggedForAdmin() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        JsonNode created = donate(campaign, 100_000, false);
        String ref = created.get("transactionRef").asText();
        String donationId = created.get("donationPublicId").asText();

        postJson("/api/v1/payments/mock/callback", callbackParams(ref, "SUCCESS", 10_000))     // chữ ký hợp lệ nhưng thiếu tiền
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PAYMENT_AMOUNT_MISMATCH"));

        assertThat(donationStatus(donationId)).isEqualTo("PENDING");
        assertThat(raised(campaign)).isZero();
        assertThat(jdbc.queryForObject("SELECT error_code FROM payment_transactions WHERE transaction_ref = ?", String.class, ref))
                .isEqualTo("AMOUNT_MISMATCH");
        assertThat(auditCount("PAYMENT_AMOUNT_MISMATCH", donationId)).isEqualTo(1);             // dấu vết vẫn lưu dù trả lỗi
    }

    @Test
    void callback_unknownReference_returns404_andFailureReportMarksTheDonationFailed() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        postJson("/api/v1/payments/mock/callback", callbackParams("DNKHONGTONTAI", "SUCCESS", 50_000)).andExpect(status().isNotFound());
        postJson("/api/v1/payments/khong-co-cong/callback", Map.of("ref", "x")).andExpect(status().isBadRequest());

        JsonNode created = donate(campaign, 50_000, false);
        postJson("/api/v1/payments/mock/callback", callbackParams(created.get("transactionRef").asText(), "FAILED", 50_000))
                .andExpect(status().isOk());
        assertThat(donationStatus(created.get("donationPublicId").asText())).isEqualTo("FAILED");
        assertThat(raised(campaign)).isZero();
    }

    @Test
    void callback_sentManyTimes_countsTheMoneyOnlyOnce() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        JsonNode created = donate(campaign, 120_000, false);
        var params = callbackParams(created.get("transactionRef").asText(), "SUCCESS", 120_000);

        postJson("/api/v1/payments/mock/callback", params).andExpect(jsonPath("$.result").value("PROCESSED"));
        postJson("/api/v1/payments/mock/callback", params).andExpect(jsonPath("$.result").value("ALREADY_PROCESSED"));
        postJson("/api/v1/payments/mock/callback", params).andExpect(jsonPath("$.result").value("ALREADY_PROCESSED"));

        assertThat(raised(campaign)).isEqualTo(120_000);
        assertThat(donationCount(campaign)).isEqualTo(1);
        assertThat(ledgerSum(campaign)).isEqualTo(120_000);
    }

    @Test
    void callback_sentConcurrentlyTenTimes_stillCountsTheMoneyOnlyOnce() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        JsonNode created = donate(campaign, 120_000, false);
        var params = callbackParams(created.get("transactionRef").asText(), "SUCCESS", 120_000);

        ExecutorService pool = Executors.newFixedThreadPool(10);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            results.add(pool.submit(() -> {
                start.await();
                return postJson("/api/v1/payments/mock/callback", params).andReturn().getResponse().getStatus();
            }));
        }
        start.countDown();
        for (Future<Integer> result : results) {
            assertThat(result.get()).isEqualTo(200);
        }
        pool.shutdown();

        assertThat(raised(campaign)).isEqualTo(120_000);
        assertThat(ledgerSum(campaign)).isEqualTo(120_000);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ledger_entries WHERE donation_id = (SELECT id FROM donations WHERE public_id = ?::uuid)",
                Integer.class, created.get("donationPublicId").asText())).isEqualTo(1);
    }

    @Test
    void callback_successArrivingAfterTheDonationExpired_isCreditedAndFlaggedNotSilentlyDropped() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        JsonNode created = donate(campaign, 80_000, false);
        String donationId = created.get("donationPublicId").asText();
        jdbc.update("UPDATE donations SET expires_at = now() - interval '1 minute' WHERE public_id = ?::uuid", donationId);
        assertThat(donationService.expirePending(Instant.now())).isGreaterThanOrEqualTo(1);
        assertThat(donationStatus(donationId)).isEqualTo("EXPIRED");

        postJson("/api/v1/payments/mock/callback", callbackParams(created.get("transactionRef").asText(), "SUCCESS", 80_000))
                .andExpect(status().isOk());

        assertThat(donationStatus(donationId)).isEqualTo("SUCCESS");
        assertThat(raised(campaign)).isEqualTo(80_000);
        assertThat(auditCount("LATE_PAYMENT_ACCEPTED", donationId)).isEqualTo(1);
    }

    // ------------------------------------------------------------------ DN-05: hết hạn

    @Test
    void expirePending_marksOnlyDonationsPastTheirDeadline() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        String justBefore = donate(campaign, 50_000, false).get("donationPublicId").asText();
        String justAfter = donate(campaign, 50_000, false).get("donationPublicId").asText();
        String paid = donateAndPay(campaign, 50_000, false).get("donationPublicId").asText();
        jdbc.update("UPDATE donations SET expires_at = now() + interval '1 minute' WHERE public_id = ?::uuid", justBefore);   // 14:59 -> chưa hết
        jdbc.update("UPDATE donations SET expires_at = now() - interval '1 second' WHERE public_id = ?::uuid", justAfter);    // quá hạn

        donationService.expirePending(Instant.now());

        assertThat(donationStatus(justBefore)).isEqualTo("PENDING");
        assertThat(donationStatus(justAfter)).isEqualTo("EXPIRED");
        assertThat(donationStatus(paid)).isEqualTo("SUCCESS");
    }

    // ------------------------------------------------------------------ BR-DN-7: đồng thời

    @Test
    void concurrency_100DonationsPaidAtOnce_totalsStayExact() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        List<String> refs = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            refs.add(donate(campaign, 10_000, i % 2 == 0).get("transactionRef").asText());
        }

        ExecutorService pool = Executors.newFixedThreadPool(20);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (String ref : refs) {
            results.add(pool.submit(() -> {
                start.await();
                return postJson("/api/v1/payments/mock/simulate", Map.of("ref", ref, "success", true))
                        .andReturn().getResponse().getStatus();
            }));
        }
        start.countDown();
        for (Future<Integer> result : results) {
            assertThat(result.get()).isEqualTo(200);
        }
        pool.shutdown();

        assertThat(raised(campaign)).isEqualTo(1_000_000);
        assertThat(donationCount(campaign)).isEqualTo(100);
        assertThat(ledgerSum(campaign)).isEqualTo(raised(campaign));
    }

    @Test
    void ledger_aDonationCanBeBookedOnlyOnce_enforcedByTheDatabase() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        String donationId = donateAndPay(campaign, 50_000, false).get("donationPublicId").asText();

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO ledger_entries (campaign_id, entry_type, amount, donation_id)
                SELECT campaign_id, 'DONATION', amount, id FROM donations WHERE public_id = ?::uuid""", donationId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // ------------------------------------------------------------------ DN-08/09: công khai, riêng tư

    @Test
    void publicList_anonymousDonorsAreHidden_emailsNeverAppear_andPendingOnesAreNotListed() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        donateAndPay(campaign, 500_000, false);
        donateAndPay(campaign, 300_000, true);
        donate(campaign, 999_000, false);                                       // PENDING: không hiện

        getJson(donationsUrl(campaign), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[?(@.amount==500000)].displayName").value("Khách Hảo Tâm"))
                .andExpect(jsonPath("$.content[?(@.amount==300000)].displayName").value("Nhà hảo tâm ẩn danh"))
                .andExpect(content().string(not(containsString("khach@example.com"))))
                .andExpect(content().string(not(containsString("donorEmail"))))
                .andExpect(content().string(not(containsString("userId"))));
    }

    @Test
    void publicList_andTopDonors_areHiddenForCampaignsThatAreNotPublic() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        setCampaignStatus(campaign.publicId(), "DRAFT");

        getJson(donationsUrl(campaign), null).andExpect(status().isNotFound());
        getJson(donationsUrl(campaign) + "/top", null).andExpect(status().isNotFound());
    }

    @Test
    void topDonors_sumPerDonor_skipAnonymousOnes_andOrderByTotal() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        for (long amount : new long[]{100_000, 250_000}) {
            donateAndPay(campaign, amount, false);                              // cùng email -> cùng một người
        }
        donateAndPay(campaign, 900_000, true);

        getJson(donationsUrl(campaign) + "/top?limit=5", null)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Khách Hảo Tâm"))
                .andExpect(jsonPath("$[0].totalAmount").value(350_000))
                .andExpect(jsonPath("$[0].donationCount").value(2));
    }

    // ------------------------------------------------------------------ DN-06/07: của tôi

    @Test
    void myDonations_listOnlyMine_filterByCampaign_andReceiptIsOwnerOnly() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        ActiveCampaign other = newActiveCampaign();
        Account me = newAccount();
        verifyEmailInDb(me.email());
        Account stranger = newAccount();

        String mine = body(postJson(donationsUrl(campaign), Map.of("amount", 60_000), me.token())
                .andExpect(status().isCreated())).get("donationPublicId").asText();
        postJson("/api/v1/payments/mock/simulate", Map.of("ref",
                jdbc.queryForObject("SELECT transaction_ref FROM payment_transactions t JOIN donations d ON d.id = t.donation_id "
                        + "WHERE d.public_id = ?::uuid", String.class, mine), "success", true)).andExpect(status().isOk());
        postJson("/api/v1/campaigns/" + other.publicId() + "/donations", Map.of("amount", 70_000), me.token());

        getJson("/api/v1/donations/me", me.token()).andExpect(jsonPath("$.totalElements").value(2));
        getJson("/api/v1/donations/me?campaignId=" + campaign.publicId(), me.token())
                .andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.content[0].receiptNo").isNotEmpty());
        getJson("/api/v1/donations/me", stranger.token()).andExpect(jsonPath("$.totalElements").value(0));
        getJson("/api/v1/donations/me", null).andExpect(status().isUnauthorized());

        getJson("/api/v1/donations/" + mine + "/receipt", me.token())
                .andExpect(status().isOk()).andExpect(jsonPath("$.amount").value(60_000));
        getJson("/api/v1/donations/" + mine + "/receipt", stranger.token()).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ chuyển khoản, hoàn tiền

    @Test
    void bankTransfer_ownerConfirms_strangerCannot_andConfirmingTwiceCreditsOnce() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        var transfer = guestBody(150_000, false);
        transfer.put("paymentMethod", "BANK_TRANSFER");
        String donationId = body(postJson(donationsUrl(campaign), transfer).andExpect(status().isCreated()))
                .get("donationPublicId").asText();
        String url = "/api/v1/donations/" + donationId + "/confirm-transfer";

        postJson(url, null, newAccount().token()).andExpect(status().isNotFound());
        postJson(url, null, campaign.ownerToken()).andExpect(status().isNoContent());
        postJson(url, null, campaign.ownerToken()).andExpect(status().isNoContent());

        assertThat(donationStatus(donationId)).isEqualTo("SUCCESS");
        assertThat(raised(campaign)).isEqualTo(150_000);
        assertThat(auditCount("TRANSFER_CONFIRMED", donationId)).isEqualTo(1);
    }

    @Test
    void refund_adminReversesTheDonationWithALedgerEntry_onlyOnce_andNeverEditsOldRows() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        String donationId = donateAndPay(campaign, 400_000, false).get("donationPublicId").asText();
        String url = "/api/v1/admin/donations/" + donationId + "/refund";

        postJson(url, Map.of("reason", "Trùng giao dịch"), campaign.ownerToken()).andExpect(status().isForbidden());
        postJson(url, Map.of("reason", " "), adminToken()).andExpect(status().isBadRequest());
        postJson(url, Map.of("reason", "Trùng giao dịch"), adminToken()).andExpect(status().isNoContent());
        postJson(url, Map.of("reason", "Trùng giao dịch"), adminToken()).andExpect(status().isConflict());

        assertThat(donationStatus(donationId)).isEqualTo("REFUNDED");
        assertThat(raised(campaign)).isZero();
        assertThat(donationCount(campaign)).isZero();
        assertThat(ledgerSum(campaign)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ledger_entries WHERE campaign_id = (SELECT id FROM campaigns WHERE public_id = ?::uuid)",
                Integer.class, campaign.publicId())).isEqualTo(2);              // bút toán gốc + bút toán đảo
        assertThat(auditCount("DONATION_REFUNDED", donationId)).isEqualTo(1);
    }

    @Test
    void refund_isRefusedWhenTheMoneyHasAlreadyBeenSpent() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        String donationId = donateAndPay(campaign, 400_000, false).get("donationPublicId").asText();
        jdbc.update("INSERT INTO ledger_entries (campaign_id, entry_type, amount, description) "
                + "SELECT id, 'ADJUSTMENT', -300000, 'đã chi' FROM campaigns WHERE public_id = ?::uuid", campaign.publicId());

        postJson("/api/v1/admin/donations/" + donationId + "/refund", Map.of("reason", "Hoàn"), adminToken())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"));
        assertThat(donationStatus(donationId)).isEqualTo("SUCCESS");
    }
}
