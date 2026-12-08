# 10. Bài tập

Làm theo thứ tự, mỗi bài **viết test trước**. Gợi ý nằm ở cuối mỗi bài; hãy tự thử trước khi xem. Mọi bài đều chạy được trên máy với `./mvnw verify` (xem file 08).

## Bài 1: Thêm một thông điệp lỗi mới (dễ)
Thêm mã lỗi `DONATION_MESSAGE_TOO_LONG` (HTTP 400) và dùng nó thay vì lỗi validate chung khi lời nhắn quyên góp dài hơn 500 ký tự.
- Gợi ý: `ErrorCode`, `Donation.create`; test mẫu: `DonationFlowIT.create_amountBoundaries`.

## Bài 2: Endpoint đếm (dễ)
Thêm `GET /api/v1/campaigns/{publicId}/donations/count` (công khai) trả `{"count": N}` là số quyên góp thành công.
- Gợi ý: thêm `countByCampaignIdAndStatus` vào `DonationRepository` (query method), hàm trong `DonationQueryService`, endpoint trong `DonationController`. Nhớ chỉ cho xem chiến dịch công khai (xem `visibleCampaign`).

## Bài 3: Bộ lọc mới cho danh sách chiến dịch (vừa)
Thêm tham số `minGoal` vào `GET /api/v1/campaigns` để chỉ lấy chiến dịch có mục tiêu ≥ giá trị đó.
- Gợi ý: `CampaignController.list` → `SearchParams` → `CampaignSearchRepository.searchIds` (thêm một điều kiện `where.add("c.goal_amount >= :minGoal")` và tham số). Đọc cách các bộ lọc khác được thêm.

## Bài 4: Quy tắc nghiệp vụ mới trong entity (vừa)
Quy tắc: một chiến dịch `PAUSED` quá 30 ngày thì phải tự chuyển `ENDED`.
1. Viết test thuần trong `CampaignTest`: hàm `campaign.endIfPausedTooLong(today)` ...
2. Thêm cột `paused_at` bằng migration `V9__paused_at.sql` (đừng sửa file cũ!), map vào entity, đặt giá trị trong `Campaign.pause()`.
3. Thêm vào `CampaignLifecycleService` và viết IT trong `CampaignFlowIT` (xem `lifecycle_...`).
- Chú ý: sau khi thêm cột, `ddl-auto: validate` sẽ báo nếu entity và DB lệch nhau.

## Bài 5: Sự kiện + thông báo (vừa)
Khi chiến dịch đạt 100% mục tiêu, thông báo cho người tổ chức.
- Gợi ý: trong `DonationSettlement.credit`, sau `addRaised`, so sánh `raised` với `goal`; phát `CampaignGoalReachedEvent` (đặt trong gói gốc của module `campaign` hoặc `donation`);
  thêm `@EventListener` trong `NotificationEventListener` gọi `notifications.inApp(...)`. Test: dùng `events.stream(...)` trong IT như `AccountFlowIT`.

## Bài 6: Giới hạn tần suất mới (vừa)
Giới hạn `POST /api/v1/reports` tối đa 10 lần/phút/người.
- Gợi ý: copy cách `CommentService.create` đếm bằng DB (`countByUserIdAndCreatedAtAfter`) và ném `ErrorCode.RATE_LIMITED`. Test giống `comment_sixthWithinAMinute_isRateLimited`.

## Bài 7: Module mới nhỏ (khó)
Tạo module `favorite`: người dùng đánh dấu chiến dịch yêu thích (`POST/DELETE /api/v1/campaigns/{id}/favorite`, `GET /api/v1/favorites`).
1. Migration `V9__favorites.sql` (bảng `favorites(user_id, campaign_id, created_at)`, khóa chính kép).
2. Gói `favorite/{api,application,domain,infrastructure}`, entity, repository, service, controller.
3. Chỉ gọi module `campaign` qua `CampaignApi` (không import gói nội bộ của nó).
4. Thêm `"favorite"` vào danh sách `MODULES` trong `ArchitectureTest`.
5. Viết `FavoriteFlowIT`: thêm trùng vẫn một bản ghi (idempotent), cần đăng nhập, không đánh dấu được chiến dịch nháp (404).
- Gợi ý: xem `CampaignFollowStore` và `CampaignService.follow` (cùng ý tưởng).

## Bài 8: Đọc và giải thích (không viết code)
Trả lời bằng lời của bạn, có dẫn file/dòng:
1. Vì sao `DonationSettlement.credit` dùng `@Transactional(propagation = MANDATORY)`?
2. Vì sao `Campaign.raisedAmount` có `updatable = false` mà vẫn tăng được?
3. Điều gì xảy ra nếu hai Admin duyệt hai khoản chi cùng lúc mà tổng vượt số dư? (đọc `ExpenseService.approve`)
4. Vì sao `GET /api/v1/campaigns/{slug}` cho chiến dịch nháp của người khác trả **404** chứ không phải 403?
5. Vì sao Entity không có setter công khai?

## Khi bị kẹt
1. Đọc lỗi từ dưới lên, tìm dòng `Caused by:` cuối cùng.
2. Tìm một test tương tự trong `src/test` và bắt chước cách nó dựng dữ liệu.
3. Chạy một test duy nhất ở chế độ debug và bước từng dòng.
4. Tra bảng annotation (file 09) và tài liệu chính thức: https://docs.spring.io/spring-boot/
