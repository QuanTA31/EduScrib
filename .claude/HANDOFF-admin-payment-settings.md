# Bàn giao: admin cấu hình PayOS hệ thống + tài khoản nhận tiền (làm dở, cập nhật 2026-10-16)

Yêu cầu gốc của user (2026-10-16): "ở role admin, thêm chức năng cho phép kết nối với payos và setting tài khoản nhận tiền". Độ phức tạp **L**, chạy theo pipeline multi-agent (`CLAUDE.md` §10). Coder đã làm xong BE thì user dừng: "hoàn thành nhanh để project không bị lỗi và viết thành plan để hoàn thành sau".

**Plan đầy đủ:** `.claude/PLAN-admin-payment-settings.md` (trạng thái SẴN SÀNG). Plan có danh sách file theo số thứ tự (#), API contract, DDL, test plan và docs cần sửa. Plan đặt ở file riêng vì lúc viết thì `.claude/PLAN.md` đang chứa plan của task "tách trang Cài đặt giáo viên"; task đó đã xong. Khi làm tiếp, có thể đổi tên plan này thành `.claude/PLAN.md` (file đó nằm trong gitignore).

## Quyết định (Coordinator + architect; user chưa phản đối)
- **Thứ tự ưu tiên cấu hình:** cấu hình trong DB được dùng trước, env `PAYOS_*` / `BILLING_*` chỉ là dự phòng. Mọi chỗ đọc cấu hình đều đi qua `SystemPayosAccountService` và `BillingAccountService`.
- **Khoá PayOS:** mã hoá bằng `SecretCipher`, không bao giờ trả về FE (chỉ trả 4 ký tự cuối). Trước khi lưu phải xác minh với PayOS (`confirm-webhook`); xác minh lỗi thì không lưu gì.
- **Mỗi checkout gói nhớ tài khoản PayOS đã tạo nó** (`payos_checkouts.system_account_id`), để xử lý bẫy đổi `clientId`:
  - Cùng `clientId`: trỏ checkout sang tài khoản mới.
  - Khác `clientId`: huỷ các link đang mở, giữ khoá cũ thêm 7 ngày. Job `DataRetentionService` xoá khoá sau đó.
- **4 thao tác bắt admin nhập lại mật khẩu:** kết nối PayOS, ngắt PayOS, lưu tài khoản nhận tiền, xoá tài khoản nhận tiền. Kiểm tra bằng `auth/service/PasswordConfirmation`; nhập sai được tính vào bộ đếm khoá đăng nhập. Cả 4 thao tác đều ghi audit, nhưng không ghi khoá, và số tài khoản chỉ ghi 4 số cuối.

## Đã xong (chưa commit, chưa review)
- **BE (#1–#22 trong plan):**
  - Migration `V9__system_payment_settings.sql`: tạo bảng `finance.system_payos_accounts` và `subscription.billing_bank_accounts`, thêm cột `finance.payos_checkouts.system_account_id`. Tổng số bảng 82 → 84.
  - Entity `SystemPayosAccount`, repository, `SystemPayosAccountService`, `BillingAccountService`, `PasswordConfirmation`, DTO.
  - Endpoint `GET/PUT /api/v1/admin/payos/system-account`, `POST .../disconnect`, `GET/PUT /api/v1/admin/billing-account`, `POST .../reset`.
  - Đã sửa `PayosCheckoutService`, `PayosWebhookService`, `SubscriptionBillingService`, `DataRetentionService`, các comment trong yml, và `DatabaseSchemaTest`.
- **FE (một phần):** `lib/banks.js` (#23), hook trong `features/admin/api.js` (#24), `SystemPayosCard.jsx` (#25), `PasswordConfirmDialog.jsx` (#27), nhãn trong `auditLabels.js` (#33). Chưa trang nào import các component này nên app vẫn chạy như cũ.
- **Kiểm tra lúc dừng (2026-10-16), build sạch ở bản sao trong scratchpad:**
  - `clean compile` pass. Context Spring nạp được V9 (`ddl-auto: validate`).
  - Test có sẵn pass 129/129: `PayosPaymentTest` 35, `PayosSignatureTest` 5, `AdminToolsTest`, `MaintenanceJobsTest`, `PlanQuotaTest`, `AccountFeaturesTest`, `DatabaseSchemaTest`.
  - `npm run build` sạch.
  - Lưu ý: `be/target/classes` trên máy có thể bị Java language server của IDE ghi đè bằng class lỗi ("Unresolved compilation problem"). Gặp lỗi đó thì tắt IDE hoặc build ở bản sao.

## Còn lại
| Bước | Việc |
|---|---|
| Phase 2 · coder | FE: #26 `features/admin/components/BillingAccountCard.jsx`, #28 `pages/admin/AdminPaymentSettingsPage.jsx`, #29 route `payment-settings` trong `app/router.jsx`, #30 mục menu trong `components/layout/navigation.js`, #31 `pages/teacher/settings/PaymentSettingsPage.jsx` (bỏ hằng `BANKS`, import từ `lib/banks.js`; task Cài đặt giáo viên đã xong nên làm được), #32 nút "Cài đặt thanh toán" ở `AdminPaymentsPage.jsx`. Docs: mục 8 của plan (`CLAUDE.md` §2, `backend/architecture.md`, `frontend/stack-and-structure.md`, `docs/TEST-CHECKLIST.md`, `docs/PROGRESS.md`, `docs/PROJECT-STRUCTURE.md`, `application.example.yml` đã sửa). Coder nên rà lại BE đã viết theo mục "#8" và "#14" của plan |
| Phase 3 · tester (sonnet) | Viết `SystemPaymentSettingsTest` (25 ca, mục 7 của plan) + chạy lại các test PayOS/gói + lint/build FE |
| Phase 4 · reviewer (opus) | Review toàn bộ diff (BE đụng luồng tiền: webhook và đối soát chọn khoá theo checkout) |
| Screenshot | `/admin/payment-settings` desktop + mobile, `/admin/payments` (nút mới), `/app/settings/...` trang thanh toán của giáo viên (sau #31) |

## Lưu ý khi làm tiếp
- Chạy `bash .claude/scripts/agent-diff.sh start` **trước khi** sửa tiếp thì diff sẽ thiếu phần BE đã làm. Reviewer nên xem `git diff` cộng với các file untracked của task, liệt kê ở mục 5 của plan.
- Nếu BE dev đã được chạy thì V9 đã áp vào DB `eduscrib`. Khi đó **không sửa V9 nữa**: hoặc thêm V10, hoặc reset DB bằng `.claude/scripts/db/ResetDb.java eduscrib --yes`. Lúc dừng, V9 mới chỉ áp vào `eduscrib_test` của bản sao (DB test, reset thoải mái).
- Ở dev, muốn kết nối PayOS thật thì cần URL public (ngrok), vì bước xác minh trước khi lưu gọi `confirm-webhook`.
