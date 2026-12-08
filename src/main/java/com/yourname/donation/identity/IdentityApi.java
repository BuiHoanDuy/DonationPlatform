package com.yourname.donation.identity;

import java.util.Optional;
import java.util.UUID;

/** Cửa vào công khai của module Identity cho các module khác. */
public interface IdentityApi {

    Optional<UserSummary> findUser(long userId);

    void grantRole(long userId, RoleName role);

    void revokeRole(long userId, RoleName role);

    record UserSummary(long id, UUID publicId, String email, String fullName, boolean emailVerified) {
    }
}
