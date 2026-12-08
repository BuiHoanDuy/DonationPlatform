package com.yourname.donation.notification;

import com.fasterxml.jackson.databind.JsonNode;
import com.yourname.donation.expense.application.LedgerReconciliationJob;
import com.yourname.donation.identity.application.TokenCleanupJob;
import com.yourname.donation.notification.application.EmailTemplates;
import com.yourname.donation.notification.application.NotificationService;
import com.yourname.donation.notification.application.OutboxPublisher;
import com.yourname.donation.support.ApiTestBase;
import com.yourname.donation.support.TestSupportConfiguration.RecordingEmailSender;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NotificationFlowIT extends ApiTestBase {

    @Autowired
    OutboxPublisher publisher;
    @Autowired
    NotificationService notificationService;
    @Autowired
    RecordingEmailSender emailSender;
    @Autowired
    PlatformTransactionManager transactionManager;
    @Autowired
    LockProvider lockProvider;
    @Autowired
    LedgerReconciliationJob reconciliation;
    @Autowired
    TokenCleanupJob tokenCleanup;

    @BeforeEach
    void cleanOutbox() {
        emailSender.reset();
        for (int i = 0; i < 200 && publisher.processBatch(Instant.now().plus(Duration.ofDays(1))) > 0; i++) {
            // gửi hết các tin tồn từ test khác để mỗi test bắt đầu từ hàng đợi trống
        }
        emailSender.reset();
    }

    private List<RecordingEmailSender.Sent> emailsTo(String address) {
        return emailSender.sent().stream().filter(s -> s.to().equals(address)).toList();
    }

    private void drain() {
        for (int i = 0; i < 50 && publisher.processBatch(Instant.now()) > 0; i++) {
            // lặp đến khi hết tin đến hạn
        }
    }

    private Map<String, Object> outboxRowFor(String email) {
        return jdbc.queryForMap("SELECT id, status, retry_count, next_retry_at FROM outbox_events "
                + "WHERE payload->>'to' = ? ORDER BY id DESC LIMIT 1", email);
    }

    // ------------------------------------------------------------------ Outbox

    @Test
    void register_putsTheVerificationEmailInTheOutbox_andThePublisherDeliversIt() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD).andExpect(status().isCreated());

        assertThat(outboxRowFor(email).get("status")).isEqualTo("PENDING");     // đã ghi cùng transaction đăng ký
        assertThat(emailsTo(email)).isEmpty();
        drain();

        assertThat(outboxRowFor(email).get("status")).isEqualTo("SENT");
        assertThat(emailsTo(email)).hasSize(1);
        assertThat(emailsTo(email).get(0).subject()).contains("Xác thực email");
        assertThat(emailsTo(email).get(0).body()).contains("https://web.test/verify-email?token=");
        assertThat(emailsTo(email).get(0).body()).doesNotContain("/api/");
    }

    @Test
    void forgotPassword_emailLinksToTheWebResetPage() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD).andExpect(status().isCreated());
        drain();
        postJson("/api/v1/auth/forgot-password", Map.of("email", email)).andExpect(status().isAccepted());
        drain();

        assertThat(emailsTo(email)).hasSize(2);
        String body = emailsTo(email).get(1).body();
        assertThat(body).contains("https://web.test/reset-password?token=");
        assertThat(body).doesNotContain("POST").doesNotContain("/api/");
    }

    @Test
    void publisher_retriesWithBackoffAfterAFailure_thenDeliversOnceTheServiceRecovers() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        Instant now = Instant.now();

        emailSender.failNext(1);
        publisher.processBatch(now);
        Map<String, Object> afterFailure = outboxRowFor(email);
        assertThat(afterFailure.get("status")).isEqualTo("PENDING");
        assertThat(afterFailure.get("retry_count")).isEqualTo(1);
        assertThat(emailsTo(email)).isEmpty();

        assertThat(publisher.processBatch(now.plusSeconds(5))).isZero();            // chưa tới hạn thử lại (30 giây)
        assertThat(emailsTo(email)).isEmpty();
        publisher.processBatch(now.plus(Duration.ofMinutes(5)));
        assertThat(emailsTo(email)).hasSize(1);
        assertThat(outboxRowFor(email).get("status")).isEqualTo("SENT");
    }

    @Test
    void publisher_givesUpAfterFiveFailures_andNeverSendsItLater() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        emailSender.failNext(1000);

        Instant time = Instant.now();
        for (int attempt = 0; attempt < 5; attempt++) {
            time = time.plus(Duration.ofHours(2));
            publisher.processBatch(time);
        }
        assertThat(outboxRowFor(email).get("status")).isEqualTo("FAILED");
        assertThat(outboxRowFor(email).get("retry_count")).isEqualTo(5);

        emailSender.failNext(0);
        publisher.processBatch(time.plus(Duration.ofDays(1)));
        assertThat(emailsTo(email)).isEmpty();
    }

    @Test
    void outbox_isRolledBackTogetherWithTheBusinessTransaction() {
        Integer before = jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            notificationService.email(null, NotificationService.EmailKind.ALWAYS, "ghost@test.local",
                    EmailTemplates.simple("x", "y"), "TEST", "1");
            throw new IllegalStateException("nghiệp vụ lỗi sau khi xếp email");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class)).isEqualTo(before);
    }

    @Test
    void outbox_cannotBeWrittenOutsideATransaction() {
        assertThatThrownBy(() -> notificationService.email(null, NotificationService.EmailKind.ALWAYS, "x@test.local",
                EmailTemplates.simple("x", "y"), "TEST", "1"))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
    }

    @Test
    void purge_removesOnlyOldSentEvents() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        drain();
        jdbc.update("UPDATE outbox_events SET sent_at = now() - interval '8 days' WHERE payload->>'to' = ?", email);

        int removed = publisher.purgeSent(Duration.ofDays(7));

        assertThat(removed).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE payload->>'to' = ?", Integer.class, email)).isZero();
    }

    // ------------------------------------------------------------------ biên nhận và thông báo in-app

    @Test
    void donation_sendsTheReceiptEmailAndNotifiesTheOrganizerAndTheMemberDonor() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        Account donor = newAccount();
        verifyEmailInDb(donor.email());
        JsonNode created = body(postJson("/api/v1/campaigns/" + campaign.publicId() + "/donations",
                Map.of("amount", 150_000), donor.token()).andExpect(status().isCreated()));
        postJson("/api/v1/payments/mock/simulate", Map.of("ref", created.get("transactionRef").asText(), "success", true));
        drain();

        assertThat(emailsTo(donor.email())).anyMatch(m -> m.subject().startsWith("Biên nhận quyên góp RCT-"));
        getJson("/api/v1/notifications", campaign.ownerToken())
                .andExpect(jsonPath("$.content[?(@.type=='DONATION_RECEIVED')].title").value("Có người quyên góp mới"));
        getJson("/api/v1/notifications", donor.token())
                .andExpect(jsonPath("$.content[?(@.type=='DONATION_SUCCESS')].title").value("Quyên góp thành công"));
    }

    @Test
    void donation_guestsAlwaysGetAReceipt_membersCanTurnItOff() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        Account member = newAccount();
        verifyEmailInDb(member.email());
        putJson("/api/v1/notifications/preferences", Map.of("emailCampaignUpdates", true, "emailVolunteerReminders", true,
                "emailDonationReceipts", false, "emailMarketing", false), member.token())
                .andExpect(status().isOk()).andExpect(jsonPath("$.emailDonationReceipts").value(false));

        JsonNode memberDonation = body(postJson("/api/v1/campaigns/" + campaign.publicId() + "/donations",
                Map.of("amount", 20_000), member.token()).andExpect(status().isCreated()));
        String guestEmail = "khach-" + System.nanoTime() + "@example.com";
        JsonNode guestDonation = body(postJson("/api/v1/campaigns/" + campaign.publicId() + "/donations",
                Map.of("amount", 20_000, "donorName", "Khách", "donorEmail", guestEmail)).andExpect(status().isCreated()));
        for (JsonNode donation : List.of(memberDonation, guestDonation)) {
            postJson("/api/v1/payments/mock/simulate", Map.of("ref", donation.get("transactionRef").asText(), "success", true));
        }
        drain();

        assertThat(emailsTo(member.email())).noneMatch(m -> m.subject().startsWith("Biên nhận"));
        assertThat(emailsTo(guestEmail)).anyMatch(m -> m.subject().startsWith("Biên nhận"));
    }

    @Test
    void campaignApproval_notifiesTheOrganizerInAppAndByEmail() throws Exception {
        OrganizerAccount owner = newApprovedOrganizer();
        CampaignRef ref = createCampaign(owner.token(), campaignBody("Thông báo duyệt " + System.nanoTime()));
        postJson("/api/v1/campaigns/" + ref.publicId() + "/submit", null, owner.token());
        postJson("/api/v1/admin/campaigns/" + ref.publicId() + "/approve", null, adminToken());
        drain();

        getJson("/api/v1/notifications", owner.token())
                .andExpect(jsonPath("$.content[?(@.type=='CAMPAIGN_APPROVED')]").isNotEmpty());
        assertThat(emailsTo(owner.account().email())).anyMatch(m -> m.subject().contains("đã được duyệt"));
    }

    @Test
    void progressUpdate_notifiesFollowersInApp() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        Account follower = newAccount();
        postJson("/api/v1/campaigns/" + campaign.publicId() + "/follow", null, follower.token()).andExpect(status().isNoContent());

        postJson("/api/v1/campaigns/" + campaign.publicId() + "/updates",
                Map.of("title", "Đã khởi công", "content", "Hôm nay khởi công"), campaign.ownerToken()).andExpect(status().isCreated());

        getJson("/api/v1/notifications", follower.token())
                .andExpect(jsonPath("$.content[?(@.type=='CAMPAIGN_UPDATE')].content").value("Đã khởi công"));
    }

    @Test
    void notificationsApi_countsUnread_marksOneOrAllRead_andIsolatesUsers() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        Account follower = newAccount();
        Account other = newAccount();
        postJson("/api/v1/campaigns/" + campaign.publicId() + "/follow", null, follower.token());
        for (String title : List.of("Một", "Hai")) {
            postJson("/api/v1/campaigns/" + campaign.publicId() + "/updates", Map.of("title", title, "content", "x"), campaign.ownerToken());
        }

        getJson("/api/v1/notifications/unread-count", follower.token()).andExpect(jsonPath("$.count").value(2));
        long firstId = body(getJson("/api/v1/notifications", follower.token())).get("content").get(0).get("id").asLong();

        patchJson("/api/v1/notifications/" + firstId + "/read", null, other.token()).andExpect(status().isNotFound());   // của người khác
        patchJson("/api/v1/notifications/" + firstId + "/read", null, follower.token()).andExpect(status().isNoContent());
        getJson("/api/v1/notifications/unread-count", follower.token()).andExpect(jsonPath("$.count").value(1));
        patchJson("/api/v1/notifications/read-all", null, follower.token()).andExpect(jsonPath("$.updated").value(1));
        getJson("/api/v1/notifications/unread-count", follower.token()).andExpect(jsonPath("$.count").value(0));
        getJson("/api/v1/notifications/unread-count", other.token()).andExpect(jsonPath("$.count").value(0));
        getJson("/api/v1/notifications", null).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ job định kỳ, khóa phân tán, cache

    @Test
    void shedLock_onlyOneHolderOfTheSameLockAtATime() {
        LockConfiguration config = new LockConfiguration(Instant.now(), "test-lock-" + System.nanoTime(),
                Duration.ofMinutes(1), Duration.ZERO);

        Optional<SimpleLock> first = lockProvider.lock(config);
        Optional<SimpleLock> second = lockProvider.lock(config);

        assertThat(first).isPresent();
        assertThat(second).isEmpty();                                   // instance thứ hai không được chạy trùng job
        first.get().unlock();
        assertThat(lockProvider.lock(config)).isPresent();
    }

    @Test
    void reconciliation_detectsACampaignWhoseCounterDisagreesWithTheLedger() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        fund(campaign, 100_000);
        assertThat(reconciliation.reconcile()).noneMatch(m -> m.campaignPublicId().equals(campaign.publicId()));

        jdbc.update("UPDATE campaigns SET raised_amount = raised_amount + 1 WHERE public_id = ?::uuid", campaign.publicId());

        assertThat(reconciliation.reconcile()).anyMatch(m -> m.campaignPublicId().equals(campaign.publicId())
                && m.raisedAmount() == 100_001 && m.ledgerAmount() == 100_000);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'LEDGER_MISMATCH' AND entity_id = ?",
                Integer.class, campaign.publicId())).isEqualTo(1);
        jdbc.update("UPDATE campaigns SET raised_amount = 100000 WHERE public_id = ?::uuid", campaign.publicId());
    }

    @Test
    void tokenCleanup_removesExpiredTokensButKeepsValidOnes() throws Exception {
        String email = uniqueEmail();
        JsonNode session = registerAndLogin(email);
        jdbc.update("UPDATE verification_tokens SET expires_at = now() - interval '30 days' WHERE user_id = (SELECT id FROM users WHERE email = ?)", email);
        jdbc.update("UPDATE refresh_tokens SET expires_at = now() - interval '30 days' WHERE user_id = (SELECT id FROM users WHERE email = ?)", email);
        String other = uniqueEmail();
        registerAndLogin(other);

        int removed = tokenCleanup.cleanup(Instant.now().minus(Duration.ofDays(7)));

        assertThat(removed).isGreaterThanOrEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE user_id = (SELECT id FROM users WHERE email = ?)",
                Integer.class, email)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE user_id = (SELECT id FROM users WHERE email = ?)",
                Integer.class, other)).isEqualTo(1);
        assertThat(session.get("accessToken").asText()).isNotBlank();
    }

    @Test
    void categoriesAreCached_andTheCacheIsEvictedWhenAnAdminChangesThem() throws Exception {
        getJson("/api/v1/categories", null).andExpect(status().isOk());
        jdbc.update("UPDATE categories SET name = 'Y tế (đổi ngầm)' WHERE slug = 'y-te'");

        try {
            getJson("/api/v1/categories", null).andExpect(jsonPath("$[?(@.slug=='y-te')].name").value("Y tế"));       // vẫn là bản cache

            postJson("/api/v1/admin/categories", Map.of("name", "Danh mục xóa cache " + System.nanoTime(), "sortOrder", 50), adminToken())
                    .andExpect(status().isCreated());
            getJson("/api/v1/categories", null).andExpect(jsonPath("$[?(@.slug=='y-te')].name").value("Y tế (đổi ngầm)"));   // đã nạp lại
        } finally {
            jdbc.update("UPDATE categories SET name = 'Y tế' WHERE slug = 'y-te'");
        }
    }
}
