package com.yourname.donation.support;

import com.yourname.donation.notification.infrastructure.EmailSender;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** Cấu hình dùng riêng cho test: thay bộ gửi email thật bằng bộ ghi lại và có thể giả lập lỗi. */
@TestConfiguration(proxyBeanMethods = false)
public class TestSupportConfiguration {

    public static class RecordingEmailSender implements EmailSender {

        public record Sent(String to, String subject, String body) {
        }

        private final List<Sent> sent = new CopyOnWriteArrayList<>();
        private final AtomicInteger failuresLeft = new AtomicInteger();

        @Override
        public void send(String to, String subject, String body) {
            if (failuresLeft.getAndUpdate(n -> n > 0 ? n - 1 : 0) > 0) {
                throw new IllegalStateException("SMTP giả lập: lỗi kết nối");
            }
            sent.add(new Sent(to, subject, body));
        }

        public List<Sent> sent() {
            return sent;
        }

        public void failNext(int times) {
            failuresLeft.set(times);
        }

        public void reset() {
            sent.clear();
            failuresLeft.set(0);
        }
    }

    @Bean
    @Primary
    RecordingEmailSender recordingEmailSender() {
        return new RecordingEmailSender();
    }
}
