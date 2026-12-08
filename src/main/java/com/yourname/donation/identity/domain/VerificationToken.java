package com.yourname.donation.identity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;

/** Token dùng một lần: xác thực email (24 giờ) hoặc đặt lại mật khẩu (30 phút) — BR-ID-6. Chỉ lưu hash. */
@Entity
@Table(name = "verification_tokens")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class VerificationToken {

    public static final Duration EMAIL_VERIFY_TTL = Duration.ofHours(24);
    public static final Duration PASSWORD_RESET_TTL = Duration.ofMinutes(30);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "token_hash", nullable = false, updatable = false)
    private String tokenHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private TokenType type;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static VerificationToken issue(Long userId, String tokenHash, TokenType type, Instant now) {
        VerificationToken token = new VerificationToken();
        token.userId = userId;
        token.tokenHash = tokenHash;
        token.type = type;
        token.createdAt = now;
        token.expiresAt = now.plus(type == TokenType.EMAIL_VERIFY ? EMAIL_VERIFY_TTL : PASSWORD_RESET_TTL);
        return token;
    }

    public boolean isUsed() {
        return usedAt != null;
    }

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public void markUsed(Instant now) {
        this.usedAt = now;
    }
}
