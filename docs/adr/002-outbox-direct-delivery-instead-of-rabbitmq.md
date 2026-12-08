# ADR-002: Outbox gửi trực tiếp, hoãn RabbitMQ/Redis/MinIO

- Trạng thái: Chấp nhận (tạm thời — xem "Khi nào đổi")
- Bối cảnh: Thiết kế gốc dùng RabbitMQ (hàng đợi email), Redis (cache, giới hạn tần suất), MinIO (lưu tệp). Mục tiêu giai đoạn này là hệ thống chạy được
  ngay trên một máy bằng `docker compose` với ít thành phần nhất mà vẫn giữ các bảo đảm quan trọng.
- Quyết định:
  - **Outbox** vẫn ghi cùng transaction với nghiệp vụ; `OutboxPublisher` gửi trực tiếp qua `EmailSender` (SMTP hoặc log), có thử lại và `FAILED`.
    Bảo đảm giữ nguyên: không mất tin khi hệ thống lỗi giữa chừng; giao ít nhất một lần (có thể gửi trùng nếu crash giữa lúc gửi và lúc đánh dấu).
  - **Cache** dùng Caffeine (Spring Cache), TTL 5 phút, evict khi dữ liệu đổi. Chỉ đúng trong một instance.
  - **Giới hạn tần suất** trong bộ nhớ theo IP (kết hợp khóa tạm tài khoản ở DB, vốn đúng cho nhiều instance).
  - **Lưu tệp** dùng `LocalFileStorage` sau interface `FileStorage`.
  - **ShedLock** đã dùng (bảng `shedlock`) nên job chỉ chạy một nơi khi nhiều instance.
- Hệ quả: (+) ít thành phần vận hành, test nhanh; (−) khi chạy nhiều instance, cache/giới hạn tần suất không chia sẻ, tệp cần volume chung.
- Khi nào đổi: chạy ≥ 2 instance, hoặc email/nhắc lịch lên tải đáng kể → thêm `OutboxTransport` đẩy sang RabbitMQ (consumer idempotent theo `outbox_events.id`,
  DLQ cho tin lỗi), chuyển cache/bộ đếm sang Redis (Bucket4j), cài `S3FileStorage` cho MinIO.
