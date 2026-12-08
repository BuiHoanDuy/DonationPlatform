# 07. Đọc code theo luồng

Cách học nhanh nhất: chọn một chức năng, mở Swagger gọi thử, rồi lần theo code. Dưới đây là 4 luồng thật; mở từng file được nhắc và đọc cùng bảng.
Mẹo IntelliJ: đặt con trỏ vào tên hàm, `Ctrl+B` để nhảy tới nơi định nghĩa, `Alt+F7` để xem nơi được gọi.

---

## Luồng 1: Đăng ký rồi đăng nhập

`POST /api/v1/auth/register`

| Bước | File | Việc xảy ra |
|---|---|---|
| 1 | `shared/web/RequestIdFilter` | Gắn mã `requestId` cho request |
| 2 | `shared/web/RateLimitFilter` | Đếm số lần gọi từ IP này (giới hạn 20/phút) |
| 3 | `config/SecurityConfig` | `/auth/register` được `permitAll` nên đi tiếp |
| 4 | `identity/api/AuthController.register` | `@Valid` kiểm tra `RegisterRequest` (email, mật khẩu mạnh...) |
| 5 | `identity/application/AuthService.register` | `@Transactional`: kiểm tra email trùng, băm mật khẩu bằng BCrypt |
| 6 | `identity/domain/User.register` | Tạo entity, email viết thường, trạng thái `PENDING_VERIFICATION` |
| 7 | `identity/infrastructure/UserRepository.saveAndFlush` | Hibernate `INSERT INTO users ...` |
| 8 | `identity/application/AccountService.issueEmailVerification` | Sinh token xác thực, lưu hash, phát `EmailVerificationRequestedEvent` |
| 9 | `notification/application/NotificationEventListener` | Nghe sự kiện, ghi tin email vào bảng `outbox_events` (cùng transaction) |
| 10 | `identity/api/UserMapper` | Đổi `User` → `UserResponse` (không có mật khẩu) |
| 11 | `AuthController` | Trả `201 Created` + JSON |

Sau khi transaction commit, job `OutboxJob` (mỗi 5 giây) lấy tin trong `outbox_events` và gửi qua `EmailSender`. Ở dev, email được ghi ra log.

`POST /api/v1/auth/login`: `AuthController.login` → `AuthService.login`:
tìm user → kiểm tra khóa tạm → so mật khẩu (sai thì `user.recordFailedLogin`) → `issueTokens` (tạo JWT bằng `JwtProvider` + refresh token, lưu hash) → trả `TokenResponse`.

**Test minh họa:** `identity/AuthFlowIT` (mở và đọc tên các test, mỗi tên mô tả một quy tắc).

---

## Luồng 2: Quyên góp và webhook thanh toán

**Phần A, tạo quyên góp** `POST /api/v1/campaigns/{id}/donations`

| Bước | File | Việc xảy ra |
|---|---|---|
| 1 | `donation/api/DonationController.create` | Nhận `CreateDonationRequest`; `@AuthenticationPrincipal` có thể `null` (khách chưa đăng nhập) |
| 2 | `donation/application/DonationService.create` | Tìm chiến dịch (qua `CampaignApi`), kiểm tra phải `ACTIVE`, chọn cổng thanh toán |
| 3 | `donation/domain/Donation.create` | **Quy tắc số tiền 10.000-500.000.000** nằm ở đây; trạng thái `PENDING`, hạn 15 phút |
| 4 | `donation/payment/PaymentGatewayFactory.get` | Chọn cổng theo phương thức (mẫu Strategy/Factory) |
| 5 | `donation/payment/MockPaymentGateway.initiate` | Trả `paymentUrl` |
| 6 | `DonationService` | Lưu `PaymentTransaction` với `transactionRef` duy nhất |

**Phần B, cổng báo kết quả** `POST /api/v1/payments/mock/callback` (hoặc `/simulate` để tự thử)

`PaymentController.callback` → `PaymentCallbackService.handle`. Đây là hàm quan trọng nhất của hệ thống, đọc kỹ từng bước:

```
1. gateway.handleCallback(...)        kiểm tra chữ ký HMAC          → sai: ghi audit, ném INVALID_SIGNATURE (donation KHÔNG đổi)
2. findByTransactionRefForUpdate      khóa dòng giao dịch (FOR UPDATE)
3. txn.isSuccessful()                 đã xử lý rồi?                  → trả ALREADY_PROCESSED (idempotent)
4. result.amount() != txn.amount()    số tiền lệch?                  → ghi AMOUNT_MISMATCH, ném lỗi (donation KHÔNG đổi)
5. DonationSettlement.credit(...)     MỘT transaction:
     donation.markSuccess             → SUCCESS + số biên nhận
     campaigns.addRaised              → UPDATE nguyên tử raised_amount
     ledger.record(DONATION, +amount) → bút toán sổ cái
     events.publishEvent(...)         → thông báo/biên nhận
```

Câu hỏi để suy nghĩ: (1) vì sao bước 2 phải khóa dòng? (2) vì sao `handle` dùng `noRollbackFor`? (3) điều gì xảy ra nếu callback đến sau khi donation đã `EXPIRED`? (đọc đoạn `LATE_PAYMENT_ACCEPTED`).

**Test minh họa:** `donation/DonationFlowIT`, hãy đọc `callback_sentConcurrentlyTenTimes_stillCountsTheMoneyOnlyOnce` và `concurrency_100DonationsPaidAtOnce_totalsStayExact`.

---

## Luồng 3: Duyệt chiến dịch (máy trạng thái)

```
DRAFT ─submit→ PENDING_REVIEW ─approve→ APPROVED ─(tới ngày bắt đầu)→ ACTIVE ⇄ PAUSED → ENDED → CLOSED
```

| Bước | File | Việc xảy ra |
|---|---|---|
| 1 | `campaign/api/CampaignController.submit` | `POST /campaigns/{id}/submit` |
| 2 | `campaign/application/CampaignService.submit` | `loadOwned` (kiểm tra **quyền sở hữu**) rồi `campaign.submit()` |
| 3 | `campaign/domain/Campaign.submit` → `transitionTo` | Hỏi `CampaignStatus.canTransitionTo`; sai thì ném `INVALID_STATE_TRANSITION` |
| 4 | `campaign/api/AdminCampaignController.approve` | `POST /admin/campaigns/{id}/approve`, chỉ Admin |
| 5 | `campaign/application/CampaignAdminService.approve` | `campaign.approve()` + ghi `CampaignReview` + phát `CampaignApprovedEvent` |
| 6 | `notification/.../NotificationEventListener.onCampaignApproved` | Thông báo cho người tổ chức |
| 7 | `admin/application/AuditEventListener` | Ghi nhật ký kiểm toán |
| 8 | `campaign/application/CampaignScheduler` (mỗi giờ) | `activateDue(today)`: `APPROVED` tới ngày bắt đầu → `ACTIVE` |

Thấy được điều gì: **service chỉ điều phối, luật nằm trong entity/enum** (`Campaign`, `CampaignStatus`). Muốn thêm trạng thái hay luật mới thì sửa ở đó, và test `CampaignStatusTest` (kiểm tra mọi cặp trạng thái) sẽ báo ngay nếu bạn quên cập nhật.

---

## Luồng 4: Duyệt tình nguyện viên không vượt chỗ

`POST /api/v1/registrations/{id}/approve` → `VolunteerController.approve` → `VolunteerService.approve`:

```java
VolunteerRegistration reg = loadManaged(user, registrationId);   // kiểm tra người gọi là chủ chiến dịch/Admin
reg.approve(user.userId(), clock.instant());                     // PENDING → APPROVED (đổi trong bộ nhớ)
if (positions.reserveSeat(position.getId()) == 0) {              // UPDATE ... WHERE approved_count < quantity
    throw new BusinessException(ErrorCode.POSITION_FULL);        // ném lỗi → rollback → đơn vẫn PENDING
}
events.publishEvent(new VolunteerApprovedEvent(...));
```

Điểm hay: việc kiểm tra "còn chỗ" và "tăng đếm" là **một câu SQL**, nên dù 50 người được duyệt cùng lúc vẫn đúng 10 người vào.
Không dùng kiểu "đọc số đã duyệt, so với số lượng, rồi tăng" vì giữa hai bước có thể có người khác xen vào.
Đối chiếu với `VolunteerPositionRepository.reserveSeat` (câu SQL) và test `concurrency_50PeopleApprovedAtOnceForTenSeats_exactlyTenGetIn`.

---

## Cách tự lần theo một chức năng mới

1. Tìm URL trong Swagger → tìm controller có `@...Mapping` tương ứng (`Ctrl+Shift+F`, tìm chuỗi URL).
2. Đọc controller: nó gọi service nào? (`Ctrl+B` vào hàm đó.)
3. Trong service: đánh dấu `@Transactional`, các lần gọi repository, các lần gọi `entity.xxx()`.
4. Trong entity: đọc quy tắc nghiệp vụ.
5. Tìm test của chức năng đó (`Ctrl+Shift+F` tìm tên hàm trong `src/test`), test cho bạn biết hành vi mong đợi.
