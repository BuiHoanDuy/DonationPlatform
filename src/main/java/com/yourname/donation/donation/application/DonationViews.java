package com.yourname.donation.donation.application;

import java.time.Instant;
import java.util.UUID;

/** Dữ liệu trả ra ngoài. Danh sách công khai tuyệt đối không có email, userId hay tên của khoản ẩn danh (BR-DN-6). */
public final class DonationViews {

    private DonationViews() {
    }

    public record PublicDonation(String displayName, long amount, String message, Instant paidAt) {
    }

    public record TopDonor(String name, long totalAmount, long donationCount) {
    }

    public record MyDonation(UUID publicId, UUID campaignPublicId, String campaignTitle, long amount, String status,
                             boolean anonymous, String paymentMethod, Instant createdAt, Instant paidAt, String receiptNo) {
    }

    public record Receipt(String receiptNo, String donorName, String donorEmail, long amount, String campaignTitle,
                          String status, Instant paidAt) {
    }

    public record MockCheckout(String transactionRef, long amount, String status, String simulateEndpoint) {
    }
}
