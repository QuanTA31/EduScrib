<!--
  ⛔ PROTECTED FILE — CLAUDE: KHÔNG BAO GIỜ XOÁ, ĐỔI TÊN HOẶC DI CHUYỂN FILE NÀY.
  Chỉ được cập nhật nội dung (thêm/sửa mục) khi cấu trúc dự án thay đổi.
  Muốn xoá phải có yêu cầu rõ ràng, trực tiếp từ người dùng trong chính phiên đó.
-->

# EduScrib — Cấu trúc dự án & chức năng từng thư mục

> ⛔ **Claude: file này KHÔNG BAO GIỜ được xoá, đổi tên hay di chuyển.** Chỉ cập nhật nội dung.
> Cập nhật file này mỗi khi thêm/đổi tên/xoá package hoặc thư mục chính.
> Tiến độ & việc tiếp theo: `PROGRESS.md`. Quyết định sản phẩm: `README.md`, `features.md`.

## 1. Tổng quan monorepo

```
EduScrib/
├── CLAUDE.md          # Bootstrap cho Claude (tự nạp mỗi phiên): trạng thái, cách chạy, bản đồ rút gọn
├── .claude/rules/     # Quy tắc chi tiết (workflow, product, backend, frontend)
├── .claude/agents/    # Subagent multi-agent: architect, coder, tester, reviewer + product-analyst (CLAUDE.md § Quy trình multi-agent)
├── .claude/scripts/   # agent-diff.sh — diff thay đổi của task cho reviewer; db/ — reset DB, chụp catalog (Java, không cần psql)
├── start-dev.bat      # Bấm đúp để chạy cả BE + FE (cần PostgreSQL đang chạy)
├── stop-dev.bat       # Bấm đúp để tắt BE + FE đã chạy bằng start-dev.bat
├── .mcp.json          # MCP Stitch (thiết kế màn hình)
├── deploy/            # Deploy production: docker-compose.yml, .env.example, backup.sh
├── .github/workflows/ # CI/CD: build image (GHCR) + deploy lên VM qua SSH
├── docs/              # Tài liệu sản phẩm, tiến độ, checklist kiểm thử
├── design-refs/       # Thiết kế tham khảo (Stitch) — gitignore
├── be/                # Backend: Spring Boot 4.1 · Java 21 · Maven · PostgreSQL · Flyway · Redis · JWT
└── fe/                # Frontend: React 19 · Vite 8 · JavaScript (JSX)
```

| Thư mục | Chức năng |
|---|---|
| `CLAUDE.md` | Bootstrap mỗi phiên: sản phẩm + vai trò, trạng thái, cách chạy/test + demo, bản đồ code rút gọn, bảng tra cứu docs, bản đồ rules, quy trình multi-agent |
| `.claude/rules/workflow.md` | Quy tắc làm việc: tiếng Việt, hỏi trước khi thêm dependency, không tự commit |
| `.claude/rules/product/` | `roadmap.md` (lộ trình), `features-no-paid-ai.md` (tính năng theo module, không AI trả phí) |
| `.claude/rules/backend/` | `architecture` (+ bản đồ endpoint → controller → service, job, event, bẫy BE), `tenant-isolation`, `api-conventions`, `database`, `config-and-dependencies`, `testing` (+ file test theo miền, bẫy test) |
| `.claude/rules/frontend/` | `stack-and-structure` (+ bản đồ route, hook, component, bẫy FE), `design-system`, `responsive`, `scroll-animation`, `ui-screenshot-verification` |
| `.claude/agents/` | Định nghĩa subagent (frontmatter model/effort/tools + chuẩn làm việc): `architect` (ghi `.claude/PLAN.md`), `coder`, `tester` (ghi `.claude/TEST_REPORT.md` khi fail), `reviewer` (APPROVE/REQUEST_CHANGES); ngoài pipeline: `product-analyst` (đánh giá màn hình + chức năng, research, ghi `.claude/analysis/<ngày>-<phạm-vi>.md`). Quy trình: `CLAUDE.md` § Quy trình multi-agent. `PLAN.md`/`TEST_REPORT.md`/`analysis/` là file tạm (gitignore) |
| `.claude/scripts/agent-diff.sh` | Lưu baseline cây làm việc (kể cả file untracked) và in diff thay đổi của task cho reviewer; không đụng index/HEAD |
| `.claude/scripts/db/` | Công cụ Java single-file (JDK 21 + driver PostgreSQL trong `~/.m2`, không thêm dependency): `ResetDb.java` (xoá + tạo lại `eduscrib_test` / `eduscrib --yes`), `CatalogDump.java` (chụp catalog schema/bảng/cột/ràng buộc/index/view/trigger/seed ra text đã sort để `diff`; `--map-legacy` đổi tên schema cũ trước 2026-10-13) |
| `docs/` | `README.md` (quyết định đã chốt, cách chạy), `PROGRESS.md` (tiến độ, bẫy kỹ thuật), `features.md` (đặc tả module), `auth.md` (đăng nhập), `TEST-CHECKLIST.md` (bản đồ URL + checklist kiểm thử), `DEPLOY-HOME.md` (deploy lên máy nhà sau Cloudflare Tunnel — phương án đang dùng), `DEPLOY-GCP.md` (deploy lên Google Cloud VM, phương án cũ; dùng làm ngữ cảnh cho Claude chat), `DEPLOY-KNOWLEDGE.md` (luồng deploy, vận hành, xem DB qua SSH tunnel, bẫy đã gặp), `PROJECT-STRUCTURE.md` (file này) |
| `deploy/` | Stack production (`web` Caddy + FE tĩnh + HTTPS tự động, `be`, `db` PostgreSQL; DB `eduscrib` trống, không seed demo): `docker-compose.yml`, `.env.example` (mẫu `/opt/eduscrib/.env` trên VM), `backup.sh` (pg_dump + tar file upload, cron). Dockerfile ở `be/Dockerfile`, `fe/Dockerfile` (+ `fe/Caddyfile`) |
| `.github/workflows/deploy.yml` | Push `main`: build `eduscrib-be`/`eduscrib-web` → đẩy GHCR → SSH vào VM (`VM_HOST`, `VM_USER`, `VM_SSH_KEY`) `compose pull && up -d`. Chưa chạy test BE |
| `design-refs/stitch/` | Màn hình thiết kế gốc (`DESIGN.md`, `screenshots/`, `html/`) để đối chiếu UI |

## 2. Backend (`be/`)

```
be/
├── pom.xml
├── mvnw, mvnw.cmd
├── config/                      # application.example.yml (mẫu), application.yml (cục bộ)
└── src/
    ├── main/java/org/example/be/   # code, chia package theo tầng → module (mục 2.1)
    ├── main/resources/
    │   ├── application.yml, -dev, -prod, -test
    │   ├── db/migration/        # Flyway baseline V1–V8 theo miền (2026-10-13): foundation, classroom, learning, subscription, finance, platform, views_and_triggers, seed_data; V9 system_payment_settings (PayOS hệ thống + tài khoản nhận tiền gói) — tiếp theo = V10; KHÔNG sửa migration đã chạy
    │   └── fonts/               # Be Vietnam Pro (PDF)
    └── test/java/org/example/be/   # test tích hợp (mục 2.2)
```

### 2.1 Package (`org.example.be.*`)

Tổ chức **tầng trước, module sau**: `<tầng>/<module>/<Tên>.java`. Mỗi tầng luôn có package con theo module, kể cả khi module chỉ có 1 file ở tầng đó; module không có file ở tầng nào thì không tạo package đó. Luồng: controller → service → repository, DTO tách khỏi entity.

```
org/example/be/
├── BeApplication.java
├── auth/            # module xác thực, gom riêng theo tầng
│   ├── controller/  dto/  entity/  repository/  service/   # service/PasswordConfirmation: nhập lại mật khẩu trước thao tác nhạy cảm
│   ├── event/       # UserSignedInEvent
│   └── security/    # SecurityConfig, JwtService, JwtAuthenticationFilter, AuthenticatedUser, Totp, SecretCipher
├── controller/<module>/   # REST controller
├── dto/<module>/          # XxxDtos (record lồng nhau); dto/PageResponse đặt thẳng
├── entity/<module>/       # JPA entity; entity/BaseEntity đặt thẳng
├── repository/<module>/   # Spring Data repository
├── service/<module>/      # nghiệp vụ, job, event listener; event đặt cạnh service phát ra nó
├── exception/       # ApiException, GlobalExceptionHandler (→ ProblemDetail)
├── config/          # EduscribProperties (cấu hình eduscrib.*)
├── util/            # SecureTokens, Slugs, Downloads (tải tệp), PdfKit, ExcelKit
└── devdata/         # seed demo (chỉ profile dev)
```

Module (tên package con trong từng tầng; cột "Tầng" = các tầng có package của module đó):

| Module | Tầng | Chức năng |
|---|---|---|
| `user` | controller, dto, entity, repository, service | Tài khoản, hồ sơ học viên (kể cả học viên giáo viên tự quản lý không tài khoản), gộp hồ sơ |
| `classroom` | controller, dto, entity, repository, service | Lớp học, lịch tuần, sinh buổi học, điểm danh, mã lớp + duyệt xin vào, đơn xin nghỉ, phòng học; `service/classroom/AttendanceChangedEvent` |
| `calendar` | controller, entity, repository, service | Feed iCal bí mật cho giáo viên/học viên (`/api/v1/public/calendar/{token}.ics`) |
| `finance` | controller, dto, entity, repository, service | Học phí (tháng/buổi/gói trả trước), học phí riêng, giảm/phụ thu, phiếu thu nháp → phát hành → thu, PDF, VietQR, xuất Excel, nhắc nợ 8:00 hằng ngày |
| `assessment` | controller, dto, entity, repository, service | Ngân hàng câu hỏi, đề (thủ công/ngẫu nhiên theo ma trận), làm bài (kể cả link + passcode), chấm tự động + rubric, thống kê, bản đồ năng lực chủ đề |
| `grading` | controller, dto, entity, repository, service | Bảng điểm: đầu điểm, trọng số, công bố theo đầu điểm, nhận điểm từ bài kiểm tra |
| `reporting` | controller, dto, entity, repository, service | Báo cáo Excel theo mẫu (`{{...}}`), báo cáo tháng cho học viên/phụ huynh (+ PDF) |
| `material` | controller, dto, entity, repository, service | Drive tài liệu: thư mục, tag, full-text search, chia sẻ lớp/học viên, dung lượng theo gói |
| `portal` | controller, dto, service | Cổng học viên `/api/v1/student/*`: lịch, điểm, học phí, tài liệu, báo cáo |
| `portfolio` | controller, dto, entity, repository, service | Trang công khai giáo viên `/t/:slug`, đăng ký học (lead) |
| `subscription` | controller, dto, service | Gói & thuê bao: chọn gói, VietQR / PayOS, admin xác nhận, gia hạn, hết hạn về Free, tính năng theo gói; `SubscriptionPaymentClosedEvent`; `PlanQuotaService` (đếm/chặn học viên, lớp, dung lượng theo gói ở mọi đường thêm mới), `StorageAddonService` (dung lượng mua thêm: danh mục, add-on của giáo viên, giá theo ngày còn lại, hết hạn/nhắc), `BillingAccountService` (tài khoản nhận tiền mua gói VietQR admin nhập, ưu tiên env `BILLING_*`) |
| `payment` | controller, dto, entity, repository, service | Thanh toán tự động PayOS (schema `finance`): kết nối PayOS của giáo viên (khoá mã hoá), link thanh toán học phí / gói, webhook có chữ ký, đối soát, ghi nhận tự động (`PayosGateway` → `HttpPayosGateway`, `PayosSignature`); `SystemPayosAccountService` (PayOS hệ thống admin nhập ở app, ưu tiên env, checkout gói nhớ tài khoản tạo ra nó) |
| `administration` | controller, dto, entity, repository, service | Admin duy nhất: người dùng, góp ý, dọn tài khoản không hoạt động, yêu cầu xoá dữ liệu, dọn dữ liệu hết hạn (03:30) |
| `notification` | controller, dto, entity, repository, service | Thông báo in-app, email outbox (thử lại 3 lần) |
| `dashboard` | controller, dto, service | Tổng quan + nhật ký giáo viên |
| `storage` | entity, repository, service | Lưu tệp: `StorageService` → đĩa local, bảng `stored_files` |
| `audit` | dto, service | Nhật ký thao tác (`AuditLogService` ghi, `AuditLogQueryService` đọc) |
| `scheduling` | service | `ScheduledJobLock` — khoá job giữa các instance |

### 2.2 Test (`be/src/test/java/org/example/be/`)

| File | Phủ |
|---|---|
| `TenantIsolationTest` | Giáo viên B không đọc/sửa dữ liệu giáo viên A |
| `BusinessRulesTest` | Quy tắc lớp/lịch/học phí nền |
| `PerStudentTuitionTest` | Học phí riêng, điều chỉnh buổi, gói trả trước |
| `AssessmentTest` | Phân vùng, đáp án, dán nhanh/bốc ngẫu nhiên, làm bài link + mã, tự chấm, chuyển điểm, cô lập tenant |
| `AccountFeaturesTest` | Quên mật khẩu, Google, 2FA, iCal, gộp hồ sơ, mua gói, dọn tài khoản |
| `ReportsAndMaterialsTest` | Mẫu Excel, báo cáo tháng, tài liệu |
| `ScreenFeaturesIsolationTest` | Cô lập tenant cho tính năng theo màn hình (V5) |
| `MaintenanceJobsTest` | Job định kỳ, dọn dữ liệu |
| `ScreenFeaturesTest` | Chức năng theo màn hình (V5) |
| `ReportPreviewTest` | Xem trước mẫu Excel (+ cô lập tenant) |
| `RemainingFeaturesTest` | V8: giảm giá cả lớp, ghi chú điểm + mẫu bảng điểm, yêu cầu xoá dữ liệu, góp ý |
| `AdminToolsTest` | Công cụ xử lý sự cố của admin, chạy thử dọn tài khoản, nhật ký giáo viên |
| `support/IntegrationTest` | Base class: DB `eduscrib_test`, rollback mỗi test, helper tạo giáo viên/học viên/lớp + token |

## 3. Frontend (`fe/`)

```
fe/
├── package.json, vite.config.js, eslint.config.js, index.html
├── public/            # favicon, tài nguyên tĩnh
├── scripts/           # screenshot-app.mjs, screenshot.mjs, screenshot-test-link.mjs
├── screenshots/       # ảnh chụp kiểm tra UI (gitignore)
└── src/
    ├── main.jsx
    ├── app/
    ├── components/
    ├── features/
    ├── pages/
    ├── lib/
    ├── stores/
    └── styles/
```

| Thư mục | Chức năng |
|---|---|
| `src/app/` | `App.jsx`, `router.jsx` (toàn bộ route, lazy load), `guards.jsx` (chặn theo role) |
| `src/components/layout/` | `AppShell` (khung có sidebar + thanh tải trang), `MarketingHeader`, `Footer`, `NotificationBell`, `navigation.js` |
| `src/components/ui/` | Component dùng lại theo design system: `Button`, `Card`, `Modal`, `DataTable`, `Tabs`, `Field`, `Badge`, `Chip`, `StatCard`, `PageHeader`, `Reveal` (animation khi scroll), `InvoiceDocument`, `UsageMeter` (đã dùng / giới hạn)... Pattern UI lặp lại phải đặt ở đây |
| `src/features/<domain>/` | Logic theo miền. `api.js` (gọi API), component riêng: `teacher/components` (modal lớp, học viên, học phí, điểm danh, bảng điểm...), `auth/components` (Google, iCal), `test-taking` (`TestRunner`, `ResultView`), `reports` (`MonthlyReportView`), `admin`, `student`, `common` (`PlanCards`, `paymentApi.js` cho trang thanh toán công khai); `teacher/components/PayosCard`, `UsagePanel`, `StorageAddonsCard`, `PlanLimitBanner` (banner vượt giới hạn gói trong `AppShell`); `admin/components/StorageAddonsSection` (danh mục dung lượng mua thêm), `SystemPayosCard`, `BillingAccountCard`, `PasswordConfirmDialog` (trang Cài đặt thanh toán) |
| `src/pages/landing/` | Landing page + `sections/` (Hero, ModuleGrid, ...) |
| `src/pages/auth/` | Đăng nhập, đăng ký, quên/đặt lại/đổi mật khẩu, `/welcome` |
| `src/pages/public/` | Bảng giá `/bang-gia`, trang giáo viên `/t/:slug`, làm bài bằng link, trả phiếu học phí `/pay/:token`, kết quả PayOS `/payment/result`, 404 |
| `src/pages/teacher/` | Giáo viên: dashboard, `classes/`, `students/`, `schedule/`, `tuition/`, `tests/`, `materials/`, `reports/`, `question-bank/`, `LeadsPage`, `BillingPage`, `settings/` (`SettingsLayout` + 4 trang con hồ sơ / thu học phí / đồng bộ lịch / gói & tài khoản), `AuditLogPage` (nhật ký) |
| `src/pages/student/` | Cổng học viên `/learn`: tổng quan, lịch, điểm, học phí, tài liệu, bài kiểm tra, báo cáo, hồ sơ, tham gia lớp |
| `src/pages/admin/` | Admin: tổng quan, người dùng, góp ý, gói & giá, thanh toán, cài đặt thanh toán (`AdminPaymentSettingsPage`), dọn tài khoản, nhật ký thao tác, bảo mật 2FA |
| `src/pages/shared/` | Trang dùng chung nhiều role (`FeedbackPage`) |
| `src/lib/` | `api.js` (HTTP client), `format.js` (VND, `dd/MM/yyyy HH:mm`), `labels.js`, `banks.js` (danh sách BIN VietQR + URL QR xem trước), `download.js`, `calendar.js` (lịch tháng), `auditLabels.js`, `ocr.js` (OCR dùng chung), `pdfText.js` (chữ PDF) |
| `src/stores/` | `authStore.js` (trạng thái đăng nhập) |
| `src/styles/` | `index.css` — Tailwind + design tokens |

## 4. Quy ước nhanh
- Giao diện tiếng Việt · VND `vi-VN` · ngày `dd/MM/yyyy HH:mm` · múi giờ `Asia/Ho_Chi_Minh`. Comment và tên biến tiếng Anh.
- Cô lập dữ liệu theo tenant giáo viên (`.claude/rules/backend/tenant-isolation.md`).
- Đổi schema = migration Flyway mới (số lớn nhất hiện có + 1), không sửa migration cũ.
