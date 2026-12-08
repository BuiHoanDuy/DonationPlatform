package com.yourname.donation.identity.application;

import com.yourname.donation.identity.domain.PasswordPolicy;
import com.yourname.donation.identity.RoleName;
import com.yourname.donation.identity.domain.User;
import com.yourname.donation.identity.infrastructure.RoleRepository;
import com.yourname.donation.identity.infrastructure.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/** Tạo tài khoản Admin khi khởi động nếu chưa có (spec §9.6). Chạy lại nhiều lần an toàn. */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AdminProperties properties;
    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder encoder;
    private final Clock clock;

    public AdminBootstrap(AdminProperties properties, UserRepository users, RoleRepository roles,
                          PasswordEncoder encoder, Clock clock) {
        this.properties = properties;
        this.users = users;
        this.roles = roles;
        this.encoder = encoder;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!properties.isConfigured()) {
            log.warn("ADMIN_EMAIL / ADMIN_PASSWORD chưa được cấu hình: bỏ qua việc tạo tài khoản Admin");
            return;
        }
        if (!PasswordPolicy.isValid(properties.password())) {
            throw new IllegalStateException("ADMIN_PASSWORD không đạt chính sách mật khẩu: " + PasswordPolicy.MESSAGE);
        }
        if (users.existsByEmail(properties.email().trim())) {
            return;
        }
        User admin = User.register(properties.email(), encoder.encode(properties.password()), "Quản trị viên", null);
        admin.markEmailVerified(clock.instant());
        admin.addRole(roles.findByName(RoleName.USER).orElseThrow());
        admin.addRole(roles.findByName(RoleName.ADMIN).orElseThrow());
        users.save(admin);
        log.info("Đã tạo tài khoản Admin ban đầu");
    }
}
