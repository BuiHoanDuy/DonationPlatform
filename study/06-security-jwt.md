# 06. Spring Security và JWT

## 1. Ý tưởng: xác thực không lưu phiên (stateless)

Server **không nhớ** ai đang đăng nhập. Mỗi request tự mang "giấy thông hành" là **JWT** (access token) trong header:

```
Authorization: Bearer eyJhbGciOiJIUzM4NCJ9....
```

JWT gồm 3 phần ngăn bởi dấu chấm: `header.payload.signature`. Payload chứa thông tin (id người dùng, vai trò, hạn dùng), `signature` là chữ ký bằng khóa bí mật của server.
Ai sửa payload thì chữ ký sai. Bạn có thể dán token vào https://jwt.io để xem payload (nhưng **không dán token thật của hệ thống thật**).

Dự án dùng **hai** loại token:

| Token | Sống | Dùng để | Lưu ở server? |
|---|---|---|---|
| Access token (JWT) | 15 phút | Gọi API | Không (tự kiểm chứng bằng chữ ký) |
| Refresh token (chuỗi ngẫu nhiên) | 7 ngày | Đổi lấy access token mới | **Có**, chỉ lưu **hash SHA-256** trong bảng `refresh_tokens` |

## 2. Chuỗi filter bảo mật

[`SecurityConfig`](../src/main/java/com/yourname/donation/config/SecurityConfig.java) khai báo `SecurityFilterChain`: tập filter chạy trước controller.

```java
http
    .csrf(AbstractHttpConfigurer::disable)                      // không dùng cookie nên không cần CSRF
    .sessionManagement(s -> s.sessionCreationPolicy(STATELESS)) // không tạo session
    .authorizeHttpRequests(auth -> auth
        .requestMatchers("/api/v1/auth/login", "/api/v1/auth/register").permitAll()   // ai cũng gọi được
        .requestMatchers(HttpMethod.GET, "/api/v1/campaigns/**").permitAll()
        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")                          // chỉ Admin
        .anyRequest().authenticated())                                                 // còn lại: phải đăng nhập
    .addFilterBefore(new JwtAuthenticationFilter(jwtProvider), UsernamePasswordAuthenticationFilter.class);
```

- Luật khớp **từ trên xuống, luật đầu tiên khớp thắng**, nên luật cụ thể đặt trước luật chung.
- `permitAll()` không có nghĩa là bỏ qua filter JWT: nếu request kèm token hợp lệ, người dùng vẫn được nhận diện (cần cho các endpoint công khai nhưng hiển thị khác theo người xem, ví dụ xem chiến dịch của chính mình).
- Mặc định mọi thứ **bị khóa** (`anyRequest().authenticated()`): quên khai báo thì an toàn, không phải lộ.

## 3. Từ token đến "người dùng hiện tại"

```java
// identity/infrastructure/JwtAuthenticationFilter.java (rút gọn)
String header = request.getHeader("Authorization");
if (header != null && header.startsWith("Bearer ")) {
    jwtProvider.parse(header.substring(7)).ifPresent(principal -> {          // Optional<AuthPrincipal>
        var authorities = principal.roles().stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList();
        SecurityContextHolder.getContext()
            .setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, authorities));
    });
}
chain.doFilter(request, response);
```

1. Lấy token từ header, `JwtProvider.parse` kiểm tra chữ ký/hạn; sai thì trả `Optional.empty()` (không ném lỗi).
2. Đặt "người dùng hiện tại" vào `SecurityContext` (kho lưu theo luồng của request).
3. Tới controller, bạn lấy lại bằng `@AuthenticationPrincipal AuthPrincipal user` → `user.userId()`, `user.hasRole("ADMIN")`.
4. Không có token hợp lệ + endpoint yêu cầu đăng nhập → `RestSecurityErrorHandler` trả **401** JSON; có token nhưng thiếu quyền → **403**.

`ROLE_` là tiền tố quy ước: `hasRole("ADMIN")` kiểm tra quyền `ROLE_ADMIN`.

## 4. Tạo và kiểm tra JWT

```java
// JwtProvider.generate (rút gọn, thư viện jjwt)
return Jwts.builder()
        .issuer("donation-platform")
        .subject(user.getPublicId().toString())
        .claim("uid", user.getId())
        .claim("roles", roles)
        .issuedAt(Date.from(now))
        .expiration(Date.from(now.plus(properties.accessTokenTtl())))
        .signWith(key)                       // ký bằng khóa HMAC từ app.jwt.secret
        .compact();

// JwtProvider.parse: verifyWith(key) + parseSignedClaims(token) → ném JwtException nếu sai chữ ký/hết hạn
```

Khóa bí mật phải dài ≥ 32 ký tự và giữ kín (`JWT_SECRET`); lộ khóa là ai cũng tự ký được token Admin. `JwtProperties` từ chối khởi động nếu khóa quá ngắn.

## 5. Mật khẩu

```java
@Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(10); }

encoder.encode("MatKhau1")                         // mỗi lần ra một chuỗi khác nhau ($2a$10$...)
encoder.matches("MatKhau1", user.getPasswordHash())  // true/false
```

- **BCrypt** là hàm băm chậm có muối: không thể đảo ngược, chậm có chủ đích để chống dò mật khẩu. Chỉ lưu hash, không bao giờ lưu mật khẩu gốc.
- BCrypt chỉ dùng 72 byte đầu nên `PasswordPolicy` giới hạn 72 byte.
- `AuthService.login` luôn so sánh với một hash giả khi email không tồn tại, để thời gian phản hồi không lộ email nào đã đăng ký.

## 6. Refresh token xoay vòng (`AuthService.refresh`)

```
Client giữ refresh token A
  POST /auth/refresh {A}  →  server: A hợp lệ → tạo B, đánh dấu A "đã thay bằng B" → trả access token mới + B
  Nếu có kẻ dùng lại A (đã bị thay)  →  server coi là bị đánh cắp → thu hồi MỌI token của người đó
```

Các điểm đáng học trong code:
- Chỉ lưu **hash** token, nên lộ DB cũng không dùng được token.
- `findByTokenHashForUpdate` khóa dòng để hai request cùng refresh một token không thể cùng thành công.
- `@Transactional(noRollbackFor = BusinessException.class)` để việc thu hồi vẫn được lưu dù trả lỗi.

## 7. Phân quyền ở nhiều tầng

| Tầng | Cách | Ví dụ |
|---|---|---|
| URL | `.requestMatchers("/api/v1/admin/**").hasRole("ADMIN")` | `SecurityConfig` |
| Method | `@PreAuthorize("hasRole('ADMIN')")` (cần `@EnableMethodSecurity`) | `AdminUserController` |
| **Dữ liệu (quyền sở hữu)** | Kiểm tra trong service | `CampaignAccess.requireOwner` |

Tầng thứ ba là quan trọng nhất và hay bị quên: có vai trò `ORGANIZER` **không có nghĩa** là được sửa chiến dịch của *người khác* (lỗi này gọi là IDOR).
Dự án luôn so `campaign.organizerId` với hồ sơ người tổ chức của người đang đăng nhập; không phải chủ thì trả 403, hoặc **404** nếu chiến dịch chưa công khai (để không lộ sự tồn tại).
Quyền cũng được lấy từ **DB** chứ không chỉ từ claim trong token, vì token (15 phút) có thể còn giữ vai trò cũ sau khi bị thu hồi.

## 8. Chống một số tấn công thường gặp (có trong dự án)

| Nguy cơ | Biện pháp | Ở đâu |
|---|---|---|
| Dò mật khẩu | Khóa tạm 15 phút sau 5 lần sai; giới hạn tần suất theo IP | `User.recordFailedLogin`, `RateLimitFilter` |
| Lộ email tồn tại | Cùng một lỗi cho "sai mật khẩu" và "không có email"; quên mật khẩu luôn trả 202 | `AuthService`, `AccountService` |
| XSS | Lọc HTML, cấm `<` `>` ở trường văn bản, header CSP | `HtmlSanitizer`, `SecurityConfig` |
| Tải tệp độc hại | Kiểm tra theo nội dung (magic bytes), đổi tên UUID, giới hạn 5MB | `FileValidator`, `LocalFileStorage` |
| SQL injection | Luôn dùng tham số `:x`/`?`, không nối chuỗi | mọi `@Query`, `AuditLogQueryService` |
| Giả mạo webhook | Xác minh chữ ký HMAC, so sánh hằng thời gian | `MockPaymentGateway` |
| CSV injection | Ô bắt đầu bằng `= + - @` được thêm dấu `'` | `VolunteerService.cell` |

## Tự kiểm tra
1. Đăng nhập trên Swagger, dán token vào jwt.io: những claim nào có trong payload? `exp - iat` bằng bao nhiêu giây?
2. Gọi `GET /api/v1/admin/users` bằng token của user thường: nhận mã gì? Còn khi không gửi token?
3. Đọc `AuthService.refresh`. Điều gì xảy ra nếu bạn gọi `/auth/refresh` hai lần với cùng một refresh token?
