---
paths:
  - "fe/**"
---

# Frontend — Bản đồ code, thư viện & quy tắc

## Bản đồ (`fe/src/`)
- `app/`: `router.jsx` (mọi route, lazy `page()` + thanh tải trang), `guards.jsx` (`RequireRole`, `RequireLogin`, `GuestOnly`, `FullScreenLoader`; thiếu tên hiển thị → `/welcome`), `App.jsx` (`QueryClientProvider`, `RouterProvider`, `MotionConfig`, `Toaster`).
- `lib/`: `api.js` (axios `api` baseURL `/api/v1`, gắn access token, refresh single-flight `refreshSession` qua cookie HttpOnly; `errorMessage(e, fallback)` cho toast) · `download.js` (`downloadFile(url, { open })` chỉ mở tab khi `isPreviewable(type)`: ảnh PNG/JPEG/GIF/WEBP + PDF) · `format.js` (tiền VND, ngày, `periodLabel` (kỳ phiếu → "Tháng MM/yyyy" hoặc khoảng ngày), `toLocalInput`/`fromLocalInput`, `points`, `fileSize`) · `labels.js` (nhãn enum tiếng Việt) · `banks.js` (`BANKS` danh sách BIN VietQR dùng chung GV + admin, `bankName`, `vietQrPreviewUrl`) · `calendar.js` (lịch tháng) · `auditLabels.js` · `ocr.js` (loadImage, Tesseract worker dùng chung; worker + core tự host ở `public/ocr/` do `scripts/copy-ocr-assets.mjs` sinh qua `predev`/`prebuild`, dữ liệu ngôn ngữ vẫn từ CDN jsdelivr) · `pdfText.js` (chữ PDF + OCR trang quét, tối đa 30 trang) · `seo.js` (`applySeoTags(pathname)` — cập nhật `<link rel="canonical">` + `<meta name="robots">` theo route; chỉ `/` và `/bang-gia` là `index`, còn lại `noindex`; gọi từ `app/router.jsx` qua `router.subscribe`, thêm route công khai mới thì sửa `INDEXABLE` và `public/sitemap.xml`).
- `scripts/generate-icons.mjs`: render `public/favicon.svg` bằng Playwright ra `favicon-96.png`, `apple-touch-icon.png`, `icon-192.png`, `icon-512.png`, `favicon.ico` (16/32/48) và `og-image.png` (1200×630) trong `public/`. **Đổi logo thì chạy lại `node scripts/generate-icons.mjs`** rồi commit cả ảnh sinh ra — Google Search không đọc favicon SVG nên bản PNG mới là bản được index, và `icon-512.png` là `logo` trong JSON-LD `Organization` ở `index.html`.
- `stores/authStore.js`: `useAuthStore` (access token chỉ trong bộ nhớ), `HOME`, `homeFor(user)`.
- `features/<khu>/api.js` — **mọi hook React Query của khu** (helper `get`/`send` + mutation tự invalidate; query key bắt đầu bằng tên khu, vd. `['teacher', 'dashboard']`). Thêm hook mới vào đúng file này theo pattern sẵn có:
  - `teacher/`: `api.js`, `auditApi.js`, `classDiscountApi.js`, `gradeTemplateApi.js`, `reportPreviewApi.js`, `invoiceMessage.js` (`invoiceMessage(invoice)` — tin nhắn học phí soạn sẵn cho nút "Sao chép tin nhắn" ở `InvoiceDetailModal`); `components/` (modal lớp, học viên, học phí, điểm danh, bảng điểm…; `PayosCard` (kết nối PayOS ở Cài đặt); `UsagePanel` (mức sử dụng HV/lớp/dung lượng), `StorageAddonsCard` (dung lượng mua thêm), `PlanLimitBanner` (banner vượt giới hạn gói), `GradeComponentPicker` (chọn đầu điểm theo thứ tự + "Chọn theo kỳ" khi xuất báo cáo nguồn Bảng điểm), `RescheduleSessionModal` (dời giờ một buổi, mở từ `AttendanceModal`) + `scheduleConflicts.js` (`conflictMessage` cho toast trùng giờ sau khi tạo/sửa lớp, đổi lịch tuần); `question-bank/` (gồm `ScanTextPanel` quét ảnh/PDF/Word/.txt cho "Dán nhanh"), `tests/`, `materials/`).
  - `student/`: `api.js`, `portalFilter.js`, `components/` (`PortalFilter`, `NoClassState` — empty state có CTA `/learn/join` cho HV chưa có lớp…) · `admin/`: `api.js`, `components/` (`StorageAddonsSection` — danh mục dung lượng mua thêm ở `/admin/plans`; `SystemPayosCard`, `BillingAccountCard`, `PasswordConfirmDialog` (ConfirmDialog + ô mật khẩu quản trị) ở `/admin/payment-settings`…) · `auth/`: `api.js`, `deletionApi.js`, `components/` (`GoogleSignIn`, `CalendarFeedCard`…) · `common/`: `api.js`, `feedbackApi.js`, `paymentApi.js` (PayOS công khai: `/pay/:token`, trang kết quả), `PlanCards.jsx` · `test-taking/`: `api.js` (token lượt làm trong `sessionStorage`), `TestRunner.jsx` (báo câu lưu lỗi + thử lại, gửi hết trước khi nộp), `ResultView.jsx` · `reports/MonthlyReportView.jsx`.
- `components/ui/` — design system, **dùng lại trước khi tạo mới**: `AuditChanges`, `Avatar`, `Badge`, `Button`, `Card`, `Chip`, `ConfirmDialog` (thay `window.confirm` cho thao tác nguy hiểm/tiền: `open onClose onConfirm title description confirmLabel tone pending`, không tự đóng — nơi gọi đóng trong `onSuccess`; đang dùng ở màn admin, `InvoiceDetailModal` (xoá nháp, huỷ phiếu, huỷ khoản thu — `children` là ô lý do), `TuitionPage` (phát hành hàng loạt), `ClassDetailPage` (kết thúc/huỷ lớp, nghỉ học kèm ô ngày)), `Container`, `DataTable`, `Eyebrow`, `Feedback`, `Field`, `InvoiceDocument` (prop `payable`: khối QR + STK + nút Chép/Lưu ảnh QR cho HV và `/pay/:token`), `Logo`, `Modal`, `MonthCalendar`, `PageHeader`, `RadialProgress`, `Reveal`, `Segmented`, `SheetPreview`, `SmoothShrink`, `StatCard`, `Stepper`, `Tabs`, `UsageMeter` (thanh đã dùng / giới hạn, chip Sắp đầy/Đã đầy/Vượt giới hạn).
- `components/layout/`: `AppShell` (sidebar `bg-night` + drawer mobile + thanh điều hướng dưới cho học viên + `PlanLimitBanner` cho giáo viên vượt giới hạn gói), `navigation.js` (menu 3 vai trò; thanh dưới học viên chọn tường minh 5 mục), `MarketingHeader`, `Footer`, `NotificationBell`.
- `pages/`: `landing/` (+ `sections/`) · `auth/` (`AuthLayout`, đăng nhập/đăng ký/quên/đặt lại/đổi mật khẩu, `WelcomePage`) · `public/` (`PricingPage`, `TeacherPublicPage`, `TakeTestPage`, `InvoicePaymentPage`, `PaymentResultPage`, `NotFoundPage`) · `teacher/` (thư mục `classes/ students/ schedule/ tuition/ tests/ question-bank/ materials/ reports/` + `TeacherDashboardPage`, `BillingPage`, `LeadsPage`, `settings/` (`SettingsLayout` = PageHeader + `Tabs`; 4 trang con `ProfileSettingsPage` · `PaymentSettingsPage` · `CalendarSettingsPage` · `AccountSettingsPage`), `AuditLogPage`) · `student/Student*Page` · `admin/Admin*Page` · `shared/FeedbackPage`.
- `styles/index.css`: `@import "tailwindcss"` + token `@theme`.

Mọi route khai báo trong `app/router.jsx`:

| Khu (guard) | Route | Trang (`pages/`) |
|---|---|---|
| Public | `/`, `/t/:slug`, `/bang-gia`, `/test/:token` (làm bài bằng link + mã), `/pay/:token` (trả phiếu học phí qua PayOS), `/payment/result` (kết quả PayOS), `/login`, `/register`, `/forgot-password`, `/reset-password`; cần đăng nhập: `/change-password`, `/welcome` | `landing/`, `public/`, `auth/` |
| `/app` — TEACHER | (tổng quan), `classes`, `classes/:classId`, `schedule`, `students`, `tests`, `tests/new`, `tests/:testId`, `question-bank`, `materials`, `reports`, `tuition`, `billing`, `leads`, `settings/{profile,payments,calendar,account}` (`settings` → redirect `profile`), `feedback`, `history` | `teacher/` (+ `shared/FeedbackPage`) |
| `/learn` — STUDENT (phụ huynh xem chung) | (tổng quan), `schedule`, `tests`, `tests/:testId/take`, `grades`, `tuition`, `materials`, `reports`, `join`, `profile`, `feedback` | `student/` (+ `shared/FeedbackPage`) |
| `/admin` — ADMIN | (tổng quan), `users`, `feedback`, `plans`, `payments`, `payment-settings` (PayOS hệ thống + tài khoản nhận tiền gói), `cleanup`, `audit`, `security` | `admin/` |

URL kèm tên màn và checklist test tay: `docs/TEST-CHECKLIST.md` §1.

## Thư viện đã cài (dùng đúng các lib này)
| Mục đích | Thư viện |
|---|---|
| Routing | `react-router` |
| Gọi API / server state | `axios` + `@tanstack/react-query` |
| Client state (auth, UI) | `zustand` |
| Styling | **Tailwind CSS v4** (`@tailwindcss/vite`) |
| Form | `react-hook-form` (chưa cài `zod`) |
| Icon | `lucide-react` (stroke 1.5–2) |
| Lịch | tự làm: `components/ui/MonthCalendar` + `lib/calendar.js` (không dùng FullCalendar) |
| Biểu đồ | `recharts` |
| Ngày giờ | `dayjs` (locale `vi`) |
| Toast | `sonner` |
| Animation khi scroll | `motion` (import từ `motion/react`) qua `Reveal` |
| Screenshot / kiểm tra UI | `@playwright/test` (devDependency), script trong `fe/scripts/` |
| OCR (Module 2, ngân hàng đề) / ghép ảnh thành PDF / đọc PDF | `tesseract.js`, `jspdf`, `pdfjs-dist` (worker qua `pdfjs-dist/build/pdf.worker.min.mjs?url`) — chỉ `import()` động khi dùng |

Không thêm UI kit nặng (MUI, Ant Design); thêm thư viện mới (kể cả `zod`, FullCalendar) → hỏi user trước. Tự xây component theo design system (`frontend/design-system.md`).

## Quy tắc code
- Function component + hooks. Tên component `PascalCase.jsx`, hook `useXxx`.
- Mọi request đi qua `lib/api.js` và được bọc trong hook React Query đặt ở `features/<khu>/api.js`. Không gọi `fetch`/`api` trực tiếp trong component. Lỗi mutation: `toast.error(errorMessage(e))`.
- Không hardcode màu/khoảng cách — dùng token Tailwind đã khai báo trong `@theme`.
- Route bảo vệ theo role (`app/guards.jsx`) như bảng trên; `/welcome` cho học viên đăng ký Google đặt tên hiển thị. Sau đăng nhập dùng `homeFor(user)`.
- Tải tệp có xác thực (PDF, Excel) qua `lib/download.js` (`downloadFile(url, { open })`), không dùng `<a href>` trực tiếp tới API.
- Token lượt làm bài chỉ giữ trong bộ nhớ / `sessionStorage` (`features/test-taking/api.js`), không đưa lên URL. Access token chỉ giữ trong bộ nhớ (zustand), phiên khôi phục qua cookie refresh HttpOnly (`refreshSession`).
- Mỗi trang có trạng thái loading (skeleton), empty state (có CTA), error state.
- Responsive: mobile-first — xem `frontend/responsive.md`.
- `npm run lint` / `npm run build` chỉ chạy khi user yêu cầu hoặc ở Phase 3 của quy trình multi-agent (quy tắc 2026-10-01 trong `workflow.md`).

## Bẫy đã gặp (thêm bẫy FE mới vào đây)
- Bắt đầu lượt làm bài (trừ lượt) chỉ sau khi người dùng bấm xác nhận — không gọi API `start` trong `useEffect` khi mở trang (trừ tiếp tục lượt dở `resumable`, và chỉ quyết định khi `!isFetching`).
- Prettier: `--single-quote --no-semi --print-width 140`.
- ESLint cấm gọi `Date.now()` / đọc `useRef` trong render → dùng initializer của `useState`.
- Chụp màn bằng Git Bash: đặt `MSYS_NO_PATHCONV=1` (nếu không `/app/...` bị đổi thành đường dẫn Windows) hoặc chạy bằng PowerShell.
- `motion` `layoutId`/`layout` bên trong phần tử `position: fixed` (sidebar): phải đặt **`layoutScroll`** lên chính phần tử fixed (motion 13 chỉ coi fixed là gốc cuộn khi có `layoutScroll`; `layoutRoot` không giải quyết được) — nếu không, khi đổi route ở trang đang cuộn, `window.scrollTo(0)` làm pill active vọt từ dưới đáy lên.
- `Segmented`: viên pill trượt (`motion.span` + `layoutId`) nằm bên trong nút đang active, nên `<span>` nhãn phải giữ `z-10` — bỏ đi thì lúc pill trượt ngang qua nút kia, nó đè lên chữ của nút đó và chữ biến mất giữa chừng (nhìn như giật).
- Danh sách có bộ lọc: hook phải có `placeholderData: (prev) => prev` (giữ dữ liệu cũ khi đổi bộ lọc, không nhảy về skeleton). Khi nội dung ngắn lại, `AppShell` bọc `<Outlet>` trong `SmoothShrink` để trang trượt lên từ từ thay vì giật — đừng bỏ lớp bọc này.
- Màn có dữ liệu nhập chưa lưu: `useBlocker` (data router) + `beforeunload`, xem `Gradebook.jsx` (báo số điểm chưa lưu lên trang cha qua `onDirtyChange` để chặn đổi tab).
- Nút "Sao chép từ lớp khác" ở Bảng điểm chỉ hiện khi lớp chưa có đầu điểm (đúng thiết kế, không phải lỗi).
