# PLAN: Tích hợp PayOS — tự động ghi nhận thanh toán học phí (PayOS riêng của giáo viên) và mua/gia hạn gói (PayOS hệ thống)
Trạng thái: CODE XONG — chờ tester
Độ phức tạp: L — nhiều module (finance, subscription, portal, module mới `payment`), đụng tiền, webhook public, lưu secret, migration V9
Model đề xuất: coder=opus · tester=sonnet · reviewer=opus

> File này là bản riêng của plan PayOS (`.claude/PLAN.md` đã bị phiên khác dùng — **không sửa PLAN.md**). Bàn giao + payload mẫu: `.claude/HANDOFF-payos.md`. Đã cập nhật theo thay đổi coder (2026-10-12): idempotency theo số tiền (§2, §3, §5), `LinkInfo` chỉ còn tổng đã trả, bỏ retry mã 231, webhook bắt buộc `data.code == "00"`, test vector chữ ký tự tính (§7).

## 1. Mục tiêu & phạm vi
- Làm:
  - **Học phí**: giáo viên kết nối tài khoản PayOS riêng (client-id, api-key, checksum-key) ở `/app/settings`; khoá mã hoá AES-GCM at-rest, API chỉ trả 4 ký tự cuối. Khi lưu, BE gọi PayOS `confirm-webhook` để đăng ký URL webhook riêng của giáo viên.
  - Phiếu đã phát hành (ISSUED/PARTIALLY_PAID, còn nợ) → học viên bấm "Thanh toán qua PayOS" ở `/learn/tuition`; giáo viên lấy **link thanh toán công khai** `/pay/:token` để gửi cho người nhận phiếu (kể cả học viên "chỉ quản lý") → chuyển sang trang checkout PayOS.
  - Webhook PayOS (đã xác minh chữ ký) hoặc đối soát chủ động (GET payment-request khi người dùng quay lại) → tự ghi `TuitionPayment` (hình thức `PAYOS`) + phiếu thu qua đúng luồng `InvoiceService` (một phần / đã đóng, ưu đãi đóng sớm) + thông báo giáo viên & học viên + audit. Mỗi đồng tiền chỉ được tính **một lần** dù đến từ webhook, đối soát hay cả hai.
  - **Gói**: EduScrib dùng 1 tài khoản PayOS hệ thống (env `PAYOS_*`). Yêu cầu thanh toán gói đang PENDING → "Thanh toán qua PayOS" → webhook/đối soát → tự kích hoạt/gia hạn y như admin xác nhận (`payment_method = PAYMENT_GATEWAY`). Giữ nguyên luồng admin xác nhận tay; chưa cấu hình PayOS hệ thống → chỉ VietQR như cũ.
  - Trang kết quả `/payment/result?ref=…` (returnUrl + cancelUrl) — gọi BE đối soát, **không tin query PayOS gắn vào URL**.
  - Admin: nút "Xác minh webhook PayOS hệ thống"; danh sách thanh toán gói hiện hình thức "PayOS (tự động)".
- Không làm:
  - Không thêm dependency (không SDK `payos-java`, không thư viện QR FE) — HTTP bằng `RestClient` + HMAC JDK; FE chuyển hướng sang `checkoutUrl` của PayOS (trang PayOS tự hiện QR).
  - Không hoàn tiền tự động, không payout, không cổng VNPay/MoMo.
  - Không gắn tính năng PayOS vào gói (mọi gói dùng được — xem câu hỏi mở #1).
  - Không đổi PDF phiếu/phiếu thu (vẫn VietQR thủ công); không job định kỳ mới (link hết hạn xử lý khi đọc).
  - Không tự huỷ link PayOS khi giáo viên ghi nhận tay/huỷ phiếu (link hết hạn sau 24 h; nếu vẫn bị trả → `NEEDS_REVIEW`, báo giáo viên).

## 2. Quyết định thiết kế
- **Module mới `payment`** (schema `payment`) chứa hạ tầng cổng PayOS dùng chung cho finance + subscription — vì module ≈ schema và bảng checkout tham chiếu cả hai miền (đã loại: nhét vào `finance` — subscription phải phụ thuộc finance).
- **`PayosGateway` là interface + `HttpPayosGateway` (RestClient)** — giống `GoogleTokenVerifier`/`GoogleTokenInfoVerifier`, test dùng `@MockitoBean PayosGateway` (tiền lệ trong `AccountFeaturesTest`), không gọi mạng thật (đã loại: MockRestServiceServer — phải lộ RestClient.Builder, phức tạp hơn).
- **Body gửi/nhận PayOS là String + `JsonMapper` (Jackson 3, `tools.jackson`)**, không để RestClient tự convert; webhook đọc **raw body `String` → `JsonNode`** vì chữ ký phủ *mọi* field trong `data` (kể cả field ta không model).
- **Hai endpoint webhook**: `/public/payos/webhooks/system` (checksum key hệ thống, chỉ xử lý checkout `SUBSCRIPTION`) và `/public/payos/webhooks/teachers/{webhookToken}` (token 43 ký tự ngẫu nhiên → giáo viên → checksum key của họ, chỉ xử lý checkout `TUITION_INVOICE` **của chính giáo viên đó**). Giáo viên biết checksum key của mình nên chỉ giả mạo được tiền vào phiếu của chính họ, không đụng được gói/phiếu người khác.
- **Thứ tự xử lý webhook**: parse JSON (lỗi → 400) → (teacher) token không tồn tại → 404 → tra `orderCode` trong phạm vi → **không thấy → 200 `{"success":true}` không làm gì** (bao gồm payload test của PayOS khi confirm-webhook) → thấy → verify chữ ký; sai → **400**, log warn, không ghi gì → **bắt buộc `data.code == "00"`** (nằm trong phần được ký; thiếu/khác → 200 no-op) và `code` cấp ngoài nếu có cũng phải `"00"` (không được ký nên chỉ dùng để bỏ qua, không dùng để chấp nhận) → áp giao dịch. Lỗi hạ tầng (DB) → 500 để PayOS gửi lại.
- **Idempotency theo số tiền mỗi checkout** (thay cho chặn trùng theo reference/thời điểm):
  - Webhook = một lần chuyển khoản (`reference` ngân hàng); đối soát GET chỉ cho **tổng đã trả `amountPaid`** (không có chi tiết giao dịch). Hai nguồn có thể mô tả cùng một khoản tiền nên **không bao giờ cộng dồn hai nguồn**.
  - `payos_checkouts.webhook_amount_total` = tổng các webhook có `reference` khác nhau; `payos_checkouts.reconciled_amount_paid` = `amountPaid` lớn nhất thấy qua GET; **`amount_received` = max(webhook_amount_total, reconciled_amount_paid)**.
  - Mỗi lần nhận tin (webhook hoặc đối soát có `amountPaid` mới lớn hơn): tính `counted = max(...)`, `delta = counted − amount_received`; chỉ ghi phần chênh `delta` (`PayosCheckoutService.count`). `delta ≤ 0` → dòng `payos_transactions` outcome `ALREADY_COUNTED`, `applied_amount = 0`, không ghi tiền.
  - UNIQUE `(checkout_id, reference)` chỉ còn tác dụng chặn **webhook gửi lại** (cùng reference → bỏ qua, không tạo dòng). Dòng đối soát có reference `SYNC:<amountPaid>` (mỗi mức `amountPaid` một dòng).
  - Khoá dòng checkout `PESSIMISTIC_WRITE` trước khi đếm (webhook và đối soát chạy song song). Khoá dòng phiếu khi ghi thanh toán tự động.
- **Đối chiếu số tiền** (áp trên `delta`):
  - Học phí: `delta` ≤ số còn phải thu của phiếu → ghi `TuitionPayment` = `delta` (thiếu → `PARTIALLY_PAID`); `amount_received ≥ checkout.amount` → checkout `PAID`. Phiếu không còn mở (PAID/VOID) hoặc `delta` vượt số còn lại → **không ghi**, giao dịch + checkout `NEEDS_REVIEW`, thông báo giáo viên kiểm tra/hoàn tiền.
  - Gói: `amount_received` ≥ `subscription_payments.amount` và yêu cầu còn PENDING → kích hoạt (thừa → ghi `admin_note`). Thiếu → giữ PENDING, `admin_note` "PayOS: đã nhận X/Y", checkout `NEEDS_REVIEW`. Yêu cầu đã huỷ/từ chối/đã xác nhận → `NEEDS_REVIEW` + thông báo admin.
  - Tiền thật đã vào luôn được xử lý **kể cả khi checkout local đã CANCELLED/EXPIRED**.
- **Không ném `ApiException` trong đường áp giao dịch** (exception trong `@Transactional` lồng → rollback-only cả webhook): `InvoiceService.recordGatewayPayment` và `SubscriptionBillingService.confirmByGateway` trả kết quả (record/boolean) thay vì ném.
- **Lưu khoá**: dùng lại `auth/security/SecretCipher` (AES-GCM, khoá dẫn xuất từ `JWT_SECRET`) — đã có sẵn cho TOTP (đã loại: env khoá riêng). Giải mã lỗi → coi như chưa kết nối + `lastError` "Cần nhập lại khoá PayOS".
- **Kết nối giáo viên = 2 transaction + gọi HTTP ở giữa** (`TransactionTemplate`, method service **không** `@Transactional`): tx1 lưu khoá (commit) → gọi `confirm-webhook` (PayOS gọi ngược webhook ngay, phải thấy được dòng đã commit) → tx2 ghi `webhook_confirmed_at`/`last_error`. Khoá vẫn được lưu khi confirm lỗi; **PayOS chỉ bật cho học viên khi `webhook_confirmed_at IS NOT NULL`**.
- **Tạo link**: một `@Transactional` chứa cả gọi HTTP (timeout connect 5 s, read 10 s). `orderCode` lấy từ sequence `payment.payos_order_code_seq` (bắt đầu 1 000 000 001, duy nhất toàn hệ thống). **Không retry theo mã lỗi**: mọi `code` khác `"00"` (kể cả 231) → 400 "Không tạo được link PayOS: {desc}". **Dùng lại** link PENDING chưa hết hạn cùng số tiền (chống spam endpoint public); khác số tiền → huỷ link cũ (best-effort) rồi tạo mới. Hạn link `expiredAt = now + link-ttl-hours (24)`.
- **Số tiền link học phí** = `earlyPayableAmount` nếu > 0 (ưu đãi đóng sớm, `applyEarlyDiscount` sẽ tự xoá phần còn lại) ngược lại `remainingAmount` — đúng logic VietQR hiện có.
- **description ≤ 9 ký tự ASCII** (PayOS giới hạn 9 ký tự với tài khoản không liên kết qua PayOS — đã đối chiếu docs, xem HANDOFF): học phí `HP-2026-0001` → `HP260001`; vẫn > 9 → `ES` + `orderCode % 10_000_000`. Gói: dùng `transfer_reference` sẵn có (`ES` + 6 ký tự = 8).
- **Reference dự phòng** khi webhook không có `reference`: `{paymentLinkId|orderCode}:{transactionDateTime nguyên văn}:{amount}` — dùng **chuỗi `transactionDateTime` gốc** PayOS gửi (không qua parse) để ổn định giữa các lần gửi lại; cắt 100 ký tự.
- **returnUrl = cancelUrl = `{app-url}/payment/result?ref={checkout.public_token}`** (PayOS tự gắn `code,id,cancel,status,orderCode`; FE bỏ qua, chỉ dùng `ref` và `cancel` để hiển thị). Trang kết quả gọi `GET /public/payos/checkouts/{ref}` → BE đối soát bằng GET PayOS (tối đa 1 lần/10 s mỗi checkout qua `last_synced_at`).
- **Link công khai phiếu** `/pay/:token`: token `tuition_invoices.public_payment_token` sinh lười khi giáo viên bấm "Sao chép link thanh toán" (idempotent). Chỉ tạo được khi PayOS của giáo viên đã bật. Phiếu DRAFT/VOID → 404.
- **Huỷ link khi yêu cầu gói đóng tay**: `SubscriptionBillingService` phát `SubscriptionPaymentClosedEvent(paymentId)` trong `cancelRequest`, `reject`, `confirm` (admin); `PayosCheckoutService` nghe bằng **`@EventListener` đồng bộ** (cùng transaction → test được) → đánh dấu checkout PENDING `CANCELLED` + gọi PayOS cancel best-effort (bắt mọi exception).
- **Tránh vòng phụ thuộc bean**: `InvoiceService` chỉ dùng `TeacherPayosAccountRepository` để tính `payosEnabled`; `TeacherPayosAccountService` không phụ thuộc `PayosCheckoutService`.
- **Payment method học phí mới `PAYOS`** (enum + CHECK constraint); ghi tay với `PAYOS` → 400. `recorded_by_user_id` = teacherId, ghi chú "Tự động ghi nhận qua PayOS (mã đơn …)".
- **Tính năng theo gói**: không gắn — mọi gói dùng được (câu hỏi mở #1).

## 3. Database
`be/src/main/resources/db/migration/V9__payos_payments.sql` (nguồn sự thật: file đã code; DDL dưới đây khớp file)

```sql
CREATE SCHEMA payment;

-- 1. Teacher PayOS accounts (one per teacher)
CREATE TABLE payment.teacher_payos_accounts (
  id                      BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
  teacher_id              BIGINT       NOT NULL UNIQUE REFERENCES profile.teacher_profiles (user_id),
  client_id_encrypted     VARCHAR(500) NOT NULL,
  api_key_encrypted       VARCHAR(500) NOT NULL,
  checksum_key_encrypted  VARCHAR(500) NOT NULL,
  client_id_last4         VARCHAR(4)   NOT NULL,
  api_key_last4           VARCHAR(4)   NOT NULL,
  checksum_key_last4      VARCHAR(4)   NOT NULL,
  webhook_token           VARCHAR(64)  NOT NULL UNIQUE,
  webhook_confirmed_at    TIMESTAMPTZ,
  last_error              VARCHAR(500),
  created_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at              TIMESTAMPTZ  NOT NULL DEFAULT now()
);
-- + trigger common.set_updated_at()

-- 2. Payment links
CREATE SEQUENCE payment.payos_order_code_seq START WITH 1000000001;

CREATE TABLE payment.payos_checkouts (
  id                       BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
  order_code               BIGINT       NOT NULL UNIQUE,
  public_token             VARCHAR(64)  NOT NULL UNIQUE,
  purpose                  VARCHAR(20)  NOT NULL CHECK (purpose IN ('TUITION_INVOICE', 'SUBSCRIPTION')),
  teacher_id               BIGINT       NOT NULL REFERENCES profile.teacher_profiles (user_id),
  invoice_id               BIGINT,
  subscription_payment_id  BIGINT       REFERENCES subscription.subscription_payments (id),
  amount                   BIGINT       NOT NULL CHECK (amount > 0),
  -- Money counted for the link = greatest(webhook_amount_total, reconciled_amount_paid)
  amount_received          BIGINT       NOT NULL DEFAULT 0 CHECK (amount_received >= 0),
  webhook_amount_total     BIGINT       NOT NULL DEFAULT 0 CHECK (webhook_amount_total >= 0),   -- sum of distinct webhook transfers
  reconciled_amount_paid   BIGINT       NOT NULL DEFAULT 0 CHECK (reconciled_amount_paid >= 0), -- highest amountPaid from GET
  description              VARCHAR(25)  NOT NULL,
  payment_link_id          VARCHAR(64),
  checkout_url             VARCHAR(500),
  checkout_status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING'
                           CHECK (checkout_status IN ('PENDING', 'PAID', 'CANCELLED', 'EXPIRED', 'NEEDS_REVIEW')),
  expires_at               TIMESTAMPTZ  NOT NULL,
  paid_at                  TIMESTAMPTZ,
  last_synced_at           TIMESTAMPTZ,
  review_note              VARCHAR(500),
  created_by_user_id       BIGINT       REFERENCES identity.users (id),   -- NULL = created from the public /pay link
  created_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
  FOREIGN KEY (invoice_id, teacher_id) REFERENCES finance.tuition_invoices (id, teacher_id),
  CONSTRAINT ck_payos_checkouts_target CHECK (
    (purpose = 'TUITION_INVOICE' AND invoice_id IS NOT NULL AND subscription_payment_id IS NULL)
    OR (purpose = 'SUBSCRIPTION' AND subscription_payment_id IS NOT NULL AND invoice_id IS NULL))
);
CREATE INDEX ix_payos_checkouts_invoice ON payment.payos_checkouts (invoice_id, created_at DESC) WHERE invoice_id IS NOT NULL;
CREATE INDEX ix_payos_checkouts_subscription_payment ON payment.payos_checkouts (subscription_payment_id)
  WHERE subscription_payment_id IS NOT NULL;
CREATE INDEX ix_payos_checkouts_teacher_open ON payment.payos_checkouts (teacher_id) WHERE checkout_status = 'PENDING';
-- + trigger

-- 3. Money reported by PayOS, one row per notification (webhook transfer or reconciliation level)
CREATE TABLE payment.payos_transactions (
  id                   BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
  checkout_id          BIGINT       NOT NULL REFERENCES payment.payos_checkouts (id),
  reference            VARCHAR(100) NOT NULL,                                -- bank reference / 'SYNC:<amountPaid>'
  amount               BIGINT       NOT NULL CHECK (amount > 0),            -- transfer amount (webhook) / amountPaid (SYNC)
  applied_amount       BIGINT       NOT NULL DEFAULT 0 CHECK (applied_amount >= 0), -- money newly counted by this row
  transaction_at       TIMESTAMPTZ  NOT NULL,
  source               VARCHAR(10)  NOT NULL CHECK (source IN ('WEBHOOK', 'SYNC')),
  outcome              VARCHAR(20)  NOT NULL CHECK (outcome IN ('APPLIED', 'NEEDS_REVIEW', 'ALREADY_COUNTED')),
  tuition_payment_id   BIGINT       REFERENCES finance.tuition_payments (id),
  outcome_note         VARCHAR(500),
  created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
  CONSTRAINT uq_payos_transactions_reference UNIQUE (checkout_id, reference)   -- only stops a re-sent webhook
);
CREATE INDEX ix_payos_transactions_review ON payment.payos_transactions (checkout_id) WHERE outcome = 'NEEDS_REVIEW';
-- + trigger

-- 4a. Tuition payment method PAYOS: drop the inline V1 CHECK (name looked up in pg_constraint via DO block),
--     ADD CONSTRAINT ck_tuition_payments_method CHECK (payment_method IN ('BANK_TRANSFER','CASH','OTHER','PAYOS'))
-- 4b. ALTER TABLE finance.tuition_invoices ADD COLUMN public_payment_token VARCHAR(64);
--     CREATE UNIQUE INDEX ux_tuition_invoices_public_payment_token ... WHERE public_payment_token IS NOT NULL;
```
Mọi SQL thuần ghi rõ schema `payment.` (search_path DB không có `payment`).

## 4. API contract

### 4.1. Contract PayOS (đã đối chiếu docs chính thức — chi tiết + payload mẫu trong `.claude/HANDOFF-payos.md`)
- Base URL `https://api-merchant.payos.vn` (`eduscrib.payos.api-base-url`). Header `x-client-id`, `x-api-key`, `Content-Type: application/json`. Luôn kiểm `code == "00"`; khác → `PayosException(code, desc)`; 4xx/5xx/timeout → `PayosException("HTTP_<status>"|"NETWORK", …)`.
- **Tạo link** `POST /v2/payment-requests`: `orderCode`, `amount`, `description` (≤ 9), `cancelUrl`, `returnUrl`, `expiredAt` (unix giây), `signature` = HMAC-SHA256 hex thường trên `amount={amount}&cancelUrl={cancelUrl}&description={description}&orderCode={orderCode}&returnUrl={returnUrl}` (giá trị thô). Dùng `data.paymentLinkId`, `data.checkoutUrl`. Mọi code ≠ `"00"` → 400 "Không tạo được link PayOS: {desc}" (không retry).
- **Lấy thông tin** `GET /v2/payment-requests/{orderCode}` → chỉ dùng `status`, `amount`, `amountPaid` (`PayosGateway.LinkInfo(String status, long amount, long amountPaid)`; không đọc `transactions[]`).
- **Huỷ** `POST /v2/payment-requests/{orderCode}/cancel` body `{"cancellationReason": "..."}`.
- **Xác nhận webhook** `POST /confirm-webhook` body `{"webhookUrl": "..."}`.
- **Webhook** `{code, desc, success, data{orderCode, amount, description, accountNumber, reference, transactionDateTime, currency, paymentLinkId, code, desc, counterAccount*, virtualAccount*}, signature}`. Chữ ký: key của `data` sắp alphabet, `k=v` nối `&`, null/"null"/"undefined" → "", mảng/object → JSON key đã sắp xếp, không URI-encode, HMAC-SHA256 hex thường; so sánh hằng thời gian.
- `transactionDateTime` = `yyyy-MM-dd HH:mm:ss` giờ `Asia/Ho_Chi_Minh` (`PayosGateway.parseTransactionTime`, lỗi → now); chuỗi gốc giữ nguyên cho reference dự phòng.

### 4.2. Endpoint mới / đổi
| Method | Path (sau `/api/v1`) | Role | Request | Response | Lỗi |
|---|---|---|---|---|---|
| GET | `/teacher/payos` | TEACHER | — | `PayosAccountResponse` | — (chưa kết nối → `connected=false`) |
| PUT | `/teacher/payos` | TEACHER | `PayosConnectRequest` | `PayosAccountResponse` | 400 validation |
| POST | `/teacher/payos/verify` | TEACHER | — | `PayosAccountResponse` | 404 chưa kết nối |
| DELETE | `/teacher/payos` | TEACHER | — | 200 rỗng | 404 chưa kết nối |
| POST | `/teacher/invoices/{invoiceId}/payment-link` | TEACHER | — | `PaymentLinkResponse` | 404 phiếu không thuộc GV; 400 phiếu không mở / PayOS chưa bật |
| POST | `/student/invoices/{invoiceId}/payos-checkout` | STUDENT | — | `CheckoutResponse` | 404 không phải phiếu của mình/DRAFT/VOID; 400 GV chưa bật PayOS / hết nợ / lỗi PayOS |
| POST | `/teacher/billing/requests/{paymentId}/payos-checkout` | TEACHER | — | `CheckoutResponse` | 404 không thuộc GV/không PENDING; 400 hệ thống chưa cấu hình / lỗi PayOS |
| GET | `/public/invoice-payments/{token}` | public | — | `PublicInvoiceResponse` | 404 |
| POST | `/public/invoice-payments/{token}/payos-checkout` | public | — | `CheckoutResponse` | 404; 400 |
| GET | `/public/payos/checkouts/{ref}` | public | — | `CheckoutStatusResponse` (đối soát nếu PENDING/NEEDS_REVIEW, ≥ 10 s từ lần trước) | 404 |
| POST | `/public/payos/webhooks/system` | public (PayOS) | raw JSON | `{"success":true}` | 400 JSON hỏng / sai chữ ký đơn đã biết |
| POST | `/public/payos/webhooks/teachers/{webhookToken}` | public (PayOS) | raw JSON | `{"success":true}` | 404 token sai; 400 |
| POST | `/admin/payos/confirm-webhook` | ADMIN | — | `WebhookConfirmResponse` | 400 chưa cấu hình PayOS hệ thống |
| *đổi* POST | `/teacher/invoices/{id}/payments` | TEACHER | `paymentMethod=PAYOS` | — | 400 |
| *đổi* GET | `/teacher/invoices[/{id}]`, `/student/invoices` | — | — | `InvoiceResponse` + `payosEnabled` | — |
| *đổi* GET | `/teacher/billing` | TEACHER | — | `BillingResponse` + `payosEnabled` | — |
| *đổi* GET | `/teacher/billing`, `/admin/subscription-payments` | — | — | `PaymentRequestResponse` + `paymentMethod` | — |

Quyền: prefix role đã chặn ở `SecurityConfig` (không sửa). `/teacher/payos*` theo `currentUserId()`; payment-link qua `findByIdAndTeacherId` → 404; checkout học viên qua `requireStudent` + `InvoiceService.forStudent` → 404; checkout gói join `teacher_subscriptions.teacher_id` + PENDING → 404; public dùng token/ref 43 ký tự, response không có id nội bộ; webhook teacher chỉ checkout TUITION của đúng GV, webhook system chỉ SUBSCRIPTION — ngoài phạm vi = 200 no-op.

### 4.3. DTO
- `dto/payment/PayosDtos`: `PayosConnectRequest(@NotBlank @Size(max=100) clientId, @NotBlank @Size(max=200) apiKey, @NotBlank @Size(max=200) checksumKey)`; `PayosAccountResponse(boolean connected, boolean webhookConfirmed, String clientIdLast4, String apiKeyLast4, String checksumKeyLast4, String webhookUrl, Instant connectedAt, Instant webhookConfirmedAt, String lastError, List<PayosIssueResponse> issues)` (không bao giờ có khoá đầy đủ; tối đa 20 issue 60 ngày); `PayosIssueResponse(Long transactionId, Instant transactionAt, long amount, String reference, String invoiceNumber, String studentName, String note)`; `CheckoutResponse(String checkoutUrl, long amount, Instant expiresAt, String ref)`; `CheckoutStatusResponse(String ref, String purpose, String status, long amount, long amountReceived, String title, String returnPath, Instant paidAt)` (PENDING quá hạn chưa nhận tiền → EXPIRED; returnPath `/app/billing` | `/learn/tuition` | `/pay/{token}`); `PaymentLinkResponse(String url)`; `WebhookConfirmResponse(boolean confirmed, String webhookUrl, String message)`.
- `FinanceDtos`: `InvoiceResponse` + cuối `boolean payosEnabled`; `PublicInvoiceResponse(...)` (đủ field cho `InvoiceDocument`, không id, không payments, có `payosEnabled`); `GatewayPaymentResult(Long paymentId, String receiptNumber, String rejectReason)`.
- `SubscriptionDtos`: `BillingResponse` + cuối `boolean payosEnabled`; `PaymentRequestResponse` + cuối `String paymentMethod`.
- `EduscribProperties`: component cuối `Payos payos` = `(clientId, apiKey, checksumKey, apiBaseUrl, webhookBaseUrl, Integer linkTtlHours)` + `configured()`, `linkTtl()`; `payosConfigured()`.

## 5. Danh sách file (coder đã đụng)
Gốc BE `be/src/main/java/org/example/be/` (`…/`).

| # | File | Tạo/Sửa | Thay đổi |
|---|---|---|---|
| 1 | `be/src/main/resources/db/migration/V9__payos_payments.sql` | Tạo | §3 |
| 2 | `…/config/EduscribProperties.java` | Sửa | `Payos` |
| 3–5 | `application.yml`, `application-test.yml` (`test-client`/`test-api-key`/`test-checksum-key`, webhook base `http://localhost:8080`), `be/config/application.example.yml` | Sửa | khối `eduscrib.payos` (`PAYOS_CLIENT_ID`, `PAYOS_API_KEY`, `PAYOS_CHECKSUM_KEY`, `PAYOS_API_BASE_URL`, `PAYOS_WEBHOOK_BASE_URL` mặc định `APP_URL`, `link-ttl-hours: 24`) |
| 6–8 | `…/entity/payment/{TeacherPayosAccount,PayosCheckout,PayosTransaction}.java` | Tạo | `PayosCheckout` có `webhookAmountTotal`, `reconciledAmountPaid`, `amountReceived`; `PayosTransaction` có `appliedAmount`, `Outcome {APPLIED, NEEDS_REVIEW, ALREADY_COUNTED}`, `Source {WEBHOOK, SYNC}` |
| 9–11 | `…/repository/payment/{TeacherPayosAccount,PayosCheckout,PayosTransaction}Repository.java` | Tạo | lock `findWithLockByOrderCode/ById`, `nextOrderCode()`, `existsByCheckoutIdAndReference`, `findEnabledTeacherIds` |
| 12 | `…/service/payment/PayosGateway.java` | Tạo | `Credentials`, `CreateLinkCommand`, `CreatedLink(paymentLinkId, checkoutUrl)`, **`LinkInfo(status, amount, amountPaid)`** (không còn `LinkTransaction`), `parseTransactionTime` |
| 13 | `…/service/payment/HttpPayosGateway.java` | Tạo | RestClient, không retry |
| 14 | `…/service/payment/PayosSignature.java` | Tạo | `signCreateLink`, `dataString`, `signData`, `verify` |
| 15 | `…/service/payment/PayosException.java` | Tạo | |
| 16 | `…/service/payment/TeacherPayosAccountService.java` | Tạo | connect 2 tx, verify, disconnect, credentials, issues |
| 17 | `…/service/payment/PayosCheckoutService.java` | Tạo | tạo/dùng lại link, `status(ref)` + `reconcile` (SYNC:`amountPaid`), `applyWebhookTransfer`, **`count`** (max hai nguồn, ghi phần chênh), `applyTuition`, `applySubscription`, listener `SubscriptionPaymentClosedEvent` |
| 18 | `…/service/payment/PayosWebhookService.java` | Tạo | verify chữ ký, `data.code == "00"`, phạm vi theo endpoint, `confirmSystemWebhook` |
| 19 | `…/dto/payment/PayosDtos.java` | Tạo | §4.3 |
| 20–21 | `…/controller/payment/{PayosController,PayosWebhookController}.java` | Tạo | §4.2 |
| 22–24 | `entity/finance/TuitionPayment` (`PAYOS`), `entity/finance/TuitionInvoice` (`publicPaymentToken`), `repository/finance/TuitionInvoiceRepository` (token, lock) | Sửa | |
| 25 | `…/service/finance/InvoiceService.java` | Sửa | `recordGatewayPayment` (không ném), chặn PAYOS tay, `payosEnabled`, `paymentLink`, `forPaymentToken`, thông báo GV/HV, audit |
| 26–27 | `dto/finance/FinanceDtos`, `controller/finance/TeacherFinanceController` (`/invoices/{id}/payment-link`) | Sửa | |
| 28–30 | `service/subscription/SubscriptionBillingService` (`activate`, `confirmByGateway`, `pendingPaymentForTeacher`, `noteGatewayIssue`, event, `payosEnabled`, `payment_method`), `service/subscription/SubscriptionPaymentClosedEvent` (tạo), `dto/subscription/SubscriptionDtos` | Sửa/Tạo | |
| 31–32 | `be/src/test/java/org/example/be/{PayosSignatureTest,PayosPaymentTest}.java` | Tạo (tester) | §7 |
| 33–47 | FE: `lib/labels.js`, `lib/auditLabels.js`, `features/{teacher,student,admin}/api.js`, `features/common/paymentApi.js` (tạo), `features/teacher/components/PayosCard.jsx` (tạo), `pages/teacher/SettingsPage.jsx`, `features/teacher/components/InvoiceDetailModal.jsx`, `pages/student/StudentTuitionPage.jsx`, `pages/teacher/BillingPage.jsx`, `pages/admin/AdminPaymentsPage.jsx`, `pages/public/{InvoicePaymentPage,PaymentResultPage}.jsx` (tạo), `app/router.jsx` | Sửa/Tạo | §6 |
| 48 | Docs §8 | Sửa | |

Luồng `count` (file 17, checkout đã khoá):
1. Webhook: reference rỗng → reference dự phòng (§2); `existsByCheckoutIdAndReference` → return (webhook gửi lại). Ngược lại `webhook_amount_total += amount`, gọi `count`.
2. Đối soát: `info.amountPaid > reconciled_amount_paid` và chưa có dòng `SYNC:<amountPaid>` → `reconciled_amount_paid = amountPaid`, gọi `count` (reference `SYNC:<amountPaid>`, `transaction_at = now`). PayOS `CANCELLED/EXPIRED/FAILED` và `amount_received = 0` → đóng checkout local.
3. `count`: `counted = max(webhook_amount_total, reconciled_amount_paid)`, `delta = counted − amount_received`. `delta ≤ 0` → dòng `ALREADY_COUNTED`, `applied_amount = 0`. `delta > 0` → `amount_received = counted`, `applied_amount = delta`, TUITION → `recordGatewayPayment(delta)` → `APPLIED` (+`tuition_payment_id`; đủ → `PAID`) hoặc `NEEDS_REVIEW` + thông báo GV + audit; SUBSCRIPTION → đủ → `confirmByGateway` (`APPLIED`/`PAID` hoặc `NEEDS_REVIEW` + admin), thiếu → `NEEDS_REVIEW` + `noteGatewayIssue`.

## 6. Frontend
- Route public `/pay/:token` → `pages/public/InvoicePaymentPage.jsx`, `/payment/result` → `pages/public/PaymentResultPage.jsx`.
- Hook: teacher `usePayosAccount` (`['teacher','payos']`), `useConnectPayos`, `useVerifyPayos`, `useDisconnectPayos`, `useInvoicePaymentLink`, `usePlanPayosCheckout`; student `useInvoicePayosCheckout`; admin `useConfirmSystemPayosWebhook`; common `paymentApi.js`: `usePublicInvoice(token)`, `usePublicInvoiceCheckout(token)`, `useCheckoutStatus(ref)` (polling 3 s khi PENDING, tối đa 20 lần). Checkout thành công → `window.location.assign(checkoutUrl)`; lỗi `toast.error(errorMessage(e))`.
- `PayosCard` (sau "Tài khoản VietQR" ở `/app/settings`): badge Chưa kết nối / Chờ xác minh webhook / Đang hoạt động; form 3 khoá (password, `autoComplete="off"`); đã kết nối hiện `••••1234`, URL webhook + sao chép, `lastError` + "Xác minh lại", "Nhập khoá mới", "Ngắt kết nối"; danh sách `issues`.
- `InvoiceDetailModal`: "Sao chép link thanh toán" khi `payosEnabled`; form ghi tay dùng `MANUAL_PAYMENT_METHODS`; nhãn `PAYOS` = "PayOS".
- `StudentTuitionPage`: nút primary "Thanh toán qua PayOS" (thẻ phiếu + footer modal), giữ VietQR.
- `BillingPage` › `PendingRequest`: nút PayOS chính + "Hoặc chuyển khoản thủ công"; lịch sử hiện "PayOS (tự động)".
- `AdminPaymentsPage`: nhãn hình thức + nút "Xác minh webhook PayOS".
- Trang public: card `surface rounded-3xl` như `TakeTestPage`, `Reveal`, loading/empty/error; kết quả theo status PAID/PENDING(+cancel)/CANCELLED/EXPIRED/NEEDS_REVIEW, CTA `returnPath`.
- Mobile 390px không tràn ngang (URL `break-all`), nút full width, input ≥ 16px. Stitch: `40-settings`, `41-billing`, `22-student-tuition-mobile`, `67-student-tuition-laptop`, `74-admin-payments`.

## 7. Test plan (cho tester)
File mới: `be/src/test/java/org/example/be/PayosSignatureTest.java` (unit thuần) và `be/src/test/java/org/example/be/PayosPaymentTest.java` (kế thừa `IntegrationTest`, `@MockitoBean PayosGateway gateway`; khoá hệ thống từ `application-test.yml`; webhook tự ký bằng `PayosSignature.signData` với checksum key tương ứng; payload mẫu lấy từ `.claude/HANDOFF-payos.md`; phiếu ISSUED theo cách `BusinessRulesTest`/`ScreenFeaturesTest`; giá gói theo ca "mua gói" trong `AccountFeaturesTest`). Không gọi mạng thật, không thêm dependency.

**Test vector chữ ký**: chữ ký mẫu trên docs PayOS dùng checksum key không công bố → **không** so với chữ ký đó. Dùng payload mẫu (HANDOFF) + một checksum key test tự đặt, giá trị kỳ vọng tính độc lập bằng `javax.crypto.Mac` trong test (hoặc python khi viết test rồi hardcode hex).

| # | Loại | Kịch bản | Kỳ vọng |
|---|---|---|---|
| U1 | Unit | `signCreateLink(10000,"https://a/c","HP260001",1000000001,"https://a/r",key)` | = HMAC-SHA256 hex (tính độc lập) của `amount=10000&cancelUrl=https://a/c&description=HP260001&orderCode=1000000001&returnUrl=https://a/r` |
| U2 | Unit | `dataString` trên `data` payload mẫu HANDOFF (có field rỗng/null) | key sắp alphabet, null → "", số không có `.0`; `signData(data, testKey)` = HMAC tính độc lập |
| U3 | Unit | `verify` đúng / đổi `amount` / sai key / chữ ký null hoặc rỗng | true / false / false / false |
| U4 | Unit | mô tả học phí `HP-2026-0001` và số phiếu dài | `HP260001`; luôn ≤ 9 ký tự ASCII |
| 1 | Integration | GV A `PUT /teacher/payos` (confirmWebhook OK) | `connected`, `webhookConfirmed`, last4 đúng; response không chứa khoá đầy đủ; cột `*_encrypted` ≠ plaintext |
| 2 | Integration | `PUT` khi `confirmWebhook` ném `PayosException` | khoá vẫn lưu, `webhookConfirmed=false`, `lastError`; `GET /student/invoices` → `payosEnabled=false` |
| 3 | Isolation | GV B `GET /teacher/payos` | `connected=false` |
| 4 | Integration | Học viên `POST /student/invoices/{id}/payos-checkout` | `checkoutUrl`; gateway nhận creds GV A, amount = remaining/earlyPayable, description ≤ 9, returnUrl chứa `/payment/result?ref=`; gọi lần 2 → dùng lại (gateway gọi 1 lần) |
| 5 | Isolation | Học viên khác gọi checkout phiếu của A | 404 |
| 6 | Integration | GV chưa kết nối, học viên gọi checkout | 400 |
| 6b | Integration | `createPaymentLink` ném `PayosException("231", …)` | 400 "Không tạo được link PayOS: …"; gateway chỉ gọi 1 lần (không retry); không có checkout |
| 7 | Integration | Webhook teacher, ký đúng, amount = remaining | phiếu `PAID`; 1 `TuitionPayment` `PAYOS`, reference đúng, có phiếu thu; checkout `PAID`, `webhook_amount_total = amount_received = amount`; transaction `APPLIED`, `applied_amount = amount`; notification GV `PAYOS_PAYMENT_RECEIVED` + HV `PAYMENT_RECEIVED`; audit `PAYOS_PAYMENT_RECORDED` |
| 8 | Idempotent | Gửi lại đúng webhook #7 | 200; vẫn 1 payment, 1 transaction |
| 9 | Bảo mật | Đơn đã biết, sửa `amount` sau khi ký | 400; không payment |
| 10 | Isolation | GV B ký khoá B gửi tới token B với orderCode của A | 200 no-op |
| 11 | Isolation | Token A, ký khoá B, orderCode của A | 400 |
| 12 | Hai lần chuyển một phần | Webhook 1 (ref R1, 40% remaining) → webhook 2 (ref R2, phần còn lại) | sau 1: `PARTIALLY_PAID`, 1 payment; sau 2: `PAID`, 2 payment, tổng = remaining; `webhook_amount_total` = tổng; mỗi transaction `applied_amount` = số tiền của nó |
| 12b | Một phần + đối soát | Sau webhook R1 (40%), đối soát `new LinkInfo("PENDING"/"UNDERPAID", amount, 40%)` | dòng `SYNC:<40%>` `ALREADY_COUNTED`, không thêm payment; sau đó đối soát `LinkInfo("PAID", amount, amount)` → ghi đúng phần chênh 60%, phiếu `PAID`, tổng payment = amount |
| 13 | Số tiền lệch | GV ghi tay đủ phiếu, sau đó webhook | không thêm payment; transaction + checkout `NEEDS_REVIEW`; notification `PAYOS_PAYMENT_REVIEW`; `GET /teacher/payos` có 1 issue |
| 14 | Integration | Webhook ký đúng nhưng `data.code` = "01" (và ca thiếu `data.code`) | 200; không payment, không transaction |
| 15 | Integration | orderCode không tồn tại (payload test PayOS) tới token hợp lệ / system | 200 `{"success":true}` |
| 16 | Integration | Webhook tới token không tồn tại | 404 |
| 17 | Đối soát trước, webhook sau | `GET /public/payos/checkouts/{ref}` với mock `new LinkInfo("PAID", amount, amount)` → sau đó webhook ký đúng với **reference bất kỳ** cùng số tiền | sau GET: `status=PAID`, 1 payment, transaction `SYNC:<amount>` `APPLIED`; sau webhook: transaction `ALREADY_COUNTED` (`applied_amount = 0`), **không ghi tiền lần hai** (vẫn 1 payment) |
| 17b | Webhook trước, đối soát sau | Webhook đủ tiền → `GET /public/payos/checkouts/{ref}` (sau > 10 s hoặc đặt `last_synced_at` cũ) với `LinkInfo("PAID", amount, amount)` | vẫn 1 payment; dòng `SYNC:<amount>` `ALREADY_COUNTED`; `reconciled_amount_paid = amount_received = amount` |
| 18 | Không tin FE | `GET …/checkouts/{ref}?status=PAID&code=00` khi gateway trả `LinkInfo("PENDING", amount, 0)` | `status=PENDING`, không payment |
| 19 | Integration | `GET /public/payos/checkouts/{ref-sai}` | 404 |
| 20 | Link công khai | GV A `POST /teacher/invoices/{id}/payment-link` | URL `/pay/{token}`, gọi lại cùng URL; `GET /public/invoice-payments/{token}` không có `studentId`/`teacherId`/`id`; `POST …/payos-checkout` 200 |
| 21 | Isolation | GV B tạo payment-link cho phiếu A | 404 |
| 22 | Integration | Huỷ phiếu rồi `GET /public/invoice-payments/{token}` | 404 |
| 23 | Validation | Ghi tay `paymentMethod=PAYOS` | 400 |
| 24 | Gói | `POST /teacher/billing/requests/{id}/payos-checkout` | gateway nhận creds `test-client`, description = `transferReference`, amount = giá |
| 25 | Isolation | GV B checkout yêu cầu gói của A | 404 |
| 26 | Gói | Webhook system đủ tiền | gói ACTIVE, payment `CONFIRMED`, `PAYMENT_GATEWAY`, `reviewed_by_user_id` null, notification `SUBSCRIPTION_ACTIVATED`; gửi lại → `current_period_end` không đổi; đối soát `LinkInfo("PAID", amount, amount)` sau đó → `ALREADY_COUNTED`, không gia hạn lần hai |
| 27 | Bảo mật | Webhook system cho đơn gói ký bằng khoá GV | 400 |
| 28 | Isolation | orderCode gói gửi tới webhook teacher | 200 no-op |
| 29 | Số tiền lệch | Webhook system amount < giá | vẫn `PENDING`, `admin_note` chứa "PayOS"; checkout `NEEDS_REVIEW` |
| 30 | Integration | GV huỷ yêu cầu gói có checkout PENDING, `cancelPaymentLink` ném lỗi | huỷ vẫn thành công; checkout `CANCELLED`; cancel được gọi |
| 31 | Integration | `DELETE /teacher/payos` | `connected=false`; `payosEnabled=false`; webhook token cũ → 404 |
| 32 | Quyền | Teacher gọi `POST /admin/payos/confirm-webhook` | 403; admin (gateway OK) → `confirmed=true` |
| 33 | Tương thích | `GET /teacher/billing` có `payosEnabled=true`; `PaymentRequestResponse.paymentMethod` có giá trị | — |

Chạy: `./mvnw clean compile` → `./mvnw test -Dtest=PayosSignatureTest,PayosPaymentTest` → `./mvnw test` toàn bộ. FE: `npm run lint`, `npm run build`. Fail → `.claude/TEST_REPORT.md`.

## 8. Cập nhật tài liệu
- `CLAUDE.md` §2: PayOS (học phí + gói) vào "Đã có"; schema V1–V9 → tiếp theo **V10**; bỏ "cổng thanh toán tự động" khỏi "Chưa làm". §4: module `payment` (`PayosController`, `PayosWebhookController`); "Dùng lại": `PayosGateway`.
- `.claude/rules/backend/architecture.md`: dòng endpoint module `payment` + service; `/invoices/{id}/payment-link` vào finance; `EduscribProperties.payos`; event `SubscriptionPaymentClosedEvent` → `PayosCheckoutService`. Bẫy: commit trước khi gọi HTTP mà bên kia gọi ngược; không ném `ApiException` trong service lồng của webhook; **webhook và đối soát mô tả cùng tiền — đếm theo max hai nguồn, không cộng**.
- `.claude/rules/frontend/stack-and-structure.md`: route `/pay/:token`, `/payment/result`; `features/common/paymentApi.js`; `PayosCard`.
- `.claude/rules/backend/testing.md`: `PayosSignatureTest`, `PayosPaymentTest` (mock `PayosGateway`; test vector tự tính).
- `.claude/rules/product/roadmap.md`: cổng thanh toán tự động (PayOS) đã làm.
- `docs/PROGRESS.md` §1, §2, §3 (V9: schema `payment`, 3 bảng, cột `webhook_amount_total`, `reconciled_amount_paid`, `applied_amount`, `tuition_invoices.public_payment_token`, CHECK `PAYOS`), §6.
- `docs/TEST-CHECKLIST.md`: §1.1 thêm 2 URL; mục "Thanh toán PayOS" (ngrok cổng 5173, `APP_URL`/`PAYOS_WEBHOOK_BASE_URL`).
- `docs/README.md`: env `PAYOS_*`; Deploy: webhook hệ thống `{PAYOS_WEBHOOK_BASE_URL}/api/v1/public/payos/webhooks/system`; đổi `JWT_SECRET` ⇒ nhập lại khoá PayOS; "xoá 14 schema" → 15; quyết định 2026-10-12; câu hỏi mở #11.
- `docs/features.md` Module 6 + gói; `docs/PROJECT-STRUCTURE.md`: package/schema `payment`, trang public.

## 9. Rủi ro & câu hỏi mở
Rủi ro:
- GET payment-request không cung cấp chi tiết giao dịch tin cậy → đối soát chỉ biết tổng; phần chênh ghi thành một `TuitionPayment` với reference `SYNC:<amountPaid>` (không có mã ngân hàng). Webhook đến sau cho cùng tiền chỉ tạo dòng `ALREADY_COUNTED`, mã ngân hàng thật không được gắn lại vào payment.
- Nếu PayOS gửi webhook với số tiền và `amountPaid` GET không khớp nhau (VD phí, làm tròn) → max hai nguồn có thể tính thiếu/thừa; theo dõi `NEEDS_REVIEW`.
- `SecretCipher` dẫn xuất khoá từ `JWT_SECRET`: đổi secret → GV phải nhập lại khoá PayOS.
- Gọi HTTP PayOS trong transaction giữ kết nối DB tối đa ~15 s.
- Link cũ còn hạn (≤ 24 h) sau khi GV ghi tay/huỷ phiếu → `NEEDS_REVIEW`, GV tự hoàn tiền.
- Dev local không nhận webhook → test tay cần ngrok; test tự động dùng mock.
- `/pay/:token` hiện tên học viên cho ai có link (token 256-bit).
- Ngắt kết nối khi còn link mở → webhook token cũ 404, tiền không tự ghi nhận.

Câu hỏi mở (không chặn; ghi `docs/README.md` § Câu hỏi còn mở #11):
1. PayOS học phí có giới hạn theo gói không? Đề xuất: mọi gói; nếu cần → feature `PAYOS_TUITION` + `SubscriptionService.hasFeature`.
2. Hạn link 24 h (`link-ttl-hours`) có ổn không?
3. Thanh toán gói thiếu → giữ PENDING cho admin; thừa → kích hoạt + ghi chú; hoàn tiền thủ công.
