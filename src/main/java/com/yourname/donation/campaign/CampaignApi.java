package com.yourname.donation.campaign;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Cửa vào công khai của module Campaign cho các module khác. */
public interface CampaignApi {

    Optional<CampaignInfo> findByPublicId(UUID publicId);

    Optional<CampaignInfo> findById(long campaignId);

    /** Cộng/trừ tiến độ gây quỹ bằng một câu UPDATE nguyên tử ở DB (chịu được nhiều giao dịch đồng thời). */
    void addRaised(long campaignId, long amount, int donationCountDelta);

    void addDisbursed(long campaignId, long amount);

    /** Khóa dòng chiến dịch (SELECT ... FOR UPDATE) đến hết transaction, để các thao tác tiền của cùng một chiến dịch chạy tuần tự. */
    void lockForUpdate(long campaignId);

    /** Admin đình chỉ chiến dịch vi phạm (ACTIVE/PAUSED -> SUSPENDED). */
    void suspend(long campaignId);

    /** Người đang theo dõi chiến dịch (CP-11), dùng để gửi thông báo cập nhật tiến độ. */
    java.util.List<Long> followerUserIds(UUID campaignPublicId);

    /** Báo cáo tổng kết đã nộp: ENDED -> CLOSED (BR-EX-4). */
    void completeFinalReport(long campaignId, Instant now);
}
