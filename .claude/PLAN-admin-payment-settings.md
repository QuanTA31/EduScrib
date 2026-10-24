# PLAN: Admin cấu hình PayOS hệ thống + tài khoản nhận tiền mua gói (VietQR) trong app
Trạng thái: SẴN SÀNG
Độ phức tạp: L — đụng tiền (thanh toán gói, webhook PayOS), admin + xác thực lại mật khẩu, migration, job dọn dữ liệu
Model đề xuất: coder=opus · tester=sonnet · reviewer=opus

> Ghi chú cho Coordinator: `.claude/PLAN.md` hiện **đang chứa plan của task khác** (tách trang Cài đặt giáo viên — code của task đó đang nằm chưa commit trong `fe/src/pages/teacher/settings/`, `fe/src/app/router.jsx`), nên plan này ghi ở file riêng. Đổi tên thành `.claude/PLAN.md` khi task kia đã xong. Plan này **phụ thuộc** task kia ở 1 điểm: file `fe/src/pages/teacher/settings/PaymentSettingsPage.jsx` (mục 5, #31).

Yêu cầu gốc (2026-10-16): "ở role admin, thêm chức năng cho phép kết nối với payos và setting tài khoản nhận tiền".

## 1. Mục tiêu & phạm vi
- Làm:
  - **PayOS hệ thống** (thanh toán mua/gia hạn gói + dung lượng): admin nhập Client ID / API Key / Checksum Key ở `/admin/payment-settings`. Hệ thống **xác minh với PayOS trước khi lưu** (gọi `confirm-webhook` với URL webhook hệ thống); xem trạng thái (nguồn DB/env, khoá đã che `••••1234`, thời điểm kết nối và xác minh, lỗi gần nhất, URL webhook, số link đang mở); "Xác minh lại webhook"; "Ngắt kết nối".
  - **Tài khoản nhận tiền VietQR** khi mua gói (chuyển khoản tay, admin xác nhận): ngân hàng (chọn từ danh sách BIN dùng chung với trang giáo viên, hoặc "Ngân hàng khác" thì nhập BIN + tên), số tài khoản, chủ tài khoản, xem trước QR; "Dùng cấu hình môi trường" (xoá cấu hình trong DB).
  - **DB ưu tiên, env là giá trị dự phòng.** Mọi chỗ đang đọc `properties.payos()`/`payosConfigured()` (khoá) và `properties.billing()` phải đọc qua **một** service: `SystemPayosAccountService` (PayOS) và `BillingAccountService` (ngân hàng).
  - Mỗi checkout gói lưu **tài khoản PayOS hệ thống đã tạo ra nó** (`payos_checkouts.system_account_id`). Nhờ vậy webhook và đối soát luôn dùng đúng khoá của link đó. Đây là cách xử lý triệt để bẫy "đổi `clientId` thì đối soát link cũ luôn lỗi".
  - Lưu/ngắt PayOS và lưu/xoá tài khoản nhận tiền đều **bắt nhập lại mật khẩu admin** và ghi `audit_logs` (không ghi khoá).
  - Khoá của tài khoản PayOS đã thay/ngắt được giữ (mã hoá) 7 ngày để nhận tiền đến muộn, sau đó job 03:30 xoá khoá.
- Không làm:
  - Không đưa `PAYOS_API_BASE_URL`, `PAYOS_WEBHOOK_BASE_URL`, `link-ttl-hours` vào DB (vẫn chỉ đọc từ env).
  - Không đổi luồng PayOS của giáo viên (`TeacherPayosAccountService` giữ nguyên hành vi).
  - Không có "tắt hẳn PayOS dù env có khoá" (muốn tắt hẳn thì xoá env).
  - Không lưu lịch sử tài khoản ngân hàng (audit log đã đủ).
  - Không thêm dependency Maven/npm.

## 2. Quyết định thiết kế
- **Nguồn cấu hình hiệu lực (PayOS):** dòng DB đang hoạt động (`retired_at IS NULL`) có khoá giải mã được → nguồn `DATABASE`. Nếu không có, env đủ 3 khoá → nguồn `ENVIRONMENT`. Không có cả hai → `NONE`. Dòng DB giải mã lỗi (đổi `JWT_SECRET`) thì rơi về env và màn admin cảnh báo "Cần nhập lại khoá PayOS" — vì env cũng do admin cấu hình nên vẫn hợp lệ. Không cache: mỗi lần đọc 1 dòng, đúng ngay trên mọi instance. (Đã loại: cache trong bộ nhớ — lệch giữa các instance.)
- **Tài khoản PayOS hệ thống dạng phiên bản (`finance.system_payos_accounts`):** mỗi lần kết nối tạo dòng mới, dòng cũ được đánh dấu `retired_at`; partial unique index đảm bảo chỉ có 1 dòng hoạt động. `payos_checkouts.system_account_id` = dòng đã tạo link; NULL = link tạo bằng env. Như vậy webhook hệ thống tìm checkout trước rồi lấy checksum key **của checkout đó**; đối soát và huỷ link cũng thế. (Đã loại: (a) chỉ cảnh báo số link đang mở — tiền trả sát lúc đổi khoá sẽ bị webhook từ chối vì sai chữ ký; (b) chặn đổi khi còn link mở — admin phải đợi tới 30 giờ.)
- **Đổi tài khoản PayOS (khoá mới đã xác minh xong):**
  - *Cùng `clientId` với nguồn trước* (đổi khoá của cùng kênh): trỏ **mọi** checkout gói của nguồn trước sang dòng mới (khoá mới là khoá hợp lệ của kênh đó). Không huỷ link nào. Xoá khoá dòng cũ ngay (`keys_erased_at`).
  - *Khác `clientId`*: huỷ các link gói `PENDING` của nguồn trước — huỷ ở local, còn phía PayOS huỷ best-effort bằng khoá cũ **sau khi commit**. Dòng cũ giữ khoá 7 ngày nên webhook hoặc đối soát đến muộn (cửa sổ 6 giờ của `status()`) vẫn ghi được tiền. Giáo viên bấm lại "Thanh toán qua PayOS" thì có link mới bằng tài khoản mới.
- **Ngắt kết nối:** chỉ áp dụng khi nguồn là `DATABASE` (404 nếu không có dòng DB hoạt động). Dòng bị retire, link `PENDING` của dòng đó bị huỷ (best-effort ở PayOS), cấu hình hiệu lực rơi về env hoặc `NONE`. Màn hình báo trước sẽ rơi về đâu.
- **Xác minh trước khi lưu:** gọi `gateway.confirmWebhook(newCreds, systemWebhookUrl)` **ngoài transaction**, trước khi ghi. Lỗi `PayosException` → 400 "Không xác minh được với PayOS: <desc>", không lưu gì, cấu hình cũ vẫn chạy. Gọi trước khi ghi vẫn an toàn vì lần gọi thử của PayOS vào `/webhooks/system` không khớp checkout nào → 200, không cần dữ liệu đã commit. Khác với luồng giáo viên (lưu khoá dù xác minh lỗi), vì khoá hệ thống sai sẽ làm gãy thanh toán gói của mọi giáo viên. Hệ quả: dev phải có URL public (ngrok) mới kết nối được — ghi vào docs.
- **"Xác minh lại webhook"** (`POST /admin/payos/confirm-webhook`, endpoint đã có): dùng cấu hình hiệu lực. Nguồn DB thì lưu kết quả lên dòng: thành công → `webhook_confirmed_at = now`, xoá `last_error`; lỗi → chỉ ghi `last_error`. Kết quả xác minh lại **không** bật/tắt PayOS, vì khoá đã được xác minh lúc lưu.
- **Nhập lại mật khẩu admin** cho 4 thao tác ghi: kết nối PayOS, ngắt PayOS, lưu tài khoản nhận tiền, xoá tài khoản nhận tiền. Lý do: đây là nơi điều hướng tiền của mọi giáo viên, nên cần chặn trường hợp lộ access token. Sai mật khẩu → 400 "Mật khẩu không đúng" và **tính vào bộ đếm sai đăng nhập** (`AuthService.registerFailedAttempt`, 5 lần → khoá 15 phút, dùng chung với đăng nhập). Đang bị khoá → 423 (`requireNotTemporarilyLocked`). Bộ đếm được commit bằng `TransactionTemplate` có callback **trả boolean** (không ném lỗi trong callback); sau đó service mới ném 400 → vì vậy các method service này **không** đặt `@Transactional` ở ngoài (xem class mới `PasswordConfirmation`). Không đòi mã 2FA (admin prod đã bắt buộc 2FA khi đăng nhập). (Đã loại: `REQUIRES_NEW` — test chạy trong transaction chung, dễ deadlock trên dòng admin.)
- **Tài khoản nhận tiền** `subscription.billing_bank_accounts`: tối đa 1 dòng (cột `singleton`), đọc/ghi bằng `JdbcClient` (module `subscription` không dùng JPA). Nguồn hiệu lực: dòng DB → `DATABASE`; env `configured()` → `ENVIRONMENT`; còn lại `NONE`. Tên chủ tài khoản được chuẩn hoá (trim, gộp khoảng trắng, chữ hoa). Số tài khoản không phải bí mật (giáo viên vẫn thấy) nên API admin trả đầy đủ, còn audit chỉ ghi 4 số cuối. Yêu cầu chuyển khoản đang chờ sẽ tự hiện QR của tài khoản mới (QR luôn sinh động); hộp xác nhận nêu số yêu cầu đang chờ.
- **Đặt endpoint theo module:** PayOS hệ thống ở `PayosController` (đã có mục admin), tài khoản ngân hàng ở `SubscriptionController` (đã có `/admin/plans`…). FE gộp cả hai thành 1 trang `/admin/payment-settings`. (Đã loại: thêm controller mới chỉ cho 1 trang.)
- **Danh sách ngân hàng dùng chung:** chuyển hằng `BANKS` từ `PaymentSettingsPage.jsx` sang `fe/src/lib/banks.js` (+ hàm dựng URL VietQR xem trước); trang giáo viên và trang admin cùng import từ đó.

## 3. Database
`be/src/main/resources/db/migration/V9__system_payment_settings.sql`
```sql
-- EduScrib's own PayOS account (plan payments), configured by the admin in the app. Versioned: connecting new keys
-- retires the active row; plan checkouts remember the row they were created with (payos_checkouts.system_account_id),
-- so webhooks/reconciliation of old links keep using the right keys. Retired keys are erased after 7 days
-- (DataRetentionService). No active row = environment keys (eduscrib.payos.*) are used.
CREATE TABLE finance.system_payos_accounts (
  id                      BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
  client_id_encrypted     VARCHAR(500),                     -- SecretCipher (AES-GCM); NULL once erased
  api_key_encrypted       VARCHAR(500),
  checksum_key_encrypted  VARCHAR(500),
  client_id_last4         VARCHAR(4)   NOT NULL,
  api_key_last4           VARCHAR(4)   NOT NULL,
  checksum_key_last4      VARCHAR(4)   NOT NULL,
  webhook_confirmed_at    TIMESTAMPTZ,                      -- last successful PayOS confirm-webhook
  last_error              VARCHAR(500),                     -- last failed confirm-webhook (cleared on success)
  connected_by_user_id    BIGINT       REFERENCES identity.users (id) ON DELETE SET NULL,
  retired_at              TIMESTAMPTZ,                      -- replaced or disconnected; NULL = active
  retired_by_user_id      BIGINT       REFERENCES identity.users (id) ON DELETE SET NULL,
  keys_erased_at          TIMESTAMPTZ,
  created_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT ck_system_payos_accounts_keys CHECK (
    (keys_erased_at IS NULL AND client_id_encrypted IS NOT NULL AND api_key_encrypted IS NOT NULL
       AND checksum_key_encrypted IS NOT NULL)
    OR (keys_erased_at IS NOT NULL AND client_id_encrypted IS NULL AND api_key_encrypted IS NULL
       AND checksum_key_encrypted IS NULL)),
  CONSTRAINT ck_system_payos_accounts_erased_retired CHECK (keys_erased_at IS NULL OR retired_at IS NOT NULL)
);
-- At most one active account
CREATE UNIQUE INDEX ux_system_payos_accounts_active ON finance.system_payos_accounts ((true)) WHERE retired_at IS NULL;
-- Retention job: retired rows whose keys are still stored
CREATE INDEX ix_system_payos_accounts_retired ON finance.system_payos_accounts (retired_at)
  WHERE retired_at IS NOT NULL AND keys_erased_at IS NULL;
CREATE TRIGGER trg_system_payos_accounts_set_updated_at
  BEFORE UPDATE ON finance.system_payos_accounts FOR EACH ROW EXECUTE FUNCTION platform.set_updated_at();

-- System PayOS account a plan link was created with (NULL = environment keys); tuition links never have one
ALTER TABLE finance.payos_checkouts
  ADD COLUMN system_account_id BIGINT REFERENCES finance.system_payos_accounts (id);
ALTER TABLE finance.payos_checkouts
  ADD CONSTRAINT ck_payos_checkouts_system_account CHECK (system_account_id IS NULL OR purpose = 'SUBSCRIPTION');
CREATE INDEX ix_payos_checkouts_system_account ON finance.payos_checkouts (system_account_id)
  WHERE purpose = 'SUBSCRIPTION';

-- Bank account teachers transfer plan payments to (VietQR), configured by the admin; at most one row.
-- No row = environment values (eduscrib.billing.*) are used.
CREATE TABLE subscription.billing_bank_accounts (
  id                   BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
  singleton            BOOLEAN      NOT NULL DEFAULT TRUE UNIQUE CHECK (singleton),
  bank_bin             VARCHAR(8)   NOT NULL CHECK (bank_bin ~ '^[0-9]{6}$'),
  bank_short_name      VARCHAR(50)  NOT NULL,
  account_number       VARCHAR(30)  NOT NULL CHECK (account_number ~ '^[0-9A-Za-z]{4,30}$'),
  account_holder_name  VARCHAR(100) NOT NULL,
  updated_by_user_id   BIGINT       REFERENCES identity.users (id) ON DELETE SET NULL,
  created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE TRIGGER trg_billing_bank_accounts_set_updated_at
  BEFORE UPDATE ON subscription.billing_bank_accounts FOR EACH ROW EXECUTE FUNCTION platform.set_updated_at();
```
Tổng bảng: 82 → **84** (finance 17 → 18, subscription 10 → 11). Không có bảng xoá mềm mới (soft-delete vẫn là 21).

## 4. API contract
| Method | Path | Role | Request | Response | Lỗi |
|---|---|---|---|---|---|
| GET | `/api/v1/admin/payos/system-account` | ADMIN | — | `SystemPayosStatusResponse` | 403 không phải admin |
| PUT | `/api/v1/admin/payos/system-account` | ADMIN | `SystemPayosConnectRequest` | `SystemPayosStatusResponse` (sau khi lưu) | 400 validate / "Mật khẩu không đúng" / "Không xác minh được với PayOS: …"; 423 đang khoá; 409 cấu hình vừa bị đổi song song |
| POST | `/api/v1/admin/payos/system-account/disconnect` | ADMIN | `PasswordConfirmationRequest` | `SystemPayosStatusResponse` (sau khi ngắt) | 404 "Không tìm thấy kết nối PayOS" khi không có dòng DB hoạt động; 400 sai mật khẩu; 423 |
| POST | `/api/v1/admin/payos/confirm-webhook` (đã có) | ADMIN | — | `WebhookConfirmResponse` (giữ nguyên) | 400 "Chưa cấu hình PayOS hệ thống" khi `NONE` |
| GET | `/api/v1/admin/billing-account` | ADMIN | — | `AdminBillingAccountResponse` | 403 |
| PUT | `/api/v1/admin/billing-account` | ADMIN | `BillingAccountUpdateRequest` | `AdminBillingAccountResponse` | 400 validate / sai mật khẩu; 423 |
| POST | `/api/v1/admin/billing-account/reset` | ADMIN | `PasswordConfirmationRequest` | `AdminBillingAccountResponse` (sau khi xoá) | 404 "Không tìm thấy tài khoản nhận tiền" khi không có dòng DB; 400; 423 |

Quyền: prefix `/api/v1/admin/**` đã chặn role ở `SecurityConfig` (TEACHER/STUDENT → 403). ADMIN là tài khoản duy nhất, không có tenant → không có ca 404 chéo tenant. Danh tính lấy từ `AuthenticatedUser.currentUserId()`. Webhook công khai `/api/v1/public/payos/webhooks/system` giữ nguyên URL.

DTO (record):
- `auth/dto/AuthDtos.PasswordConfirmationRequest(@NotBlank(message = "Nhập mật khẩu để xác nhận") @Size(max = 200) String currentPassword)`
- `dto/payment/PayosDtos.SystemPayosConnectRequest(@NotBlank(message="Nhập Client ID") @Size(max=100) String clientId, @NotBlank(message="Nhập API Key") @Size(max=200) String apiKey, @NotBlank(message="Nhập Checksum Key") @Size(max=200) String checksumKey, @NotBlank(message="Nhập mật khẩu để xác nhận") @Size(max=200) String currentPassword)` — các khoá được trim.
- `dto/payment/PayosDtos.SystemPayosStatusResponse(boolean configured, String source /* DATABASE|ENVIRONMENT|NONE */, String clientIdLast4, String apiKeyLast4, String checksumKeyLast4, Instant connectedAt /* null nếu env */, Instant webhookConfirmedAt, String lastError, String webhookUrl, boolean storedKeysUnreadable, boolean environmentConfigured, String environmentClientIdLast4 /* null nếu env trống */, long openCheckouts)`
  - Field `*Last4` của nguồn hiệu lực; với env thì tính từ env. **Không bao giờ** có khoá đầy đủ.
  - `openCheckouts` = số link gói `PENDING`, `expires_at > now()` thuộc nguồn hiệu lực (`system_account_id IS NOT DISTINCT FROM <id|null>`).
  - `storedKeysUnreadable` = có dòng DB hoạt động nhưng giải mã lỗi; khi đó `lastError` = "Cần nhập lại khoá PayOS" và nguồn rơi về env/NONE.
- `dto/subscription/SubscriptionDtos.BillingAccountUpdateRequest(@NotBlank(message="Chọn ngân hàng") @Pattern(regexp="\\d{6}", message="Mã BIN ngân hàng gồm 6 chữ số") String bankBin, @NotBlank(message="Nhập tên ngân hàng") @Size(max=50) String bankShortName, @NotBlank(message="Nhập số tài khoản") @Pattern(regexp="[0-9A-Za-z]{4,30}", message="Số tài khoản chỉ gồm chữ và số (4–30 ký tự)") String accountNumber, @NotBlank(message="Nhập tên chủ tài khoản") @Size(max=100) String accountHolderName, @NotBlank(message="Nhập mật khẩu để xác nhận") @Size(max=200) String currentPassword)`
- `dto/subscription/SubscriptionDtos.AdminBillingAccountResponse(String source, String bankBin, String bankShortName, String accountNumber, String accountHolderName, Instant updatedAt /* null nếu env/NONE */, boolean environmentConfigured, long pendingTransferRequests)` — `pendingTransferRequests` = số `subscription_payments` `PENDING`.
- `BillingAccountResponse` và `BillingResponse` (của giáo viên) **giữ nguyên**.

Audit (`AuditLogService.record`, actor = admin, `teacher_id` null, `entity_table` không kèm schema):
| action | entity_table / id | old_values | new_values |
|---|---|---|---|
| `SYSTEM_PAYOS_CONNECTED` | `system_payos_accounts` / id dòng mới | `{source, clientIdLast4}` của nguồn trước (null nếu NONE) | `{clientIdLast4, sameChannel, cancelledLinks}` |
| `SYSTEM_PAYOS_DISCONNECTED` | `system_payos_accounts` / id dòng bị retire | `{clientIdLast4}` | `{cancelledLinks, fallback: ENVIRONMENT/NONE}` |
| `PAYOS_WEBHOOK_CONFIRMED` (đã có) | nguồn DB: `system_payos_accounts`/id; env: giữ `users`/adminId | null | `{webhookUrl, confirmed, source}` |
| `BILLING_ACCOUNT_UPDATED` | `billing_bank_accounts` / id | `{bankBin, bankShortName, accountNumberLast4}` (null nếu trước đó không có dòng DB) | `{bankBin, bankShortName, accountNumberLast4, holderChanged}` |
| `BILLING_ACCOUNT_RESET` | `billing_bank_accounts` / id | `{bankBin, bankShortName, accountNumberLast4}` | `{fallback: ENVIRONMENT/NONE}` |

Không ghi khoá, số tài khoản đầy đủ hay tên chủ tài khoản vào audit. Sai mật khẩu và xác minh PayOS thất bại thì không ghi audit.

## 5. Danh sách file (coder chỉ đụng các file này)
Gốc BE: `be/src/main/java/org/example/be/`. Gốc FE: `fe/src/`.

| # | File | Tạo/Sửa | Thay đổi | Mẫu tham chiếu |
|---|---|---|---|---|
| 1 | `be/src/main/resources/db/migration/V9__system_payment_settings.sql` | Tạo | DDL mục 3 | `V5__finance.sql` dòng 286–341 |
| 2 | `entity/payment/SystemPayosAccount.java` | Tạo | Entity `@Table(schema="finance", name="system_payos_accounts")` extends `BaseEntity`; các cột mục 3 (`*Encrypted` nullable) | `entity/payment/TeacherPayosAccount.java` |
| 3 | `entity/payment/PayosCheckout.java` | Sửa | Thêm `@Column(name="system_account_id") Long systemAccountId` + Javadoc ("NULL = environment keys; tuition: always NULL") | — |
| 4 | `repository/payment/SystemPayosAccountRepository.java` | Tạo | `Optional<SystemPayosAccount> findFirstByRetiredAtIsNull()`; `@Lock(PESSIMISTIC_WRITE) @Query("select a from SystemPayosAccount a where a.retiredAt is null") Optional<SystemPayosAccount> findLockedActive()` | `TeacherPayosAccountRepository`, `PayosCheckoutRepository.findWithLockByOrderCode` |
| 5 | `repository/payment/PayosCheckoutRepository.java` | Sửa | `findByPurposeAndCheckoutStatusAndSystemAccountId(...)`, `findByPurposeAndCheckoutStatusAndSystemAccountIdIsNull(...)`; `@Modifying(flushAutomatically=true, clearAutomatically=true)` 2 query bulk trỏ lại `systemAccountId` (từ `:oldId` → `:newId`, và từ `is null` → `:newId`) chỉ cho `purpose = SUBSCRIPTION` | các method sẵn có cùng file |
| 6 | `auth/service/PasswordConfirmation.java` | Tạo | `@Component`; `void require(Long userId, String rawPassword)`: `Boolean ok = transactions.execute(tx -> { User u = userRepository.findLockedById(userId).orElseThrow(404 "tài khoản"); authService.requireNotTemporarilyLocked(u, now); if (u.getPasswordHash()!=null && encoder.matches(raw, hash)) return true; authService.registerFailedAttempt(u, now); return false; })`; nếu `!ok` → `ApiException.badRequest("Mật khẩu không đúng")`. Javadoc ghi rõ: **gọi trước, ngoài mọi transaction** để bộ đếm được commit; không xoá bộ đếm khi đúng (chỉ `signIn` mới xoá) | `AuthService.login` dòng 137–162, `changePassword` |
| 7 | `auth/dto/AuthDtos.java` | Sửa | Thêm `PasswordConfirmationRequest` | `ChangePasswordRequest` |
| 8 | `service/payment/SystemPayosAccountService.java` | Tạo | Xem mô tả chi tiết dưới bảng | `TeacherPayosAccountService` (connect/decrypt/cancelQuietly/last4) |
| 9 | `service/payment/TeacherPayosAccountService.java` | Sửa | `webhookUrl` đã dùng `properties.payosWebhookBaseUrl()` (giữ nguyên); đổi `last4` thành `static String last4(...)` package-private để `SystemPayosAccountService` dùng lại. Không đổi hành vi | — |
| 10 | `service/payment/PayosCheckoutService.java` | Sửa | Bỏ `systemCredentials()` và mọi `properties.payosConfigured()`. `subscriptionCheckout`: `ActiveConfig cfg = systemPayos.active().orElseThrow(badRequest("Chưa bật thanh toán PayOS"))`, gọi `reuseOrCreate(open, cfg.credentials(), …)`, trong lambda target thêm `created.setSystemAccountId(cfg.accountId())`. `credentialsFor(checkout)` với SUBSCRIPTION → `systemPayos.credentialsForCheckout(checkout.getSystemAccountId())`. `onSubscriptionPaymentClosed`: huỷ best-effort bằng `credentialsForCheckout(checkout.getSystemAccountId())`. Inject `SystemPayosAccountService` (không tạo vòng phụ thuộc: service mới không phụ thuộc `PayosCheckoutService`/`SubscriptionBillingService`) | — |
| 11 | `service/payment/PayosWebhookService.java` | Sửa | `handle(root, inScope, Function<PayosCheckout,String> checksumKeyFor)` — lấy key **sau khi** tìm được checkout. `handleSystem`: `c -> systemPayos.credentialsForCheckout(c.getSystemAccountId()).map(Credentials::checksumKey).orElse(null)`. `handleTeacher`: key của giáo viên như cũ. **Chuyển** `confirmSystemWebhook` sang `SystemPayosAccountService.confirmWebhook(adminId)` (xoá ở đây, bỏ dependency `gateway`/`auditLogService`/`properties` nếu không còn dùng). Cập nhật Javadoc class | — |
| 12 | `dto/payment/PayosDtos.java` | Sửa | Thêm `SystemPayosConnectRequest`, `SystemPayosStatusResponse` (mục 4) | `PayosConnectRequest`, `PayosAccountResponse` |
| 13 | `controller/payment/PayosController.java` | Sửa | Mục admin: `GET/PUT /api/v1/admin/payos/system-account`, `POST /api/v1/admin/payos/system-account/disconnect` (`@Valid @RequestBody`); `confirm-webhook` gọi `systemPayos.confirmWebhook(currentUserId())`. Javadoc: "admin only" | các method sẵn có |
| 14 | `service/subscription/BillingAccountService.java` | Tạo | Xem mô tả chi tiết dưới bảng | `SubscriptionBillingService` (JdbcClient + audit), `StorageAddonService` |
| 15 | `service/subscription/SubscriptionBillingService.java` | Sửa | `billing()`: `properties.payosConfigured()` → `systemPayos.configured()`. `billingAccount()`/`vietQr(...)`: đọc `billingAccountService.active()` (record `ActiveBillingAccount(bankBin, bankShortName, accountNumber, accountHolderName, source)`); `vietQr(account, amount, reference)` nhận account đã đọc 1 lần trong `payments(...)` (không đọc DB mỗi dòng). Bỏ `properties.billing()` | dòng 855–872, 777–786 |
| 16 | `dto/subscription/SubscriptionDtos.java` | Sửa | Thêm `BillingAccountUpdateRequest`, `AdminBillingAccountResponse` | `BillingAccountResponse` dòng 46 |
| 17 | `controller/subscription/SubscriptionController.java` | Sửa | `GET/PUT /api/v1/admin/billing-account`, `POST /api/v1/admin/billing-account/reset` | `/api/v1/admin/storage-addons` |
| 18 | `service/administration/DataRetentionService.java` | Sửa | Trong `purgeExpired(now)` thêm `deleted.put("system_payos_keys", eraseRetiredPayosKeys(now))`: `update finance.system_payos_accounts set client_id_encrypted=null, api_key_encrypted=null, checksum_key_encrypted=null, keys_erased_at=? where keys_erased_at is null and retired_at < ?`, với cutoff = `now - max(7 ngày, payosLinkTtl + 1 ngày)`. Cập nhật Javadoc class (thêm khoá PayOS hệ thống đã thay) | `deleteInBatches` cùng file |
| 19 | `config/EduscribProperties.java` | Sửa | Chỉ sửa Javadoc `Billing`, `Payos`, `payosConfigured()`: "environment fallback; the admin's settings in the database take precedence — read through SystemPayosAccountService / BillingAccountService". Giữ nguyên các method | — |
| 20 | `be/src/main/resources/application.yml` | Sửa | Sửa comment `billing:`, `payos:` → env chỉ là dự phòng, admin cấu hình ở `/admin/payment-settings` | — |
| 21 | `be/config/application.example.yml` | Sửa | Sửa comment tương tự (tiếng Việt), bỏ hướng dẫn "nút Xác minh webhook ở trang Thanh toán gói" → "trang Cài đặt thanh toán `/admin/payment-settings`" | — |
| 22 | `be/src/test/java/org/example/be/DatabaseSchemaTest.java` | Sửa | Đổi số bảng: finance 18, subscription 11, tổng 84 (đi kèm migration) | — |
| 23 | `fe/src/lib/banks.js` | Tạo | `export const BANKS` (chuyển nguyên từ `PaymentSettingsPage.jsx`), `bankName(bin)`, `vietQrPreviewUrl({ bankBin, accountNumber, accountHolderName, addInfo })` → `https://img.vietqr.io/image/${bin}-${acc}-compact2.png?accountName=…&addInfo=…` (encode), trả null khi BIN ≠ 6 số hoặc STK < 4 ký tự | `PaymentSettingsPage.jsx` dòng 21–33 |
| 24 | `fe/src/features/admin/api.js` | Sửa | Thêm `useSystemPayos` (`['admin','payos-system']`), `useConnectSystemPayos` (PUT), `useDisconnectSystemPayos` (POST `/disconnect`), `useBillingAccount` (`['admin','billing-account']`), `useSaveBillingAccount` (PUT), `useResetBillingAccount` (POST `/reset`) — đều dùng `useAdminMutation`. Đổi `useConfirmSystemPayosWebhook` sang `useAdminMutation` (để trạng thái làm mới) | các hook cùng file |
| 25 | `fe/src/features/admin/components/SystemPayosCard.jsx` | Tạo | Mục 6 | `features/teacher/components/PayosCard.jsx` |
| 26 | `fe/src/features/admin/components/BillingAccountCard.jsx` | Tạo | Mục 6 | `BankCard` trong `PaymentSettingsPage.jsx` |
| 27 | `fe/src/features/admin/components/PasswordConfirmDialog.jsx` | Tạo | Bọc `ConfirmDialog` + `children` là `Field` "Mật khẩu quản trị" + `PasswordInput` (`autoComplete="current-password"`, autofocus); props `open onClose onConfirm(password) title description confirmLabel tone pending`; xoá ô khi đóng; nút xác nhận chỉ chạy khi ô không rỗng (rỗng → báo lỗi cạnh ô) | `components/ui/ConfirmDialog.jsx`, `Field.PasswordInput` |
| 28 | `fe/src/pages/admin/AdminPaymentSettingsPage.jsx` | Tạo | `PageHeader` (icon `Landmark`, eyebrow "Quản trị hệ thống", title "Cài đặt thanh toán", mô tả) + lưới `grid grid-cols-1 gap-5 xl:grid-cols-2` gồm 2 card, mỗi card bọc `Reveal variant="app"` | `AdminPaymentsPage.jsx`, `AdminSecurityPage.jsx` |
| 29 | `fe/src/app/router.jsx` | Sửa | Trong khối `/admin` thêm `{ path: 'payment-settings', ...page(() => import('../pages/admin/AdminPaymentSettingsPage.jsx')) }` (lưu ý: file đang có thay đổi chưa commit của task Cài đặt giáo viên — chỉ thêm 1 dòng) | dòng 103–110 |
| 30 | `fe/src/components/layout/navigation.js` | Sửa | Nhóm "Gói & doanh thu" thêm `{ to: '/admin/payment-settings', label: 'Cài đặt thanh toán', icon: Landmark }` (import `Landmark`) | dòng 110–114 |
| 31 | `fe/src/pages/teacher/settings/PaymentSettingsPage.jsx` | Sửa | Xoá hằng `BANKS`, `import { BANKS } from '../../../lib/banks.js'` — không đổi gì khác (file của task đang làm dở, chỉ làm sau khi task đó xong) | — |
| 32 | `fe/src/pages/admin/AdminPaymentsPage.jsx` | Sửa | Thêm nút `Button variant="secondary" size="sm" to="/admin/payment-settings"` "Cài đặt thanh toán" (icon `Settings2`) cạnh "Xác minh webhook PayOS"; đổi mô tả header bỏ ý "cấu hình qua env" nếu có | — |
| 33 | `fe/src/lib/auditLabels.js` | Sửa | Nhãn: `SYSTEM_PAYOS_CONNECTED: 'Kết nối PayOS hệ thống'`, `SYSTEM_PAYOS_DISCONNECTED: 'Ngắt PayOS hệ thống'`, `BILLING_ACCOUNT_UPDATED: 'Đổi tài khoản nhận tiền gói'`, `BILLING_ACCOUNT_RESET: 'Xoá tài khoản nhận tiền gói (dùng cấu hình môi trường)'`; nhãn field nếu file có map field (`clientIdLast4`, `accountNumberLast4`, `cancelledLinks`, `sameChannel`, `fallback`, `holderChanged`) | các mục `PAYOS_*` dòng 34–38 |
| 34+ | Docs | Sửa | Mục 8 | — |

**#8 `SystemPayosAccountService`** (`@Service @RequiredArgsConstructor`; deps: `SystemPayosAccountRepository`, `PayosCheckoutRepository`, `SecretCipher`, `PayosGateway`, `TransactionTemplate`, `JdbcClient`, `AuditLogService`, `EduscribProperties`, `PasswordConfirmation`). Mỗi method có Javadoc tiếng Anh.
- `public record ActiveConfig(Long accountId /* null = environment */, PayosGateway.Credentials credentials, String source) {}`
- `@Transactional(readOnly=true) Optional<ActiveConfig> active()`: dòng hoạt động giải mã được → DATABASE; ngược lại env `properties.payosConfigured()` → `(null, envCreds, "ENVIRONMENT")`; ngược lại empty.
- `boolean configured()` = `active().isPresent()`.
- `@Transactional(readOnly=true) Optional<Credentials> credentialsForCheckout(Long systemAccountId)`: null → env creds nếu env đủ khoá; có id → `findById` → nếu `keysErasedAt == null` thì giải mã (lỗi → empty + log warn).
- `String webhookUrl()` = `properties.payosWebhookBaseUrl() + "/api/v1/public/payos/webhooks/system"`.
- `@Transactional(readOnly=true) SystemPayosStatusResponse status()`: mục 4. `openCheckouts` đếm bằng JdbcClient: `select count(*) from finance.payos_checkouts where purpose='SUBSCRIPTION' and checkout_status='PENDING' and expires_at > now() and system_account_id is not distinct from ?`.
- `SystemPayosStatusResponse connect(Long adminId, SystemPayosConnectRequest r)` — **không** `@Transactional`:
  1. `passwordConfirmation.require(adminId, r.currentPassword())`.
  2. Trim khoá; `gateway.confirmWebhook(newCreds, webhookUrl())`; bắt `PayosException e` → `ApiException.badRequest("Không xác minh được với PayOS: " + e.getDesc())`.
  3. `transactions.execute`: `findLockedActive()` = `old`; nguồn trước = old giải mã được ? (old.id, creds) : env configured ? (null, envCreds) : NONE. `sameChannel` = nguồn trước có và `clientId` bằng nhau. Nếu `old != null` thì `retiredAt=now`, `retiredByUserId=adminId`, `saveAndFlush` (phải flush **trước** khi insert dòng mới vì partial unique index). Insert dòng mới (encrypt 3 khoá, last4, `webhookConfirmedAt=now`, `connectedByUserId=adminId`). Rồi:
     - `sameChannel`: bulk trỏ lại checkout (`oldId` hoặc `is null`) → id mới. Nếu `old != null` thì xoá khoá dòng cũ (null 3 cột + `keysErasedAt=now`).
     - khác kênh và có nguồn trước: load link `PENDING` của nguồn trước (`...SystemAccountId(old.id)` hoặc `...IsNull`), đặt `CANCELLED`, gom `orderCode`. Giữ khoá dòng cũ (để job xoá sau 7 ngày).
     - Audit `SYSTEM_PAYOS_CONNECTED`.
     - Bắt `DataIntegrityViolationException` (2 lần kết nối song song) → `ApiException.conflict("Cấu hình PayOS vừa được thay đổi, vui lòng tải lại trang")`.
  4. Sau commit: `cancelQuietly(oldCreds, orderCode, "EduScrib đổi tài khoản PayOS")` cho từng link đã gom.
  5. `return transactions.execute(tx -> status())`.
- `SystemPayosStatusResponse disconnect(Long adminId, String password)` — không `@Transactional`: kiểm tra mật khẩu; tx: `findLockedActive()` (không có → 404 `ApiException.notFound("kết nối PayOS")`), giải mã creds (có thể empty), retire, huỷ link `PENDING` của dòng (local), audit `SYSTEM_PAYOS_DISCONNECTED` (fallback = env configured ? ENVIRONMENT : NONE); sau commit huỷ best-effort ở PayOS nếu có creds; trả `status()`.
- `WebhookConfirmResponse confirmWebhook(Long adminId)` (chuyển từ `PayosWebhookService.confirmSystemWebhook`): `active()` empty → 400 "Chưa cấu hình PayOS hệ thống"; gọi gateway ngoài tx; nguồn DB thì lưu `webhookConfirmedAt`/`lastError` (cắt 500 ký tự) bằng `transactions.executeWithoutResult` + audit `PAYOS_WEBHOOK_CONFIRMED`. Message giữ như cũ ("Đã xác minh webhook PayOS hệ thống" / "Không xác minh được webhook: …").

**#14 `BillingAccountService`** (`@Service`; deps: `JdbcClient`, `AuditLogService`, `EduscribProperties`, `PasswordConfirmation`, `TransactionTemplate`).
- `public record ActiveBillingAccount(String bankBin, String bankShortName, String accountNumber, String accountHolderName, String source) {}`
- `@Transactional(readOnly=true) Optional<ActiveBillingAccount> active()`: dòng `subscription.billing_bank_accounts` → DATABASE; ngược lại `properties.billing() != null && configured()` → ENVIRONMENT; ngược lại empty.
- `@Transactional(readOnly=true) AdminBillingAccountResponse adminView()`: `pendingTransferRequests` = `select count(*) from subscription.subscription_payments where payment_status = 'PENDING'`.
- `AdminBillingAccountResponse save(Long adminId, BillingAccountUpdateRequest r)` — không `@Transactional`: kiểm tra mật khẩu → tx: đọc dòng cũ `for update`; upsert `insert … on conflict (singleton) do update set …, updated_by_user_id = ?` (`accountNumber` trim; `holder = r.accountHolderName().trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT)`; `bankShortName` trim); audit `BILLING_ACCOUNT_UPDATED` → trả `adminView()`.
- `AdminBillingAccountResponse reset(Long adminId, String password)` — kiểm tra mật khẩu → tx: dòng không có → 404 `ApiException.notFound("tài khoản nhận tiền")`; delete; audit `BILLING_ACCOUNT_RESET` → `adminView()`.

## 6. Frontend
- **Route + guard:** `/admin/payment-settings` nằm trong khối `/admin` (`RequireRole ADMIN` sẵn có). Menu: nhóm "Gói & doanh thu" → "Cài đặt thanh toán" (`Landmark`).
- **Trang** `pages/admin/AdminPaymentSettingsPage.jsx`: `PageHeader` → lưới 2 cột từ `xl` (mobile 1 cột) gồm `SystemPayosCard` và `BillingAccountCard`; mỗi card bọc `Reveal variant="app"`. Mô tả header: "Kết nối PayOS để giáo viên thanh toán gói tự động và đặt tài khoản nhận chuyển khoản VietQR. Cấu hình ở đây được ưu tiên hơn biến môi trường."
- **`SystemPayosCard`** (`Card` + `CardHeader` icon `Zap`, title "PayOS hệ thống", subtitle "Thanh toán gói & dung lượng tự kích hoạt"):
  - Badge trạng thái:
    - `NONE` → "Chưa cấu hình" (neutral).
    - `DATABASE` → "Đang hoạt động" (success) + chip "Cấu hình trong app".
    - `ENVIRONMENT` → "Đang hoạt động" (info) + chip "Biến môi trường".
    - `storedKeysUnreadable` → thêm cảnh báo warning "Khoá đã lưu không giải mã được (đổi JWT_SECRET) — nhập lại khoá".
  - Danh sách thông tin ngăn bằng đường kẻ mảnh (`divide-y divide-line`, không hộp lồng — theo sở thích của user): Client ID `••••{last4}`, API Key, Checksum Key, Kết nối lúc (`dateTime`), Xác minh webhook gần nhất, URL webhook (font mono, `break-all`) + nút "Sao chép" (`navigator.clipboard`), Lỗi gần nhất (text-danger), "Link thanh toán gói đang mở: N".
  - Nút:
    - "Xác minh lại webhook" (`useConfirmSystemPayosWebhook`, toast như `AdminPaymentsPage`).
    - "Kết nối PayOS" (khi `NONE`) / "Nhập khoá mới" → hiện form 3 ô (`Input`, `type="password"` cho 2 khoá, `autoComplete="off"`), form 1 cột, nút rộng toàn chiều trên mobile.
    - "Ngắt kết nối" (`danger-ghost`, chỉ khi `source === 'DATABASE'`).
  - Submit form → `PasswordConfirmDialog` tone primary, title "Xác nhận kết nối PayOS". Mô tả: "Hệ thống sẽ xác minh khoá với PayOS trước khi lưu." Nếu `openCheckouts > 0` thì thêm: "Nếu Client ID khác tài khoản hiện tại, {N} link thanh toán gói đang mở sẽ bị huỷ; giáo viên tạo lại link mới, tiền đã trả vào link cũ vẫn được ghi nhận."
  - Thành công → toast "Đã kết nối PayOS hệ thống", đóng dialog, ẩn form, reset form. Lỗi → `toast.error(errorMessage(e))`, dialog **giữ mở** (để sửa mật khẩu); lỗi xác minh PayOS → đóng dialog, giữ form.
  - "Ngắt kết nối" → `PasswordConfirmDialog` tone danger. Mô tả: "{N} link đang mở sẽ bị huỷ." + "Sau khi ngắt, hệ thống dùng khoá trong biến môi trường (••••{environmentClientIdLast4})" hoặc "thanh toán gói chỉ còn chuyển khoản VietQR".
- **`BillingAccountCard`** (icon `Landmark`, title "Tài khoản nhận tiền mua gói", subtitle "In mã VietQR trên yêu cầu thanh toán gói của giáo viên"):
  - Khối hiện tại (ô phụ `bg-[#f1f5f9] rounded-2xl` như thẻ ngân hàng của giáo viên): tên ngân hàng, STK cỡ lớn, chủ TK, chip nguồn ("Cấu hình trong app" / "Biến môi trường"), "Cập nhật lúc …". Nếu `NONE` → `EmptyState` nhỏ "Chưa có tài khoản nhận tiền — giáo viên chỉ thanh toán được qua PayOS (nếu đã bật)".
  - Form (react-hook-form, điền sẵn giá trị hiện tại): `Select` ngân hàng từ `BANKS` + lựa chọn cuối "Ngân hàng khác…". Chọn "khác" thì hiện 2 ô: Mã BIN (6 số, `inputMode="numeric"`) + Tên viết tắt. STK (`inputMode="numeric"`), Chủ TK (placeholder "CONG TY EDUSCRIB", tự viết hoa khi blur). Lỗi validate hiện cạnh ô.
  - **Xem trước QR:** `<img src={vietQrPreviewUrl({..., addInfo: 'ES XEMTRUOC'})} loading="lazy" className="max-w-full h-auto w-48">` cập nhật theo `useWatch` (chỉ khi URL khác null), chú thích "Mã QR mẫu, không kèm số tiền".
  - Nút "Lưu tài khoản" → `PasswordConfirmDialog` tone primary. Mô tả nêu tài khoản mới, và nếu `pendingTransferRequests > 0`: "{N} yêu cầu chuyển khoản đang chờ sẽ hiện mã QR của tài khoản mới; khoản đã chuyển vào tài khoản cũ vẫn xác nhận tay ở Thanh toán gói."
  - Nút "Dùng cấu hình môi trường" (`danger-ghost`, chỉ khi `source === 'DATABASE'`) → dialog danger. Mô tả: env có thì "quay về tài khoản trong biến môi trường", không có thì "giáo viên sẽ không thấy thông tin chuyển khoản".
- **Hook + query key + invalidate:** mục 5 #24. Mọi mutation dùng `useAdminMutation` → invalidate `['admin']`.
- **Loading/empty/error:** mỗi card bọc `QueryState`.
- **Mobile 390px:** không cuộn ngang (URL webhook `break-all`), nút ≥ 44px, ô nhập ≥ 16px, `ConfirmDialog` là bottom sheet (Modal sẵn có).
- **Stitch đối chiếu:** không có màn riêng → so với `design-refs/stitch/screenshots/74-admin-payments.png` và `76-admin-security.png` (bố cục card admin), và `40-settings.png` (thẻ ngân hàng/VietQR của giáo viên).
- **Screenshot cần chụp** (desktop 1440 + mobile 390), chạy trong `fe/`:
  - `node scripts/screenshot-app.mjs admin@eduscrib.local Admin@123 /admin/payment-settings` (dev: PayOS `NONE` hoặc env, ngân hàng nguồn env BIDV demo).
  - `'/admin/payment-settings@@Kết nối PayOS'` (form mở).
  - `'/admin/payment-settings@@Lưu tài khoản'` (dialog mật khẩu).
  - `/admin/payments` (nút mới).
  - Sau khi lưu tài khoản ngân hàng mới ở dev, chụp `gv.ha@eduscrib.local Teacher@123 /app/billing` để thấy tài khoản mới.
  - Kết nối PayOS thật cần URL public (ngrok) — không bắt buộc cho screenshot.

## 7. Test plan (cho tester)
File mới: `be/src/test/java/org/example/be/SystemPaymentSettingsTest.java` (extends `IntegrationTest`, `@MockitoBean PayosGateway gateway`). Admin token `bearer(adminId, UserRole.ADMIN)`, `adminId = select id from identity.users where role='ADMIN'`. Mật khẩu admin profile test: `Admin@12345`. Env test có PayOS `test-client`/`test-api-key`/`test-checksum-key` và **không** có billing. Chữ ký webhook: dùng lại helper ký của `PayosPaymentTest` (copy hàm `sign`/body builder hoặc tách ra nếu cần). Sửa thêm: `DatabaseSchemaTest` (coder đã đổi số bảng), `MaintenanceJobsTest` (thêm ca #14).

| # | Loại | Kịch bản | Kỳ vọng |
|---|---|---|---|
| 1 | Quyền | TEACHER và STUDENT gọi `GET/PUT /admin/payos/system-account`, `POST …/disconnect`, `GET/PUT /admin/billing-account`, `POST …/reset` | 403 tất cả; DB không đổi |
| 2 | Env dự phòng | Admin `GET /admin/payos/system-account` khi chưa có dòng DB | `source=ENVIRONMENT`, `configured=true`, `clientIdLast4="ient"`, `environmentConfigured=true`, `webhookUrl` chứa `/api/v1/public/payos/webhooks/system` |
| 3 | Kết nối | `PUT` khoá mới (`sys-client-7777`, `sys-api-key-8888`, `sys-checksum-9999`) + mật khẩu đúng | 200 `source=DATABASE`, last4 đúng; `gateway.confirmWebhook` được gọi với đúng creds mới + URL hệ thống; 1 dòng `retired_at is null`; cột `*_encrypted` không chứa plaintext |
| 4 | Khoá không lộ | Body response của GET/PUT/disconnect | Chuỗi JSON **không** chứa `sys-client-7777`, `sys-api-key-8888`, `sys-checksum-9999` (chỉ có last4) |
| 5 | Audit | Sau #3 | Có 1 dòng `audit_logs` `SYSTEM_PAYOS_CONNECTED`, `entity_table='system_payos_accounts'`, actor = admin; `old_values::text || new_values::text` không chứa khoá đầy đủ |
| 6 | Mật khẩu | `PUT` với mật khẩu sai | 400 "Mật khẩu không đúng"; `gateway.confirmWebhook` không được gọi; không có dòng mới; `failed_login_count` của admin +1 |
| 7 | Khoá tạm | Đặt `locked_until = now()+10 phút` cho admin rồi `PUT` | 423 |
| 8 | Xác minh lỗi | `confirmWebhook` ném `PayosException` | 400 chứa "Không xác minh được với PayOS"; không có dòng; GET vẫn `ENVIRONMENT` |
| 9 | DB ưu tiên env | Sau khi kết nối (#3), GV tạo yêu cầu gói → `POST /teacher/billing/requests/{id}/payos-checkout` | `createPaymentLink` nhận creds `clientId=sys-client-7777`; `payos_checkouts.system_account_id` = id dòng; `GET /teacher/billing` có `payosEnabled=true` |
| 10 | Webhook dùng khoá của checkout | Checkout tạo ở #9: webhook `/public/payos/webhooks/system` ký bằng `sys-checksum-9999` | Gói được kích hoạt (`CONFIRMED:PAYMENT_GATEWAY`). Ký bằng `test-checksum-key` → 400, không ghi tiền |
| 11 | Đổi kênh (khác clientId) | Checkout tạo bằng env (`system_account_id` null, PENDING) → admin kết nối DB `sys-client-7777` | Checkout `CANCELLED`; `cancelPaymentLink` gọi với creds `clientId=test-client`. Sau đó webhook cho checkout đó ký bằng `test-checksum-key` vẫn ghi tiền (gói kích hoạt). Audit `new_values.cancelledLinks = 1` |
| 12 | Cùng kênh | Kết nối DB `sys-client-7777` → tạo checkout → kết nối lại cùng clientId với checksum mới `sys-checksum-0000` | Checkout vẫn `PENDING`, `system_account_id` = id dòng mới; dòng cũ `keys_erased_at` not null; webhook ký `sys-checksum-0000` → ghi tiền |
| 13 | Ngắt kết nối | (a) `POST /disconnect` khi chưa có dòng DB → 404. (b) Có dòng + checkout PENDING → 200 `source=ENVIRONMENT`; dòng `retired_at` not null; checkout `CANCELLED`, `cancelPaymentLink` gọi với creds DB; audit `SYSTEM_PAYOS_DISCONNECTED`. (c) Sai mật khẩu → 400, dòng vẫn hoạt động | như mô tả |
| 14 | Xoá khoá cũ | Dòng retired từ 8 ngày trước (`update … set retired_at = now() - interval '8 days'`) + dòng đang hoạt động → `DataRetentionService.purgeExpired(Instant.now())` | Dòng retired: 3 cột `*_encrypted` null, `keys_erased_at` not null, map trả `system_payos_keys >= 1`; dòng hoạt động giữ nguyên. Dòng retired 1 ngày → giữ khoá |
| 15 | Khoá không giải mã được | Kết nối DB rồi `update finance.system_payos_accounts set client_id_encrypted = 'xxx'` | GET: `storedKeysUnreadable=true`, `source=ENVIRONMENT`, `lastError` = "Cần nhập lại khoá PayOS"; checkout gói mới dùng creds env |
| 16 | Xác minh lại webhook | Nguồn DB: `POST /admin/payos/confirm-webhook` thành công → `webhook_confirmed_at` cập nhật, `last_error` null; gateway ném lỗi → `confirmed=false`, `last_error` có nội dung, PayOS vẫn `configured=true` | như mô tả |
| 17 | `openCheckouts` | 1 checkout PENDING còn hạn + 1 hết hạn của nguồn hiệu lực | `openCheckouts = 1` |
| 18 | Ngân hàng — mặc định | Admin `GET /admin/billing-account` (env test trống) | `source=NONE`; `GET /teacher/billing` có `billingAccount = null` |
| 19 | Ngân hàng — lưu | `PUT {bankBin:"970436", bankShortName:"Vietcombank", accountNumber:"0123456789", accountHolderName:"  cong ty  eduscrib ", currentPassword}` | 200 `source=DATABASE`, holder `"CONG TY EDUSCRIB"`. GV `GET /teacher/billing` → `billingAccount.accountNumber="0123456789"`; yêu cầu PENDING có `qrUrl` chứa `970436-0123456789`. Audit `BILLING_ACCOUNT_UPDATED` có `accountNumberLast4="6789"`, **không** chứa `0123456789` |
| 20 | Ngân hàng — validate | BIN `"97043"`, STK `"12-34"`, thiếu mật khẩu | 400 với message tiếng Việt; không ghi |
| 21 | Ngân hàng — sai mật khẩu | `PUT` mật khẩu sai | 400, không có dòng, `failed_login_count` +1 |
| 22 | Ngân hàng — reset | `POST /reset` khi chưa có dòng → 404. Có dòng → 200 `source=NONE`, `GET /teacher/billing` `billingAccount=null`, audit `BILLING_ACCOUNT_RESET` | như mô tả |
| 23 | Ngân hàng — DB ưu tiên env | `@TestPropertySource` (lớp con lồng hoặc class riêng) đặt `eduscrib.billing.*` env → GET `ENVIRONMENT`; sau `PUT` → `DATABASE` và GV thấy tài khoản DB | như mô tả (có thể bỏ nếu tốn context Spring mới — ghi lý do) |
| 24 | `pendingTransferRequests` | 1 yêu cầu gói PENDING | `pendingTransferRequests = 1` |
| 25 | Hồi quy | Chạy `PayosPaymentTest`, `DatabaseSchemaTest`, `MaintenanceJobsTest`, `AdminToolsTest`, `PlanQuotaTest` | Pass (luồng env cũ không đổi; `onlyAdminConfirmsSystemWebhook` vẫn pass) |

FE: `npm run lint` + `npm run build` pass.

## 8. Cập nhật tài liệu
- `CLAUDE.md` §2: thêm dòng "Admin cấu hình PayOS hệ thống + tài khoản nhận tiền gói trong app (2026-10-16, V9): `/admin/payment-settings`, DB ưu tiên env, checkout gói nhớ tài khoản PayOS (`system_account_id`), nhập lại mật khẩu admin, khoá cũ xoá sau 7 ngày — test `SystemPaymentSettingsTest` + screenshot". Sửa dòng Schema: "84 bảng… migration tiếp theo **V10**".
- `.claude/rules/backend/architecture.md`:
  - Dòng `payment`: thêm `/admin/payos/system-account` + `SystemPayosAccountService`.
  - Dòng `subscription`: thêm `/admin/billing-account` + `BillingAccountService`.
  - `auth/` thêm `PasswordConfirmation` (`auth/service/`).
  - Job 03:30 `DataRetentionService` thêm "xoá khoá PayOS hệ thống đã thay".
  - Bẫy PayOS dòng 84: thay câu cuối bằng "checkout gói lưu `system_account_id`; webhook/đối soát/huỷ luôn lấy khoá qua `SystemPayosAccountService.credentialsForCheckout`, không đọc `properties.payos()` trực tiếp".
  - Bẫy mới: "Thao tác cần nhập lại mật khẩu: gọi `PasswordConfirmation.require` trước, ngoài transaction (method service không `@Transactional`), để bộ đếm sai được commit".
- `.claude/rules/backend/database.md`: schema `finance` thêm `system_payos_accounts`; `subscription` thêm `billing_bank_accounts`; "Migration tiếp theo **V10**".
- `.claude/rules/backend/config-and-dependencies.md` § Biến môi trường: `BILLING_*`, `PAYOS_*` là giá trị dự phòng.
- `.claude/rules/frontend/stack-and-structure.md`:
  - `lib/banks.js` vào danh sách `lib/`.
  - `admin/components/` thêm `SystemPayosCard`, `BillingAccountCard`, `PasswordConfirmDialog`.
  - Bảng route `/admin` thêm `payment-settings`.
- `docs/PROGRESS.md`:
  - §1 (lịch sử 2026-10-16).
  - §2 (Module Z/payment: admin cấu hình thanh toán).
  - §3 (V9: 2 bảng + cột `payos_checkouts.system_account_id`).
- `docs/TEST-CHECKLIST.md`:
  - §1 thêm URL `/admin/payment-settings`.
  - Mục admin thêm checklist màn mới: trạng thái nguồn, kết nối có mật khẩu, khoá sai → lỗi và không lưu, ngắt kết nối, ngân hàng + QR xem trước, `/app/billing` thấy tài khoản mới.
  - Dòng 603 bỏ "chưa cấu hình `PAYOS_*`" → "chưa cấu hình ở Cài đặt thanh toán hoặc env".
  - §18 "Chuẩn bị" ghi có thể nhập khoá hệ thống ở `/admin/payment-settings` thay env.
- `docs/README.md`:
  - Bảng env dòng 28 và 31: thêm "(dự phòng — cấu hình ở `/admin/payment-settings` được ưu tiên)".
  - Dòng 42: đăng ký webhook hệ thống tự động khi admin kết nối.
  - Dòng 46: đổi `JWT_SECRET` cũng làm mất khoá PayOS hệ thống đã nhập trong app (rơi về env).
  - § Quyết định đã chốt: thêm mục 2026-10-16 (DB ưu tiên env, nhập lại mật khẩu, xác minh trước khi lưu, checkout nhớ tài khoản).
- `docs/DEPLOY-KNOWLEDGE.md` dòng 102 và 116: thêm khoá PayOS hệ thống/tài khoản nhận tiền nhập trong app; sau reset DB admin nhập lại (hoặc giữ env).
- `docs/PROJECT-STRUCTURE.md`: thêm file mới (`SystemPayosAccountService`, `BillingAccountService`, `PasswordConfirmation`, `AdminPaymentSettingsPage`, `lib/banks.js`, 3 component admin) — **chỉ cập nhật nội dung**.

## 9. Rủi ro & câu hỏi mở
- **Xung đột với task đang làm dở:** `.claude/PLAN.md` và `fe/src/pages/teacher/settings/*`, `fe/src/app/router.jsx` đang có thay đổi chưa commit của task "tách trang Cài đặt giáo viên". Nên làm sau khi task đó xong (hoặc coder chỉ thêm đúng 1 dòng route + 1 dòng import, không đụng phần khác).
- Kết nối PayOS hệ thống cần webhook URL public, vì xác minh trước khi lưu. Dev/localhost không có ngrok thì không lưu được (báo lỗi rõ). Đây là chủ đích; ghi trong docs.
- Ngắt kết nối khi env có khoá thì rơi về env, không tắt hẳn được PayOS trong app. Muốn tắt hẳn → xoá env (ghi trong mô tả dialog + docs).
- Bulk `@Modifying` update `system_account_id` (cùng kênh): dùng `clearAutomatically` — không giữ tham chiếu entity checkout đã load trước đó trong cùng transaction.
- Link gói `PENDING` của kênh cũ vẫn có thể được trả trong lúc chờ PayOS huỷ (huỷ best-effort). Tiền vẫn được ghi vì khoá cũ còn giữ 7 ngày. Nếu admin đổi kênh vì tài khoản cũ bị lộ, tiền đó nằm ở tài khoản cũ — xử lý tay (giống quyết định #11c).
- `linkTtlHours` cấu hình > 6 ngày: cutoff xoá khoá = `max(7 ngày, TTL + 1 ngày)` đã xử lý.
- Không có câu hỏi mở cần user quyết. Các quyết định mặc định của Coordinator đều đã áp dụng; bổ sung 2 quyết định của architect: xác minh trước khi lưu (khác luồng giáo viên) và tính lần nhập sai mật khẩu vào bộ đếm khoá đăng nhập.
