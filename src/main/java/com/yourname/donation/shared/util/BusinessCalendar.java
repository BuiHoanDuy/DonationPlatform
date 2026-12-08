package com.yourname.donation.shared.util;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * "Hôm nay" theo giờ Việt Nam, dùng cho ngày bắt đầu/kết thúc chiến dịch. Thời điểm lưu DB vẫn là UTC;
 * chỉ các mốc theo NGÀY (LocalDate) mới cần múi giờ nghiệp vụ.
 */
@Component
public class BusinessCalendar {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final Clock clock;

    public BusinessCalendar(Clock clock) {
        this.clock = clock;
    }

    public LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }
}
