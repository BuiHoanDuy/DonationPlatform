package com.yourname.donation.expense;

/**
 * Sổ cái của chiến dịch: chỉ thêm, không sửa/xóa (DB cũng chặn bằng trigger). Số dư = tổng mọi bút toán.
 * Gọi trong cùng transaction với nghiệp vụ tạo ra bút toán.
 */
public interface LedgerApi {

    /**
     * @param signedAmount dương = thu, âm = chi/hoàn; dấu phải khớp loại bút toán (DB kiểm tra lại)
     */
    void record(long campaignId, LedgerEntryType type, long signedAmount, Long donationId, Long expenseId,
                String description, Long createdBy);

    long balance(long campaignId);

    long totalIn(long campaignId);

    long totalOut(long campaignId);

    /** Tiền đã thu ròng (quyên góp - hoàn tiền ± điều chỉnh), chưa trừ khoản chi: cơ sở để tính phần được giải ngân. */
    long netRaised(long campaignId);
}
