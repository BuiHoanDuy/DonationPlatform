package com.yourname.donation.identity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourname.donation.TestcontainersConfiguration;
import com.yourname.donation.identity.infrastructure.TokenHasher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@RecordApplicationEvents
class AuthFlowIT {

    private static final String PASSWORD = "Passw0rd123";
    private static final String ADMIN_EMAIL = "admin@test.local";
    private static final String ADMIN_PASSWORD = "AdminPass123";

    @Autowired
    MockMvc mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    ObjectMapper json;
    @Autowired
    ApplicationEvents events;

    // ------------------------------------------------------------------ helpers

    private String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@test.local";
    }

    private ResultActions postJson(String url, Object body) throws Exception {
        return mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions register(String email, String password) throws Exception {
        return postJson("/api/v1/auth/register", Map.of("email", email, "password", password, "fullName", "Người Dùng Test"));
    }

    private ResultActions login(String email, String password) throws Exception {
        return postJson("/api/v1/auth/login", Map.of("email", email, "password", password));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    /** Đăng ký rồi đăng nhập, trả về cặp token. */
    private JsonNode registeredAndLoggedIn(String email) throws Exception {
        register(email, PASSWORD).andExpect(status().isCreated());
        return body(login(email, PASSWORD).andExpect(status().isOk()));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return postJson("/api/v1/auth/refresh", Map.of("refreshToken", refreshToken));
    }

    private String bearer(JsonNode tokens) {
        return "Bearer " + tokens.get("accessToken").asText();
    }

    // ------------------------------------------------------------------ đăng ký

    @Test
    void register_validRequest_returns201WithPendingUserAndUserRole() throws Exception {
        String email = uniqueEmail().toUpperCase();   // gửi chữ hoa, phải lưu chữ thường
        register(email, PASSWORD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email.toLowerCase()))
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"))
                .andExpect(jsonPath("$.emailVerified").value(false))
                .andExpect(jsonPath("$.roles[0]").value("USER"))
                .andExpect(jsonPath("$.publicId").isNotEmpty())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void register_storesBcryptHashNotThePlainPassword() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD).andExpect(status().isCreated());

        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class, email);
        assertThat(hash).startsWith("$2").isNotEqualTo(PASSWORD);
    }

    @Test
    void register_duplicateEmailWithDifferentCase_returns409() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD).andExpect(status().isCreated());

        register(email.toUpperCase(), PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abcdef1", "abcdefgh", "12345678"})
    void register_weakPassword_returns400WithFieldError(String weak) throws Exception {
        register(uniqueEmail(), weak)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[*].field", hasItem("password")));
    }

    @Test
    void register_invalidEmailAndBlankName_returns400() throws Exception {
        postJson("/api/v1/auth/register", Map.of("email", "khong-phai-email", "password", PASSWORD, "fullName", "  "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("email", "fullName")));
    }

    @Test
    void register_publishesUserRegisteredEvent() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD).andExpect(status().isCreated());

        assertThat(events.stream(UserRegisteredEvent.class))
                .anyMatch(e -> e.email().equals(email));
    }

    // ------------------------------------------------------------------ đăng nhập

    @Test
    void login_validCredentials_returnsTokens_evenWhileEmailNotVerified_andTokenOpensMe() throws Exception {
        String email = uniqueEmail();
        JsonNode tokens = registeredAndLoggedIn(email);

        assertThat(tokens.get("tokenType").asText()).isEqualTo("Bearer");
        assertThat(tokens.get("expiresIn").asLong()).isEqualTo(900);
        assertThat(tokens.get("refreshToken").asText()).isNotBlank();

        mvc.perform(get("/api/v1/users/me").header("Authorization", bearer(tokens)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void login_wrongPasswordAndUnknownEmail_returnTheSameErrorSoEmailExistenceIsNotLeaked() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD).andExpect(status().isCreated());

        JsonNode wrongPassword = body(login(email, "SaiMatKhau1").andExpect(status().isUnauthorized()));
        JsonNode unknownEmail = body(login(uniqueEmail(), PASSWORD).andExpect(status().isUnauthorized()));

        assertThat(wrongPassword.get("code").asText()).isEqualTo("INVALID_CREDENTIALS");
        assertThat(unknownEmail.get("code").asText()).isEqualTo(wrongPassword.get("code").asText());
        assertThat(unknownEmail.get("message").asText()).isEqualTo(wrongPassword.get("message").asText());
    }

    @Test
    void login_fiveWrongPasswords_locksAccountEvenForTheCorrectPassword_andTheLockIsPersisted() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD).andExpect(status().isCreated());

        for (int i = 0; i < 5; i++) {
            login(email, "SaiMatKhau1").andExpect(status().isUnauthorized());
        }

        login(email, PASSWORD)
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("ACCOUNT_TEMPORARILY_LOCKED"));
        Integer locked = jdbc.queryForObject(
                "SELECT count(*) FROM users WHERE email = ? AND locked_until > now() AND failed_login_count = 5",
                Integer.class, email);
        assertThat(locked).isEqualTo(1);   // đếm lỗi vẫn được lưu dù request trả lỗi
    }

    @Test
    void login_afterTheLockExpired_succeedsAndResetsTheCounter() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD).andExpect(status().isCreated());
        for (int i = 0; i < 5; i++) {
            login(email, "SaiMatKhau1");
        }
        jdbc.update("UPDATE users SET locked_until = now() - interval '1 minute' WHERE email = ?", email);

        login(email, PASSWORD).andExpect(status().isOk());

        Integer count = jdbc.queryForObject("SELECT failed_login_count FROM users WHERE email = ?", Integer.class, email);
        assertThat(count).isZero();
    }

    @Test
    void login_userLockedByAdmin_returns403OnlyWithTheCorrectPassword() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD).andExpect(status().isCreated());
        jdbc.update("UPDATE users SET status = 'LOCKED' WHERE email = ?", email);

        login(email, PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
        login(email, "SaiMatKhau1")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void login_deletedUser_isTreatedAsUnknown() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD).andExpect(status().isCreated());
        jdbc.update("UPDATE users SET status = 'DELETED', deleted_at = now() WHERE email = ?", email);

        login(email, PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    // ------------------------------------------------------------------ refresh / logout

    @Test
    void refresh_rotatesTheToken_andReusingTheOldOneRevokesEveryActiveToken() throws Exception {
        JsonNode first = registeredAndLoggedIn(uniqueEmail());
        String oldRefresh = first.get("refreshToken").asText();

        JsonNode second = body(refresh(oldRefresh).andExpect(status().isOk()));
        String newRefresh = second.get("refreshToken").asText();
        assertThat(newRefresh).isNotEqualTo(oldRefresh);

        refresh(oldRefresh)                                   // dùng lại token cũ = dấu hiệu bị đánh cắp
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
        refresh(newRefresh).andExpect(status().isUnauthorized());   // token mới cũng bị thu hồi
    }

    @Test
    void refresh_expiredToken_isRejected() throws Exception {
        JsonNode tokens = registeredAndLoggedIn(uniqueEmail());
        String raw = tokens.get("refreshToken").asText();
        jdbc.update("UPDATE refresh_tokens SET expires_at = now() - interval '1 minute' WHERE token_hash = ?",
                TokenHasher.sha256Hex(raw));

        refresh(raw).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
    }

    @Test
    void refresh_unknownToken_isRejected() throws Exception {
        refresh("khong-ton-tai").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
    }

    @Test
    void refresh_forUserLockedByAdminAfterLogin_isRejected() throws Exception {
        String email = uniqueEmail();
        JsonNode tokens = registeredAndLoggedIn(email);
        jdbc.update("UPDATE users SET status = 'LOCKED' WHERE email = ?", email);

        refresh(tokens.get("refreshToken").asText()).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshToken_isStoredOnlyAsSha256Hash() throws Exception {
        JsonNode tokens = registeredAndLoggedIn(uniqueEmail());
        String raw = tokens.get("refreshToken").asText();

        Integer plain = jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE token_hash = ?", Integer.class, raw);
        Integer hashed = jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE token_hash = ?", Integer.class,
                TokenHasher.sha256Hex(raw));
        assertThat(plain).isZero();
        assertThat(hashed).isEqualTo(1);
    }

    @Test
    void refresh_sameTokenUsedByTwoRequestsAtOnce_onlyOneSucceeds() throws Exception {
        JsonNode tokens = registeredAndLoggedIn(uniqueEmail());
        String raw = tokens.get("refreshToken").asText();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> call = () -> {
            start.await();
            return refresh(raw).andReturn().getResponse().getStatus();
        };
        Future<Integer> a = pool.submit(call);
        Future<Integer> b = pool.submit(call);
        start.countDown();
        List<Integer> statuses = new ArrayList<>(List.of(a.get(), b.get()));
        pool.shutdown();
        Collections.sort(statuses);

        assertThat(statuses).containsExactly(200, 401);
    }

    @Test
    void logout_revokesTheRefreshToken() throws Exception {
        JsonNode tokens = registeredAndLoggedIn(uniqueEmail());

        mvc.perform(post("/api/v1/auth/logout").header("Authorization", bearer(tokens))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("refreshToken", tokens.get("refreshToken").asText()))))
                .andExpect(status().isNoContent());

        refresh(tokens.get("refreshToken").asText()).andExpect(status().isUnauthorized());
    }

    @Test
    void logout_cannotRevokeAnotherUsersToken() throws Exception {
        JsonNode victim = registeredAndLoggedIn(uniqueEmail());
        JsonNode attacker = registeredAndLoggedIn(uniqueEmail());

        mvc.perform(post("/api/v1/auth/logout").header("Authorization", bearer(attacker))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("refreshToken", victim.get("refreshToken").asText()))))
                .andExpect(status().isNoContent());

        refresh(victim.get("refreshToken").asText()).andExpect(status().isOk());   // token của nạn nhân vẫn dùng được
    }

    // ------------------------------------------------------------------ hồ sơ cá nhân và phân quyền

    @Test
    void me_withoutTokenOrWithTamperedToken_returns401InTheUnifiedErrorFormat() throws Exception {
        mvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.requestId").isNotEmpty());

        JsonNode tokens = registeredAndLoggedIn(uniqueEmail());
        String token = tokens.get("accessToken").asText();
        int signatureStart = token.lastIndexOf('.') + 1;
        char first = token.charAt(signatureStart);
        String tampered = token.substring(0, signatureStart) + (first == 'A' ? 'B' : 'A') + token.substring(signatureStart + 1);

        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + tampered))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void updateMe_changesNameAndPhone_butNotEmailOrRoles() throws Exception {
        String email = uniqueEmail();
        JsonNode tokens = registeredAndLoggedIn(email);

        mvc.perform(put("/api/v1/users/me").header("Authorization", bearer(tokens))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "fullName", "Tên Mới", "phone", "0901234567", "email", "hacker@evil.test",
                                "roles", List.of("ADMIN")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Tên Mới"))
                .andExpect(jsonPath("$.phone").value("0901234567"))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.roles[*]", containsInAnyOrder("USER")));
    }

    @Test
    void updateMe_blankName_returns400() throws Exception {
        JsonNode tokens = registeredAndLoggedIn(uniqueEmail());
        mvc.perform(put("/api/v1/users/me").header("Authorization", bearer(tokens))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("fullName", " "))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("fullName"));
    }

    @Test
    void adminPaths_userRoleGets403_anonymousGets401_adminIsLetThrough() throws Exception {
        JsonNode user = registeredAndLoggedIn(uniqueEmail());
        JsonNode admin = body(login(ADMIN_EMAIL, ADMIN_PASSWORD).andExpect(status().isOk()));

        mvc.perform(get("/api/v1/admin/anything").header("Authorization", bearer(user)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get("/api/v1/admin/anything")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/anything").header("Authorization", bearer(admin)))
                .andExpect(status().isNotFound());   // qua được lớp phân quyền, chỉ là chưa có endpoint
    }

    @Test
    void admin_isCreatedFromConfigurationAtStartup_withUserAndAdminRolesAndVerifiedEmail() throws Exception {
        JsonNode admin = body(login(ADMIN_EMAIL, ADMIN_PASSWORD).andExpect(status().isOk()));

        mvc.perform(get("/api/v1/users/me").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[*]", containsInAnyOrder("USER", "ADMIN")))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.emailVerified").value(true));
    }

    @Test
    void openApi_documentsTheAuthEndpoints() throws Exception {
        MvcResult result = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/api/v1/auth/login"))).andReturn();
        assertThat(result.getResponse().getContentAsString()).contains("/api/v1/users/me");
    }
}
