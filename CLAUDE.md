# CLAUDE.md — EduScrib

> **Bootstrap cho mọi phiên và mọi subagent.** File này (+ `workflow.md`, `roadmap.md` tự nạp) đủ để bắt đầu làm việc — **đừng đọc `docs/` hay quét code để "làm quen"**. Dùng bản đồ §4 để mở thẳng file cần sửa. Bản đồ chi tiết (endpoint → controller → service, route → hook → component) và các bẫy đã gặp nằm trong rule **tự nạp theo path** khi bạn Read file trong `be/` hoặc `fe/` (§8). Docs chỉ mở đúng mục theo bảng §7.

## 1. Sản phẩm
**EduScrib** (Edu + Scribe) — web app quản lý giảng dạy All-in-One cho **giáo viên/gia sư tự do VN** (50–200 học viên): tuyển sinh → lịch học → tài liệu → bài kiểm tra → bảng điểm → báo cáo → học phí, thay cho Zalo + Drive + Excel + Google Form. Chỉ giáo viên trả tiền (gói Free/Basic/Pro/Studio, giá + giới hạn cấu hình trong DB); học viên miễn phí.

| Role | Đăng nhập | Ghi chú |
|---|---|---|
| `TEACHER` | Google hoặc email + mật khẩu (không username) | Chủ sở hữu dữ liệu — mỗi giáo viên là một tenant |
| `STUDENT` | username + mật khẩu (không cần email), Google, hoặc email + mật khẩu | Học được nhiều giáo viên. **Không có role phụ huynh** — phụ huynh xem chung tài khoản học viên |
| `ADMIN` | email + mật khẩu + 2FA (bắt buộc ở prod) | **Duy nhất 1 tài khoản**, tạo sẵn khi dựng hệ thống, không ai xoá/khoá được; chỉ xem số liệu tổng; mọi thao tác ghi audit log |

- **Cô lập tenant (bắt buộc):** dữ liệu nghiệp vụ thuộc `teacher_id`; giáo viên chỉ thấy học viên qua `teacher_students`; tài nguyên không thuộc người gọi → **404**; STUDENT chỉ thấy dữ liệu của mình (gộp mọi giáo viên).
- **Không cần tài khoản:** (1) học viên "chỉ quản lý" do giáo viên tạo để điểm danh/tính học phí — không nhận thông báo; (2) làm bài bằng link + mã 6 số + nhập tên. Chi tiết: `docs/auth.md`.
- Giao diện **tiếng Việt**; tiền **VND** (`long`, `vi-VN`); ngày giờ `dd/MM/yyyy HH:mm`, múi giờ `Asia/Ho_Chi_Minh`. Code, comment, tên biến bằng tiếng Anh.
- **Không AI trả phí, không SMS/Zalo** — chỉ email + thông báo in-app (`.claude/rules/product/features-no-paid-ai.md`).

## 2. Trạng thái — cập nhật 2026-10-13 (sửa mục này sau mỗi đợt việc)
- **Đã có BE + FE + test:** tài khoản (Google, quên mật khẩu, 2FA admin, iCal); Module 1 lớp/lịch/điểm danh; 6 học phí + phiếu thu PDF/VietQR; 3 khảo thí (thiết kế lại ở V7: chỉ trắc nghiệm 1 đáp án, ngân hàng chia phân vùng lồng nhau); G bảng điểm; R báo cáo Excel theo mẫu + báo cáo tháng; 2 tài liệu + OCR; 5 cổng học viên; H trang công khai + lead; Z admin; mua/gia hạn gói; chức năng theo màn Stitch (V5); ngân hàng đề quét ảnh/PDF/Word/.txt → dán nhanh (2026-10-12); V8 (giảm giá cả lớp, mẫu bảng điểm, yêu cầu xoá dữ liệu NĐ 13, góp ý kèm ảnh); PayOS (V9, 2026-10-12): học phí qua PayOS riêng của giáo viên + mua/gia hạn gói qua PayOS hệ thống, webhook + đối soát, link thanh toán công khai `/pay/:token` — BE + FE xong, test PayOS chưa viết (Phase 3); dung lượng lưu trữ theo gói + mua thêm dung lượng (add-on) + chặn đủ giới hạn học viên/lớp ở mọi đường thêm mới (V10, 2026-10-12; catalog mặc định 4 bậc +5/+10/+25/+50 GB 15k/29k/59k/99k seed bằng migration V11 nên DB nào cũng có, `/bang-gia` có bảng dung lượng + dòng Free chỉ hiển thị, 2026-10-13) — BE + FE xong, test `PlanQuotaTest` + screenshot chưa làm (Phase 3).
- **Fix đợt 1 · gói 01 (V12):** mở lại lớp khôi phục buổi, gói hết hạn tính theo `current_period_end`, điểm danh an toàn.
- **Fix đợt 1 · gói 02 (V13):** ngày thu, huỷ khoản thu gỡ ưu đãi đóng sớm, không lập phiếu HV tạm nghỉ/0 buổi, chặn kỳ chồng lấn, sửa nháp giữ liên kết điều chỉnh, chặn miễn phí buổi ở lớp tháng/gói — test `InvoiceRulesTest` + screenshot: Phase 3.
- **Fix đợt 1 · gói 03 (V14):** điểm tổng chỉ công bố khi mọi đầu điểm đã công bố (BE + view + tự ẩn), cảnh báo mất điểm chưa lưu, đánh dấu ô thiếu, cột Điểm tổng cố định — test `GradebookPublicationTest` + screenshot: Phase 3.
- **Fix đợt 1 · gói 04:** làm bài bằng link — tiếp tục lượt dở, tự lưu báo lỗi + thử lại + gửi hết trước khi nộp, cảnh báo vào sát giờ đóng — test `AssessmentTest` + screenshot: Phase 3.
- **Đợt sửa lỗi 2 — gói 08 chuyển điểm + tự ghép (2026-10-13, V15):** chuyển điểm bài kiểm tra lần 2 cập nhật cột cũ theo `source_test_id` (khác đầu điểm → 409, không tạo cột trùng), modal chuyển điểm báo cột đã chuyển, chấm lại báo bài đã nằm trong bảng điểm; bài làm bằng link **tự ghép** theo tên khi khớp đúng 1 học viên lớp được giao (nút "Ghép tự động" cho bài cũ); mặc định kết quả "đáp án sau khi đóng đề"; modal xoá bài nêu hậu quả; mobile thấy lớp/ghép — test `AssessmentTest` + screenshot: Phase 3.
- **Kỳ chấm điểm + chọn đầu điểm khi xuất báo cáo (2026-10-13, V16):** đầu điểm có kỳ (Ngày/Tuần/Tháng/Quý/Năm/Chương trình học — `GradePeriods` chuẩn hoá + sinh nhãn), badge kỳ ở tiêu đề cột bảng điểm; xuất/xem trước mẫu Excel "Bảng điểm" chọn 1–10 đầu điểm (thứ tự chọn = cột `component_1..N`, key mới `{{component_N.period}}`, "Chọn theo kỳ"); thiếu điểm → ô trống, `final_score` không tính lại; sao chép cấu trúc/mẫu không mang kỳ — test `GradePeriodsTest`, `GradeComponentPeriodTest`, `ReportGradesTest` pass; reviewer APPROVE.
- **Đợt sửa lỗi 3 — gói 15 lịch (2026-10-13, V17):** dời giờ một buổi chưa điểm danh (`POST /teacher/sessions/{id}/reschedule`, cột `rescheduled_from` giữ giờ gốc cho bộ sinh buổi, hiện "Đã dời từ" ở GV + HV) và cảnh báo trùng giờ khi tạo/sửa lớp + đổi lịch tuần (`ClassDetailResponse.scheduleConflicts` → toast) — test `BusinessRulesTest`/`TenantIsolationTest` + screenshot: Phase 3.
- **Schema:** Baseline Flyway V1–V8 (2026-10-13, gộp V1–V17 cũ; mọi DB phải reset bằng `.claude/scripts/db/ResetDb.java`) — 6 schema `identity`, `classroom`, `learning`, `finance`, `subscription`, `platform`; 82 bảng, 10 view; **V9** `system_payment_settings` (+2 bảng → **84 bảng**, cột `payos_checkouts.system_account_id`); migration tiếp theo **V10**. Các mốc Vxx ở các dòng lịch sử phía trên là số migration cũ trước khi gộp.
- **Tối ưu database (2026-10-13):** squash V1–V17 thành baseline 8 file theo miền; 15 schema → 6; bỏ `email_verification_tokens`, `user_notification_preferences`, `teacher_student_comments`, view `enrollment_monthly_attendance_view`, `public_test_entry_view`, cột `test_attempts.automatic_score`; gộp `test_attempt_answer_choices` → `test_attempt_answers.selected_choice_id`, `class_join_codes` → `classes.join_code`, `payment_reminder_deliveries` → 3 cột nhắc nợ ở `tuition_invoices`, `payment_receipts` → `tuition_payments.receipt_number/receipt_issued_at`; API/FE không đổi. Diff catalog cũ/mới chỉ còn khác biệt chủ đích — test `DatabaseSchemaTest` pass, reviewer APPROVE; VM GCP phải reset DB khi deploy (`docs/DEPLOY-KNOWLEDGE.md`). **Test BE:** 342/342 pass (2026-10-13, sau baseline mới). **Cấu trúc BE** đổi sang tầng trước `<layer>/<module>/`, riêng auth gom vào `auth/<layer>/`; bỏ `common/`, `event/`, thêm `exception/`, `config/`, `util/` (2026-10-02).
- **Dung lượng & giới hạn gói (V10) — còn lại:** test `PlanQuotaTest` + review (pipeline Phase 3–4, `.claude/PLAN.md` §7); screenshot `/app/billing`, `/admin/plans`, `/admin/payments`, `/bang-gia`, banner vượt giới hạn (DB dev cũ: đặt `MAX_STORAGE_BYTES` + tạo add-on ở `/admin/plans` vì seeder không chạy lại).
- **PayOS — còn lại:** test `PayosSignatureTest`/`PayosPaymentTest` + review (pipeline Phase 3–4; trạng thái + bước tiếp: `.claude/HANDOFF-payos.md`, plan: `.claude/PLAN-payos.md`); test tay cần URL public (ngrok) — `docs/TEST-CHECKLIST.md` § Thanh toán PayOS.
- **Admin cấu hình PayOS hệ thống + tài khoản nhận tiền gói trong app (2026-10-16 → 2026-10-27, V9):** `/admin/payment-settings` (menu "Cài đặt thanh toán", nút ở `/admin/payments`): `SystemPayosCard` (kết nối/nhập khoá mới/ngắt PayOS, xác minh với PayOS trước khi lưu, trạng thái nguồn DB/env, URL webhook, link đang mở) + `BillingAccountCard` (ngân hàng từ `lib/banks.js` hoặc BIN tự nhập, xem trước VietQR, "Dùng cấu hình môi trường"); DB ưu tiên env (`SystemPayosAccountService`, `BillingAccountService`), checkout gói nhớ tài khoản PayOS (`system_account_id`), 4 thao tác ghi bắt nhập lại mật khẩu admin (`PasswordConfirmation`, tính vào bộ đếm khoá đăng nhập) + audit, khoá PayOS cũ xoá sau 7 ngày; link gói chỉ dùng lại khi cùng tài khoản PayOS (link của tài khoản khác/khoá hỏng bị huỷ), lỗi xác minh PayOS trả `code` `PAYOS_VERIFY_FAILED` (`ApiException` có `code` tuỳ chọn) — test `SystemPaymentSettingsTest` 20 ca pass, reviewer APPROVE, screenshot `/admin/payment-settings` + `/admin/payments` đã chụp. Ca #23 (ngân hàng DB ưu tiên env, cần Spring context riêng) chưa viết.
- **Đợt sửa lỗi 2 — gói 05 audit admin (2026-10-13, không migration):** đổi giá / giới hạn / tính năng gói, xuất Excel người dùng, "Quét ngay", góp ý, đổi/đặt lại mật khẩu admin đều ghi `audit_logs`; email Google và ghi chú từ chối không còn ghi nguyên văn; `GlobalExceptionHandler` trả 400 tiếng Việt cho thiếu/sai tham số và JSON hỏng. Test mới `AdminToolsTest` (Phase 3) + screenshot `/admin/audit` chưa làm.
- **Đợt sửa lỗi 3 — gói 12 hàng đợi việc admin (không migration):** yêu cầu xoá dữ liệu báo admin (in-app + email) và gửi xác nhận cho người gửi, hạn xử lý nội bộ `createdAt + 20 ngày` (`dueAt`, cảnh báo ≤ 3 ngày), thẻ + card "Việc cần xử lý" ở `/admin`, tab `/admin/cleanup?tab=requests`; component `ui/ConfirmDialog` thay `window.confirm` ở màn admin, "Quét ngay" có hộp xác nhận kèm xem trước — test (`RemainingFeaturesTest`) Phase 3.
- **Đợt sửa lỗi 2 — gói 06 form lead + gói 07 chữ trang công khai (2026-10-13, không migration):** `/t/:slug` mặc định "Chưa chọn", nút thẻ lớp chọn đúng lớp, lỗi SĐT/email cạnh ô, SĐT chấp nhận `.`/`-`/`()` (BE chuẩn hoá), trang 404 có 2 nút; chữ landing/auth/bảng giá khớp tính năng thật (bỏ rubric/tự luận/ma trận/bản đồ năng lực/nhắc lịch, badge "Đề xuất", dòng "Mọi gói đều có") — test `ScreenFeaturesTest` (lead) + reviewer: Phase 3–4.
- **Đợt sửa lỗi 3 — gói 13 bảo mật admin (2026-10-13, không migration):** admin bắt buộc 2FA ở prod (cờ `eduscrib.admin.require-two-factor`, dev/test tắt; dev thử bằng env `EDUSCRIB_ADMIN_REQUIRETWOFACTOR=true`), claim `pwd`/`tfa` trong access token + `JwtAuthenticationFilter` trả 403 có `code`, admin khoá tạm sau 5 lần sai (mã 2FA tính chung), admin không đặt lại mật khẩu qua email, khôi phục bằng env `ADMIN_RESET_PASSWORD` — test `AdminSecurityTest` + ca mới `AccountFeaturesTest` + reviewer: Phase 3–4.
- **Đợt sửa lỗi 3 — gói 14 luồng học phí tháng (2026-10-13, không migration):** lập phiếu `classId` null = tất cả lớp ACTIVE/PAUSED (lớp chưa có học phí bỏ qua + báo, `GenerateInvoicesResponse.classes`), nút "Tháng trước/Tháng này"; "Sao chép tin nhắn" + "Mở ảnh QR" ở phiếu còn nợ (`features/teacher/invoiceMessage.js`); lớp gói chọn trừ buổi vắng vào gói; `ConfirmDialog` cho xoá nháp/huỷ phiếu/huỷ khoản thu (lý do tuỳ chọn)/phát hành hàng loạt/kết thúc–huỷ lớp; "Nghỉ học" chọn ngày (`withdraw` body tuỳ chọn `{leftOn}`) — test `InvoiceRulesTest`/`BusinessRulesTest` + screenshot: Phase 3.
- **Đợt sửa lỗi 3 — gói 16 báo cáo tháng (2026-10-13, không migration):** `GET /teacher/monthly-reports/pdf-zip` tải PDF cả lớp (.zip, nháp hậu tố "(nhap)"), modal báo cáo nhận xét lần lượt từng em + hỏi khi bỏ nhận xét chưa lưu, hộp xác nhận gửi nêu số HV không tài khoản, "theo chủ đề" → "theo phần kiến thức" — test (`ReportsAndMaterialsTest`) + screenshot: Phase 3.
- **Đợt sửa lỗi 2 — gói 09 bài kiểm tra phía học viên (2026-10-13, không migration):** màn xác nhận "Bắt đầu làm bài?" trước khi trừ lượt (cả mở thẳng URL), cờ `resumable`/`scorePolicy`/`questionCount` trong `StudentTestResponse`, tab Cần làm/Đã làm/Lỡ hạn, badge hạn đỏ chỉ khi < 24 giờ, cảnh báo GV khi "Hiện điểm và đáp án" + nhiều lượt — test `AssessmentTest` + screenshot: Phase 3.
- **Đợt sửa lỗi 3 — gói 10 VietQR mobile (2026-10-13, không migration):** `InvoiceResponse`/`PublicInvoiceResponse` thêm `payee` (ngân hàng, STK, chủ TK; null khi không có QR); `InvoiceDocument` prop `payable` (HV + `/pay/:token`): QR lên trước bảng trên mobile, nút Chép STK/số tiền/nội dung, Lưu ảnh QR, Gửi cho bố mẹ; thẻ phiếu chưa đóng hiện giá đóng sớm — test `InvoiceRulesTest` (Phase 3) + screenshot `/learn/tuition` đã chụp.
- **Đợt sửa lỗi 3 — gói 17 cổng HV + iCal mobile (2026-10-13, không migration):** `StudentAttendanceRow.teacherName` (cuối); `overview` đếm chuyên cần qua `attendance(userId, null)` (bỏ buổi huỷ/xoá, khớp trang Lịch); `features/student/components/NoClassState` (HV chưa có lớp → CTA `/learn/join`) ở Lịch/Bài kiểm tra/Bảng điểm/Tài liệu/Báo cáo/Học phí; lịch tuần mobile chỉ hiện ngày có buổi + dòng "Không có buổi: …"; thẻ chuyên cần theo bộ lọc thầy cô/lớp (tính lại ở FE); `periodLabel` ("Tháng MM/yyyy") cho kỳ phiếu; `CalendarFeedCard` có nút "Thêm vào Lịch iPhone" (`webcal://`) + hướng dẫn Google Calendar trên máy tính — test `ScreenFeaturesTest` (Phase 3) + screenshot chưa chụp.
- **Cài đặt giáo viên tách 4 trang con (2026-10-16, FE, không migration):** `/app/settings/{profile,payments,calendar,account}` với `SettingsLayout` + thanh `Tabs`, `/app/settings` redirect `profile`, bỏ ô tóm tắt và đánh số tiêu đề card, thêm card "Mật khẩu" — lint/build: Phase 3.
- **Bảo mật · gói A (2026-10-24, không migration):** fail-closed (bỏ profile mặc định `dev`, `ProductionSafetyCheck` chặn khởi động khi thiếu profile/`jwt-secret` mẫu hoặc ngắn), CORS chỉ ở `dev`, bỏ user sinh mật khẩu ngẫu nhiên, POI 5.5.1 (bỏ khai báo 5.2.5), `npm audit fix` còn 0 lỗ hổng, header HSTS/X-Frame/CSP report-only ở Caddy, log xoay vòng + access log, SMTP bắt buộc STARTTLS, CI tách quyền + `VM_KNOWN_HOSTS` + pin SHA — test `ProductionSafetyCheckTest` (Phase 3).
- **Bảo mật · gói B (2026-10-24, không migration):** tệp tải lên không chạy được script — `FileTypes.sniff` (magic byte) lúc upload và lúc tải, tài liệu chỉ inline PNG/JPEG/GIF/WEBP/PDF (còn lại attachment octet-stream), `Downloads` thêm `nosniff` + CSP `sandbox`, FE `isPreviewable` + `tab.opener = null`; Tesseract worker/core tự host ở `fe/public/ocr` (`scripts/copy-ocr-assets.mjs`, predev/prebuild), CSP vẫn **report-only** chờ kiểm DevTools rồi mới bật thật — test `ReportsAndMaterialsTest`, `FileTypesTest`: Phase 3.
- **Bảo mật · gói C (2026-10-24, không migration):** bài kiểm tra khoá sau khi đóng/xoá/quá giờ (lưu đáp án → 409 "Bài kiểm tra đã đóng"; đóng/xoá bài nộp mọi lượt dở), đáp án "sau khi đóng đề" chỉ hiện khi không còn lượt dở, tên làm bài chuẩn hoá (NFC, bỏ ký tự vô hình) khi lưu + đếm lượt (kể cả lượt đã ghép vào HV), khoá mã theo (link, IP) 10 lần/15 phút + 500/link, quá ngưỡng → 429 không so mã (`util/SlidingWindowLimiter`) — test `AssessmentTest`: Phase 3.
- **SEO · cho Google index được (2026-10-25, không migration):** domain trả `index.html` cho mọi path nên không có `robots.txt`/`sitemap.xml`, `site:eduscrib.id.vn` ra 0 kết quả. Thêm `fe/public/robots.txt` (chặn `/login`, `/register`, `/app`, `/learn`, `/admin` và `/test/`, `/pay/`, `/payment/` vì URL chứa token dùng một lần), `fe/public/sitemap.xml` (`/` + `/bang-gia`), canonical + Open Graph + JSON-LD `SoftwareApplication` ở `fe/index.html`, `fe/src/lib/seo.js` + `router.subscribe` cập nhật canonical/robots theo route (trang riêng tư và 404 báo `noindex`). Nhánh `feat/seo-google-indexing`, build pass. Search Console: đã xác minh property dạng Miền `sc-domain:eduscrib.id.vn` bằng bản ghi TXT ở Cloudflare (**đừng xoá bản ghi đó**), đã yêu cầu lập chỉ mục trang chủ 2026-10-25. Đã deploy, `/robots.txt` (`text/plain`) + `/sitemap.xml` (`text/xml`) chạy đúng trên production, sitemap đã nộp và Google đọc thành công 2026-10-25 (phải Purge Cache URL `/robots.txt` trên Cloudflare vì `.txt` bị cache bản cũ — xem `docs/DEPLOY-KNOWLEDGE.md` §10). Còn lại: `/t/:slug` đang để `noindex` (chờ user quyết có cho index trang công khai của giáo viên không).
- **SEO · logo trên kết quả Google (2026-10-25, không migration):** site chỉ có `favicon.svg` mà **Google không hỗ trợ favicon SVG** (chỉ BMP/GIF/ICO/PNG/JPEG/PPM/TIFF, vuông, nên > 48×48) nên kết quả tìm kiếm hiện icon địa cầu mặc định; `/favicon.ico` + `/og-image.png` lại rơi vào `try_files … /index.html` của Caddy nên trả HTML. Thêm `fe/scripts/generate-icons.mjs` (render `favicon.svg` bằng Playwright, không thêm dependency) sinh `favicon-96.png`, `apple-touch-icon.png` (180), `icon-192.png`, `icon-512.png`, `favicon.ico` (16/32/48, PNG-in-ICO ghép tay) và `og-image.png` (1200×630) vào `fe/public/`; `fe/index.html` khai báo thêm `<link rel="icon" type="image/png">` + `rel="icon" sizes="any"` (.ico) + `apple-touch-icon`, và JSON-LD `Organization` có `logo` (icon-512, Google yêu cầu ≥ 112×112) cho knowledge panel. Build pass. Sau khi deploy phải vào Search Console → Kiểm tra URL `https://eduscrib.id.vn/` → Yêu cầu lập chỉ mục; Google crawl lại favicon mất **vài ngày đến vài tuần** và không đảm bảo luôn hiện.
- **Việc tiếp theo:** chụp screenshot + so design các màn V7/V8 (chưa làm); giao đề cho từng học viên; Module 4 nâng cao (radar năng lực, bài tập bổ trợ từ `TopicMasteryService`); `docker-compose.yml`; phân trang danh sách lớn. Thứ tự + chi tiết: `docs/PROGRESS.md` §6.
- **Chưa làm (P3 / cần duyệt):** bảng trắng Excalidraw, trợ giảng, cổng VNPay/MoMo, lưu S3/MinIO, AI.
- **Chờ user quyết** (code đang chạy theo đề xuất của Claude): `docs/README.md` § Câu hỏi còn mở — đáng chú ý #1–#2 (xoá hẳn tài khoản/dữ liệu, admin xem dữ liệu giáo viên), #9 (làm tròn/điểm đạt ở bảng điểm), #10 (các đề xuất theo màn hình).

## 3. Stack, chạy & test (Windows: PowerShell / Git Bash)
- **BE `be/`:** Spring Boot 4.1 · Java 21 · Maven · PostgreSQL · Flyway (`ddl-auto: validate`) · JWT (access 15 phút; refresh 7 ngày, cookie HttpOnly, lưu DB, xoay vòng) · Spring 7 / Hibernate 7 / **Jackson 3** (`tools.jackson`). Dependency Redis có sẵn nhưng code chưa dùng; Spring AI đang comment.
- **FE `fe/`:** React 19 · Vite 8 · JSX · Tailwind v4 · React Query · zustand · react-router · react-hook-form · motion · lucide-react · recharts · dayjs · sonner.
- **DB:** PostgreSQL `eduscrib` (dev) + `eduscrib_test` (test). Mật khẩu trong `be/config/application.yml` (gitignore, mẫu `application.example.yml`) hoặc env `DB_PASSWORD`.
- **Chạy:** `start-dev.bat` / `stop-dev.bat` (cả BE + FE), hoặc `cd be && ./mvnw spring-boot:run` (**phải đứng trong `be/`** để nạp `config/`; profile `dev` = migrate + tạo admin + seed demo, bật qua plugin Maven / `start-dev.bat`; IDE hoặc `java -jar` phải đặt `--spring.profiles.active=dev`, app không còn profile mặc định) và `cd fe && npm run dev` → http://localhost:5173 (proxy `/api` → `:8080`). Build: `./mvnw clean package -DskipTests`.
- **Test:** `cd be && ./mvnw test [-Dtest=XxxTest]`; FE `npm run lint`, `npm run build` (chưa có unit test FE). Chỉ chạy khi user yêu cầu hoặc ở Phase 3 của quy trình multi-agent (§10).
- **Tài khoản demo** (profile `dev`; trang `/login` có nút điền nhanh; mô tả dữ liệu demo: `docs/TEST-CHECKLIST.md` §0):

  | Vai trò | Đăng nhập | Mật khẩu |
  |---|---|---|
  | Admin | `admin@eduscrib.local` | `Admin@123` |
  | Giáo viên | `gv.ha@eduscrib.local`, `gv.duc@eduscrib.local` | `Teacher@123` |
  | Học viên | `minhanh` (học 2 GV), `giahuy`, `hs.linh@eduscrib.local`, `hocvienmoi` | `Student@123` |

  Bài làm bằng link + mã (không cần tài khoản): link in ở dòng `Demo test link` trong log BE, mã `123456`.
- Email mặc định **không gửi thật** (chỉ ghi `platform.email_deliveries` + log; bật bằng `MAIL_ENABLED=true`). Nút Google ẩn khi thiếu `GOOGLE_CLIENT_ID`. Biến môi trường khác, deploy: `docs/README.md`.
- **Screenshot UI** (trong `fe/`): `node scripts/screenshot-app.mjs <user> <pass> /app '/app/tests/1@@Tên nút'` (trang cần đăng nhập) · `screenshot.mjs` (trang public) · `screenshot-test-link.mjs <link> 123456`; ảnh ra `fe/screenshots/`. Chạy bằng PowerShell, hoặc Git Bash với `MSYS_NO_PATHCONV=1`.
- **Bẫy môi trường:** máy không có `psql` → reset DB bằng `java -cp ~/.m2/repository/org/postgresql/postgresql/42.7.13/postgresql-42.7.13.jar .claude/scripts/db/ResetDb.java eduscrib_test` (`eduscrib --yes` cho DB dev; chạy ở gốc repo), so catalog 2 DB bằng `.claude/scripts/db/CatalogDump.java <db> <file> [--map-legacy]` rồi `diff` · devtools restart hỏng → kill tiến trình java rồi chạy lại · heredoc Bash chứa tiếng Việt/backtick hay lỗi → dùng Write/Edit (hoặc script Python trong scratchpad) · `./mvnw compile` incremental có thể bỏ sót lỗi khi đổi record → `clean compile`.

## 4. Bản đồ code
Bản đồ đầy đủ tự nạp từ `.claude/rules/backend/architecture.md` (endpoint → controller → service, job, event) và `.claude/rules/frontend/stack-and-structure.md` (file theo khu, route, component) khi Read file `be/`/`fe/`; chưa thấy trong context thì Read trực tiếp. Nguồn sự thật cuối cùng: code.

**BE** `be/src/main/java/org/example/be/` — **tầng trước, module sau**: `<tầng>/<module>/<Tên>.java`, tầng ∈ `controller`, `dto`, `entity`, `repository`, `service`; mỗi tầng **luôn** có package con theo module (kể cả khi chỉ 1 file; module không có file ở tầng đó thì không tạo). Module → schema DB: `auth`, `user` → `identity`; `classroom` (+ lead của `portfolio`) → `classroom`; `assessment`, `grading`, `material`, `reporting` → `learning`; `finance`, `payment` → `finance`; `subscription` → `subscription`; `administration`, `notification`, `storage`, `audit` → `platform`. Riêng **`auth/`** (cùng cấp `controller/`) gom cả module auth: `auth/{controller,dto,entity,repository,service,event,security}`. Hạ tầng dùng chung: `exception/`, `config/`, `util/` + module `storage`, `audit`, `scheduling` trong các tầng; `entity/BaseEntity`, `dto/PageResponse` đặt thẳng trong tầng. Không có `common/`, `event/` cấp gốc — event (ngoài auth) đặt cạnh service phát ra nó. Seed demo: `devdata/`.

| Module | Miền | Controller (file `controller/<module>/<Tên>.java`) |
|---|---|---|
| `auth` | đăng ký/đăng nhập, refresh token, quên mật khẩu, Google, 2FA admin (file `auth/controller/AuthController.java`) | `AuthController` |
| `user` | học viên, hồ sơ "chỉ quản lý", ghi danh, gộp hồ sơ | `TeacherStudentController` |
| `classroom` | lớp, lịch tuần, sinh buổi, điểm danh, mã lớp, đơn xin nghỉ, `ClassroomAccess` | `TeacherClassController` |
| `finance` | học phí 3 mô hình, học phí riêng, giảm/phụ thu, gói trả trước, phiếu → phiếu thu PDF/VietQR, nhắc học phí | `TeacherFinanceController` |
| `grading` | bảng điểm: đầu điểm, trọng số, công bố, mẫu | `TeacherGradebookController` |
| `assessment` | ngân hàng câu hỏi (phân vùng), bài kiểm tra, làm bài (link + mã), chấm, mức nắm vững | `TeacherAssessmentController`, `TestTakingController` |
| `reporting` | báo cáo Excel theo mẫu `{{…}}`, báo cáo tháng + PDF | `ReportingController` |
| `material` | drive tài liệu, tag, full-text, chia sẻ | `MaterialController` |
| `portal` | cổng học viên (`/api/v1/student/**`) | `StudentPortalController` |
| `portfolio` | trang công khai `/t/:slug`, hồ sơ giáo viên, lead | `PortfolioController` |
| `subscription` | gói, tính năng/giới hạn theo gói, mua/gia hạn | `SubscriptionController` |
| `administration` | admin duy nhất, người dùng, góp ý, dọn tài khoản, yêu cầu xoá dữ liệu, dọn dữ liệu hết hạn | `AdminController`, `FeedbackController`, `DataDeletionController` |
| `payment` | PayOS: kết nối PayOS giáo viên (khoá mã hoá), link thanh toán, webhook, đối soát (schema `finance`) | `PayosController`, `PayosWebhookController` |
| `notification` · `calendar` · `dashboard` | in-app + email outbox · feed iCal · tổng quan + nhật ký giáo viên | `NotificationController` · `CalendarFeedController` · `TeacherDashboardController` |
| `exception/` · `config/` · `util/` (cấp gốc) · `storage` · `audit` · `scheduling` (module trong tầng) · `devdata/` | hạ tầng dùng chung (chi tiết: `backend/architecture.md`) · seed demo (chỉ `dev`) | — |

**Dùng lại, không viết mới:** `auth/security/AuthenticatedUser.currentUserId()` (danh tính người gọi) · `service/classroom/ClassroomAccess.requireClass|requireEnrollment|requireSession(teacherId, id)` (sở hữu → 404) · `exception/ApiException.notFound|badRequest|conflict|forbidden` (→ `ProblemDetail`, message tiếng Việt) · `dto/PageResponse` · `service/storage/StorageService` · `util/Downloads` · `util/{PdfKit,ExcelKit}` · `service/scheduling/ScheduledJobLock` · `service/audit/AuditLogService` · `config/EduscribProperties` (`eduscrib.*`) · `NotificationService` + `EmailService` (in-app, email outbox) · `SubscriptionService` (tính năng/giới hạn theo gói) · `service/payment/PayosGateway` (gọi PayOS; mock bằng `@MockitoBean` trong test).

**FE** `fe/src/`: `app/` (`router.jsx`, `guards.jsx`) · `lib/api.js` (axios `api` baseURL `/api/v1`, `errorMessage`) · **`features/<khu>/api.js` chứa mọi hook React Query** (khu: `teacher`, `student`, `admin`, `auth`, `common`, `test-taking`, `reports`) + `features/<khu>/components/` · `components/ui/` (design system) + `components/layout/` (`AppShell`, `navigation.js`) · `pages/<khu>/` · `stores/authStore.js` · `styles/index.css` (token `@theme`). Route: public (`/`, `/t/:slug`, `/bang-gia`, `/test/:token`, `/login`…) · `/app/*` TEACHER · `/learn/*` STUDENT · `/admin/*` ADMIN.

**Test** `be/src/test/java/org/example/be/*Test.java` — integration test trên DB `eduscrib_test`, kế thừa `support/IntegrationTest`; file theo miền: `.claude/rules/backend/testing.md`.

## 5. Quy tắc cốt lõi khi code (chi tiết trong rule tự nạp)
- Controller mỏng → service (`@Transactional`, kiểm tra quyền) → repository/`JdbcClient`; DTO `record` trong `XxxDtos`; **không trả Entity**; mỗi method có Javadoc tiếng Anh. Bảng có `deleted_at` là **xoá mềm** — mọi query lọc `deleted_at IS NULL` (repository mẫu `findByIdAndTeacherIdAndDeletedAtIsNull`).
- Đổi schema = migration Flyway mới (số lớn nhất + 1), **không sửa migration cũ**; liệt kê migration/bảng/cột khi báo kết quả.
- FE: request qua hook trong `features/<khu>/api.js`; dùng lại `components/ui/`; token `@theme`, không hardcode màu; mỗi trang có loading/empty/error; mobile-first; khối nội dung bọc `Reveal`. Task UI chưa xong khi chưa chụp screenshot desktop + mobile và so với Stitch.
- Thêm dependency (Maven/npm) → hỏi user trước. Không commit/push khi user chưa yêu cầu.

## 6. Làm tính năng & giữ tài liệu đúng
- Thứ tự: migration `V{n}` → entity → repository → service → controller + DTO → test (có ca tenant 404) → FE (hook → page/component) → screenshot (task UI) → docs.
- Xong một đợt: cập nhật **§2 file này**; thêm controller/service/route/component → bản đồ trong `backend/architecture.md` / `frontend/stack-and-structure.md` (và §4 nếu thêm package); bẫy mới → rule đúng phạm vi (không ghi vào `PROGRESS.md`); `docs/PROGRESS.md` §1, §2, §6; `docs/TEST-CHECKLIST.md` (màn/luồng mới); `docs/PROJECT-STRUCTURE.md` (đổi cấu trúc); `docs/README.md` (quyết định mới).
- **Không bao giờ xoá, đổi tên, di chuyển `docs/PROJECT-STRUCTURE.md`** (chỉ cập nhật nội dung) — trừ khi user yêu cầu trực tiếp xoá chính file đó.

## 7. Tra cứu — chỉ mở đúng mục khi task cần
`docs/` là nguồn sự thật cho **quyết định sản phẩm**; `docs/` mâu thuẫn với code/rules → hỏi user, không tự chọn. File lớn (`TEST-CHECKLIST` 60 KB, `PROGRESS` 30 KB, `features` 27 KB): Grep heading rồi Read theo `offset`/`limit`.

| Cần | Mở |
|---|---|
| Quyết định sản phẩm đã chốt (vai trò, học phí, bảng điểm, khảo thí, admin, gói) | `docs/README.md` § Quyết định đã chốt |
| Một quy tắc đã chốt hay còn mở? (vd. làm tròn/điểm đạt ở bảng điểm = câu hỏi mở #9) | `docs/README.md` § Câu hỏi còn mở, đối chiếu § Quyết định đã chốt |
| Hành vi chi tiết một module | `docs/features.md` § Module A / 1 / 6 / H / 5 / 3 / 4 / 2 / G / R / Z / X |
| Đăng nhập, 3 dạng học viên, làm bài bằng link | `docs/auth.md` |
| Phạm vi đã làm theo module · lịch sử · việc tiếp theo | `docs/PROGRESS.md` §2 · §1 · §6 |
| Migration nào thêm gì | `docs/PROGRESS.md` §3; DDL thật ở `be/src/main/resources/db/migration/` |
| Chức năng chi tiết từng thư mục | `docs/PROJECT-STRUCTURE.md` |
| URL + checklist test tay theo màn | `docs/TEST-CHECKLIST.md` §1 (bản đồ URL), §2–17 |
| Thiết kế gốc (Stitch) | `design-refs/stitch/README.md` (màn ↔ route), `DESIGN.md`, `screenshots/` (gitignore) |
| Biến môi trường, deploy | `docs/README.md` § Chạy thử local · § Deploy |

## 8. Rules (`.claude/rules/`) — tự nạp; chỉ Read khi chưa thấy trong context
| File | Nội dung | Nạp khi |
|---|---|---|
| `workflow.md`, `product/roadmap.md` | quy tắc làm việc, lộ trình | luôn |
| `product/features-no-paid-ai.md` | tính năng theo module, phương án không AI trả phí | `be/src/**`, `fe/src/**` |
| `backend/architecture.md` | **bản đồ BE đầy đủ**, quy tắc Java/JPA, comment, **bẫy đã gặp** | `be/**` |
| `backend/tenant-isolation.md` | cô lập tenant, phân quyền TEACHER/STUDENT/ADMIN | `be/**` |
| `backend/api-conventions.md` | prefix theo role, REST, phân trang, lỗi, auth | controller/dto/exception/util |
| `backend/database.md` | PostgreSQL, Flyway, schema, đặt tên | migration/entity/repository |
| `backend/config-and-dependencies.md` | profile, secret, env, dependency | `pom.xml`, `application*`, config/security |
| `backend/testing.md` | hạ tầng test, file test theo miền, bẫy test | `be/src/test/**` |
| `frontend/stack-and-structure.md` | **bản đồ FE đầy đủ** (route, hook, component), thư viện, quy tắc, bẫy | `fe/**` |
| `frontend/design-system.md` | màu, typography, component, bố cục | `fe/src/**` |
| `frontend/ui-screenshot-verification.md`, `responsive.md`, `scroll-animation.md` | điều kiện "xong" của task UI | `fe/**`, `fe/src/**` |

## 9. Cấu trúc monorepo
`be/` (backend) · `fe/` (frontend) · `docs/` (tài liệu sản phẩm) · `.claude/` (`rules/`, `agents/`, `scripts/agent-diff.sh`) · `design-refs/` (Stitch, gitignore) · `start-dev.bat`, `stop-dev.bat` · `.mcp.json` (MCP Stitch). Chi tiết: `docs/PROJECT-STRUCTURE.md`.

## 10. Quy trình multi-agent (phiên chính = Coordinator)

Phiên chính là **Lead Architect & Coordinator**: nhận yêu cầu → xếp độ phức tạp → giao subagent trong `.claude/agents/` → tổng hợp kết quả cho user. Subagent không thấy hội thoại: prompt giao việc phải tự đủ (yêu cầu gốc + quyết định user đã chốt); chi tiết kỹ thuật nằm trong `.claude/PLAN.md`. Effort cố định trong frontmatter từng agent; model chọn theo bảng qua tham số `model` khi gọi. Câu hỏi/đọc code đơn thuần → không chạy pipeline.

| Phase · agent (effort) | Input → Output | S | M | L |
|---|---|---|---|---|
| 1 · `architect` (high) | yêu cầu → `.claude/PLAN.md` | bỏ qua¹ | opus | opus |
| 2 · `coder` (medium) | `PLAN.md` → code + docs | haiku | sonnet | opus |
| 3 · `tester` (low) | `PLAN.md` → viết + chạy test; fail → `.claude/TEST_REPORT.md` | haiku² | haiku | sonnet |
| 4 · `reviewer` (medium) | `agent-diff.sh diff` → `APPROVE` / `REQUEST_CHANGES` | sonnet | sonnet | opus |

**S**: ≤ 3 file, không đổi API/schema/phân quyền · **M**: trong 1 module (endpoint, migration, màn mới) · **L**: nhiều module hoặc đụng auth/tenant/tiền/job định kỳ/refactor. ¹ Coordinator tự ghi `PLAN.md` ngắn. ² Bỏ qua nếu chỉ đổi giao diện tĩnh/text.

1. Xoá `.claude/TEST_REPORT.md` cũ; chạy `bash .claude/scripts/agent-diff.sh start` (baseline — bắt được cả file untracked).
2. `architect` → đọc tóm tắt; `Trạng thái: CHỜ USER` → hỏi user trước khi đi tiếp.
3. `coder` → `tester`. Test fail → gửi report cho **chính coder đó** qua `SendMessage` (giữ context, rẻ hơn spawn mới) → `tester` chạy lại.
4. `reviewer`. `REQUEST_CHANGES` → coder sửa (`SendMessage`) → reviewer xem lại (`SendMessage`); quá 2 vòng thì hỏi user.
5. Báo user: file đổi, migration/bảng/cột, kết quả test, verdict. Phase 3 là bước chạy test user đã yêu cầu cho pipeline (2026-10-02); ngoài pipeline vẫn theo `workflow.md`. Không tự commit.
6. Sau khi user commit/merge: xoá `.claude/PLAN.md`, `.claude/TEST_REPORT.md` (đã gitignore).

**Ngoài pipeline — `product-analyst`** (opus, high; chỉ đọc code): khi user hỏi một màn/chức năng/vai trò "đã ổn chưa, có hợp lý không". Prompt giao việc ghi phạm vi + câu hỏi của user + quyết định đã chốt liên quan. Agent chụp app thật (tự bật/tắt server nếu chưa chạy), so Stitch, research đối thủ + chuẩn UX + quy định VN, ghi `.claude/analysis/<yyyy-MM-dd>-<phạm-vi>.md` (gitignore): kết luận + finding (quan sát · lý do có nguồn · giải pháp + cỡ S/M/L). Coordinator tóm tắt cho user; finding user chọn sửa → đi pipeline từ Phase 1 (đưa đường dẫn báo cáo cho `architect`).
