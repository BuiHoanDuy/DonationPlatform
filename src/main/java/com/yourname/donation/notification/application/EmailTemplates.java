package com.yourname.donation.notification.application;

import java.text.NumberFormat;
import java.util.Locale;

/** Nội dung email (văn bản thuần). Có thể chuyển sang Thymeleaf khi cần giao diện HTML. */
public final class EmailTemplates {

    private EmailTemplates() {
    }

    public record Mail(String subject, String body) {
    }

    public static String vnd(long amount) {
        return NumberFormat.getInstance(Locale.of("vi", "VN")).format(amount) + " VND";
    }

    public static Mail verifyEmail(String link) {
        return new Mail("Xác thực email tài khoản của bạn",
                "Chào bạn,\n\nHãy mở liên kết sau để xác thực email (hiệu lực 24 giờ):\n" + link
                        + "\n\nNếu bạn không đăng ký, hãy bỏ qua email này.");
    }

    public static Mail resetPassword(String instruction) {
        return new Mail("Đặt lại mật khẩu",
                "Chào bạn,\n\nChúng tôi nhận được yêu cầu đặt lại mật khẩu (hiệu lực 30 phút, dùng một lần):\n" + instruction
                        + "\n\nNếu không phải bạn yêu cầu, hãy bỏ qua email này.");
    }

    public static Mail donationReceipt(String donorName, long amount, String campaignTitle, String receiptNo) {
        return new Mail("Biên nhận quyên góp " + receiptNo,
                "Cảm ơn " + donorName + "!\n\nBạn đã quyên góp " + vnd(amount) + " cho chiến dịch \"" + campaignTitle
                        + "\".\nSố biên nhận: " + receiptNo + "\n\nMọi khoản thu chi đều được công khai trên trang chiến dịch.");
    }

    public static Mail simple(String subject, String body) {
        return new Mail(subject, body);
    }
}
