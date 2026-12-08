# 04. Spring Web: xây REST API

## 1. Controller

```java
// identity/api/AuthController.java (rút gọn)
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;
    private final UserMapper mapper;
    public AuthController(AuthService authService, UserMapper mapper) { ... }

    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
        var user = authService.register(request.email(), request.password(), request.fullName(), request.phone());
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toResponse(user));
    }
}
```

- `@RestController` = `@Controller` + `@ResponseBody`: giá trị trả về được **chuyển thành JSON** (bằng Jackson) và ghi vào response.
- `@RequestMapping("/api/v1/auth")` gắn tiền tố URL cho cả lớp; `@PostMapping("/register")` thêm đường dẫn và phương thức HTTP → `POST /api/v1/auth/register`.
- Các biến thể: `@GetMapping`, `@PutMapping`, `@PatchMapping`, `@DeleteMapping`.
- Controller **chỉ làm 3 việc**: nhận dữ liệu, gọi service, trả kết quả. Không viết nghiệp vụ hay SQL ở đây (ArchUnit sẽ báo lỗi nếu controller gọi repository).

## 2. Lấy dữ liệu từ request

| Annotation | Lấy từ đâu | Ví dụ |
|---|---|---|
| `@RequestBody` | Thân JSON, tự chuyển thành đối tượng | `@RequestBody RegisterRequest request` |
| `@PathVariable` | Phần biến trong URL | `@GetMapping("/{slug}")` → `@PathVariable String slug` |
| `@RequestParam` | Tham số `?a=1` hoặc form | `@RequestParam(defaultValue = "0") int page` |
| `@AuthenticationPrincipal` | Người đang đăng nhập | `@AuthenticationPrincipal AuthPrincipal user` |
| `MultipartFile` | Tệp tải lên | `FileController.upload` |

Tham số tùy chọn: `@RequestParam(required = false) String q`. Kiểu `UUID`, `enum`, `LocalDate`, `Instant` được Spring tự chuyển từ chuỗi; sai định dạng thì trả **400** tự động.

## 3. DTO: đối tượng trao đổi qua HTTP

Không trả thẳng `Entity` ra ngoài (lộ cột nhạy cảm như `passwordHash`, dính chặt với DB). Dùng `record` làm DTO riêng:

```java
// identity/api/RegisterRequest.java
public record RegisterRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @StrongPassword String password,
        @NotBlank @Size(max = 150) String fullName,
        @Size(max = 20) @Pattern(regexp = "^[0-9+ .()-]*$") String phone) { }

// identity/api/UserResponse.java: chỉ gồm trường được phép lộ
public record UserResponse(UUID publicId, String email, String fullName, ..., List<String> roles) { }
```

Chuyển Entity → DTO: bằng **MapStruct** (`UserMapper`) hoặc tự viết `static from(...)`. Cũng nhờ DTO riêng mà `PUT /users/me` chỉ nhận `fullName`, `phone`:
gửi thêm `roles` thì bị bỏ qua, không thể tự nâng quyền (test `updateMe_changesNameAndPhone_butNotEmailOrRoles`).

## 4. Kiểm tra dữ liệu vào (Bean Validation)

`@Valid` trước `@RequestBody` bật kiểm tra; annotation ràng buộc nằm trên trường record:

| Annotation | Ý nghĩa |
|---|---|
| `@NotNull` / `@NotBlank` | Không null / không rỗng sau khi bỏ khoảng trắng (chuỗi) |
| `@Size(min, max)` | Độ dài |
| `@Min`, `@Max`, `@Positive` | Giá trị số |
| `@Email`, `@Pattern(regexp)` | Định dạng |
| `@Valid` lồng nhau | Kiểm tra đối tượng/list con |

Vi phạm → Spring ném `MethodArgumentNotValidException` → trả 400 kèm danh sách lỗi theo trường (xem mục 5). Có thể **tự viết ràng buộc**: `@StrongPassword`
(`identity/api/StrongPassword.java`) tái sử dụng `PasswordPolicy`.

> Ràng buộc của DTO chỉ kiểm tra **hình dạng** dữ liệu. Quy tắc nghiệp vụ (ví dụ "số tiền 10.000-500.000.000", "chiến dịch phải ACTIVE") nằm ở **domain/service**.

## 5. Xử lý lỗi tập trung

```java
// shared/exception/GlobalExceptionHandler.java (rút gọn)
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<Object> handleBusiness(BusinessException ex, HttpServletRequest request) {
        ErrorCode code = ex.getErrorCode();
        return build(code.httpStatus(), code, ex.getMessage(), request.getRequestURI(), List.of());
    }

    @ExceptionHandler(Exception.class)          // lưới an toàn: lỗi bất ngờ → 500, không lộ chi tiết
    ResponseEntity<Object> handleUnexpected(Exception ex, HttpServletRequest request) { ... }
}
```

- `@RestControllerAdvice` áp dụng cho **mọi controller**; `@ExceptionHandler` bắt loại exception tương ứng. Service chỉ cần `throw new BusinessException(ErrorCode.NOT_FOUND)`.
- Mọi lỗi trả cùng một định dạng JSON (`ErrorResponse`: `status`, `code`, `message`, `path`, `requestId`, `errors`), client chỉ cần xử lý một dạng.
- `ErrorCode` là enum chứa mã lỗi, HTTP status và thông điệp mặc định, điểm duy nhất để thêm lỗi mới.

## 6. Mã trạng thái HTTP dự án dùng

| Mã | Khi nào | Ví dụ |
|---|---|---|
| 200 / 201 / 204 | Thành công / tạo mới / thành công không có nội dung | `register` → 201, `logout` → 204 |
| 400 | Dữ liệu sai hoặc vi phạm quy tắc nghiệp vụ | số tiền quá thấp |
| 401 | Chưa đăng nhập / token sai | gọi `/users/me` không token |
| 403 | Đã đăng nhập nhưng không đủ quyền | User gọi `/admin/**` |
| 404 | Không tìm thấy (cũng dùng để **không lộ sự tồn tại**) | xem chiến dịch nháp của người khác |
| 409 | Xung đột trạng thái | duyệt hai lần |
| 429 | Quá nhiều request | đăng nhập sai liên tục |

## 7. Filter: xử lý trước khi tới controller

Filter chạy trên **mọi request**, theo chuỗi. Ví dụ [`RequestIdFilter`](../src/main/java/com/yourname/donation/shared/web/RequestIdFilter.java):

```java
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)               // chạy đầu tiên
public class RequestIdFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) ... {
        String requestId = ...;                    // lấy từ header X-Request-Id hợp lệ hoặc tự sinh UUID
        MDC.put("requestId", requestId);           // gắn vào log của request này
        response.setHeader("X-Request-Id", requestId);
        try { chain.doFilter(request, response); } // chuyển tiếp cho filter/controller tiếp theo
        finally { MDC.remove("requestId"); }       // dọn dẹp
    }
}
```

`chain.doFilter(...)` là điểm "đi tiếp"; code trước nó chạy lúc vào, code sau nó chạy lúc ra. Các filter khác của dự án: `RateLimitFilter` (giới hạn tần suất), `JwtAuthenticationFilter` (xác thực, xem file 06).

## 8. Phân trang và lọc

```java
@GetMapping
public PageResponse<AdminUserResponse> list(@RequestParam(required = false) UserStatus status,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
    var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(DESC, "createdAt"));
    return PageResponse.from(service.list(status, q, pageable), mapper::toAdminResponse);
}
```

Luôn **giới hạn `size` tối đa** (ở đây 100) để client không kéo cả bảng. `Pageable`/`Page` của Spring Data mang thông tin trang, tổng số dòng.

## 9. Tài liệu API tự sinh

`springdoc` đọc controller và sinh Swagger UI. Thêm mô tả bằng `@Operation(summary = "...")`, `@Tag(name = "...")`; endpoint cần đăng nhập gắn
`@SecurityRequirement(name = "bearerAuth")` để Swagger hiện ổ khóa.

## Tự kiểm tra
1. Gọi `POST /api/v1/auth/register` trên Swagger với mật khẩu `abc`: đọc JSON lỗi, trường `errors` nói gì?
2. Thêm `ErrorCode` mới `DEMO_ERROR(HttpStatus.IM_A_TEAPOT, "...")`, ném nó từ một service và xem JSON trả về.
3. Gọi `GET /api/v1/campaigns?size=100000`: `size` trả về bao nhiêu và vì sao?
