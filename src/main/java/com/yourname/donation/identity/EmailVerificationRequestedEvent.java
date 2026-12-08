package com.yourname.donation.identity;

import java.util.UUID;

/** Cần gửi email xác thực. Mang token gốc (chỉ tồn tại trong bộ nhớ, DB chỉ lưu hash). */
public record EmailVerificationRequestedEvent(UUID userPublicId, String email, String token) {
}
