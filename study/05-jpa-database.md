# 05. JPA, Hibernate và CSDL

## 1. Entity: lớp Java ánh xạ một bảng

```java
// identity/domain/User.java (rút gọn)
@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseEntity {

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @Column(nullable = false)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserStatus status = UserStatus.PENDING_VERIFICATION;

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id"),
               inverseJoinColumns = @JoinColumn(name = "role_id"))
    private Set<Role> roles = new HashSet<>();
}
```

| Annotation | Ý nghĩa |
|---|---|
| `@Entity`, `@Table(name)` | Lớp này là một bảng |
| `@Id`, `@GeneratedValue(IDENTITY)` | Khóa chính tự tăng của DB (xem `BaseEntity`) |
| `@Column(name, nullable, updatable)` | Ánh xạ cột; `name` khi tên cột khác tên trường (`public_id` ↔ `publicId`) |
| `@Enumerated(EnumType.STRING)` | Lưu enum bằng **tên** (chuỗi), không lưu số thứ tự (đổi thứ tự enum sẽ hỏng dữ liệu) |
| `@ManyToMany`, `@ManyToOne`, `@OneToMany` | Quan hệ giữa bảng |
| `@Version` | Khóa lạc quan (mục 5) |
| `@MappedSuperclass` | Lớp cha chứa trường chung (`BaseEntity`: `id`, `createdAt`, `updatedAt`, `version`) |

Quy tắc trong dự án:

- **Entity không có setter công khai.** Thay đổi qua phương thức nghiệp vụ có tên rõ nghĩa: `user.lock()`, `campaign.approve()`, `registration.cancel(...)`.
  Quy tắc nghiệp vụ (kiểm tra trạng thái, ném lỗi) nằm **trong entity**: nguyên tắc "Tell, Don't Ask". Xem `Campaign.edit`, `Donation.markSuccess`.
- Constructor không tham số `protected` (cho Hibernate) + phương thức tĩnh `create(...)`/`register(...)` để tạo hợp lệ.
- Cột số tiền/lượt xem như `raised_amount` khai báo `insertable = false, updatable = false` vì **chỉ đổi bằng `UPDATE` nguyên tử** (mục 6), tránh Hibernate ghi đè số cũ.
- Tiền luôn là `long` (VND), **không dùng `float/double`**.

## 2. Repository: truy cập dữ liệu bằng interface

```java
// identity/infrastructure/UserRepository.java
public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {

    @Query("select u from User u where lower(u.email) = lower(:email)")
    Optional<User> findByEmail(@Param("email") String email);

    Optional<User> findByPublicId(UUID publicId);
}
```

Bạn **chỉ viết interface**; Spring Data tạo lớp cài đặt lúc khởi động. `JpaRepository<User, Long>` cho sẵn `save`, `findById`, `findAll`, `delete`, `count`, `existsById`...
(`Long` là kiểu khóa chính.)

### Query method: Spring đọc tên hàm để sinh SQL

| Tên hàm | Tương đương |
|---|---|
| `findByPublicId(UUID id)` | `WHERE public_id = ?` |
| `findByCampaignIdAndStatus(Long c, DonationStatus s, Pageable p)` | `WHERE campaign_id = ? AND status = ?` + phân trang |
| `countByUserIdAndReadFalse(Long id)` | `SELECT count(*) WHERE user_id = ? AND is_read = false` |
| `existsByEmail...`, `findFirstBy...OrderByCreatedAtDesc` | tồn tại / lấy bản ghi đầu |

Từ khóa: `And`, `Or`, `In`, `NotIn`, `Before`, `After`, `LessThanEqual`, `IsNull`, `OrderBy...`. Tên quá dài/phức tạp thì dùng `@Query`.

### `@Query`

- **JPQL** (viết theo tên **lớp/trường Java**, không phải tên bảng/cột): `select u from User u where ...`
- **Native SQL**: `@Query(nativeQuery = true, value = "...")` dùng khi cần tính năng riêng của PostgreSQL (`FOR UPDATE SKIP LOCKED`, `tsvector`...).
- Tham số: `:ten` + `@Param("ten")`.
- Câu `UPDATE`/`DELETE` cần thêm `@Modifying`:

```java
// campaign/infrastructure/CampaignRepository.java
@Modifying
@Query(nativeQuery = true, value = """
        UPDATE campaigns SET raised_amount = raised_amount + :amount, donation_count = donation_count + :count
        WHERE id = :id""")
int addRaised(@Param("id") long id, @Param("amount") long amount, @Param("count") int count);   // trả về số dòng bị ảnh hưởng
```

### Specification: lọc động

Khi bộ lọc là tùy chọn (có/không có từng điều kiện), ghép các điều kiện nhỏ lại ([`UserSpecifications`](../src/main/java/com/yourname/donation/identity/infrastructure/UserSpecifications.java)):

```java
Specification<User> spec = Specification.where(UserSpecifications.hasStatus(status))
                                        .and(UserSpecifications.matchesText(text));
Page<User> page = users.findAll(spec, pageable);       // cần repository extends JpaSpecificationExecutor
```

Điều kiện trả `null` thì bị bỏ qua. Cách này tránh nối chuỗi SQL, an toàn trước SQL injection.

## 3. Phân trang

`Pageable pageable = PageRequest.of(trang, kíchThước, Sort.by(Sort.Direction.DESC, "createdAt"))` → repository trả `Page<T>` (nội dung + tổng số).
Chuyển sang JSON bằng `PageResponse.from(page, mapper)`. Trang đánh số từ 0.

## 4. Transaction và "persistence context"

Trong một `@Transactional`, Hibernate giữ các entity bạn đã nạp ("managed"). Hai hệ quả:

1. **Dirty checking:** sửa trường entity là đủ, lúc commit Hibernate tự sinh `UPDATE`. Không cần `save()` cho entity đã tồn tại.
2. **Bộ nhớ đệm cấp 1:** nạp cùng `id` hai lần trong một transaction trả cùng đối tượng; câu `@Modifying` chạy trực tiếp trên DB **không cập nhật** đối tượng đang giữ.
   Vì thế sau `addRaised(...)` mà muốn đọc số mới phải truy vấn lại, hoặc dùng `@Modifying(clearAutomatically = true)`.

Cấu hình `spring.jpa.open-in-view: false` nghĩa là entity chỉ "sống" trong tầng service; ra tới controller là đã tách khỏi DB nên **không được đọc quan hệ lazy** ở đó (vì vậy dự án dùng DTO).

## 5. Đồng thời: hai kiểu khóa

**Khóa lạc quan (`@Version`)**: mỗi lần sửa, Hibernate thêm `WHERE version = ?` và tăng `version`. Hai người cùng sửa một bản ghi: người sau thất bại với
`ObjectOptimisticLockingFailureException`, dự án đổi thành HTTP **409** (`GlobalExceptionHandler`). Dùng khi xung đột hiếm.

**Khóa bi quan (`SELECT ... FOR UPDATE`)**: khóa dòng, người khác phải chờ. Dùng khi xung đột là chuyện thường, ví dụ webhook gửi lặp:

```java
// donation/infrastructure/PaymentTransactionRepository.java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("select t from PaymentTransaction t where t.transactionRef = :ref")
Optional<PaymentTransaction> findByTransactionRefForUpdate(@Param("ref") String ref);
```

**Cập nhật có điều kiện (nguyên tử ở DB)**: nhanh nhất cho bộ đếm. Giữ chỗ tình nguyện viên không bao giờ vượt số lượng:

```sql
UPDATE volunteer_positions SET approved_count = approved_count + 1
WHERE id = :id AND approved_count < quantity     -- 0 dòng bị ảnh hưởng = đã hết chỗ
```

Test `concurrency_50PeopleApprovedAtOnceForTenSeats_exactlyTenGetIn` chạy 50 luồng và chứng minh đúng 10 người vào.

## 6. Flyway: quản lý phiên bản CSDL

Thư mục [`db/migration`](../src/main/resources/db/migration) chứa `V1__identity_and_storage.sql` ... `V8__volunteer_reminder.sql`. Khi khởi động, Flyway:

1. Tạo bảng `flyway_schema_history` nếu chưa có.
2. Chạy các file **chưa chạy** theo thứ tự số phiên bản, mỗi file một transaction.
3. Ghi nhận checksum. **Sửa file đã chạy sẽ làm khởi động thất bại.**

Quy tắc: muốn đổi cấu trúc DB, **thêm file mới** `V9__ten_thay_doi.sql`, không sửa file cũ. Hibernate chỉ **kiểm tra** khớp (`ddl-auto: validate`):
entity thiếu/sai cột so với DB thì ứng dụng không khởi động, báo rõ cột nào.

## 7. Một vài bẫy

- **N+1 query:** lặp qua danh sách rồi truy vấn từng phần tử (`CampaignAssembler` có bộ đệm trong phạm vi một lần gọi để giảm). Quan sát bằng cách bật `spring.jpa.show-sql=true` khi debug.
- **`@Enumerated(EnumType.ORDINAL)`** (mặc định!) lưu số thứ tự, dễ hỏng; luôn ghi `EnumType.STRING`.
- **Entity có quan hệ hai chiều** dễ gây vòng lặp khi chuyển JSON, nên dự án không trả entity ra ngoài.
- **`null` trong tham số JPQL** (`:x is null or ...`) trên PostgreSQL hay gây lỗi kiểu dữ liệu; dùng Specification hoặc hai hàm riêng.

## Tự kiểm tra
1. Mở `V3__donation_and_finance.sql`: ràng buộc `CHECK` nào bảo vệ `ledger_entries`? Trigger nào chặn sửa/xóa?
2. Trong `Donation.java`, tìm các phương thức đổi trạng thái. Vì sao không có `setStatus`?
3. Viết thêm query method `countByStatus(UserStatus status)` vào `UserRepository` và test nó (xem file 08).
