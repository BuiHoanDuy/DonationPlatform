package com.yourname.donation.identity.application;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Tài khoản Admin ban đầu, lấy từ ADMIN_EMAIL / ADMIN_PASSWORD (không hard-code trong mã nguồn). */
@ConfigurationProperties(prefix = "app.admin")
public record AdminProperties(String email, String password) {

    public boolean isConfigured() {
        return email != null && !email.isBlank() && password != null && !password.isBlank();
    }
}
