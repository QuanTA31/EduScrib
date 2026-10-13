---
paths:
  - "be/src/test/**"
---

# Backend — Test

## Hạ tầng (thực tế đang dùng)
- Test tích hợp kế thừa `support/IntegrationTest`: `@SpringBootTest` + `@AutoConfigureMockMvc`, profile `test`, chạy trên **PostgreSQL local DB `eduscrib_test`** (Flyway tự migrate; mật khẩu từ `be/config/application.yml` hoặc `DB_PASSWORD`; đổi URL bằng `TEST_DB_URL`), mỗi test `@Transactional` → rollback. Chưa dùng Testcontainers (thêm = dependency mới → hỏi user).
- Helper: `createTeacher(name)` → userId · `createStudentAccount(name)` → `[userId, studentId]` · `createClass(teacherId, name, feeModel, fee, startDate)` (lịch T2 + T5 18:00–19:30) · `createManagedStudent(teacherId, name, classId)` → studentId · `enrollAccount(teacherId, studentId, classId[, enrolledOn])` · `bearer(userId, role)` → giá trị header `Authorization`. Mẫu ca "GV B nhận 404": `TenantIsolationTest`.
- Có thể thêm unit test thuần (JUnit/Mockito sẵn trong `spring-boot-starter-test`) cho logic tính toán độc lập (`GradingEngine`, `ExcelTemplateEngine`, `QuestionTextParser`…).

## File test theo miền (`be/src/test/java/org/example/be/`)
| File | Phủ |
|---|---|
| `TenantIsolationTest` | GV B không đọc/sửa dữ liệu GV A: lớp, roster, buổi, bảng điểm, học viên, điểm danh, phiếu, học phí riêng… |
| `ScreenFeaturesIsolationTest` | cô lập tenant cho endpoint V5 + JSON kiểu FE cũ (thiếu field mới) vẫn chạy |
| `BusinessRulesTest` | quy tắc lớp/lịch/học phí nền |
| `GradebookPublicationTest` | điểm tổng chỉ công bố khi mọi đầu điểm công bố, tự ẩn khi ẩn/thêm đầu điểm, view `student_visible_grades_view` + báo cáo tháng không lộ điểm tổng, cô lập tenant |
| `PerStudentTuitionTest` | học phí riêng, tăng/giảm, thêm/bớt buổi theo mô hình, gói trả trước |
| `InvoiceRulesTest` | ngày thu (chặn tương lai), huỷ khoản thu gỡ/áp lại ưu đãi đóng sớm, lập phiếu bỏ qua HV tạm nghỉ/0 buổi/kỳ chồng lấn (số liệu theo lý do), sửa nháp giữ liên kết điều chỉnh, chặn miễn phí buổi ở lớp tháng/gói, cô lập tenant |
| `AssessmentTest` | phân vùng, đáp án, phát hành, chấm lại; dán nhanh + bốc ngẫu nhiên; làm bài bằng link → tự chấm → chuyển điểm (chuyển lại không tạo cột trùng, tự ghép theo tên); bài chỉ cho học viên của lớp; không lộ đáp án; cô lập tenant |
| `AccountFeaturesTest` | quên mật khẩu, Google (mock `GoogleTokenVerifier`), 2FA, iCal, gộp hồ sơ, mua gói, dọn tài khoản, góp ý không lộ ghi chú admin, khoá tạm admin + bộ đếm mã 2FA, quên mật khẩu admin bị bỏ qua, claim `pwd`, `ADMIN_RESET_PASSWORD` |
| `AdminSecurityTest` | admin bắt buộc 2FA (`@TestPropertySource` `eduscrib.admin.require-two-factor=true`): 403 `TWO_FACTOR_SETUP_REQUIRED`, thiết lập → vào được, không tắt được, GV/HV không bị ảnh hưởng, `bearer()` không claim |
| `ReportsAndMaterialsTest`, `ReportPreviewTest` | mẫu Excel + xem trước (có cô lập tenant), báo cáo tháng, tài liệu + tìm kiếm |
| `GradePeriodsTest` (unit thuần), `GradeComponentPeriodTest` | chuẩn hoá + nhãn kỳ chấm điểm; tạo/sửa đầu điểm có kỳ, giữ kỳ khi `periodType` null, sao chép/mẫu không mang kỳ, cô lập tenant |
| `ReportGradesTest` | báo cáo nguồn GRADES: chọn đầu điểm theo thứ tự (`componentIds`), `{{component_N.period}}`, ô trống khi thiếu điểm, 400/404, cô lập tenant |
| `ScreenFeaturesTest` | chức năng V5: chuyên cần, đơn xin nghỉ, học viên, ưu đãi đóng sớm, đề nhiều lớp, bảng điểm (so khớp view DB), zip tài liệu, portfolio/lead, admin + job báo cáo |
| `RemainingFeaturesTest` | V8: giảm giá cả lớp (+ cô lập), ghi chú điểm + mẫu bảng điểm, yêu cầu xoá dữ liệu, góp ý trùng + ảnh |
| `AdminToolsTest` | thao tác xử lý sự cố của admin, chạy thử dọn tài khoản không đổi dữ liệu, nhật ký giáo viên cô lập tenant |
| `MaintenanceJobsTest` | job dọn dữ liệu, khoá job giữa instance, nhắc học phí chỉ gửi 1 lần |
| `PayosSignatureTest` | unit: chữ ký PayOS tạo link + webhook (`PayosSignature`), mô tả ≤ 9 ký tự |
| `PayosPaymentTest` | PayOS (mock `@MockitoBean PayosGateway`): kết nối GV, link học viên/công khai/gói, webhook (chữ ký, idempotent, cô lập token), đối soát không ghi trùng với webhook, NEEDS_REVIEW |
| `PlanQuotaTest` | giới hạn học viên/lớp/dung lượng theo gói (kể cả đường kích hoạt lại, mở lại lớp, mẫu Excel, ảnh trang GT), mua/gia hạn dung lượng mua thêm (add-on), vượt giới hạn sau hết hạn vẫn giữ dữ liệu, cô lập tenant |
| `DatabaseSchemaTest` | baseline: 6 schema, số bảng/view theo schema, bảng/cột đã bỏ không còn, trigger `updated_at`, 21 bảng xoá mềm, seed gói + dung lượng, sequence PayOS |
| `BeApplicationTests` | context khởi động |

## Quy tắc
- Mỗi endpoint mới có ca "user A không đọc/sửa được dữ liệu user B" → **404** (xem `backend/tenant-isolation.md`) — thêm vào file của miền hoặc file test mới.
- Mỗi method test có Javadoc tiếng Anh. Response không được lộ bí mật (hash, token, đáp án đúng khi đang làm bài).
- Chạy test chỉ khi user yêu cầu hoặc ở Phase 3 của quy trình multi-agent: `cd be && ./mvnw test -Dtest=XxxTest` (hẹp) → `./mvnw test` (toàn bộ). Chi tiết lỗi: `be/target/surefire-reports/`.

## Bẫy đã gặp (thêm bẫy test mới vào đây)
- Service đọc bằng `JdbcClient`/view ngay sau khi ghi bằng JPA trong cùng transaction test → `entityManager.flush()` trước.
- Ca phụ thuộc tháng (học phí, báo cáo tháng): truyền ngày tường minh (`enrollAccount(..., enrolledOn)`) — `ReportsAndMaterialsTest` từng hỏng vào ngày 1 hằng tháng.
- Đổi record/constructor dùng chung → `./mvnw clean compile` (incremental có thể không báo lỗi ở test/devdata).
- Body đăng nhập: `{"identifier": …, "password": …}` (không phải `login`).
- `eduscrib_test` còn lịch sử Flyway cũ (báo lệch checksum / "applied migration not resolved locally", vd. sau đợt squash 2026-10-13) → reset: `java -cp ~/.m2/repository/org/postgresql/postgresql/42.7.13/postgresql-42.7.13.jar .claude/scripts/db/ResetDb.java eduscrib_test` (ở gốc repo).
- Job chạy trong transaction của test dùng chung persistence context: entity đã nạp không được đọc lại từ DB → sau `@Modifying` update phải cập nhật cả bản trong bộ nhớ (xem `PaymentReminderService.send`).
