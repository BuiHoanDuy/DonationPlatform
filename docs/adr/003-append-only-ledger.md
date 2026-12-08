# ADR-003: Sổ cái chỉ thêm (append-only) cho mọi biến động tiền

- Trạng thái: Chấp nhận
- Bối cảnh: Giá trị cốt lõi là minh bạch; cần đối soát được và không ai (kể cả Admin/lỗi code) sửa lặng lẽ số liệu tiền.
- Quyết định: Mọi biến động tiền của chiến dịch là một dòng trong `ledger_entries` (DONATION, REFUND, EXPENSE, ADJUSTMENT), có dấu đúng theo loại,
  chặn UPDATE/DELETE/TRUNCATE bằng trigger DB, mỗi donation/expense chỉ ghi sổ một lần (chỉ mục duy nhất từng phần). Sai sót xử lý bằng bút toán ADJUSTMENT có lý do.
  `campaigns.raised_amount` giữ thêm để hiển thị nhanh, cập nhật nguyên tử cùng transaction và được đối soát hằng đêm.
- Hệ quả: (+) lịch sử đầy đủ, đối soát được, an toàn khi webhook gửi lặp; (−) số dư phải tính bằng SUM (có chỉ mục theo chiến dịch), dữ liệu test không xóa được
  bằng DELETE (dùng DB riêng cho test).
- Đã xem xét: chỉ lưu số dư và sửa trực tiếp — loại vì mất dấu vết và dễ sai khi đồng thời.
