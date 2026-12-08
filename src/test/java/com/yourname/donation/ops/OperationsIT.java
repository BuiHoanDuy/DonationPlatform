package com.yourname.donation.ops;

import com.yourname.donation.support.ApiTestBase;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Header bảo mật và giám sát (spec §11, §14). */
class OperationsIT extends ApiTestBase {

    @Test
    void apiResponses_carrySecurityHeaders() throws Exception {
        mvc.perform(get("/api/v1/categories").secure(true))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("Strict-Transport-Security", containsString("max-age=31536000")));
    }

    @Test
    void swaggerUi_isNotBrokenByTheApiOnlyContentSecurityPolicy() throws Exception {
        mvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Content-Security-Policy"));
    }

    @Test
    void prometheus_isOnlyForAdminsOrTheScraperToken() throws Exception {
        getJson("/actuator/prometheus", null).andExpect(status().isUnauthorized());
        getJson("/actuator/prometheus", newAccount().token()).andExpect(status().isForbidden());
        mvc.perform(get("/actuator/prometheus").header("Authorization", "Bearer sai-token")).andExpect(status().isUnauthorized());

        getJson("/actuator/prometheus", adminToken()).andExpect(status().isOk());
        mvc.perform(get("/actuator/prometheus").header("Authorization", "Bearer test-metrics-token"))
                .andExpect(status().isOk());
    }

    @Test
    void prometheus_exposesTheBusinessMetrics() throws Exception {
        ActiveCampaign campaign = newActiveCampaign();
        fund(campaign, 70_000);

        mvc.perform(get("/actuator/prometheus").header("Authorization", "Bearer test-metrics-token"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("donation_success_total")))
                .andExpect(content().string(containsString("donation_amount_vnd_total")))
                .andExpect(content().string(containsString("outbox_pending")))
                .andExpect(content().string(containsString("jvm_memory_used_bytes")))
                .andExpect(content().string(containsString("http_server_requests")));
    }

    @Test
    void healthEndpoint_staysPublic_andHidesDetails() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("components"))));
        mvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized());          // chỉ health được công khai
    }

    @Test
    void errorResponses_neverLeakStackTracesOrInternals() throws Exception {
        postJson("/api/v1/auth/login", Map.of("email", "x@y.z")).andExpect(status().isBadRequest())
                .andExpect(content().string(not(containsString("at com.yourname"))))
                .andExpect(content().string(not(containsString("Exception"))));
        getJson("/api/v1/khong-ton-tai", adminToken()).andExpect(status().isNotFound())
                .andExpect(content().string(not(containsString("org.springframework"))));
    }
}
