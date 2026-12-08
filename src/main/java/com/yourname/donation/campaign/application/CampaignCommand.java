package com.yourname.donation.campaign.application;

import com.yourname.donation.campaign.CampaignType;

import java.time.LocalDate;
import java.util.UUID;

/** Dữ liệu tạo/sửa chiến dịch từ API (chưa làm sạch HTML, ảnh bìa tính theo publicId của tệp). */
public record CampaignCommand(String title, String shortDescription, String description, Long categoryId,
                              CampaignType type, UUID coverFileId, String province, String address, Long goalAmount,
                              String beneficiaryInfo, LocalDate startDate, LocalDate endDate) {
}
