# Đóng góp

- Nhánh ngắn hạn: `feature/*`, `fix/*`, `chore/*`; `main` được bảo vệ (bắt buộc PR + CI xanh).
- Commit theo Conventional Commits: `feat:`, `fix:`, `docs:`, `refactor:`, `test:`, `chore:`.
- Viết test **trước** (xem nó fail đúng lý do) rồi mới viết code. Chạy `.\mvnw verify` trước khi mở PR.
- Mỗi thay đổi DB là một file Flyway mới `V{n}__mo_ta.sql`; **không sửa** file đã chạy.
- Module mới: thêm tên vào danh sách `MODULES` trong `ArchitectureTest`; module chỉ gọi nhau qua gói gốc (`XxxApi`, sự kiện).
- Không commit bí mật (`.env`, khóa, mật khẩu). `.env.example` chỉ chứa giá trị mẫu.
- Definition of Done: có test luồng chính + luồng lỗi, migration (nếu đổi DB), mô tả OpenAPI, CI xanh và không giảm độ phủ.
