package com.yourname.donation.identity;

import java.util.UUID;

/** Cần gửi email đặt lại mật khẩu. Mang token gốc (chỉ tồn tại trong bộ nhớ, DB chỉ lưu hash). */
public record PasswordResetRequestedEvent(UUID userPublicId, String email, String token) {
}
