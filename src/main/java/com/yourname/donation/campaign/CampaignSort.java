package com.yourname.donation.campaign;

/** Cách sắp xếp danh sách công khai (CP-09). Mỗi giá trị ứng với một mệnh đề ORDER BY cố định, không nhận từ người dùng. */
public enum CampaignSort {
    NEWEST("c.created_at DESC, c.id DESC"),
    ENDING_SOON("CASE WHEN c.status = 'ACTIVE' THEN 0 ELSE 1 END, c.end_date ASC, c.id DESC"),
    MOST_RAISED("c.raised_amount DESC, c.id DESC"),
    MOST_SUPPORTERS("c.donation_count DESC, c.id DESC");

    private final String orderBy;

    CampaignSort(String orderBy) {
        this.orderBy = orderBy;
    }

    public String orderBy() {
        return orderBy;
    }
}
