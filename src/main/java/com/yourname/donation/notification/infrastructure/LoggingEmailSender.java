package com.yourname.donation.notification.infrastructure;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Mặc định khi chưa cấu hình SMTP (MAIL_HOST): ghi nội dung email ra log để thử luồng ở dev. */
public class LoggingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

    @Override
    public void send(String to, String subject, String body) {
        log.info("[EMAIL -> {}] {}\n{}", to, subject, body);
    }
}
