package com.yourname.donation.shared.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class ClockConfig {

    /** Đồng hồ dùng chung; inject vào service để test điều khiển được thời gian. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
