# 09. Bảng tra annotation

Annotation là "nhãn" để framework đọc. Bảng này gom các annotation xuất hiện trong dự án.

## Spring Core
| Annotation | Ý nghĩa |
|---|---|
| `@SpringBootApplication` | Lớp khởi động: bật quét bean + tự cấu hình |
| `@Component` / `@Service` | Khai báo bean (chung / nghiệp vụ) |
| `@Configuration`, `@Bean` | Tự khai báo bean bằng code |
| `@Value("${khoa:macDinh}")` | Inject một giá trị cấu hình |
| `@ConfigurationProperties(prefix = "...")` | Nạp nhóm cấu hình vào record/lớp |
| `@ConfigurationPropertiesScan` | Tự tìm các lớp `@ConfigurationProperties` |
| `@Profile("!prod")` | Bean chỉ tồn tại ở profile chỉ định |
| `@ConditionalOnProperty/MissingBean/Expression` | Tạo bean có điều kiện |
| `@Primary` | Bean ưu tiên khi có nhiều bean cùng kiểu |
| `@Order` | Thứ tự chạy (filter...) |
| `@EventListener` | Hàm nhận sự kiện |
| `@Scheduled`, `@EnableScheduling` | Chạy định kỳ |
| `@Cacheable`, `@CacheEvict`, `@EnableCaching` | Cache / xóa cache |
| `@Transactional` | Bọc trong transaction (`readOnly`, `noRollbackFor`, `propagation`) |

## Web
| Annotation | Ý nghĩa |
|---|---|
| `@RestController` | Controller trả JSON |
| `@RequestMapping("/x")` | Tiền tố URL |
| `@GetMapping/@PostMapping/@PutMapping/@PatchMapping/@DeleteMapping` | Phương thức HTTP + đường dẫn |
| `@PathVariable` | Lấy `{x}` trong URL |
| `@RequestParam` | Lấy `?x=...` |
| `@RequestBody` | Thân JSON → đối tượng |
| `@Valid` | Bật kiểm tra dữ liệu |
| `@RestControllerAdvice` | Xử lý lỗi/ cấu hình dùng chung cho mọi controller |
| `@ExceptionHandler` | Hàm bắt một loại exception |
| `@AuthenticationPrincipal` | Lấy người dùng hiện tại |
| `@PreAuthorize("hasRole('ADMIN')")` | Phân quyền theo phương thức |

## Validation (jakarta.validation)
`@NotNull`, `@NotBlank`, `@NotEmpty`, `@Size(min,max)`, `@Min`, `@Max`, `@Positive`, `@PositiveOrZero`, `@DecimalMin`, `@Email`, `@Pattern(regexp)`, `@Valid`; tự tạo bằng `@Constraint` (xem `@StrongPassword`).

## JPA / Hibernate
| Annotation | Ý nghĩa |
|---|---|
| `@Entity`, `@Table(name)` | Bảng |
| `@Id`, `@GeneratedValue(strategy = IDENTITY)` | Khóa chính tự tăng |
| `@Column(name, nullable, updatable, insertable)` | Cột |
| `@Enumerated(EnumType.STRING)` | Lưu enum bằng tên |
| `@ManyToMany`, `@ManyToOne`, `@OneToMany`, `@JoinTable`, `@JoinColumn` | Quan hệ |
| `@MappedSuperclass` | Lớp cha chứa trường chung |
| `@Version` | Khóa lạc quan |
| `@PrePersist`, `@PreUpdate` | Hàm chạy trước khi insert/update (gán `createdAt`...) |
| `@JdbcTypeCode(SqlTypes.JSON)` | Cột JSONB ↔ `Map` |
| `@Query`, `@Param`, `@Modifying` | Truy vấn tự viết / tham số / câu ghi |
| `@Lock(PESSIMISTIC_WRITE)` | `SELECT ... FOR UPDATE` |

## Lombok
| Annotation | Sinh ra |
|---|---|
| `@Getter` | Getter cho mọi trường |
| `@NoArgsConstructor(access = PROTECTED)` | Constructor không tham số (cho Hibernate) |
| `@RequiredArgsConstructor`, `@Builder`, `@Slf4j` | Constructor cho trường `final` / Builder / biến `log` (dự án ít dùng) |

## MapStruct và OpenAPI
`@Mapper(componentModel = "spring")`, `@Mapping(target, expression)`; `@Operation`, `@Tag`, `@SecurityRequirement`, `@OpenAPIDefinition`, `@SecurityScheme`.

## Test
| Annotation | Ý nghĩa |
|---|---|
| `@Test` | Hàm test (JUnit 5) |
| `@ParameterizedTest` + `@ValueSource`/`@CsvSource` | Test nhiều giá trị |
| `@BeforeEach` | Chạy trước mỗi test |
| `@SpringBootTest` | Khởi động toàn bộ ứng dụng |
| `@AutoConfigureMockMvc` | Có `MockMvc` |
| `@ActiveProfiles("test")` | Dùng profile test |
| `@Import(...)` | Nạp thêm cấu hình cho test |
| `@RecordApplicationEvents` | Ghi lại sự kiện đã phát để kiểm tra |
| `@TestConfiguration`, `@ServiceConnection` | Cấu hình riêng cho test / tự nối container DB |
| `@AnalyzeClasses`, `@ArchTest` | Test kiến trúc (ArchUnit) |
