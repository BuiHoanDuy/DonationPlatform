# Kiến trúc

## Tổng thể

```mermaid
flowchart LR
    Client --> Nginx --> App[Spring Boot app]
    App --> PG[(PostgreSQL 16)]
    App --> FS[(Tệp tải lên)]
    App -. SMTP .-> Mail
    Prometheus -->|/actuator/prometheus + token| App
```

Một ứng dụng duy nhất, stateless (trừ cache/bộ đếm trong bộ nhớ và thư mục tệp), mở rộng ngang được khi chuyển các phần đó sang Redis/S3.

## Ranh giới module

Mỗi module: `api` (controller, DTO) → `application` (service, transaction) → `domain` (entity, quy tắc) → `infrastructure` (repository).
Quy tắc được ArchUnit kiểm chứng mỗi lần build:

- Controller không gọi Repository.
- `domain` không phụ thuộc `api`/`application`/`infrastructure`.
- Module không import gói nội bộ của module khác; chỉ dùng **gói gốc** của module đó (interface `XxxApi`, `XxxEvents`, enum/record công khai).
- Không có vòng phụ thuộc giữa các module.
- `admin` và `report` là mô hình **đọc** (CQRS nhẹ): truy vấn SQL chỉ đọc trên nhiều bảng.

```mermaid
flowchart TD
    identity --- shared
    organizer --> identity & storage
    campaign --> organizer & identity & storage
    donation --> campaign & identity & expense
    expense --> campaign & storage
    volunteer --> campaign & identity
    interaction --> campaign & identity
    notification --> campaign & donation & expense & organizer & volunteer & identity
    admin --> campaign & organizer
    report --> campaign
```

## Luồng quyên góp (một transaction)

```mermaid
sequenceDiagram
    participant D as Người quyên góp
    participant API
    participant G as Cổng thanh toán
    participant DB
    D->>API: POST /campaigns/{id}/donations
    API->>DB: donation PENDING + payment_transaction (ref duy nhất)
    API-->>D: paymentUrl
    D->>G: thanh toán
    G->>API: webhook (HMAC)
    API->>DB: khóa dòng giao dịch (FOR UPDATE)
    Note over API,DB: Một transaction: donation SUCCESS + ledger +amount<br/>+ UPDATE nguyên tử campaigns.raised_amount + outbox email
    API-->>G: 200
```

Bất biến được test: chữ ký sai/số tiền lệch không đổi trạng thái; webhook gửi lặp hoặc đồng thời chỉ ghi nhận một lần; thanh toán thành công đến muộn
sau khi hết hạn được ghi nhận và gắn cờ audit (không bỏ qua âm thầm).

## Sổ cái và số dư

`ledger_entries` chỉ thêm (trigger DB chặn UPDATE/DELETE/TRUNCATE). Số dư = tổng bút toán. `campaigns.raised_amount` là số denormalized, cập nhật
bằng `UPDATE ... SET raised_amount = raised_amount + :x` cùng transaction; job đối soát hằng đêm so sánh hai nguồn và cảnh báo khi lệch.
Duyệt chi/giải ngân/hoàn tiền khóa dòng chiến dịch (`SELECT ... FOR UPDATE`) nên hai thao tác đồng thời không thể cùng vượt số dư.

## Transactional Outbox

Thông báo in-app và tin email được ghi vào `notifications`/`outbox_events` **trong transaction của nghiệp vụ** (listener đồng bộ), rồi `OutboxJob` gửi đi
(`FOR UPDATE SKIP LOCKED`, thử lại 30s→1h, tối đa 5 lần rồi `FAILED`). Rollback nghiệp vụ thì thông báo cũng không tồn tại.

## Bảo mật

JWT 15 phút + refresh token xoay vòng (phát hiện dùng lại thì thu hồi mọi phiên), khóa tạm sau 5 lần sai, giới hạn tần suất theo IP, BCrypt, kiểm tra tệp theo nội dung,
làm sạch HTML, chống IDOR (quyền sở hữu kiểm tra ở service), mã hóa cột nhạy cảm, header bảo mật, không lộ stack trace. Chi tiết hành vi nằm trong các test `*IT`.
