package com.yourname.donation.identity;

import java.util.UUID;

/** Phát sau khi đăng ký thành công; module Notification lắng nghe để gửi email xác thực (Task 5). */
public record UserRegisteredEvent(UUID userPublicId, String email) {
}
