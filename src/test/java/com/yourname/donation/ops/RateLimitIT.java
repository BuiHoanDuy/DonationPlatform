package com.yourname.donation.ops;

import com.yourname.donation.TestcontainersConfiguration;
import com.yourname.donation.support.TestSupportConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasToString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Context riêng với giới hạn 3 lần/phút để kiểm chứng việc chặn dò mật khẩu theo IP. */
@SpringBootTest(properties = "app.rate-limit.login-per-minute=3")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, TestSupportConfiguration.class})
class RateLimitIT {

    @Autowired
    MockMvc mvc;

    private int login(String ip, String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                }).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"SaiMatKhau1\"}")).andReturn().getResponse().getStatus();
    }

    @Test
    void login_fourthAttemptWithinAMinuteFromTheSameIp_isTooManyRequests_withRetryAfter() throws Exception {
        for (int i = 0; i < 3; i++) {
            org.assertj.core.api.Assertions.assertThat(login("10.0.0.1", "a@x.com")).isEqualTo(401);
        }

        mvc.perform(post("/api/v1/auth/login").with(request -> {
                    request.setRemoteAddr("10.0.0.1");
                    return request;
                }).contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"a@x.com\",\"password\":\"x\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Retry-After", hasToString(
                        org.hamcrest.Matchers.matchesPattern("\\d+"))));
    }

    @Test
    void limitIsPerIp_andOtherEndpointsAreNotLimited() throws Exception {
        for (int i = 0; i < 3; i++) {
            login("10.0.0.2", "b@x.com");
        }
        org.assertj.core.api.Assertions.assertThat(login("10.0.0.2", "b@x.com")).isEqualTo(429);
        org.assertj.core.api.Assertions.assertThat(login("10.0.0.3", "b@x.com")).isEqualTo(401);          // IP khác không bị ảnh hưởng

        for (int i = 0; i < 10; i++) {
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/categories").with(request -> {
                request.setRemoteAddr("10.0.0.2");
                return request;
            })).andExpect(status().isOk());
        }
        org.assertj.core.api.Assertions.assertThat(greaterThan(0)).isNotNull();
    }
}
