package com.yourname.donation.organizer.domain;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Máy trạng thái hồ sơ người tổ chức (spec §3.2). */
public enum OrganizerStatus {
    PENDING,
    APPROVED,
    REJECTED,
    SUSPENDED;

    private static final Map<OrganizerStatus, Set<OrganizerStatus>> TRANSITIONS = Map.of(
            PENDING, EnumSet.of(APPROVED, REJECTED),
            APPROVED, EnumSet.of(SUSPENDED, PENDING),     // PENDING: sửa thông tin quan trọng cần duyệt lại
            SUSPENDED, EnumSet.of(APPROVED),
            REJECTED, EnumSet.of(PENDING));                // nộp lại sau khi bị từ chối (BR-OR-2)

    public boolean canTransitionTo(OrganizerStatus target) {
        return TRANSITIONS.get(this).contains(target);
    }

    /** BR-CP-1: chỉ hồ sơ đã được duyệt mới tạo được chiến dịch. */
    public boolean canCreateCampaigns() {
        return this == APPROVED;
    }
}
