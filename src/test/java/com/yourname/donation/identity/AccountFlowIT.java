package com.yourname.donation.identity;

import com.fasterxml.jackson.databind.JsonNode;
import com.yourname.donation.support.ApiTestBase;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** ID-02, 05, 07, 08: xác thực email, quên/đặt lại/đổi mật khẩu, quản trị người dùng. */
class AccountFlowIT extends ApiTestBase {

    private String tokenOf(Class<? extends Record> eventType, String email) {
        return events.stream(eventType)
                .map(e -> {
                    try {
                        var emailAccessor = eventType.getMethod("email");
                        var tokenAccessor = eventType.getMethod("token");
                        return emailAccessor.invoke(e).equals(email) ? (String) tokenAccessor.invoke(e) : null;
                    } catch (ReflectiveOperationException ex) {
                        throw new IllegalStateException(ex);
                    }
                })
                .filter(t -> t != null)
                .reduce((first, second) -> second)
                .orElseThrow(() -> new AssertionError("Không thấy sự kiện " + eventType.getSimpleName() + " cho " + email));
    }

    private String verifyToken(String email) {
        return tokenOf(EmailVerificationRequestedEvent.class, email);
    }

    private String resetToken(String email) {
        return tokenOf(PasswordResetRequestedEvent.class, email);
    }

    // ------------------------------------------------------------------ xác thực email

    @Test
    void verifyEmail_validToken_activatesTheAccount() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD).andExpect(status().isCreated());

        getJson("/api/v1/auth/verify-email?token=" + verifyToken(email), null).andExpect(status().isNoContent());

        JsonNode tokens = body(login(email, PASSWORD).andExpect(status().isOk()));
        getJson("/api/v1/users/me", accessOf(tokens))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.emailVerified").value(true));
    }

    @Test
    void verifyEmail_tokenUsedTwice_isRejectedTheSecondTime() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String token = verifyToken(email);

        getJson("/api/v1/auth/verify-email?token=" + token, null).andExpect(status().isNoContent());
        getJson("/api/v1/auth/verify-email?token=" + token, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    @Test
    void verifyEmail_expiredOrUnknownToken_isRejected() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String token = verifyToken(email);
        jdbc.update("UPDATE verification_tokens SET expires_at = now() - interval '1 minute' "
                + "WHERE user_id = (SELECT id FROM users WHERE email = ?)", email);

        getJson("/api/v1/auth/verify-email?token=" + token, null).andExpect(status().isBadRequest());
        getJson("/api/v1/auth/verify-email?token=khong-ton-tai", null).andExpect(status().isBadRequest());
    }

    @Test
    void verificationToken_isStoredOnlyAsHash_andExpiresIn24Hours() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        String raw = verifyToken(email);

        Integer plain = jdbc.queryForObject("SELECT count(*) FROM verification_tokens WHERE token_hash = ?", Integer.class, raw);
        Integer hours = jdbc.queryForObject(
                "SELECT round(extract(epoch FROM (expires_at - created_at)) / 3600)::int FROM verification_tokens "
                        + "WHERE user_id = (SELECT id FROM users WHERE email = ?)", Integer.class, email);
        assertThat(plain).isZero();
        assertThat(hours).isEqualTo(24);
    }

    // ------------------------------------------------------------------ quên / đặt lại mật khẩu

    @Test
    void forgotPassword_unknownEmailAndKnownEmail_lookTheSameFromOutside() throws Exception {
        String known = uniqueEmail();
        register(known, PASSWORD);

        postJson("/api/v1/auth/forgot-password", Map.of("email", known)).andExpect(status().isAccepted());
        postJson("/api/v1/auth/forgot-password", Map.of("email", uniqueEmail())).andExpect(status().isAccepted());

        assertThat(resetToken(known)).isNotBlank();
    }

    @Test
    void resetPassword_changesPassword_revokesSessions_andTokenWorksOnlyOnce() throws Exception {
        String email = uniqueEmail();
        JsonNode oldSession = registerAndLogin(email);
        postJson("/api/v1/auth/forgot-password", Map.of("email", email)).andExpect(status().isAccepted());
        String token = resetToken(email);

        postJson("/api/v1/auth/reset-password", Map.of("token", token, "newPassword", "MoiMatKhau99"))
                .andExpect(status().isNoContent());

        login(email, PASSWORD).andExpect(status().isUnauthorized());
        login(email, "MoiMatKhau99").andExpect(status().isOk());
        postJson("/api/v1/auth/refresh", Map.of("refreshToken", oldSession.get("refreshToken").asText()))
                .andExpect(status().isUnauthorized());
        postJson("/api/v1/auth/reset-password", Map.of("token", token, "newPassword", "LanHaiMatKhau9"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    @Test
    void resetPassword_expiredToken_andWeakPassword_areRejected() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);
        postJson("/api/v1/auth/forgot-password", Map.of("email", email));
        String token = resetToken(email);

        postJson("/api/v1/auth/reset-password", Map.of("token", token, "newPassword", "yeu"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        jdbc.update("UPDATE verification_tokens SET expires_at = now() - interval '1 minute' "
                + "WHERE type = 'PASSWORD_RESET' AND user_id = (SELECT id FROM users WHERE email = ?)", email);
        postJson("/api/v1/auth/reset-password", Map.of("token", token, "newPassword", "MoiMatKhau99"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    @Test
    void resetPassword_usingAnEmailVerificationToken_isRejected() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD);

        postJson("/api/v1/auth/reset-password", Map.of("token", verifyToken(email), "newPassword", "MoiMatKhau99"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
    }

    // ------------------------------------------------------------------ đổi mật khẩu

    @Test
    void changePassword_withCorrectCurrentPassword_worksAndRevokesAllRefreshTokens() throws Exception {
        String email = uniqueEmail();
        JsonNode tokens = registerAndLogin(email);

        putJson("/api/v1/users/me/password",
                Map.of("currentPassword", PASSWORD, "newPassword", "MoiMatKhau99"), accessOf(tokens))
                .andExpect(status().isNoContent());

        login(email, "MoiMatKhau99").andExpect(status().isOk());
        login(email, PASSWORD).andExpect(status().isUnauthorized());
        postJson("/api/v1/auth/refresh", Map.of("refreshToken", tokens.get("refreshToken").asText()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void changePassword_wrongCurrentPasswordOrWeakNewOne_isRejected() throws Exception {
        JsonNode tokens = registerAndLogin(uniqueEmail());

        putJson("/api/v1/users/me/password",
                Map.of("currentPassword", "SaiMatKhau1", "newPassword", "MoiMatKhau99"), accessOf(tokens))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INCORRECT"));
        putJson("/api/v1/users/me/password",
                Map.of("currentPassword", PASSWORD, "newPassword", "yeu"), accessOf(tokens))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        putJson("/api/v1/users/me/password", Map.of("currentPassword", PASSWORD, "newPassword", "MoiMatKhau99"), null)
                .andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ quản trị người dùng

    @Test
    void adminUsers_listIsForAdminOnly_andSupportsSearchAndPaging() throws Exception {
        String email = uniqueEmail();
        JsonNode user = registerAndLogin(email);

        getJson("/api/v1/admin/users", accessOf(user)).andExpect(status().isForbidden());
        getJson("/api/v1/admin/users", null).andExpect(status().isUnauthorized());

        getJson("/api/v1/admin/users?q=" + email.substring(0, 20) + "&size=5", adminToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].email").value(email))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].passwordHash").doesNotExist());
        getJson("/api/v1/admin/users?size=2", adminToken())
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(1)));
        getJson("/api/v1/admin/users?status=NOT_A_STATUS", adminToken()).andExpect(status().isBadRequest());
    }

    @Test
    void admin_lockingAUser_blocksLoginAndRefresh_unlockingRestoresAccess() throws Exception {
        String email = uniqueEmail();
        JsonNode user = registerAndLogin(email);
        String publicId = body(getJson("/api/v1/users/me", accessOf(user))).get("publicId").asText();

        patchJson("/api/v1/admin/users/" + publicId + "/status", Map.of("status", "LOCKED"), adminToken())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("LOCKED"));

        login(email, PASSWORD).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
        postJson("/api/v1/auth/refresh", Map.of("refreshToken", user.get("refreshToken").asText()))
                .andExpect(status().isUnauthorized());

        patchJson("/api/v1/admin/users/" + publicId + "/status", Map.of("status", "ACTIVE"), adminToken())
                .andExpect(status().isOk());
        login(email, PASSWORD).andExpect(status().isOk());
    }

    @Test
    void admin_cannotLockOwnAccount_orSetDeletedStatus() throws Exception {
        String adminToken = adminToken();
        String adminId = body(getJson("/api/v1/users/me", adminToken)).get("publicId").asText();

        patchJson("/api/v1/admin/users/" + adminId + "/status", Map.of("status", "LOCKED"), adminToken)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CANNOT_MODIFY_SELF"));

        String other = body(getJson("/api/v1/users/me", accessOf(registerAndLogin(uniqueEmail())))).get("publicId").asText();
        patchJson("/api/v1/admin/users/" + other + "/status", Map.of("status", "DELETED"), adminToken)
                .andExpect(status().isBadRequest());
        patchJson("/api/v1/admin/users/00000000-0000-0000-0000-000000000000/status", Map.of("status", "LOCKED"), adminToken)
                .andExpect(status().isNotFound());
    }

    @Test
    void admin_canGrantAndRevokeRoles_butNotRemoveTheBaseUserRoleOrOwnAdminRole() throws Exception {
        JsonNode user = registerAndLogin(uniqueEmail());
        String publicId = body(getJson("/api/v1/users/me", accessOf(user))).get("publicId").asText();
        String adminToken = adminToken();

        postJson("/api/v1/admin/users/" + publicId + "/roles", Map.of("role", "ORGANIZER"), adminToken)
                .andExpect(status().isOk()).andExpect(jsonPath("$.roles[*]").value(org.hamcrest.Matchers.hasItems("USER", "ORGANIZER")));
        deleteJson("/api/v1/admin/users/" + publicId + "/roles/ORGANIZER", adminToken)
                .andExpect(status().isOk()).andExpect(jsonPath("$.roles.length()").value(1));
        deleteJson("/api/v1/admin/users/" + publicId + "/roles/USER", adminToken).andExpect(status().isBadRequest());

        String adminId = body(getJson("/api/v1/users/me", adminToken)).get("publicId").asText();
        deleteJson("/api/v1/admin/users/" + adminId + "/roles/ADMIN", adminToken)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CANNOT_MODIFY_SELF"));
        postJson("/api/v1/admin/users/" + publicId + "/roles", Map.of("role", "KHONG_CO"), adminToken)
                .andExpect(status().isBadRequest());
    }
}
