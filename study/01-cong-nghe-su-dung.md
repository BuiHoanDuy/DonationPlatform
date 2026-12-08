# 01. Công nghệ sử dụng

Xem danh sách thư viện thật trong [`pom.xml`](../pom.xml). Bảng dưới cho biết mỗi thứ để làm gì và nằm ở đâu trong code.

## Nền tảng

| Công nghệ | Làm gì | Xem ở đâu |
|---|---|---|
| **Java 21** | Ngôn ngữ. Dùng tính năng mới: `record`, `switch` biểu thức, text block, pattern matching | khắp nơi |
| **Maven** (`mvnw`) | Quản lý thư viện và build. `pom.xml` khai báo thư viện; `./mvnw verify` build + test | `pom.xml` |
| **Spring Boot 3.5** | Khung chạy ứng dụng: tự cấu hình, nhúng sẵn Tomcat, chạy bằng một lệnh | `DonationApplication.java` |

## Các "starter" của Spring Boot

Một *starter* là một gói thư viện đã chọn sẵn phiên bản tương thích. Thêm một dòng vào `pom.xml` là có cả bộ chức năng.

| Starter | Chức năng bạn nhận được | Ví dụ trong dự án |
|---|---|---|
| `spring-boot-starter-web` | Viết REST API (controller, JSON), Tomcat nhúng | `AuthController` |
| `spring-boot-starter-validation` | Kiểm tra dữ liệu vào bằng annotation | `RegisterRequest` |
| `spring-boot-starter-data-jpa` | Làm việc với CSDL bằng đối tượng Java (Hibernate) | `User`, `UserRepository` |
| `spring-boot-starter-security` | Xác thực, phân quyền, mã hóa mật khẩu | `SecurityConfig` |
| `spring-boot-starter-actuator` | Endpoint giám sát: `/actuator/health`, metrics | `application.yml` |
| `spring-boot-starter-cache` + Caffeine | Cache trong bộ nhớ | `CategoryService.listActive` |
| `spring-boot-starter-mail` | Gửi email SMTP | `SmtpEmailSender` |
| `spring-boot-starter-test` | JUnit, AssertJ, Mockito, MockMvc | thư mục `src/test` |

## Thư viện khác

| Thư viện | Làm gì |
|---|---|
| **PostgreSQL** + **Flyway** | CSDL; Flyway chạy các file `V1__...sql` để tạo/cập nhật bảng theo phiên bản (`db/migration`) |
| **Hibernate** (qua JPA) | Ánh xạ đối tượng Java ↔ bảng. Cấu hình `ddl-auto: validate` = chỉ kiểm tra khớp, không tự tạo bảng |
| **jjwt** | Tạo và kiểm tra JWT (`JwtProvider`) |
| **Lombok** | Sinh getter, constructor... bằng annotation để bớt code lặp (`@Getter`, `@NoArgsConstructor`) |
| **MapStruct** | Sinh code chuyển entity → DTO (`UserMapper`) |
| **springdoc-openapi** | Sinh Swagger UI từ code (`OpenApiConfig`) |
| **OWASP Java HTML Sanitizer** | Lọc HTML người dùng nhập, chống XSS (`HtmlSanitizer`) |
| **ShedLock** | Khóa để mỗi job định kỳ chỉ chạy ở một instance (`SchedulingConfig`) |
| **Micrometer + Prometheus** | Số liệu giám sát (`/actuator/prometheus`) |
| **OpenPDF** | Tạo file PDF (`StatementPdfGenerator`) |
| **Testcontainers** | Khởi động PostgreSQL thật trong Docker khi chạy test |
| **ArchUnit** | Test kiểm tra kiến trúc (`ArchitectureTest`) |
| **JaCoCo** | Đo độ phủ test |

## Ghép lại như thế nào

```
Người dùng/Swagger ──HTTP──▶ Tomcat (nhúng trong Spring Boot)
        ──▶ Filter (RequestId, RateLimit, JWT)  ──▶ Controller (api/)
        ──▶ Service (application/, có @Transactional) ──▶ Entity (domain/)
        ──▶ Repository (infrastructure/) ──▶ Hibernate ──▶ PostgreSQL
```

Điểm quan trọng: bạn **không** tự tạo `new AuthService()`. Spring tạo sẵn các đối tượng (gọi là **bean**) và **tự truyền** chúng vào nơi cần.
Cơ chế đó gọi là Dependency Injection, nền tảng của mọi thứ còn lại: xem file 03.

## Cách một ứng dụng Spring Boot khởi động

Mở [`DonationApplication.java`](../src/main/java/com/yourname/donation/DonationApplication.java):

```java
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class DonationApplication {
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(DonationApplication.class, args);
    }
}
```

- `SpringApplication.run` khởi động Tomcat, quét toàn bộ package `com.yourname.donation` tìm các lớp có `@Component`, `@Service`, `@RestController`..., tạo bean, nối chúng lại, chạy Flyway, rồi mở cổng 8080.
- `@SpringBootApplication` = `@Configuration` + `@EnableAutoConfiguration` + `@ComponentScan`. *Auto-configuration* nhìn vào thư viện có trên classpath và tự cấu hình
  (có `postgresql` + `data-jpa` thì tự tạo `DataSource` và `EntityManager`).
- `exclude = ...` tắt một phần tự cấu hình mà ta không muốn (người dùng mặc định của Spring Security).
- `@ConfigurationPropertiesScan` bật việc nạp cấu hình vào các `record` như `JwtProperties` (xem file 03).
