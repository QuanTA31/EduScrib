---
paths:
  - "be/**"
---

# Backend — Bản đồ code, kiến trúc & quy tắc

## Bản đồ (`be/src/main/java/org/example/be/`)
**Tầng trước, module sau:** `<tầng>/<module>/<Tên>.java` với tầng ∈ `controller`, `dto`, `entity`, `repository`, `service`. Mỗi tầng **luôn** có package con theo module, kể cả khi module chỉ có 1 file ở tầng đó (vd. `controller/calendar/CalendarFeedController`, `service/classroom/ClassroomAccess`, `entity/storage/StoredFile`); module không có file ở tầng nào thì không tạo package đó. File mới đặt đúng `<tầng>/<module>/`; không đặt class thẳng trong tầng — ngoại lệ duy nhất `entity/BaseEntity`, `dto/PageResponse`.

- **`auth/`** (cùng cấp `controller/`): module auth gom riêng theo tầng `auth/{controller,dto,entity,repository,service,event,security}` (vd. `auth/entity/User`, `auth/event/UserSignedInEvent`, `auth/security/JwtService`) — không tạo `controller/auth`, `entity/auth`…
- **Cấp gốc khác:** `exception/`, `config/`, `util/` (hạ tầng, xem mục dưới) · `devdata/` (seed demo). Không có `common/`, `event/` cấp gốc — event (ngoài auth) đặt cạnh service phát ra nó.
- DTO gom theo module trong `XxxDtos` (record lồng nhau). Module ≈ schema PostgreSQL (`auth` → `identity`, `user` → `profile`, còn lại cùng tên; thêm schema `common`, `public_site`). Nguồn sự thật schema: `src/main/resources/db/migration/`.

| Endpoint (sau `/api/v1`) | Module · Controller (file `controller/<module>/<Tên>.java`) | Service chính (`service/<module>/`) |
|---|---|---|
| `/auth/**` (login, register, refresh, logout, me, google, 2fa, forgot/reset/change-password, onboarding, config) | `auth` · `AuthController` | `AuthService`, `PasswordResetService`, `GoogleAuthService` (+ `GoogleTokenVerifier`), `TwoFactorService`, `PasswordPolicy` |
| `/teacher/classes`, `/classes/{id}/{schedule,sessions,status,join-code}`, `/sessions`, `/attendance`, `/absence-requests`, `/subjects` | `classroom` · `TeacherClassController` | `ClassroomService`, `SessionService`, `SessionGenerator`, `AttendanceStatsService`, `AbsenceRequestService`, `ClassroomAccess` |
| `/teacher/students`, `/join-requests`, `/enrollments`, `/classes/{id}/{roster,enrollments}` | `user` · `TeacherStudentController` | `TeacherStudentService` (kể cả `mergeStudents`) |
| `/teacher/tuition`, `/invoices` (+ `/invoices/{id}/payment-link` — link `/pay/:token`), `/enrollments/{id}/…` (học phí riêng, gói), `/surcharges`, `/adjustments`, `/discounts`, `/class-discounts`, `/bank-accounts`, `/payment-reminder-settings`, `/classes/{id}/{tuition-policy,discounts}` | `finance` · `TeacherFinanceController` | `TuitionTermsService` (+ `TuitionTerms`: chính sách lớp + ghi đè theo học viên), `TuitionPolicyService`, `EnrollmentTuitionService`, `PrepaidPackageService`, `InvoiceService`, `InvoicePdfService`, `ClassDiscountService`, `TuitionNotifier`, `PaymentReminderService` |
| `/teacher/classes/{id}/{gradebook,grade-components,grade-scores,grade-settings,final-grade,grade-templates}`, `/grade-items`, `/grade-components`, `/grade-templates` | `grading` · `TeacherGradebookController` | `GradebookService`, `GradeTemplateService`, `GradePeriods` (chuẩn hoá + nhãn kỳ chấm điểm, dùng chung với reporting) |
| `/teacher/question-partitions`, `/questions`, `/tests`, `/test-share-links`, `/test-attempts`, `/subject-options` | `assessment` · `TeacherAssessmentController` | `QuestionPartitionService` (+ `PartitionTree`), `QuestionBankService` (+ `QuestionTextParser`, `QuestionMapper`, `DocxTextExtractor`), `TestService`, `GradingEngine`, `TopicMasteryService` |
| `/public/tests`, `/public/attempts`, `/student/tests`, `/student/test-attempts` | `assessment` · `TestTakingController` | `TestTakingService` |
| `/teacher/report-templates`, `/report-exports`, `/monthly-reports`, `/student/monthly-reports` | `reporting` · `ReportingController` | `ReportTemplateService`, `ExcelTemplateEngine` (`{{…}}`, dòng lặp `{{row.*}}`), `ReportDataService` (5 nguồn dữ liệu), `MonthlyReportService`, `MonthlyReportPdfService` |
| `/teacher/materials`, `/material-folders`, `/material-tags`, `/student/materials` | `material` · `MaterialController` | `MaterialService` |
| `/student/{overview,sessions,attendance,grades,tuition,invoices,packages,classes,join-requests,absence-requests,profile,claim-profile}` | `portal` · `StudentPortalController` | `StudentPortalService` |
| `/public/teachers`, `/teacher/profile`, `/teacher/leads` | `portfolio` · `PortfolioController` | `PortfolioService`, `TeacherPageService` |
| `/teacher/billing` (+ `/billing/storage-addon-requests`, `/billing/storage-addons/{id}/renewal-requests`), `/teacher/subscription`, `/teacher/usage`, `/public/plans`, `/public/storage-addons`, `/admin/plans`, `/admin/storage-addons`, `/admin/subscription-payments` | `subscription` · `SubscriptionController` | `SubscriptionService` (tính năng/giới hạn theo gói, đổi giá), `SubscriptionBillingService` (mua/gia hạn gói + dung lượng mua thêm, xác nhận), `PlanQuotaService` (đếm/chặn học viên, lớp, dung lượng — mọi điểm thêm mới gọi qua đây), `StorageAddonService` (danh mục add-on, add-on của giáo viên, giá theo ngày còn lại, hết hạn/nhắc) |
| `/admin/{overview,users,feedback,cleanup-cases,deletion-requests,audit-logs,system-stats}` | `administration` · `AdminController` | `AdminService`, `AccountCleanupService`, `DataDeletionRequestService`, `FeedbackService` |
| `/feedback/**`, `/account/deletion-requests` | `administration` · `FeedbackController`, `DataDeletionController` | `FeedbackService`, `DataDeletionRequestService` |
| `/teacher/payos`, `/student/invoices/{id}/payos-checkout`, `/teacher/billing/requests/{id}/payos-checkout`, `/public/invoice-payments/{token}`, `/public/payos/checkouts/{ref}`, `/admin/payos/confirm-webhook` · webhook `/public/payos/webhooks/{system,teachers/{token}}` | `payment` · `PayosController`, `PayosWebhookController` | `TeacherPayosAccountService` (khoá mã hoá `SecretCipher`), `PayosCheckoutService` (tạo link, đối soát, ghi tiền), `PayosWebhookService`, `PayosGateway` → `HttpPayosGateway` (RestClient), `PayosSignature` (HMAC) |
| `/teacher/dashboard`, `/teacher/audit-logs` | `dashboard` · `TeacherDashboardController` | `TeacherDashboardService`, `service/audit/AuditLogQueryService` |
| `/notifications/**` | `notification` · `NotificationController` | `NotificationService` |
| `/account/calendar-feed`, `/public/calendar/{token}.ics` | `calendar` · `CalendarFeedController` | `CalendarFeedService`, `IcsWriter` |

- **`auth/security/`:** `SecurityConfig` (chặn role theo prefix), `AuthenticatedUser`, `JwtService`, `JwtAuthenticationFilter`, `Totp`, `SecretCipher` AES-GCM.
- **Hạ tầng dùng chung:** `exception/` (`ApiException`, `GlobalExceptionHandler`) · `config/EduscribProperties` (cấu hình `eduscrib.*`: app-url, mail, storage, google, billing, cleanup, retention, payos) · `util/` (`SecureTokens`, `Slugs`, `Downloads`, `PdfKit`, `ExcelKit`) · `entity/storage/StoredFile` + `repository/storage/StoredFileRepository` + `service/storage/` (`StorageService` → `LocalDiskStorageService`, bảng `stored_files`) · `service/scheduling/ScheduledJobLock` (advisory lock PostgreSQL) · `service/audit/` (`AuditLogService` ghi, `AuditLogQueryService` đọc) + `dto/audit/AuditDtos` · `dto/PageResponse`, `entity/BaseEntity` · `service/classroom/AttendanceChangedEvent`.
- **Job** (`@Scheduled`, giờ VN; đều khoá bằng `ScheduledJobLock` hoặc `SKIP LOCKED`): 00:30 `SessionGenerator` (sinh buổi 8 tuần trượt) · 03:00 `AccountCleanupService` · 03:30 `DataRetentionService` (xoá dữ liệu hết hạn lưu) · 06:00 ngày 1 `MonthlyReportJob` (nháp báo cáo tháng) · 07:30 `SubscriptionBillingService` (nhắc gia hạn, hết hạn về Free, nhắc/hết hạn dung lượng mua thêm) · 08:00 `PaymentReminderService`, `PriceChangeReminderJob` · mỗi 30 s `EmailService` (gửi outbox, thử 3 lần; mail tắt thì chỉ log) · mỗi 60 s `TestTakingService` (nộp lượt hết giờ) · hằng giờ `LocalDiskStorageService` (dọn tệp) · khi khởi động: `SubscriptionBillingService.expireOnStartup` hạ gói hết hạn.
- **Event:** `service/classroom/AttendanceChangedEvent` (phát từ `SessionService`) → `service/finance/PrepaidPackageService` (trừ buổi gói) · `service/subscription/SubscriptionPaymentClosedEvent` (phát từ `SubscriptionBillingService` khi huỷ/xác nhận/từ chối yêu cầu gói) → `service/payment/PayosCheckoutService` (huỷ link PayOS đang mở) · `auth/event/UserSignedInEvent` (phát từ `AuthService`) → `service/administration/AccountCleanupService` (huỷ hồ sơ dọn tài khoản).
- **Khác:** `service/administration/AdminBootstrap` (tạo admin duy nhất), `service/subscription/PlanDefaultsBootstrap` (chỉ profile `prod`: seed giới hạn/tính năng/mô tả/giá 4 gói + nâng giá add-on dung lượng khi còn nguyên giá seed V11; chỉ điền chỗ còn trống nên không đè phần admin đã sửa; không dùng migration vì test/dev dựa vào gói rỗng của V1), `devdata/{DevDataSeeder,DevDemoExtras}` (seed demo, chỉ profile `dev`). Resources: `application.yml` (+ `-dev`, `-test`, `-prod`), `db/migration/`, `fonts/` (Be Vietnam Pro cho PDF).

## Quy tắc code
- Controller mỏng: chỉ nhận request, validate (`@Valid`), gọi service. Logic nằm ở service. Danh tính người gọi: `AuthenticatedUser.currentUserId()`.
- **Không bao giờ trả Entity ra API** — dùng DTO dạng Java `record`.
- Constructor injection qua `@RequiredArgsConstructor` (Lombok). Không dùng field `@Autowired`.
- Entity: dùng `@Getter @Setter`, **không** dùng `@Data`. Entity map `@Table(schema = "...", name = "...")`. Ưu tiên cột id (`Long teacherId`) thay vì quan hệ JPA để truy vấn rõ ràng.
- Entity thường kế thừa `entity/BaseEntity` (`id`, `createdAt`, `updatedAt`). **Xoá mềm:** bảng có cột `deleted_at` (23 bảng) thì xoá = đặt `deletedAt`, mọi query lọc chưa xoá — mẫu `findByIdAndTeacherIdAndDeletedAtIsNull(id, teacherId)`.
- Bảng có khoá chính gán sẵn (vd. `teacher_profiles.user_id`): `save()` sẽ `merge` và **trả về bản khác** — luôn dùng giá trị trả về.
- Trộn JPA và `JdbcClient` trong cùng transaction: `flush()` trước khi SQL thuần đọc/tham chiếu dữ liệu vừa ghi bằng JPA; không `UPDATE` bằng SQL thuần trên entity đang được JPA quản lý.
- `@Transactional(readOnly = true)` cho service đọc; `@Transactional` cho ghi.
- ID: **`Long` tự tăng** (`BIGINT GENERATED BY DEFAULT AS IDENTITY`). ID dễ đoán nên bảo mật dựa vào kiểm tra quyền ở service (`ClassroomAccess` trả 404 nếu không thuộc giáo viên); link public dùng token/slug.
- Thời gian: `Instant` ↔ `timestamptz`; `LocalTime` ↔ `time` (không đặt `hibernate.jdbc.time_zone`, sẽ làm lệch cột `time`). Tiền: `long` (VND).
- Enum lưu dạng `STRING`.
- Cột `CHAR(n)` (hash token) cần `@JdbcTypeCode(SqlTypes.CHAR)`; cột `jsonb` dùng `@JdbcTypeCode(SqlTypes.JSON)` + `String`, (de)serialize bằng `JsonMapper` (Jackson 3).
- Repository lồng trong class khác **không** được Spring Data quét — mỗi repository một file.
- Module gọi module khác qua service; phản ứng theo sự kiện dùng `ApplicationEventPublisher` + `@EventListener` (danh sách event: mục Bản đồ).
- Tệp: luôn qua `StorageService` (không đọc/ghi đĩa trực tiếp); tải xuống trả `ResponseEntity<byte[]>` qua `Downloads` (tên tệp UTF-8).

## Comment
- **Mỗi hàm (method) đều phải có comment** ngay phía trên — kể cả `private`, method trong controller, service, repository (query tuỳ biến), component, job, listener. Comment bằng **tiếng Anh** (theo `workflow.md`).
- Dùng Javadoc `/** ... */`: 1–2 câu nói hàm làm gì và vì sao; thêm `@param` / `@return` / `@throws` khi ý nghĩa không hiển nhiên từ tên (vd. đơn vị tiền, quy tắc làm tròn, trả 404 khi không thuộc giáo viên).
- Controller: ghi rõ endpoint và ai được gọi (role), vd. `/** GET /api/v1/teacher/classes/{id} — teacher only; returns 404 if the class belongs to another teacher. */`.
- Ghi lại quy tắc nghiệp vụ / ràng buộc không nhìn thấy từ code (cô lập tenant, side effect như phát event, gửi email, trừ buổi gói).
- Không áp dụng cho method sinh tự động (Lombok getter/setter, accessor của `record`) và method Spring Data suy ra từ tên (`findByIdAndTeacherId`) — trừ khi có điểm cần lưu ý.
- Sửa hàm thì cập nhật comment tương ứng; comment sai còn tệ hơn không có.

## Bẫy đã gặp (thêm bẫy BE mới vào đây)
- **Jackson 3** (`tools.jackson.databind.json.JsonMapper`, không phải `com.fasterxml`): field nguyên thuỷ (`boolean`/`int`) trong request record mà client không gửi → lỗi. Thêm field vào request đã có: đặt **cuối** record, kiểu bọc (`Boolean`/`Integer`), null = giữ nguyên/mặc định, thêm constructor phụ với số tham số cũ (test/devdata vẫn gọi được) — nếu không FE cũ hỏng.
- **Gọi method `@Transactional` từ method khác trong cùng class → không có transaction** (proxy bị bỏ qua). Job `@Scheduled` cần transaction: `TransactionTemplate` (xem `AccountCleanupService.daily`) hoặc đặt `@Transactional` ngay trên method `@Scheduled`.
- Job `@Scheduled` mới: bọc `ScheduledJobLock.runExclusively(...)` (hoặc `tryLockForTransaction` nếu cả job là một transaction); hàng đợi xử lý từng dòng dùng `for update skip locked`.
- Token dùng một lần (reset mật khẩu…): `setUsedAt` trên entity + `flushAutomatically`, nếu không token dùng lại được.
- Query theo học viên trên `test_attempts`: `student_id = ? or (student_id is null and matched_student_id = ?)` — không dùng `coalesce(...) = ?` (mất index).
- Chuyển điểm bài kiểm tra sang bảng điểm: dùng lại đầu điểm mặc định rỗng thay vì tạo mới (tránh điểm tổng null).
- Body đăng nhập dùng trường `identifier` (không phải `login`).
- `XWPFParagraph.getText()` không gồm số thứ tự tự động của Word ("Câu 1.", "A.") — xem `DocxTextExtractor`. Kiểm tra `.docx` theo đuôi + chữ ký ZIP, không tin `Content-Type`.
- `./mvnw compile` incremental có lúc không báo lỗi khi đổi constructor record → `./mvnw clean compile`.
- Gọi HTTP mà bên kia gọi ngược lại ngay (PayOS `confirm-webhook` gửi thử tới webhook) → commit dữ liệu trước (`TransactionTemplate`), không gọi trong cùng transaction (xem `TeacherPayosAccountService.connect`).
- Đường webhook/ghi tiền tự động không ném `ApiException` trong service `@Transactional` lồng (exception đánh dấu rollback-only cả transaction ngoài) — trả kết quả (`GatewayPaymentResult`, `boolean confirmByGateway`).
- PayOS: webhook (1 giao dịch, có `reference`) và đối soát GET (chỉ có tổng `amountPaid`) có thể báo cùng một khoản tiền → không cộng hai nguồn; tiền đã tính = max(tổng webhook khác reference, amountPaid lớn nhất), chỉ ghi phần chênh (`PayosCheckoutService.count`). Không dựa vào mã lỗi số của PayOS (không được tài liệu hoá) — mọi `code != "00"` là lỗi chung.
- PayOS — thứ tự khoá: webhook/`status()` khoá checkout → phiếu/`subscription_payments`; tạo link + admin xác nhận/từ chối khoá phiếu/payment → checkout. Ngược chiều nên có thể deadlock hiếm (PostgreSQL huỷ 1 tx, tiền an toàn vì rollback, PayOS tự gửi lại webhook). Mọi đường ghi tiền/đổi trạng thái phiếu, yêu cầu gói phải đọc bằng khoá dòng (`requireLockedInvoice`, `pendingPayment ... for update`). Đổi `clientId` PayOS → đối soát link CANCELLED của tài khoản cũ luôn lỗi (chỉ còn webhook) — muốn triệt để phải lưu fingerprint tài khoản theo checkout.
- `TeacherProfile.storageUsedBytes` là cache chỉ đọc (`insertable/updatable = false`) — ghi qua `PlanQuotaService.refreshStorageUsage`; thêm tệp do giáo viên tải lên (tài liệu, mẫu Excel, ảnh trang GT) phải gọi `requireStorage` trước và `refreshStorageUsage` sau. Thêm học viên/lớp (kể cả kích hoạt lại, mở lại lớp) phải gọi `requireStudentSlot`/`requireClassSlot` trong cùng transaction, trước khi ghi.
- Đọc gói đang dùng luôn lọc `current_period_end is null or current_period_end > now()` (không trông job 07:30); đường mua/gia hạn (`SubscriptionBillingService.currentSubscription`…) vẫn đọc dòng thô để gia hạn tiếp nối đúng.
- Buổi huỷ do đổi trạng thái lớp (tạm dừng/kết thúc) đánh dấu `class_sessions.cancelled_by_class_status`; mở lại lớp chỉ khôi phục các buổi này (`ClassroomService.restoreSessionsCancelledByStatus`), `SessionGenerator` bỏ qua slot đã có buổi kể cả đã huỷ.
- Báo cáo GRADES: slot `component_N` = thứ tự `ExportRequest.componentIds` (null/rỗng = theo `display_order`, tối đa 10; id ngoài lớp → 404); `row.final_score` không tính lại theo tập chọn; nhãn kỳ (`periodLabel`, `{{component_N.period}}`) chỉ sinh ở `GradePeriods`. `ComponentRequest` có 2 ctor phụ (4 và 6 tham số), `ExportRequest` có ctor phụ 4 tham số — giữ khi đổi record. Sửa đầu điểm với `periodType` null = giữ kỳ cũ. `List.of(...).contains(null)` ném NPE — kiểm tra null bằng stream.
