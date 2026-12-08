package com.yourname.donation.identity.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** Cấu hình JWT. Thiếu hoặc quá ngắn khóa ký thì ứng dụng không khởi động (fail-fast). */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
        String secret,
        @DefaultValue("15m") Duration accessTokenTtl,      // BR-ID-4
        @DefaultValue("7d") Duration refreshTokenTtl) {

    private static final int MIN_SECRET_BYTES = 32;

    public JwtProperties {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "Thiếu hoặc quá ngắn khóa ký JWT: đặt biến JWT_SECRET (app.jwt.secret) tối thiểu "
                            + MIN_SECRET_BYTES + " ký tự trong .env hoặc biến môi trường");
        }
    }
}
