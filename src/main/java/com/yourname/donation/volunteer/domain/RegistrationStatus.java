package com.yourname.donation.volunteer.domain;

import java.util.List;

public enum RegistrationStatus {
    PENDING,
    APPROVED,
    REJECTED,
    CANCELLED,
    ATTENDED,
    ABSENT;

    /** Các trạng thái còn "chiếm" khung giờ của người đăng ký (dùng kiểm tra trùng lịch, BR-VL-2). */
    public static final List<RegistrationStatus> HOLDING_SLOT = List.of(PENDING, APPROVED);
}
