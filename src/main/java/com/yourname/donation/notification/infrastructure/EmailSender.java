package com.yourname.donation.notification.infrastructure;

/** Gửi email thật ra bên ngoài. Có thể thay bằng cài đặt khác (SES, SendGrid...) mà không đổi phần còn lại. */
public interface EmailSender {

    void send(String to, String subject, String body);
}
