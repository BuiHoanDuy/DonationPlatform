# 03. Spring Core: IoC, Dependency Injection, cấu hình

Đây là phần quan trọng nhất. Hiểu nó là hiểu vì sao code Spring trông "không có ai tạo đối tượng".

## 1. Bean và container

**Bean** là đối tượng do Spring tạo và quản lý. **Container** (ApplicationContext) là nơi chứa mọi bean, tạo chúng lúc khởi động, nối chúng với nhau và hủy khi tắt.
Mặc định mỗi bean là **singleton**: cả ứng dụng dùng chung một đối tượng. Vì vậy bean **không được giữ dữ liệu riêng của từng request** trong trường (field).

Spring biết lớp nào là bean nhờ annotation (gọi là *stereotype*):

| Annotation | Ý nghĩa | Ví dụ trong dự án |
|---|---|---|
| `@Component` | Bean chung | `AuditEventListener`, `RequestIdFilter` |
| `@Service` | Bean nghiệp vụ | `AuthService`, `DonationService` |
| `@RestController` | Bean nhận HTTP, trả JSON | `AuthController` |
| `@Repository` | Bean truy cập dữ liệu (Spring Data tự tạo cho interface) | `UserRepository` |
| `@Configuration` + `@Bean` | Tự khai báo bean bằng code | `SecurityConfig`, `ClockConfig` |

## 2. Dependency Injection qua constructor

```java
// identity/application/UserService.java
@Service
public class UserService {

    private final UserRepository users;          // phụ thuộc, khai báo final

    public UserService(UserRepository users) {   // Spring thấy constructor này và tự truyền bean vào
        this.users = users;
    }
}
```

- Không có `new UserService(...)` ở đâu cả: Spring gọi constructor, tìm bean kiểu `UserRepository` trong container và truyền vào.
- Cách này gọi là *constructor injection* và là cách **nên dùng**: phụ thuộc bất biến (`final`), thiếu bean thì ứng dụng báo lỗi ngay lúc khởi động, và dễ viết test (tự truyền đối tượng giả).
- Khi chỉ có **một** constructor, không cần `@Autowired`.

Nếu thiếu bean, bạn sẽ thấy lỗi như `No qualifying bean of type '...'` hoặc `UnsatisfiedDependencyException`. Đọc dòng "Caused by" cuối cùng để biết bean nào thiếu.

## 3. Khai báo bean bằng `@Configuration` / `@Bean`

Dùng khi lớp đến từ thư viện (không thể gắn `@Service`) hoặc cần tùy chỉnh khi tạo:

```java
// shared/config/ClockConfig.java
@Configuration
public class ClockConfig {
    @Bean
    Clock clock() {                 // tên phương thức = tên bean; kiểu trả về = kiểu bean
        return Clock.systemUTC();
    }
}

// config/SecurityConfig.java (rút gọn)
@Bean
PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(10); }
```

Sau đó bất kỳ lớp nào cũng nhận được `Clock` hoặc `PasswordEncoder` qua constructor. Việc **inject `Clock`** thay vì gọi `Instant.now()` trực tiếp giúp test điều khiển được thời gian.

Điều kiện tạo bean: `@ConditionalOnProperty`, `@ConditionalOnMissingBean`, `@ConditionalOnExpression`
(xem `notification/infrastructure/EmailSenderConfig.java`: có `spring.mail.host` thì dùng SMTP, không thì ghi log).

## 4. Cấu hình: `application.yml`

[`src/main/resources/application.yml`](../src/main/resources/application.yml) chứa cấu hình. YAML dùng thụt lề để lồng khóa:

```yaml
spring:
  datasource:
    url: ${DB_URL:jdbc:postgresql://localhost:${POSTGRES_HOST_PORT:5432}/${POSTGRES_DB:donation_db}}
    password: ${DB_PASSWORD:${POSTGRES_PASSWORD:}}
app:
  jwt:
    secret: ${JWT_SECRET:}
```

- `${TEN:giaTriMacDinh}` đọc biến môi trường/thuộc tính `TEN`, thiếu thì dùng giá trị sau dấu `:`. Có thể lồng nhau.
- Thứ tự ưu tiên (cao → thấp): tham số dòng lệnh → biến môi trường → `application-<profile>.yml` → `application.yml`.
- `spring.config.import: optional:file:.env[.properties]` cho phép đọc thêm file `.env`.

### Đọc cấu hình vào code

**Cách 1, `@Value`** cho giá trị lẻ:

```java
public NotificationEventListener(..., @Value("${app.public-base-url:http://localhost:8080}") String baseUrl)
```

**Cách 2, `@ConfigurationProperties`** cho cả nhóm (nên dùng):

```java
// identity/infrastructure/JwtProperties.java
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String secret,
                            @DefaultValue("15m") Duration accessTokenTtl,
                            @DefaultValue("7d") Duration refreshTokenTtl) { ... }
```

Khóa `app.jwt.access-token-ttl` trong YAML tự map vào `accessTokenTtl` (kebab-case ↔ camelCase). Spring tự đổi `15m` thành `Duration`. Bản ghi này sau đó là một bean, inject vào `JwtProvider`.

### Profile

Profile cho phép cấu hình khác nhau theo môi trường. File `application-dev.yml` chỉ nạp khi profile `dev` bật:

```
-Dspring.profiles.active=dev          # VM options trong IntelliJ
SPRING_PROFILES_ACTIVE=prod           # biến môi trường (docker-compose.prod.yml)
```

Trong test, `@ActiveProfiles("test")` nạp `src/test/resources/application-test.yml`.
Có thể giới hạn bean theo profile bằng `@Profile("!prod")`.

## 5. Sự kiện (Event): giảm phụ thuộc giữa các module

Module A **thông báo** "có việc đã xảy ra", module B **lắng nghe**, A không cần biết B tồn tại.

```java
// 1. Sự kiện là một record
public record UserRegisteredEvent(UUID userPublicId, String email) { }

// 2. Bên phát (identity/application/AuthService.java)
events.publishEvent(new UserRegisteredEvent(user.getPublicId(), user.getEmail()));   // events là ApplicationEventPublisher

// 3. Bên nghe (notification/application/NotificationEventListener.java)
@EventListener
void onEmailVerification(EmailVerificationRequestedEvent e) { ... }
```

`@EventListener` mặc định chạy **đồng bộ, cùng luồng, cùng transaction** với bên phát. Dự án cố ý dùng điều này: thông báo được ghi vào DB **cùng transaction** với nghiệp vụ,
nên nghiệp vụ rollback thì thông báo cũng không tồn tại (mẫu Transactional Outbox, xem ADR-002).

## 6. `@Transactional`: transaction khai báo

```java
@Service
public class AuthService {
    @Transactional                       // mở transaction khi vào hàm, commit khi thoát, rollback nếu có RuntimeException
    public User register(...) { ... }

    @Transactional(noRollbackFor = BusinessException.class)   // KHÔNG rollback dù ném BusinessException
    public TokenPair login(...) { ... }
}
```

Các thuộc tính hay gặp:

| Thuộc tính | Ý nghĩa | Ví dụ |
|---|---|---|
| `readOnly = true` | Chỉ đọc, nhẹ hơn | `CategoryService.listActive` |
| `noRollbackFor` | Vẫn commit khi gặp lỗi này | `login` (phải lưu số lần đăng nhập sai dù trả lỗi) |
| `propagation = MANDATORY` | Bắt buộc đang có transaction, nếu không thì lỗi | `NotificationService.email`, `LedgerService.record` |

**Vì sao `login` cần `noRollbackFor`?** Khi sai mật khẩu ta tăng bộ đếm rồi ném `BusinessException`. Nếu rollback, bộ đếm mất và kẻ tấn công thử mật khẩu vô hạn mà không bị khóa.
Test `login_fiveWrongPasswords_locksAccount...` chứng minh điều này.

### Cách hoạt động và bẫy hay gặp

Spring không sửa lớp của bạn; nó tạo một **proxy** bọc bean, proxy mở/đóng transaction rồi gọi hàm thật. Hệ quả:

1. **Gọi hàm `@Transactional` từ chính lớp đó (`this.foo()`) thì không có transaction**, vì không đi qua proxy. Đặt hàm sang bean khác.
2. `@Transactional` chỉ có tác dụng trên hàm **public** của bean do Spring quản lý.
3. Mặc định chỉ rollback với `RuntimeException`/`Error`, **không** rollback với checked exception.
4. Entity đang "managed" trong transaction: sửa trường của entity là đủ, **không cần gọi `save()`** (Hibernate tự ghi khi commit, gọi là *dirty checking*).
   Xem `AuthService.login`: `user.recordFailedLogin(now)` rồi thoát hàm là dữ liệu đã được lưu.

## 7. Một số annotation chạy nền

| Annotation | Tác dụng | Xem ở |
|---|---|---|
| `@Scheduled(cron = "0 0 * * * *")` | Chạy định kỳ (cần `@EnableScheduling`) | `CampaignScheduler` |
| `@SchedulerLock(name = "...")` | ShedLock: chỉ một instance chạy | cùng file |
| `@Cacheable("categories")` | Lưu kết quả vào cache, lần sau trả ngay | `CategoryService.listActive` |
| `@CacheEvict(value = "categories", allEntries = true)` | Xóa cache khi dữ liệu đổi | `CategoryService.create` |

## Tự kiểm tra
1. Mở `AuthService`: liệt kê các bean mà constructor của nó nhận. Mỗi bean nằm ở lớp nào?
2. Đổi `app.jwt.access-token-ttl` thành `1m` trong cấu hình, đăng nhập và giải mã token tại jwt.io: `exp - iat` là bao nhiêu?
3. Tìm mọi nơi dùng `@EventListener` (`Ctrl+Shift+F`, tìm `@EventListener`). Sự kiện nào có nhiều bên nghe?
