package com.yourname.donation.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourname.donation.identity.infrastructure.JwtAuthenticationFilter;
import com.yourname.donation.identity.infrastructure.JwtProvider;
import com.yourname.donation.shared.web.RateLimitFilter;
import com.yourname.donation.shared.web.RestSecurityErrorHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.HeaderWriter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

import java.time.Clock;
import java.util.List;

/**
 * Bảo mật stateless bằng JWT. Mỗi module bổ sung các requestMatchers công khai của mình ở đây
 * (ví dụ GET /api/v1/campaigns/** khi làm module Campaign); mặc định mọi thứ khác cần đăng nhập.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private static final String CSP = "default-src 'none'; frame-ancestors 'none'";

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);   // BR-ID-2: cost ≥ 10
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtProvider jwtProvider, RestSecurityErrorHandler errorHandler,
                                            ObjectMapper objectMapper, Clock clock,
                                            @Value("${app.rate-limit.login-per-minute:20}") int loginPerMinute,
                                            @Value("${app.metrics.token:}") String metricsToken) throws Exception {
        HeaderWriter apiCsp = (request, response) -> {
            if (request.getRequestURI().startsWith("/api/")) {          // Swagger UI cần script nên không áp CSP chặt cho /swagger-ui
                response.setHeader("Content-Security-Policy", CSP);
            }
        };
        http
                .csrf(AbstractHttpConfigurer::disable)           // stateless + Bearer header: không dùng cookie nên không cần CSRF
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(h -> h
                        .frameOptions(f -> f.deny())
                        .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(31_536_000))
                        .addHeaderWriter(new ReferrerPolicyHeaderWriter(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        .addHeaderWriter(apiCsp))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(errorHandler))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        // Prometheus: chỉ Admin hoặc bộ thu thập có token riêng (Authorization: Bearer <METRICS_TOKEN>); cũng nên chặn ở Nginx
                        .requestMatchers("/actuator/prometheus").access((authentication, context) -> {
                            boolean tokenOk = !metricsToken.isBlank()
                                    && ("Bearer " + metricsToken).equals(context.getRequest().getHeader("Authorization"));
                            boolean admin = authentication.get().getAuthorities().stream()
                                    .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
                            return new AuthorizationDecision(tokenOk || admin);
                        })
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers("/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/auth/refresh",
                                "/api/v1/auth/verify-email", "/api/v1/auth/forgot-password",
                                "/api/v1/auth/reset-password").permitAll()
                        .requestMatchers("/api/v1/organizers/apply", "/api/v1/organizers/me", "/api/v1/organizers/me/**").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/organizers/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/files/*").permitAll()   // quyền xem do StorageService quyết định
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/campaigns", "/api/v1/campaigns/**", "/api/v1/categories").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/campaigns/*/donations").permitAll()
                        .requestMatchers("/api/v1/payments/**").permitAll()      // webhook: tự xác thực bằng chữ ký
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .addFilterBefore(new RateLimitFilter(loginPerMinute,
                        List.of("/api/v1/auth/login", "/api/v1/auth/forgot-password", "/api/v1/auth/register"), objectMapper, clock),
                        UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new JwtAuthenticationFilter(jwtProvider), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
