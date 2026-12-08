package com.yourname.donation;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import java.util.TimeZone;

// Loại UserDetailsServiceAutoConfiguration: tự quản lý xác thực bằng JWT, không cần user/mật khẩu mặc định của Spring
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class DonationApplication {

    public static void main(String[] args) {
        // Mọi thời điểm lưu ở UTC (spec §9.1). Cũng tránh lỗi PostgreSQL từ chối tên múi giờ cũ
        // của JVM như "Asia/Saigon" ("invalid value for parameter TimeZone").
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(DonationApplication.class, args);
    }
}
