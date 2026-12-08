# Học Spring Boot qua dự án Quyên góp & Tình nguyện

Bộ tài liệu này giải thích **công nghệ, cách dùng và ngữ pháp code** của chính dự án này, theo thứ tự nên đọc.
Mọi ví dụ đều lấy từ mã thật trong `src/main/java/com/yourname/donation/`; mỗi mục đều chỉ rõ file để bạn mở ra đọc.

## Lộ trình (đọc theo thứ tự)

| # | File | Học được gì | Gợi ý |
|---|---|---|---|
| 01 | [Công nghệ sử dụng](01-cong-nghe-su-dung.md) | Mỗi công nghệ để làm gì, chúng ghép với nhau ra sao | 30 phút |
| 02 | [Java hiện đại cần biết](02-java-hien-dai.md) | `record`, `enum`, `Optional`, lambda, stream, text block, `switch` mới | 1 giờ |
| 03 | [Spring Core](03-spring-core.md) | IoC/DI, bean, cấu hình, profile, sự kiện, `@Transactional` | 1.5 giờ |
| 04 | [Spring Web / REST](04-spring-web-rest.md) | Controller, DTO, validate, xử lý lỗi, filter | 1.5 giờ |
| 05 | [JPA và CSDL](05-jpa-database.md) | Entity, repository, truy vấn, khóa, Flyway | 2 giờ |
| 06 | [Security và JWT](06-security-jwt.md) | Đăng nhập không dùng session, phân quyền | 1.5 giờ |
| 07 | [Đọc code theo luồng](07-doc-code-theo-luong.md) | Lần theo 4 luồng thật từ request đến DB | 2 giờ |
| 08 | [Kiểm thử](08-kiem-thu.md) | JUnit, MockMvc, Testcontainers, TDD | 1.5 giờ |
| 09 | [Bảng tra annotation](09-bang-tra-annotation.md) | Tra nhanh khi đọc code | tra cứu |
| 10 | [Bài tập](10-bai-tap.md) | Tự thêm tính năng để luyện | nhiều buổi |

## Cách học hiệu quả

1. **Đọc một file, rồi mở đúng file code được nhắc** trong IntelliJ (`Ctrl+Shift+N` tìm file theo tên, `Ctrl+B` nhảy tới định nghĩa, `Alt+F7` xem nơi được dùng).
2. **Chạy ứng dụng và dùng Swagger** (`http://localhost:8080/swagger-ui.html`) để thấy code đang làm gì, rồi quay lại đọc.
3. **Chạy một test và đặt breakpoint** (xem file 08): nhìn từng dòng chạy là cách học nhanh nhất.
4. Làm bài tập ở file 10 **bằng TDD**: viết test trước, thấy nó fail, rồi mới viết code.

## Bản đồ thư mục code

```
src/main/java/com/yourname/donation/
├── DonationApplication.java      # điểm khởi động (hàm main)
├── config/                        # cấu hình toàn cục (SecurityConfig, ...)
├── shared/                        # dùng chung: xử lý lỗi, BaseEntity, tiện ích
└── identity/ organizer/ campaign/ donation/ expense/ volunteer/
    interaction/ notification/ storage/ admin/ report/           # 11 module nghiệp vụ
        mỗi module có:  api/            controller + DTO (cửa vào HTTP)
                        application/    service (nghiệp vụ, transaction)
                        domain/         entity + quy tắc nghiệp vụ
                        infrastructure/ repository (truy cập CSDL)
src/main/resources/
├── application.yml                # cấu hình ứng dụng
└── db/migration/                  # script tạo bảng (Flyway), V1..V8
src/test/java/...                  # test: *Test (unit), *IT (integration)
```

Một request đi qua các tầng theo thứ tự: **api → application → domain → infrastructure → PostgreSQL**, và quay ngược lại.
