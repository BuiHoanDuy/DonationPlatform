package com.yourname.donation.identity;

import java.util.Set;
import java.util.UUID;

/** Người dùng hiện tại, lấy từ access token. Các module khác dùng qua @AuthenticationPrincipal. */
public record AuthPrincipal(long userId, UUID publicId, Set<String> roles) implements java.security.Principal {

    /** Định danh dùng chung cho các module (ví dụ ghi nhật ký kiểm toán) mà không cần biết kiểu AuthPrincipal. */
    @Override
    public String getName() {
        return String.valueOf(userId);
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }
}
