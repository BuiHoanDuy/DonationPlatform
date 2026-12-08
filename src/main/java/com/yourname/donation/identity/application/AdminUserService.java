package com.yourname.donation.identity.application;

import com.yourname.donation.identity.RoleName;
import com.yourname.donation.identity.domain.User;
import com.yourname.donation.identity.domain.UserStatus;
import com.yourname.donation.identity.infrastructure.RefreshTokenRepository;
import com.yourname.donation.identity.infrastructure.RoleRepository;
import com.yourname.donation.identity.infrastructure.UserRepository;
import com.yourname.donation.identity.infrastructure.UserSpecifications;
import com.yourname.donation.shared.audit.AuditLogService;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

/** ID-08: Admin xem danh sách, khóa/mở khóa, gán/gỡ vai trò. */
@Service
public class AdminUserService {

    private final UserRepository users;
    private final RoleRepository roles;
    private final RefreshTokenRepository refreshTokens;
    private final Clock clock;
    private final AuditLogService audit;

    public AdminUserService(UserRepository users, RoleRepository roles, RefreshTokenRepository refreshTokens, Clock clock,
                            AuditLogService audit) {
        this.audit = audit;
        this.users = users;
        this.roles = roles;
        this.refreshTokens = refreshTokens;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<User> list(UserStatus status, String text, Pageable pageable) {
        Specification<User> spec = Specification.where(UserSpecifications.hasStatus(status))
                .and(UserSpecifications.matchesText(text));
        return users.findAll(spec, pageable);
    }

    /** Chỉ cho đặt LOCKED hoặc ACTIVE. Khóa thì thu hồi mọi phiên đăng nhập hiện có. */
    @Transactional
    public User setStatus(UUID targetPublicId, UserStatus status, UUID actorPublicId) {
        if (status != UserStatus.LOCKED && status != UserStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Chỉ được đặt trạng thái LOCKED hoặc ACTIVE");
        }
        User target = find(targetPublicId);
        rejectSelf(target, actorPublicId);
        audit.record(null, status == UserStatus.LOCKED ? "USER_LOCKED" : "USER_UNLOCKED", "USER", targetPublicId.toString(), null,
                java.util.Map.of("status", status.name()));
        if (status == UserStatus.LOCKED) {
            target.lock();
            refreshTokens.revokeAllActiveOfUser(target.getId(), clock.instant());
            return users.findById(target.getId()).orElseThrow();   // bản mới sau khi persistence context bị xóa
        }
        target.unlock();
        return target;
    }

    @Transactional
    public User grantRole(UUID targetPublicId, RoleName role) {
        User target = find(targetPublicId);
        target.addRole(roles.findByName(role).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND)));
        audit.record(null, "ROLE_GRANTED", "USER", targetPublicId.toString(), null, java.util.Map.of("role", role.name()));
        return target;
    }

    @Transactional
    public User revokeRole(UUID targetPublicId, RoleName role, UUID actorPublicId) {
        User target = find(targetPublicId);
        if (role == RoleName.USER) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Không thể gỡ vai trò USER cơ bản");
        }
        if (role == RoleName.ADMIN) {
            rejectSelf(target, actorPublicId);
        }
        target.removeRole(role);
        audit.record(null, "ROLE_REVOKED", "USER", targetPublicId.toString(), null, java.util.Map.of("role", role.name()));
        return target;
    }

    private User find(UUID publicId) {
        return users.findByPublicId(publicId).filter(user -> !user.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private void rejectSelf(User target, UUID actorPublicId) {
        if (target.getPublicId().equals(actorPublicId)) {
            throw new BusinessException(ErrorCode.CANNOT_MODIFY_SELF);
        }
    }
}
