package com.yourname.donation.identity.infrastructure;

import com.yourname.donation.identity.AuthPrincipal;
import com.yourname.donation.identity.domain.Role;
import com.yourname.donation.identity.RoleName;
import com.yourname.donation.identity.domain.User;
import com.yourname.donation.support.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtProviderTest {

    private static final String SECRET = "unit-test-secret-unit-test-secret-0123456789";
    private static final Duration ACCESS_TTL = Duration.ofMinutes(15);

    private MutableClock clock;
    private JwtProvider provider;
    private User user;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-11-24T10:00:00Z"));
        provider = new JwtProvider(new JwtProperties(SECRET, ACCESS_TTL, Duration.ofDays(7)), clock);
        user = User.register("a@example.com", "hash", "A", null);
        ReflectionTestUtils.setField(user, "id", 42L);
        user.addRole(role(RoleName.USER));
        user.addRole(role(RoleName.ADMIN));
    }

    private Role role(RoleName name) {
        Role role = new Role();
        ReflectionTestUtils.setField(role, "name", name);
        return role;
    }

    @Test
    void generatedToken_parsesBackToThePrincipalWithRoles() {
        String token = provider.generate(user);

        Optional<AuthPrincipal> principal = provider.parse(token);

        assertThat(principal).isPresent();
        assertThat(principal.get().userId()).isEqualTo(42L);
        assertThat(principal.get().publicId()).isEqualTo(user.getPublicId());
        assertThat(principal.get().roles()).containsExactlyInAnyOrder("USER", "ADMIN");
    }

    @Test
    void tokenIsValidJustBeforeExpiryAndRejectedAfter() {
        String token = provider.generate(user);

        clock.advance(ACCESS_TTL.minusSeconds(1));
        assertThat(provider.parse(token)).isPresent();

        clock.advance(Duration.ofSeconds(2));
        assertThat(provider.parse(token)).isEmpty();
    }

    @Test
    void tamperedToken_isRejected() {
        String token = provider.generate(user);
        String tampered = token.substring(0, token.length() - 2) + (token.endsWith("AA") ? "BB" : "AA");
        assertThat(provider.parse(tampered)).isEmpty();
    }

    @Test
    void tokenSignedWithAnotherSecret_isRejected() {
        JwtProvider other = new JwtProvider(
                new JwtProperties("another-secret-another-secret-0123456789ab", ACCESS_TTL, Duration.ofDays(7)), clock);
        assertThat(provider.parse(other.generate(user))).isEmpty();
    }

    @Test
    void garbageNullAndBlank_areRejectedWithoutThrowing() {
        assertThat(provider.parse("not.a.jwt")).isEmpty();
        assertThat(provider.parse("")).isEmpty();
        assertThat(provider.parse(null)).isEmpty();
    }

    @Test
    void secretShorterThan32Bytes_failsFastAtStartup() {
        assertThatThrownBy(() -> new JwtProperties("too-short", ACCESS_TTL, Duration.ofDays(7)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void missingSecret_failsFastAtStartup() {
        assertThatThrownBy(() -> new JwtProperties("", ACCESS_TTL, Duration.ofDays(7)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }
}
