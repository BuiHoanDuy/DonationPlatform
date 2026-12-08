# 02. Java hiện đại cần biết để đọc dự án

Dự án dùng Java 21. Những cú pháp dưới đây xuất hiện liên tục; hiểu chúng là đọc được 80% code.

## 1. `record`: lớp dữ liệu bất biến gọn

```java
// shared/dto/ErrorResponse.java
public record ErrorResponse(Instant timestamp, int status, String code, String message,
                            String path, String requestId, List<FieldErrorItem> errors) { }
```

Compiler tự sinh: constructor đủ tham số, getter **không có tiền tố `get`** (`error.code()`, `error.status()`), `equals`, `hashCode`, `toString`. Trường là `final` (bất biến).
Dùng cho DTO, kết quả trả về, sự kiện. Có thể thêm logic:

```java
// identity/infrastructure/JwtProperties.java — "compact constructor" chạy khi tạo, dùng để kiểm tra
public record JwtProperties(String secret, Duration accessTokenTtl, Duration refreshTokenTtl) {
    public JwtProperties {
        if (secret == null || secret.getBytes(UTF_8).length < 32) {
            throw new IllegalStateException("Thiếu hoặc quá ngắn khóa ký JWT...");
        }
    }
}
```

Record cũng có thể implement interface: `AuthPrincipal implements java.security.Principal`.

## 2. `enum` có hành vi

```java
// campaign/CampaignStatus.java (rút gọn)
public enum CampaignStatus {
    DRAFT, PENDING_REVIEW, APPROVED, ACTIVE, PAUSED, ENDED, CLOSED, SUSPENDED;

    private static final Map<CampaignStatus, Set<CampaignStatus>> TRANSITIONS = Map.of(
            DRAFT, EnumSet.of(PENDING_REVIEW),
            ACTIVE, EnumSet.of(PAUSED, ENDED, SUSPENDED) /* ... */);

    public boolean canTransitionTo(CampaignStatus target) { return TRANSITIONS.get(this).contains(target); }
    public boolean isPubliclyVisible() { return this == APPROVED || this == ACTIVE || ...; }
}
```

Enum không chỉ là hằng số: có trường, phương thức. Ở đây nó là **máy trạng thái**: luật chuyển trạng thái nằm trong enum, không rải rác `if`.
`EnumSet`/`EnumMap` là tập/bản đồ tối ưu cho enum.

## 3. `Optional`: giá trị có thể không có

```java
// Repository trả Optional thay vì null
Optional<User> findByEmail(String email);

User user = users.findByEmail(email).orElse(null);                                   // lấy hoặc null
User user = users.findById(id).orElseThrow(() -> new BusinessException(NOT_FOUND));   // lấy hoặc ném lỗi
campaigns.findByPublicId(id).filter(c -> c.status().isPubliclyVisible()).map(...);   // biến đổi nếu có
```

Quy ước của dự án: hàm "tìm" trả `Optional`; nơi gọi quyết định thiếu thì làm gì (`orElseThrow` là phổ biến nhất).

## 4. Lambda và method reference

```java
// lambda: (tham số) -> biểu thức
.orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND))
.filter(user -> !user.isDeleted())

// method reference: Lớp::phươngThức, viết gọn của lambda chỉ gọi một hàm
.map(Role::getName)          // role -> role.getName()
.forEach(Campaign::activate) // campaign -> campaign.activate()
```

Lambda là cách truyền "một đoạn hành vi" vào hàm khác; hàm nhận nó có kiểu là *functional interface* (`Predicate`, `Function`, `Supplier`, `Runnable`...).

## 5. Stream: xử lý danh sách theo chuỗi

```java
// identity/infrastructure/JwtProvider.java
List<String> roles = user.getRoles().stream()   // biến tập thành luồng
        .map(Role::getName)                     // Role -> RoleName
        .map(Enum::name)                        // RoleName -> String
        .sorted()
        .toList();                              // gom lại thành List bất biến

// gom nhóm
Map<Long, List<Comment>> replies = list.stream().collect(Collectors.groupingBy(Comment::getParentId));
```

Các thao tác hay gặp: `filter`, `map`, `flatMap`, `anyMatch`, `allMatch`, `sorted`, `limit`, `distinct`, `collect`, `toList`.
Stream **không sửa** danh sách gốc, nó tạo kết quả mới.

## 6. Text block (chuỗi nhiều dòng)

```java
@Query(nativeQuery = true, value = """
        UPDATE campaigns SET raised_amount = raised_amount + :amount
        WHERE id = :id""")
```

Ba dấu nháy kép bao nhiều dòng, giữ nguyên xuống dòng, không cần `+` nối chuỗi. Rất tiện cho SQL, JSON.

## 7. `switch` biểu thức và pattern matching

```java
// campaign/domain/Campaign.java (rút gọn)
switch (status) {
    case DRAFT -> { validate(content); applyAll(content); }
    case APPROVED, ACTIVE, PAUSED -> editLimited(content);
    default -> throw new BusinessException(ErrorCode.CAMPAIGN_NOT_EDITABLE, "...");
}

// switch trả giá trị
ErrorCode code = switch (status) {
    case NOT_FOUND -> ErrorCode.NOT_FOUND;
    case METHOD_NOT_ALLOWED -> ErrorCode.METHOD_NOT_ALLOWED;
    default -> ErrorCode.MALFORMED_REQUEST;
};

// pattern matching cho instanceof: vừa kiểm tra kiểu vừa tạo biến
return request instanceof ServletWebRequest servlet ? servlet.getRequest().getRequestURI() : "";
```

Dấu `->` không "rơi xuống" case kế như `switch` cũ nên không cần `break`.

## 8. `var`, generics, `final`

```java
var pageable = PageRequest.of(0, 20);      // compiler tự suy kiểu: PageRequest
public record PageResponse<T>(List<T> content, ...) { }   // generics: T là kiểu "điền sau"
private final UserRepository users;         // final: gán đúng một lần (thường trong constructor)
```

## 9. Exception: có kiểm tra và không kiểm tra

- `RuntimeException` (không bắt buộc `try/catch`): dùng cho lỗi nghiệp vụ. `BusinessException extends RuntimeException`.
- Spring mặc định **rollback transaction khi gặp RuntimeException**. Đây là lý do có `noRollbackFor = BusinessException.class` ở chỗ cần lưu dữ liệu dù ném lỗi (file 05).

```java
// shared/exception/BusinessException.java
public class BusinessException extends RuntimeException {
    private final ErrorCode errorCode;
    public BusinessException(ErrorCode errorCode) { super(errorCode.defaultMessage()); this.errorCode = errorCode; }
}
```

## 10. Annotation là gì

Annotation (`@Something`) là **nhãn** gắn lên lớp/phương thức/tham số. Bản thân nó không làm gì; Spring (hoặc Lombok, Hibernate) **đọc nhãn** rồi hành động.
Ví dụ `@Service` nói "lớp này là bean nghiệp vụ", `@Transactional` nói "bọc phương thức này trong một transaction". Xem bảng tra ở file 09.

## Tự kiểm tra
1. Viết `record Point(int x, int y)` và in ra `new Point(1,2)`; để ý `toString` và `p.x()`.
2. Cho `List<String> names`, dùng stream lấy các tên dài hơn 3 ký tự, viết hoa, sắp xếp.
3. Mở `Campaign.edit(...)` và đọc `switch`: trạng thái nào được sửa toàn bộ, trạng thái nào bị giới hạn?
