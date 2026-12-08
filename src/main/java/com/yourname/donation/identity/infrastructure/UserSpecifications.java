package com.yourname.donation.identity.infrastructure;

import com.yourname.donation.identity.domain.User;
import com.yourname.donation.identity.domain.UserStatus;
import org.springframework.data.jpa.domain.Specification;

import java.util.Locale;

/** Điều kiện lọc người dùng cho trang quản trị; ghép động theo tham số có mặt (Specification pattern). */
public final class UserSpecifications {

    private UserSpecifications() {
    }

    public static Specification<User> hasStatus(UserStatus status) {
        return (root, query, cb) -> status == null ? null : cb.equal(root.get("status"), status);
    }

    /** Tìm theo email hoặc họ tên, không phân biệt hoa thường; ký tự đặc biệt của LIKE được thoát. */
    public static Specification<User> matchesText(String text) {
        return (root, query, cb) -> {
            if (text == null || text.isBlank()) {
                return null;
            }
            String escaped = text.trim().toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
            String pattern = "%" + escaped + "%";
            return cb.or(
                    cb.like(cb.lower(root.get("email")), pattern, '\\'),
                    cb.like(cb.lower(root.get("fullName")), pattern, '\\'));
        };
    }
}
