package com.yourname.donation.campaign;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Máy trạng thái chiến dịch (spec §3.3). */
public enum CampaignStatus {
    DRAFT,
    PENDING_REVIEW,
    APPROVED,
    REJECTED,
    ACTIVE,
    PAUSED,
    ENDED,
    CLOSED,
    SUSPENDED;

    private static final Map<CampaignStatus, Set<CampaignStatus>> TRANSITIONS = Map.of(
            DRAFT, EnumSet.of(PENDING_REVIEW),
            PENDING_REVIEW, EnumSet.of(APPROVED, REJECTED, DRAFT),     // DRAFT: Admin yêu cầu chỉnh sửa
            REJECTED, EnumSet.of(DRAFT),                                // sửa và gửi lại
            APPROVED, EnumSet.of(ACTIVE),                               // tới ngày bắt đầu
            ACTIVE, EnumSet.of(PAUSED, ENDED, SUSPENDED),
            PAUSED, EnumSet.of(ACTIVE, ENDED, SUSPENDED),
            ENDED, EnumSet.of(CLOSED),                                  // sau khi hoàn tất báo cáo thu chi
            CLOSED, EnumSet.noneOf(CampaignStatus.class),
            SUSPENDED, EnumSet.of(ACTIVE));                             // Admin gỡ tạm dừng

    public boolean canTransitionTo(CampaignStatus target) {
        return TRANSITIONS.get(this).contains(target);
    }

    /** Người lạ xem được chiến dịch ở các trạng thái này; nháp, chờ duyệt, bị từ chối, bị đình chỉ thì không. */
    public boolean isPubliclyVisible() {
        return this == APPROVED || this == ACTIVE || this == PAUSED || this == ENDED || this == CLOSED;
    }

    /** BR-CP-6: chỉ chiến dịch ACTIVE mới nhận quyên góp và đăng ký tình nguyện viên. */
    public boolean acceptsContributions() {
        return this == ACTIVE;
    }
}
