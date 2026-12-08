package com.yourname.donation.notification.infrastructure;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * Chọn cách gửi email: có cấu hình SMTP (spring.mail.host) thì gửi thật, không thì chỉ ghi log.
 * Cấu hình trong .env: spring.mail.host=localhost và spring.mail.port=1025 (MailHog).
 */
@Configuration
public class EmailSenderConfig {

    @Bean
    @ConditionalOnExpression("!'${spring.mail.host:}'.isEmpty()")
    EmailSender smtpEmailSender(JavaMailSender mailSender, @Value("${app.mail-from}") String from) {
        return new SmtpEmailSender(mailSender, from);
    }

    @Bean
    @ConditionalOnMissingBean(EmailSender.class)
    EmailSender loggingEmailSender() {
        return new LoggingEmailSender();
    }
}
