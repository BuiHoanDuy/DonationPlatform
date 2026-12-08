package com.yourname.donation.identity.application;

import com.yourname.donation.identity.UserRegisteredEvent;
import com.yourname.donation.identity.domain.RefreshToken;
import com.yourname.donation.identity.domain.Role;
import com.yourname.donation.identity.RoleName;
import com.yourname.donation.identity.domain.User;
import com.yourname.donation.identity.domain.UserStatus;
import com.yourname.donation.identity.infrastructure.JwtProperties;
import com.yourname.donation.identity.infrastructure.JwtProvider;
import com.yourname.donation.identity.infrastructure.RefreshTokenRepository;
import com.yourname.donation.identity.infrastructure.RoleRepository;
import com.yourname.donation.identity.infrastructure.TokenHasher;
import com.yourname.donation.identity.infrastructure.UserRepository;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

@Service
public class AuthService {

    private final UserRepository users;
    private final RoleRepository roles;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder encoder;
    private final JwtProvider jwt;
    private final JwtProperties properties;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final AccountService accountService;
    /** Băm giả để đăng nhập với email không tồn tại tốn thời gian tương đương (chống dò email qua thời gian phản hồi). */
    private final String dummyHash;

    public AuthService(UserRepository users, RoleRepository roles, RefreshTokenRepository refreshTokens,
                       PasswordEncoder encoder, JwtProvider jwt, JwtProperties properties, Clock clock,
                       ApplicationEventPublisher events, AccountService accountService) {
        this.accountService = accountService;
        this.users = users;
        this.roles = roles;
        this.refreshTokens = refreshTokens;
        this.encoder = encoder;
        this.jwt = jwt;
        this.properties = properties;
        this.clock = clock;
        this.events = events;
        this.dummyHash = encoder.encode("dummy-password-for-constant-time");
    }

    /** ID-01. Tài khoản mới ở trạng thái PENDING_VERIFICATION với vai trò USER. */
    @Transactional
    public User register(String email, String password, String fullName, String phone) {
        String normalizedEmail = email.trim();
        if (users.existsByEmail(normalizedEmail)) {
            throw new BusinessException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }
        Role userRole = roles.findByName(RoleName.USER)
                .orElseThrow(() -> new IllegalStateException("Thiếu dữ liệu role USER (migration V7)"));
        User user = User.register(normalizedEmail, encoder.encode(password), fullName.trim(), blankToNull(phone));
        user.addRole(userRole);
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {   // hai request đăng ký cùng email cùng lúc
            throw new BusinessException(ErrorCode.EMAIL_ALREADY_EXISTS);
        }
        accountService.issueEmailVerification(user);
        events.publishEvent(new UserRegisteredEvent(user.getPublicId(), user.getEmail()));
        return user;
    }

    /**
     * ID-03. noRollbackFor: lỗi đăng nhập vẫn phải lưu bộ đếm sai/khóa tài khoản,
     * nếu rollback thì kẻ tấn công thử mật khẩu vô hạn mà không bao giờ bị khóa.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public TokenPair login(String email, String password, ClientInfo client) {
        Instant now = clock.instant();
        User user = users.findByEmail(email.trim()).orElse(null);
        if (user == null || user.isDeleted()) {
            encoder.matches(password, dummyHash);
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        if (user.isTemporarilyLocked(now)) {
            throw new BusinessException(ErrorCode.ACCOUNT_TEMPORARILY_LOCKED);
        }
        if (!encoder.matches(password, user.getPasswordHash())) {
            user.recordFailedLogin(now);
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        if (user.getStatus() == UserStatus.LOCKED) {   // chỉ báo cho người biết đúng mật khẩu
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }
        user.recordSuccessfulLogin(now);
        return issueTokens(user, client, now).pair();
    }

    /**
     * ID-04. Mỗi lần refresh sinh token mới và thu hồi token cũ. Dùng lại token đã xoay (dấu hiệu bị đánh cắp)
     * thì thu hồi toàn bộ phiên của người dùng. noRollbackFor để việc thu hồi không bị hoàn tác.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public TokenPair refresh(String rawRefreshToken, ClientInfo client) {
        Instant now = clock.instant();
        RefreshToken token = refreshTokens.findByTokenHashForUpdate(TokenHasher.sha256Hex(rawRefreshToken))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN));

        if (token.isRevoked()) {
            if (token.getReplacedById() != null) {      // token đã được xoay mà vẫn bị dùng lại
                refreshTokens.revokeAllActiveOfUser(token.getUserId(), now);
            }
            throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
        }
        if (token.isExpired(now)) {
            throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
        }
        User user = users.findById(token.getUserId()).orElse(null);
        if (user == null || user.isDeleted() || user.getStatus() == UserStatus.LOCKED) {
            refreshTokens.revokeAllActiveOfUser(token.getUserId(), now);
            throw new BusinessException(ErrorCode.INVALID_REFRESH_TOKEN);
        }

        IssuedTokens issued = issueTokens(user, client, now);
        token.revoke(now);
        token.replacedBy(issued.refreshTokenId());
        return issued.pair();
    }

    /** Đăng xuất: chỉ thu hồi được token của chính mình; token không tồn tại hoặc của người khác thì bỏ qua. */
    @Transactional
    public void logout(long userId, String rawRefreshToken) {
        refreshTokens.findByTokenHashForUpdate(TokenHasher.sha256Hex(rawRefreshToken))
                .filter(token -> token.getUserId().equals(userId))
                .ifPresent(token -> token.revoke(clock.instant()));
    }

    private IssuedTokens issueTokens(User user, ClientInfo client, Instant now) {
        String rawRefreshToken = TokenHasher.generateToken();
        RefreshToken saved = refreshTokens.saveAndFlush(RefreshToken.issue(
                user.getId(), TokenHasher.sha256Hex(rawRefreshToken), now, now.plus(properties.refreshTokenTtl()),
                client.userAgent(), client.ipAddress()));
        TokenPair pair = new TokenPair(jwt.generate(user), rawRefreshToken, properties.accessTokenTtl().toSeconds());
        return new IssuedTokens(pair, saved.getId());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private record IssuedTokens(TokenPair pair, Long refreshTokenId) {
    }
}
