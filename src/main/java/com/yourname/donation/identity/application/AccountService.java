package com.yourname.donation.identity.application;

import com.yourname.donation.identity.EmailVerificationRequestedEvent;
import com.yourname.donation.identity.PasswordResetRequestedEvent;
import com.yourname.donation.identity.domain.TokenType;
import com.yourname.donation.identity.domain.User;
import com.yourname.donation.identity.domain.VerificationToken;
import com.yourname.donation.identity.infrastructure.RefreshTokenRepository;
import com.yourname.donation.identity.infrastructure.TokenHasher;
import com.yourname.donation.identity.infrastructure.UserRepository;
import com.yourname.donation.identity.infrastructure.VerificationTokenRepository;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/** ID-02 xác thực email, ID-05 quên/đặt lại mật khẩu, ID-07 đổi mật khẩu. */
@Service
public class AccountService {

    private final UserRepository users;
    private final VerificationTokenRepository tokens;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder encoder;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    public AccountService(UserRepository users, VerificationTokenRepository tokens,
                          RefreshTokenRepository refreshTokens, PasswordEncoder encoder, Clock clock,
                          ApplicationEventPublisher events) {
        this.users = users;
        this.tokens = tokens;
        this.refreshTokens = refreshTokens;
        this.encoder = encoder;
        this.clock = clock;
        this.events = events;
    }

    /** Gọi trong transaction đăng ký: tạo token xác thực và phát sự kiện để gửi email. */
    @Transactional
    public void issueEmailVerification(User user) {
        String raw = issueToken(user, TokenType.EMAIL_VERIFY);
        events.publishEvent(new EmailVerificationRequestedEvent(user.getPublicId(), user.getEmail(), raw));
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public void verifyEmail(String rawToken) {
        Instant now = clock.instant();
        VerificationToken token = consume(rawToken, TokenType.EMAIL_VERIFY, now);
        users.findById(token.getUserId())
                .filter(user -> !user.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_TOKEN))
                .markEmailVerified(now);
    }

    /** Luôn trả về thành công dù email có tồn tại hay không, để không lộ email nào đã đăng ký. */
    @Transactional
    public void requestPasswordReset(String email) {
        users.findByEmail(email.trim()).filter(user -> !user.isDeleted()).ifPresent(user -> {
            String raw = issueToken(user, TokenType.PASSWORD_RESET);
            events.publishEvent(new PasswordResetRequestedEvent(user.getPublicId(), user.getEmail(), raw));
        });
    }

    /** Đặt lại mật khẩu xong thì mọi phiên đăng nhập cũ bị thu hồi. */
    @Transactional(noRollbackFor = BusinessException.class)
    public void resetPassword(String rawToken, String newPassword) {
        Instant now = clock.instant();
        VerificationToken token = consume(rawToken, TokenType.PASSWORD_RESET, now);
        User user = users.findById(token.getUserId()).filter(u -> !u.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_TOKEN));
        user.changePasswordHash(encoder.encode(newPassword));
        refreshTokens.revokeAllActiveOfUser(user.getId(), now);
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public void changePassword(long userId, String currentPassword, String newPassword) {
        User user = users.findById(userId).filter(u -> !u.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (!encoder.matches(currentPassword, user.getPasswordHash())) {
            throw new BusinessException(ErrorCode.CURRENT_PASSWORD_INCORRECT);
        }
        user.changePasswordHash(encoder.encode(newPassword));
        refreshTokens.revokeAllActiveOfUser(user.getId(), clock.instant());
    }

    private String issueToken(User user, TokenType type) {
        String raw = TokenHasher.generateToken();
        tokens.save(VerificationToken.issue(user.getId(), TokenHasher.sha256Hex(raw), type, clock.instant()));
        return raw;
    }

    /** Kiểm tra token đúng loại, chưa dùng, chưa hết hạn rồi đánh dấu đã dùng (dưới khóa dòng). */
    private VerificationToken consume(String rawToken, TokenType expectedType, Instant now) {
        VerificationToken token = tokens.findByTokenHashForUpdate(TokenHasher.sha256Hex(rawToken))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_TOKEN));
        if (token.getType() != expectedType || token.isUsed() || token.isExpired(now)) {
            throw new BusinessException(ErrorCode.INVALID_TOKEN);
        }
        token.markUsed(now);
        return token;
    }
}
