package com.yourname.donation.identity.domain;

import java.nio.charset.StandardCharsets;

/**
 * BR-ID-2: tối thiểu 8 ký tự, có cả chữ và số. Giới hạn trên 72 byte vì BCrypt chỉ dùng 72 byte đầu
 * (mật khẩu dài hơn sẽ bị cắt âm thầm, hai mật khẩu khác nhau có thể băm ra cùng kết quả).
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_BYTES = 72;
    public static final String MESSAGE = "Mật khẩu tối thiểu 8 ký tự, gồm cả chữ và số (tối đa 72 byte)";

    private PasswordPolicy() {
    }

    public static boolean isValid(String password) {
        if (password == null
                || password.length() < MIN_LENGTH
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return false;
        }
        boolean hasLetter = password.codePoints().anyMatch(Character::isLetter);
        boolean hasDigit = password.codePoints().anyMatch(Character::isDigit);
        return hasLetter && hasDigit;
    }
}
