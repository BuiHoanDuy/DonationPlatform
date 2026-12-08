# 08. Kiểm thử

Dự án có ~270 test. Chúng vừa bảo vệ code vừa là **tài liệu sống**: tên test mô tả hành vi mong đợi, đọc là biết hệ thống làm gì.

## 1. Hai loại test

| Loại | Đặt tên | Chạy bằng | Đặc điểm |
|---|---|---|---|
| **Unit test** | `*Test` | `./mvnw test` | Nhanh (mili giây), không cần Spring/DB. Ví dụ `UserTest`, `CampaignTest`, `PasswordPolicyTest` |
| **Integration test** | `*IT` | `./mvnw verify` | Khởi động cả ứng dụng + PostgreSQL thật trong Docker. Ví dụ `AuthFlowIT`, `DonationFlowIT` |

Cần Docker Desktop đang chạy để chạy `*IT`.

## 2. Unit test: JUnit 5 + AssertJ

```java
// identity/domain/UserTest.java (rút gọn)
class UserTest {
    private static final Instant NOW = Instant.parse("2026-11-24T10:00:00Z");

    @Test
    void fifthFailedLogin_locksForFifteenMinutes() {
        User user = User.register("a@example.com", "hash", "A", null);
        for (int i = 0; i < 5; i++) {
            user.recordFailedLogin(NOW);
        }
        assertThat(user.isTemporarilyLocked(NOW)).isTrue();
        assertThat(user.getLockedUntil()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
    }
}
```

- `@Test` đánh dấu hàm test. Tên hàm nên là **một câu mô tả hành vi**.
- Cấu trúc **Arrange – Act – Assert**: chuẩn bị dữ liệu, thực hiện, kiểm tra kết quả.
- `assertThat(x).isEqualTo(y)` (AssertJ) đọc như tiếng Anh; các hàm hay dùng: `isTrue`, `isNull`, `contains`, `hasSize`, `containsExactly`, `isInstanceOf`.
- Kiểm tra ngoại lệ: `assertThatThrownBy(() -> ...).isInstanceOf(BusinessException.class)`.
- `@ParameterizedTest` + `@ValueSource`/`@CsvSource`: chạy cùng một test với nhiều giá trị (xem `PasswordPolicyTest`, `DonationFlowIT.create_amountBoundaries`).
- Thời gian được truyền vào (`NOW`, `MutableClock`) thay vì gọi `Instant.now()`, nên test kiểm soát được "hiện tại".

## 3. Integration test: toàn bộ ứng dụng qua HTTP

Mọi `*IT` kế thừa [`ApiTestBase`](../src/test/java/com/yourname/donation/support/ApiTestBase.java):

```java
@SpringBootTest               // khởi động cả ứng dụng
@AutoConfigureMockMvc         // cho phép gửi request giả mà không mở cổng thật
@ActiveProfiles("test")       // dùng application-test.yml
@Import({TestcontainersConfiguration.class, ...})   // PostgreSQL 16 thật trong Docker
public abstract class ApiTestBase { ... }
```

Một test điển hình:

```java
class AuthFlowIT extends ApiTestBase {
    @Test
    void register_duplicateEmailWithDifferentCase_returns409() throws Exception {
        String email = uniqueEmail();
        register(email, PASSWORD).andExpect(status().isCreated());

        register(email.toUpperCase(), PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));
    }
}
```

- `MockMvc` gửi request vào đầy đủ chuỗi filter + controller + service + DB thật, rồi bạn kiểm tra kết quả bằng `.andExpect(...)`:
  `status().isOk()`, `jsonPath("$.content[0].title").value("...")`, `header().string(...)`, `content().string(...)`.
- `jsonPath` dùng cú pháp JSONPath: `$.errors[0].field`, `$.content[?(@.type=='X')]` (lọc phần tử).
- Các hàm tiện ích trong `ApiTestBase`: `postJson(url, body, token)`, `getJson(url, token)`, `registerAndLogin(email)`, `adminToken()`, `newApprovedOrganizer()`, `newActiveCampaign()`, `fund(campaign, amount)`.
  Dùng chúng để dựng nhanh tình huống (chiến dịch đang chạy, có tiền) thay vì lặp lại nhiều bước.
- `jdbc` (JdbcTemplate) cho phép **chèn/đọc DB trực tiếp** để dựng tình huống khó (đổi hạn token, đặt trạng thái) hoặc kiểm tra kết quả.
- Mỗi test dùng dữ liệu riêng (`uniqueEmail()`) vì các test chia sẻ một DB.

### Test đồng thời

```java
ExecutorService pool = Executors.newFixedThreadPool(20);
CountDownLatch start = new CountDownLatch(1);
// các luồng chờ start.await(), rồi cùng gửi request khi start.countDown() được gọi
```

Đây là cách dự án chứng minh "không vượt chỗ", "không chi vượt số dư", "webhook lặp chỉ tính một lần".

## 4. Chạy test

```powershell
$env:JAVA_HOME = "C:\Users\sinht\.jdks\ms-21.0.7"       # luôn đặt JDK 21

.\mvnw test                                  # chỉ unit test (nhanh)
.\mvnw test -Dtest=UserTest                  # một lớp unit test
.\mvnw verify                                # tất cả (unit + integration + kiểm tra độ phủ)
.\mvnw verify "-Dit.test=AuthFlowIT" "-Dtest=NoSuchTest" "-Dsurefire.failIfNoSpecifiedTests=false"   # chỉ một lớp IT
```

Trong IntelliJ, bấm mũi tên xanh cạnh tên lớp/hàm test để chạy; bấm biểu tượng con bọ để **debug** (đặt breakpoint bằng cách bấm vào lề trái, cạnh số dòng).
Khi chạy `*IT` từ IntelliJ, test tự bật PostgreSQL bằng Testcontainers (lần đầu hơi lâu).
Báo cáo độ phủ sau `verify`: `target/site/jacoco/index.html`.

## 5. Đọc kết quả khi test lỗi

- `Status expected:<201> but was:<409>`: endpoint trả mã khác dự kiến; xem JSON phản hồi (`code`, `message`) trong phần "Body" của log để biết lý do.
- `ApplicationContext failure threshold exceeded` hoặc `Failed to load ApplicationContext`: ứng dụng không khởi động; kéo xuống dòng `Caused by:` **cuối cùng** (thường là thiếu bean, sai cấu hình, entity không khớp DB).
- Lỗi cột/bảng: so entity với file migration trong `db/migration`.

## 6. TDD: Red – Green – Refactor

1. **Red:** viết test cho hành vi mới, chạy, **thấy nó fail đúng lý do** (không phải lỗi gõ nhầm). Test mà không bao giờ fail thì không chứng minh được gì.
2. **Green:** viết **code tối thiểu** cho test qua.
3. **Refactor:** dọn code khi test còn xanh.

Ví dụ thực tế trong dự án: test "số tiền 9.999 phải bị từ chối" được viết trước, rồi mới thêm kiểm tra `amount < MIN_AMOUNT` vào `Donation.create`.

## 7. Test kiến trúc (ArchUnit)

[`ArchitectureTest`](../src/test/java/com/yourname/donation/ArchitectureTest.java) kiểm tra *cấu trúc code*, ví dụ "controller không được gọi repository", "module không dùng gói nội bộ của module khác", "không có vòng phụ thuộc".
Vi phạm thì build đỏ ngay, giữ cho cấu trúc không thối rữa theo thời gian.

## Tự kiểm tra
1. Chạy `UserTest` trong IntelliJ, rồi cố ý sửa `LOCK_DURATION` thành 10 phút: test nào đỏ? Đọc thông báo lỗi rồi sửa lại.
2. Đặt breakpoint ở `AuthService.login`, chạy `AuthFlowIT.login_validCredentials_...` ở chế độ debug, nhấn F8 (bước qua) để xem từng dòng.
3. Viết một test mới trong `UserTest`: người dùng đăng nhập sai 4 lần rồi đăng nhập đúng thì bộ đếm về 0.
