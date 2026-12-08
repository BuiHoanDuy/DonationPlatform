package com.yourname.donation.identity.domain;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class UserTest {

    private static final Instant NOW = Instant.parse("2026-11-24T10:00:00Z");

    private User newUser() {
        return User.register("Nguyen.Van.A@Example.COM", "hash", "Nguyễn Văn A", null);
    }

    @Test
    void register_startsPendingVerification_andNormalizesEmailToLowercase() {
        User user = newUser();
        assertThat(user.getStatus()).isEqualTo(UserStatus.PENDING_VERIFICATION);
        assertThat(user.getEmail()).isEqualTo("nguyen.van.a@example.com");
        assertThat(user.getPublicId()).isNotNull();
        assertThat(user.getFailedLoginCount()).isZero();
    }

    @Test
    void fourFailedLogins_doNotLockTheAccount() {
        User user = newUser();
        for (int i = 0; i < 4; i++) {
            user.recordFailedLogin(NOW);
        }
        assertThat(user.getFailedLoginCount()).isEqualTo(4);
        assertThat(user.isTemporarilyLocked(NOW)).isFalse();
    }

    @Test
    void fifthFailedLogin_locksForFifteenMinutes() {
        User user = newUser();
        for (int i = 0; i < 5; i++) {
            user.recordFailedLogin(NOW);
        }
        assertThat(user.isTemporarilyLocked(NOW)).isTrue();
        assertThat(user.getLockedUntil()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
    }

    @Test
    void lockLastsUntilExactlyFifteenMinutesLater() {
        User user = newUser();
        for (int i = 0; i < 5; i++) {
            user.recordFailedLogin(NOW);
        }
        assertThat(user.isTemporarilyLocked(NOW.plus(Duration.ofMinutes(14)).plusSeconds(59))).isTrue();
        assertThat(user.isTemporarilyLocked(NOW.plus(Duration.ofMinutes(15)))).isFalse();
    }

    @Test
    void failedLoginAfterLockExpired_startsAFreshCount() {
        User user = newUser();
        for (int i = 0; i < 5; i++) {
            user.recordFailedLogin(NOW);
        }
        user.recordFailedLogin(NOW.plus(Duration.ofMinutes(16)));
        assertThat(user.getFailedLoginCount()).isEqualTo(1);
        assertThat(user.getLockedUntil()).isNull();
    }

    @Test
    void lockByAdmin_thenUnlock_restoresStatusAccordingToEmailVerification() {
        User unverified = newUser();
        unverified.lock();
        assertThat(unverified.getStatus()).isEqualTo(UserStatus.LOCKED);
        unverified.unlock();
        assertThat(unverified.getStatus()).isEqualTo(UserStatus.PENDING_VERIFICATION);

        User verified = newUser();
        verified.markEmailVerified(NOW);
        verified.lock();
        verified.unlock();
        assertThat(verified.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void markEmailVerified_activatesPendingUserButDoesNotUnlockALockedOne() {
        User pending = newUser();
        pending.markEmailVerified(NOW);
        assertThat(pending.getStatus()).isEqualTo(UserStatus.ACTIVE);

        User locked = newUser();
        locked.lock();
        locked.markEmailVerified(NOW);
        assertThat(locked.getStatus()).isEqualTo(UserStatus.LOCKED);
    }

    @Test
    void changePassword_replacesHashAndClearsLoginLock() {
        User user = newUser();
        for (int i = 0; i < 5; i++) {
            user.recordFailedLogin(NOW);
        }
        user.changePasswordHash("new-hash");
        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
        assertThat(user.isTemporarilyLocked(NOW)).isFalse();
        assertThat(user.getFailedLoginCount()).isZero();
    }

    @Test
    void successfulLogin_resetsCounterAndLock_andRecordsTime() {
        User user = newUser();
        user.recordFailedLogin(NOW);
        user.recordFailedLogin(NOW);
        user.recordSuccessfulLogin(NOW);
        assertThat(user.getFailedLoginCount()).isZero();
        assertThat(user.getLockedUntil()).isNull();
        assertThat(user.getLastLoginAt()).isEqualTo(NOW);
    }
}
