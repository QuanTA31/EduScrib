# Bàn giao: tích hợp PayOS (đang làm dở, cập nhật 2026-10-12)

Yêu cầu gốc của user: "tích hợp payos vào để tự động ghi nhận thanh toán, sử dụng các agent để xử lý". Độ phức tạp **L**, chạy theo pipeline multi-agent (`CLAUDE.md` §10).

## Quyết định user đã chốt (2026-10-12)
1. **Phạm vi: làm cả hai luồng.**
   - **Học phí (`finance`):** mỗi giáo viên kết nối tài khoản PayOS **riêng** ở `/app/settings`, tiền vào thẳng tài khoản giáo viên. Khi webhook báo thành công, hệ thống tự ghi nhận thanh toán + phiếu thu (dùng lại luồng "Ghi nhận thanh toán" sẵn có). Giáo viên chưa kết nối PayOS thì giữ VietQR thủ công như hiện nay.
   - **Mua/gia hạn gói (`subscription`):** dùng một tài khoản PayOS **của hệ thống** (cấu hình qua env). Khi webhook báo thành công, gói tự kích hoạt/gia hạn. Luồng admin xác nhận tay ở `/admin/payments` vẫn giữ làm dự phòng. Chưa cấu hình PayOS hệ thống thì dùng VietQR như cũ.
2. **Gọi PayOS bằng HTTP tự viết** (Spring `RestClient` + HMAC-SHA256 của JDK). **Không** thêm SDK `payos-java` hay dependency Maven/npm nào khác.

## Tiến độ pipeline
| Bước | Trạng thái |
|---|---|
| Baseline diff (`bash .claude/scripts/agent-diff.sh start`) | Đã chạy, baseline `931accaaa26f87e3ae4d85bbd0416b409d452bad`. Chạy lại `start` nếu cây làm việc đã đổi trước khi làm tiếp |
| Phase 1 · `architect` (opus) | **Xong.** Kế hoạch ở `.claude/PLAN.md` (trạng thái SẴN SÀNG) |
| Phase 2 · `coder` (opus) | **Xong (2026-10-12).** BE + FE + docs. Idempotency đổi sang tính theo số tiền mỗi checkout (`webhook_amount_total`, `reconciled_amount_paid`, `applied_amount`, outcome `ALREADY_COUNTED`). Plan PayOS đã chuyển sang **`.claude/PLAN-payos.md`**, vì `.claude/PLAN.md` đã bị phiên storage quota (V10) ghi đè. Phiên đó cũng sửa `SubscriptionDtos` / `SubscriptionBillingService`; phải giữ các field PayOS (`payosEnabled`, `paymentMethod`, `confirmByGateway`) |
| Phase 3 · `tester` (sonnet) | **Xong.** 103/103 pass (PayOS 36: `PayosSignatureTest` 5, `PayosPaymentTest` 31); FE lint + build sạch |
| Phase 4 · `reviewer` (opus) | **APPROVE ở vòng 2** (2026-10-12). Vòng 1 có 2 MAJOR race, đều đã sửa: khoá dòng yêu cầu gói và khoá phiếu. Sau vòng 2 coder chạy 53/53 test liên quan, pass. Còn 2 MINOR, chấp nhận và ghi vào bẫy trong `backend/architecture.md`: (1) deadlock hiếm do khoá ngược chiều; (2) đổi `clientId` thì đối soát link cũ luôn lỗi |

**Trạng thái: XONG, chờ user commit.** Việc tuỳ chọn, chưa làm:
- Sửa câu UX ở `PaymentResultPage`: link CANCELLED/EXPIRED mà đã nhận một phần tiền thì hiện "Đã ghi nhận X vào phiếu, phần còn lại thanh toán bằng link mới".
- Test tay end-to-end với PayOS thật. Cần URL public (ngrok) + khoá PayOS, xem `docs/TEST-CHECKLIST.md` § Thanh toán PayOS.
- Chưa chụp được nút PayOS ở `/learn/tuition` (demo không có phiếu nợ) và `/app/billing` (dev chưa cấu hình `PAYOS_*`).

Tóm tắt `PLAN.md`:
- **Module mới `payment`:** 3 entity, 3 repository, `PayosGateway` + `HttpPayosGateway`, `PayosSignature`, `TeacherPayosAccountService`, `PayosCheckoutService`, `PayosWebhookService`, `PayosDtos`, 2 controller.
- **Migration `V9__payos_payments.sql`:**
  - Thêm schema `payment` với 3 bảng: `teacher_payos_accounts` (khoá mã hoá), `payos_checkouts` (`order_code` lấy từ sequence), `payos_transactions`.
  - Thêm `PAYOS` vào CHECK của `tuition_payments.payment_method`.
  - Thêm cột `tuition_invoices.public_payment_token`.
- **Webhook:** 2 endpoint public, một cho hệ thống và một cho từng giáo viên theo `{webhookToken}`.
- **FE:** `PayosCard`, `/pay/:token`, `/payment/result`, `paymentApi.js`.
- Test dùng `@MockitoBean PayosGateway`.

## Đối chiếu contract PayOS với tài liệu chính thức (Coordinator làm 2026-10-12)
**Khớp với PLAN §4.1:**
- Base URL `https://api-merchant.payos.vn`.
- Endpoint: `POST /v2/payment-requests`, `GET /v2/payment-requests/{id}`, `POST /v2/payment-requests/{id}/cancel`, `POST /confirm-webhook`. Header `x-client-id`, `x-api-key`.
- `description` tối đa 9 ký tự với tài khoản không liên kết qua PayOS.
- Chữ ký khi tạo link: HMAC-SHA256 (hex) trên chuỗi `amount=..&cancelUrl=..&description=..&orderCode=..&returnUrl=..`. Mã `"00"` là thành công.
- Chữ ký webhook:
  - Chỉ lấy object `data`, sắp key theo alphabet.
  - Giá trị null, `"null"`, `"undefined"` hoặc rỗng đổi thành `""`. Mảng chuyển thành JSON, với key của object lồng bên trong đã sắp xếp.
  - Ghép thành `k=v&...`, **không** URI-encode, rồi tính HMAC-SHA256 ra hex thường.
- Payload mẫu chính thức dùng làm test vector:
  ```
  data = {orderCode:123, amount:3000, description:"VQRIO123", accountNumber:"12345678",
          reference:"TF230204212323", transactionDateTime:"2023-02-04 18:25:00", currency:"VND",
          paymentLinkId:"124c33293c43417ab7879e14c8d9eb18", code:"00", desc:"Thành công",
          counterAccountBankId:"", counterAccountBankName:"", counterAccountName:"",
          counterAccountNumber:"", virtualAccountName:"", virtualAccountNumber:""}
  ```
  Chữ ký mẫu trên docs (`412e915d...`) được tạo bằng checksum key không công bố, nên **không** dùng để kiểm thử được.

**Chưa xác minh được (coder phải xử lý an toàn):**
1. Docs không ghi mã lỗi số. Mã `231` ("orderCode đã tồn tại") chưa được xác nhận, nên **đừng dựa vào nó**. `orderCode` lấy từ sequence nên gần như không trùng. Mọi `code != "00"` khi tạo link → `PayosException` chung.
2. Docs không mô tả các trường của `transactions[]` trong response GET. Vì vậy đối soát ở `/payment/result` phải dựa vào `status`/`amountPaid`. Khoá chống ghi trùng phải tính theo checkout/số tiền đã ghi, **không chỉ theo `reference`**. Nếu không, webhook đến sau đối soát sẽ ghi tiền lần hai. Cần xem lại thiết kế `payos_transactions` (UNIQUE `(checkout_id, reference)`) trong plan.

Nguồn: https://payos.vn/docs/api/ · https://payos.vn/docs/tich-hop-webhook/kiem-tra-du-lieu-voi-signature/

## Câu hỏi mở (không chặn việc, code theo đề xuất; sẽ ghi vào `docs/README.md` § Câu hỏi còn mở #11)
1. Có giới hạn PayOS học phí theo gói không? Đề xuất: mọi gói đều dùng được (nếu cần giới hạn thì thêm feature code `PAYOS_TUITION`).
2. Link PayOS hết hạn sau 24 giờ có ổn không?
3. Thanh toán gói thiếu tiền thì giữ PENDING để admin xử lý tay. Thừa tiền thì vẫn kích hoạt và ghi chú.

## Làm tiếp từ đây
1. Kiểm tra BE compile được: `cd be && ./mvnw compile -q`. Phiên storage quota sửa song song có thể làm vỡ build. `clean` sẽ lỗi nếu BE đang chạy và khoá `target/`.
2. Giao `tester` (sonnet) theo §7 của `.claude/PLAN-payos.md`, **không** dùng `PLAN.md`. Test fail thì gửi report cho coder `aff5c75d591eb2867` qua SendMessage. Agent đó có thể đã hết hạn; khi đó spawn coder mới, đưa file này + `PLAN-payos.md`.
3. Giao `reviewer` (opus). Lưu ý: `agent-diff.sh diff` sẽ lẫn cả thay đổi của phiên storage quota. Reviewer chỉ xét file thuộc PayOS (PLAN-payos §5 + module `payment`).
4. Báo user: file đổi, migration V9, kết quả test, verdict.
5. Khi user đã commit: xoá `.claude/PLAN-payos.md`, `.claude/TEST_REPORT.md` và file này. Gỡ dòng trỏ tới file này trong `CLAUDE.md` §2, nếu còn.
