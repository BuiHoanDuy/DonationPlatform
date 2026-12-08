package com.yourname.donation.identity.application;

import com.yourname.donation.identity.infrastructure.RefreshTokenRepository;
import com.yourname.donation.identity.infrastructure.VerificationTokenRepository;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/** Hằng ngày xóa refresh/verification token đã hết hạn hoặc đã dùng quá 7 ngày. */
@Component
public class TokenCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(TokenCleanupJob.class);

    private final RefreshTokenRepository refreshTokens;
    private final VerificationTokenRepository verificationTokens;
    private final Clock clock;

    public TokenCleanupJob(RefreshTokenRepository refreshTokens, VerificationTokenRepository verificationTokens, Clock clock) {
        this.refreshTokens = refreshTokens;
        this.verificationTokens = verificationTokens;
        this.clock = clock;
    }

    @Scheduled(cron = "0 15 3 * * *")
    @SchedulerLock(name = "token-cleanup", lockAtMostFor = "PT10M")
    public void run() {
        log.info("Dọn token: {} dòng", cleanup(clock.instant().minus(Duration.ofDays(7))));
    }

    @Transactional
    public int cleanup(Instant cutoff) {
        return refreshTokens.deleteStale(cutoff) + verificationTokens.deleteStale(cutoff);
    }
}
