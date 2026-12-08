package com.yourname.donation.identity.infrastructure;

import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.identity.domain.Role;
import com.yourname.donation.identity.domain.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
public class JwtProvider {

    private static final String ISSUER = "donation-platform";
    private static final String CLAIM_USER_ID = "uid";
    private static final String CLAIM_ROLES = "roles";

    private final SecretKey key;
    private final JwtProperties properties;
    private final Clock clock;

    public JwtProvider(JwtProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
        this.key = Keys.hmacShaKeyFor(properties.secret().getBytes(StandardCharsets.UTF_8));
    }

    public String generate(User user) {
        Instant now = clock.instant();
        List<String> roles = user.getRoles().stream().map(Role::getName).map(Enum::name).sorted().toList();
        return Jwts.builder()
                .issuer(ISSUER)
                .subject(user.getPublicId().toString())
                .claim(CLAIM_USER_ID, user.getId())
                .claim(CLAIM_ROLES, roles)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(properties.accessTokenTtl())))
                .signWith(key)
                .compact();
    }

    /** Token sai chữ ký, hết hạn hoặc không đọc được thì trả rỗng (không ném lỗi). */
    public Optional<AuthPrincipal> parse(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .requireIssuer(ISSUER)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            long userId = ((Number) claims.get(CLAIM_USER_ID)).longValue();
            Set<String> roles = ((List<?>) claims.get(CLAIM_ROLES)).stream()
                    .map(String::valueOf)
                    .collect(Collectors.toUnmodifiableSet());
            return Optional.of(new AuthPrincipal(userId, UUID.fromString(claims.getSubject()), roles));
        } catch (JwtException | IllegalArgumentException | ClassCastException | NullPointerException e) {
            return Optional.empty();
        }
    }
}
