package com.yourname.donation.identity.application;

import com.yourname.donation.identity.IdentityApi;
import com.yourname.donation.identity.RoleName;
import com.yourname.donation.identity.infrastructure.RoleRepository;
import com.yourname.donation.identity.infrastructure.UserRepository;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class IdentityApiService implements IdentityApi {

    private final UserRepository users;
    private final RoleRepository roles;

    public IdentityApiService(UserRepository users, RoleRepository roles) {
        this.users = users;
        this.roles = roles;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserSummary> findUser(long userId) {
        return users.findById(userId).filter(user -> !user.isDeleted())
                .map(user -> new UserSummary(user.getId(), user.getPublicId(), user.getEmail(), user.getFullName(),
                        user.isEmailVerified()));
    }

    @Override
    @Transactional
    public void grantRole(long userId, RoleName role) {
        var user = users.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        user.addRole(roles.findByName(role).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND)));
    }

    @Override
    @Transactional
    public void revokeRole(long userId, RoleName role) {
        users.findById(userId).ifPresent(user -> user.removeRole(role));
    }
}
