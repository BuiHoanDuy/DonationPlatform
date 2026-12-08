# Nền tảng Quyên góp & Tình nguyện Minh bạch

Backend Spring Boot (modular monolith) cho gây quỹ và tuyển tình nguyện viên, đặt **minh bạch** làm giá trị cốt lõi:
mọi khoản thu đều công khai, mọi khoản chi phải có chứng từ, sổ cái chỉ thêm (không sửa/xóa), mọi quyết định quan trọng đều có dấu vết.

> Thiết kế đầy đủ: [`../claude/donation-platform-design.md`](../claude/donation-platform-design.md) · Kế hoạch: [`../docs/superpowers/plans/2026-11-24-donation-platform.md`](../docs/superpowers/plans/2026-11-24-donation-platform.md)

## Chạy nhanh

Yêu cầu: **JDK 21**, Docker Desktop.

```powershell
copy .env.example .env          # rồi sửa mật khẩu, JWT_SECRET (>= 32 ký tự ngẫu nhiên), ADMIN_EMAIL/ADMIN_PASSWORD
docker compose up -d --build    # ứng dụng + PostgreSQL (cổng DB 5433)
```

Mở `http://localhost:8080/swagger-ui.html`. Hoặc chạy bằng Maven với DB đang có:

```powershell
$env:JAVA_HOME = "C:\Users\<ban>\.jdks\<jdk-21>"     # Maven mặc định có thể đang dùng Java 8
.\mvnw spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Ứng dụng đọc `.env` ở thư mục chạy (xem `application.yml`). Schema do **Flyway** tạo/quản lý (`src/main/resources/db/migration`).
Cổng thanh toán giả lập (`MOCK_GATEWAY`) chỉ bật ở profile `dev`/`test`; email ở dev được ghi ra log (đặt `spring.mail.host` để gửi SMTP thật).

### Biến cấu hình quan trọng

| Biến | Bắt buộc | Ý nghĩa |
|---|---|---|
| `POSTGRES_*` hoặc `DB_URL`/`DB_USERNAME`/`DB_PASSWORD` | có | Kết nối CSDL |
| `JWT_SECRET` | có | Khóa ký JWT, tối thiểu 32 ký tự (thiếu thì không khởi động) |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | không | Tạo tài khoản Admin lần đầu khởi động |
| `ENCRYPTION_KEY` | khuyến nghị (prod) | Mã hóa thông tin tài khoản ngân hàng (mặc định dẫn xuất từ `JWT_SECRET`) |
| `METRICS_TOKEN` | prod | Token cho Prometheus lấy `/actuator/prometheus` |
| `PUBLIC_BASE_URL` | prod | Địa chỉ công khai của API (cổng thanh toán giả lập...) |
| `WEB_BASE_URL` | không | Địa chỉ trang web Next.js, dùng dựng link trong email (mặc định `http://localhost:3000`) |
| `STORAGE_DIR` | không | Thư mục lưu tệp tải lên (mặc định `./uploads`) |

## Kiểm thử

```powershell
.\mvnw verify          # unit test + integration test (Testcontainers PostgreSQL, cần Docker) + kiểm tra độ phủ JaCoCo >= 70%
```

Báo cáo độ phủ: `target/site/jacoco/index.html`. Test tích hợp chạy trên PostgreSQL 16 thật, gồm các kịch bản đồng thời
(100 quyên góp cùng lúc, 50 người giành 10 chỗ tình nguyện, hai Admin duyệt chi cùng lúc, webhook gửi lặp).

## Kiến trúc

Modular monolith, mỗi module có `api / application / domain / infrastructure`; module chỉ gọi nhau qua gói gốc
(`XxxApi`, sự kiện) và được **ArchUnit** kiểm chứng (`ArchitectureTest`).

| Module | Việc làm |
|---|---|
| `identity` | Đăng ký, JWT + refresh token xoay vòng, khóa tài khoản, quản trị người dùng |
| `organizer` | Hồ sơ người tổ chức và kiểm duyệt |
| `campaign` | Chiến dịch (máy trạng thái), tìm kiếm full-text không dấu, cập nhật tiến độ, danh mục |
| `donation` | Quyên góp, cổng thanh toán (Strategy/Factory), webhook idempotent, hoàn tiền |
| `expense` | Sổ cái chỉ thêm, khoản chi có chứng từ, giải ngân, báo cáo tổng kết |
| `volunteer` | Vị trí, đăng ký, duyệt không vượt chỗ, điểm danh, nhắc lịch |
| `interaction` | Bình luận, báo cáo vi phạm |
| `notification` | Thông báo in-app, Transactional Outbox gửi email |
| `storage` | Tải tệp (kiểm tra theo nội dung), phân quyền xem |
| `admin`, `report` | Bảng điều khiển, nhật ký kiểm toán, xuất PDF/CSV |

Chi tiết: [`docs/architecture.md`](docs/architecture.md), quyết định thiết kế: [`docs/adr/`](docs/adr/), triển khai: [`docs/deployment.md`](docs/deployment.md).

## Trạng thái so với thiết kế

Đã làm và có test: toàn bộ các chức năng P0/P1 của 10 module, phần lớn P2 (theo dõi chiến dịch, ghim nổi bật, hoàn tiền, xác nhận chuyển khoản, xuất CSV, mã hóa cột nhạy cảm).

**Khác với thiết kế (cần làm tiếp, xem ADR-002):**
- Hàng đợi **RabbitMQ** → hiện Outbox gửi trực tiếp (có thử lại, ShedLock); giao diện `EmailSender`/Outbox sẵn sàng để thay.
- Cache **Redis** → hiện Caffeine (trong bộ nhớ từng instance); giới hạn tần suất cũng trong bộ nhớ.
- Lưu tệp **MinIO/S3** → hiện `LocalFileStorage` (có interface `FileStorage` để thay); chưa có thumbnail, URL ký hết hạn.
- Email dạng văn bản thuần (chưa Thymeleaf/HTML, chưa đa ngôn ngữ); xuất Excel `.xlsx` → hiện CSV (mở được bằng Excel).
- VNPay/MoMo sandbox, đăng nhập Google, chứng nhận tình nguyện PDF, tối ưu số dư còn lại sau khi đóng chiến dịch: chưa làm.
- Deploy tự động lên VPS (`cd.yml`) chưa làm; `docker-compose.prod.yml` và cấu hình Nginx/Prometheus đã có nhưng **chưa chạy thử trên máy chủ thật**.
- Test tải k6 (`k6/`) đã viết nhưng **chưa chạy** (máy chưa cài k6), nên chưa có số liệu p95.
