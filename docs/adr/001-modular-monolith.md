# ADR-001: Modular Monolith thay vì Microservices

- Trạng thái: Chấp nhận
- Bối cảnh: Dự án do một người phát triển, cần học nhanh, deploy và debug đơn giản; nghiệp vụ tiền cần transaction nhất quán.
- Quyết định: Một ứng dụng Spring Boot chia module theo nghiệp vụ; module chỉ gọi nhau qua `XxxApi` và sự kiện; ranh giới kiểm chứng bằng ArchUnit.
- Hệ quả: (+) transaction đơn giản (quyên góp + sổ cái + tiến độ trong một transaction), dễ debug/deploy; (−) phải giữ kỷ luật ranh giới
  (ArchUnit bắt vi phạm), mọi module cùng scale.
- Đã xem xét: Microservices — loại vì overhead vận hành (service discovery, tracing, giao dịch phân tán) không đáng với quy mô này.
  Khi cần, có thể tách `notification` hoặc `report` trước vì chỉ phụ thuộc qua sự kiện/đọc.
