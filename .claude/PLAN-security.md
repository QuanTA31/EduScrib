# PLAN: Sửa lỗ hổng bảo mật sau đợt audit 2026-10-24
Trạng thái: CHỜ USER (gói D, F, O và các mục con J.3, M.2, H.5 chờ câu hỏi §5; các gói khác bắt đầu được ngay, xem "Thứ tự chạy")
Độ phức tạp: L. Đợt sửa này đụng auth, tenant, tiền, job định kỳ và nhiều module, nên chia thành 16 gói, mỗi gói chạy pipeline riêng (coder → tester → reviewer).
Model đề xuất: ghi theo từng gói ở §3.

Nguồn: 6 báo cáo trong `.claude/analysis/security/2026-10-24-*.md` (auth-session, tenant-authz, public-payments, input-files, config-privacy, test-run). Architect đã đối chiếu lại code ở mọi finding mức High/Medium (dòng code trích ở §2 cột "Xác minh").

Quy ước đường dẫn trong file này:
- `{BE}` = `be/src/main/java/org/example/be/`
- `{T}` = `be/src/test/java/org/example/be/`
- `{FE}` = `fe/src/`
- `{MIG}` = `be/src/main/resources/db/migration/`

**Điều kiện trước khi chạy (bắt buộc):** việc dở "admin cấu hình PayOS hệ thống" (V9, chưa commit, xem `.claude/HANDOFF-admin-payment-settings.md`) đang sửa chung các file `SecretCipher`, `PasswordConfirmation`, `AuthDtos`, `PayosCheckoutService`, `TeacherPayosAccountService`, `application*.yml`, `auditLabels.js`. Phải commit việc đó (hoặc ít nhất phần BE + V9) **trước** khi chạy `agent-diff.sh start` cho gói đầu tiên. Nếu không, diff reviewer sẽ lẫn hai task. Gói I, J phụ thuộc cứng vào việc này. Các gói còn lại chỉ cần baseline sạch.

**Migration:** số lớn nhất hiện có là `V9__system_payment_settings.sql`. Các gói cần migration lấy số theo thứ tự gói: D → V10, G → V11, N → V12, O → V13 (nếu cần). Gói nào chạy lệch thứ tự thì coder lấy số lớn nhất hiện có + 1 lúc làm và sửa lại số trong file này. Số ở đây chỉ là dự kiến.

---

## 1. Tóm tắt

**Sau khi gộp trùng: 55 finding + 1 mục nợ test.** Critical 0 · High 4 · Medium 18 · Low 28 · Info 5.
- Hạ mức: npm audit "critical" (dompurify qua jspdf) xuống Low. Lý do: code chỉ dùng `jsPDF.addImage`, không gọi `jsPDF.html()` (đường dùng DOMPurify).
- Nâng mức: PUB-03 (đóng bài) lên High, gộp với TEN-01. Lý do: kết hợp với cách tạo nhiều lượt bằng biến thể tên, học viên nào cũng lấy được điểm tối đa.

**Điểm mạnh đã xác nhận (không cần sửa):**
- **Thanh toán:**
  - Chữ ký HMAC PayOS dùng chuỗi chuẩn và so sánh constant-time. Mỗi checkout dùng đúng khoá của tài khoản đã tạo nó.
  - Số tiền tính ở server, client không gửi số tiền.
  - Chống ghi trùng nhờ khoá dòng + `UNIQUE(checkout_id, reference)`.
  - Webhook sai phạm vi trả 200 no-op trước khi kiểm chữ ký, nên không thành oracle.
- **Cô lập tenant:** khoảng 300 mapping đã rà. Không có IDOR đọc/ghi chéo tenant. Mọi ID trong path/body/list đều đi qua `ClassroomAccess` / `findByIdAndTeacherId…` / `requireRelation`.
- **Injection:** không có SQLi (mọi `JdbcClient` đều dùng tham số; chỗ nào nối chuỗi thì chuỗi là hằng). Không có SSRF (host cố định). Không có XXE hay deserialization nguy hiểm. Không có formula injection (Excel ghi ô kiểu STRING). Không có HTML injection trong email (dùng `HtmlUtils.htmlEscape`). FE không có `dangerouslySetInnerHTML`.
- **Secret:** không có secret thật trong git (cả working tree lẫn lịch sử).
- **Phiên đăng nhập:**
  - Access token chỉ nằm trong bộ nhớ FE.
  - Refresh token 256 bit, lưu dạng hash, xoay vòng, phát hiện dùng lại. Cookie `HttpOnly; SameSite=Strict; Path=/api/v1/auth`.
  - TOTP chống replay. Admin bắt buộc 2FA ở prod.
- **Deploy:** container BE chạy non-root, Postgres chỉ bind `127.0.0.1`, Docker image đặt `SPRING_PROFILES_ACTIVE=prod`.
- **Test:** test bảo mật hiện có pass 81/81, toàn suite pass 342/342.

**Top rủi ro (theo thứ tự cần sửa):**
1. **SEC-02 — XSS lưu trữ qua tài liệu SVG.** Tài liệu SVG mở bằng blob URL nên chạy cùng origin với app. Một giáo viên chiếm được phiên học viên, rồi đọc dữ liệu học viên đó học với giáo viên khác.
2. **SEC-01 — chiếm trước tài khoản.** Kẻ tấn công đăng ký trước bằng email của nạn nhân. Khi nạn nhân đăng nhập Google, hệ thống tự liên kết vào tài khoản đó mà mật khẩu và phiên của kẻ tấn công vẫn còn, nên hắn có thể đổi tài khoản nhận học phí.
3. **SEC-03 / SEC-04 / SEC-05 — bài làm bằng link:**
   - gõ trùng tên là chiếm được lượt đang làm dở của người khác;
   - sau khi đóng bài vẫn sửa và nộp được, trong lúc đáp án đã hiện;
   - biến thể Unicode của tên vượt được giới hạn lượt, rồi tự ghép vào bảng điểm.
4. **SEC-06 / SEC-07 — thiếu rate limit:**
   - một người khoá mã làm bài của cả lớp;
   - dò mật khẩu hàng loạt (password spraying), khoá tài khoản người khác kể cả admin;
   - spam form lead.
5. **SEC-08 — một secret dùng cho hai việc.** `SecretCipher` dùng chung JWT secret: lộ một secret là lộ cả hai, và không xoay được JWT secret mà không làm hỏng 2FA admin và khoá PayOS.
6. **SEC-11 — đổi tài khoản nhận tiền không cần xác nhận.** Giáo viên đổi khoá PayOS hoặc STK VietQR mà không phải nhập lại mật khẩu, cũng không có email cảnh báo.
7. **SEC-15 / SEC-16 / SEC-17 — cấu hình:**
   - POI thực tế chạy bản 5.2.5 (dính CVE-2025-31672);
   - profile mặc định là `dev` (fail-open);
   - SPA thiếu header bảo mật.

---

## 2. Bảng gộp

Mức độ là kết quả sau khi architect xác minh. Trạng thái là một trong: **Sửa** · **Chờ user** · **Ngoài code** · **Chấp nhận**.

| ID | ID gốc | Tiêu đề | Mức | Xác minh trong code | Gói | Trạng thái |
|---|---|---|---|---|---|---|
| SEC-01 | AUTH-01 | Google tự liên kết vào tài khoản có email chưa xác minh, giữ mật khẩu + phiên của người đăng ký trước | High | `GoogleAuthService.java:63-74`: không xoá `passwordHash`, không thu hồi phiên; `emailVerifiedAt` chỉ được đặt bởi Google/reset | E | Sửa (bản tối thiểu); xác minh email dài hạn: Chờ user Q3 |
| SEC-02 | INP-01, TEN-12, INP-10 (phần tài liệu) | SVG/HTML khai `image/*` được trả `inline`, FE mở blob cùng origin, tab không `noopener` | High | `MaterialController.isInline` lấy `image/*` từ header client; `lib/download.js:28-33` dùng `window.open('', '_blank')` | B | Sửa |
| SEC-03 | PUB-01, TEN-02 | Gõ trùng tên là chiếm lượt đang làm dở (xoay token, thấy và sửa đáp án) | High | `TestTakingService.startByLink:122-134` | D | Chờ user Q5 |
| SEC-04 | TEN-01, PUB-03 | Lưu và nộp đáp án được sau khi đóng hoặc xoá bài, trong lúc đáp án `AFTER_CLOSE` đã hiện | High | `requireInProgress` chỉ kiểm lượt + deadline; `setStatus(CLOSED)`/`deleteTest` không nộp các lượt dở; `answersVisible` trả true ngay khi CLOSED | C | Sửa |
| SEC-05 | PUB-02 | Biến thể NFC/NFD của tên vượt giới hạn lượt; bài tự ghép không tính vào giới hạn của học viên; chuyển điểm lấy cả bài tự ghép | Medium | Query `lower(taker_name)` không chuẩn hoá Unicode, trong khi `AttemptAutoMatcher` có chuẩn hoá NFC | C (chuẩn hoá + đếm lượt), D (chặn ghép khi chuyển điểm) | Sửa / Chờ user Q6 |
| SEC-06 | PUB-04, TEN-03 | Khoá mã làm bài tính theo link: 10 lần nhập sai chặn cả lớp | Medium | `passcodeFailures` key theo `linkId` | C | Sửa |
| SEC-07 | AUTH-03, PUB-05, PUB-06, TEN-08 | Không có rate limit theo IP: dò mật khẩu hàng loạt, đăng ký rác, spam lead, dò mã lớp, khoá tài khoản người khác | Medium | grep không thấy limiter nào ngoài `checkPasscode`; `submitLead` không có chống trùng | H | Sửa (H.5 chờ Q4) |
| SEC-08 | AUTH-04, PAY-02, CFG-04 | `SecretCipher` suy khoá từ JWT secret, không có phiên bản khoá, không có AAD | Medium | `SecretCipher.java:25-33` | I | Sửa |
| SEC-09 | AUTH-02 | Đổi mật khẩu không thu hồi phiên khác; nhập sai mật khẩu hiện tại không bị đếm | Medium | `AuthService.changePassword:292-306` | E | Sửa |
| SEC-10 | AUTH-05, TEN-06 | Giáo viên đặt lại mật khẩu học viên username dùng chung rồi đọc được dữ liệu ở giáo viên khác | Medium | `TeacherStudentService.resetStudentPassword:511-542`, không báo cho học viên | F | Chờ user Q1 |
| SEC-11 | PAY-01 | Đổi khoá PayOS / thêm STK / đặt STK mặc định không cần xác nhận lại, không có email cảnh báo | Medium | `TeacherPayosAccountService.connect`, `TeacherFinanceController:319-330` | J | Sửa (cách xác nhận cho tài khoản chỉ có Google: Q9) |
| SEC-12 | INP-02 | Ghi tệp lên đĩa trước khi commit DB nên rollback để lại tệp mồ côi, đầy đĩa mà không bị tính quota | Medium | `LocalDiskStorageService.store:43-60`; `content_type VARCHAR(150)` không được kiểm trước khi ghi | K | Sửa |
| SEC-13 | INP-03 | `extractedText` khi upload không giới hạn | Medium | `MaterialController.upload:91`, `MaterialService:197` | K | Sửa |
| SEC-14 | INP-04 | Template Excel không chặn zip bomb | Medium | `ExcelTemplateEngine.open:60-66` | K | Sửa |
| SEC-15 | INP-05, CFG-02, test-run (commons-compress 1.25.0) | `poi-ooxml` khai báo 2 lần, bản 5.2.5 thắng (CVE-2025-31672) | Medium | `be/pom.xml:119-122` (5.5.1) và `:157-160` (5.2.5) | A | Sửa |
| SEC-16 | AUTH-14, CFG-01 | Profile mặc định `dev` (secret công khai, admin demo, tắt 2FA); placeholder mẫu dài 38 ký tự vẫn qua kiểm tra ≥ 32 | Medium | `application.yml:5` `default: dev` | A | Sửa |
| SEC-17 | AUTH-10, CFG-03 | SPA thiếu HSTS, `X-Frame-Options`, CSP, `Permissions-Policy` | Medium | `fe/Caddyfile` chỉ có 2 header | A (header + CSP report-only), B (bật CSP thật) | Sửa |
| SEC-18 | TEN-04 | Lách `MAX_ACTIVE_STUDENTS` bằng quan hệ `PAUSED`, trong khi học viên vẫn học | Medium | `requireStudentSlot` chỉ đếm ACTIVE; `enroll` chỉ kiểm khi quan hệ `ENDED` | M | Sửa |
| SEC-19 | TEN-05 | `MAX_RECEIPTS_PER_MONTH`, `TEACHER_PUBLIC_PAGE`, `CUSTOM_GRADEBOOK` có trên bảng giá nhưng BE không chặn | Medium | grep: chỉ xuất hiện ở seed và `SubscriptionService:40` | M | Chờ user Q7 |
| SEC-20 | PRV-01 | Không có thông báo xử lý dữ liệu / chính sách quyền riêng tư | Medium | router không có trang chính sách | O | Chờ user Q10 |
| SEC-21 | PRV-02 | Ô đồng ý của phụ huynh tick sẵn, BE không bắt buộc | Medium | `StudentFormModal.jsx:39` `guardianConsentConfirmed: true` | O | Chờ user Q11 |
| SEC-22 | PRV-03 | Purge không xoá dữ liệu học viên của giáo viên đã xoá, lead, file, khoá PayOS | Medium | `AccountCleanupService.purgeDue:286-312` | O | Chờ user Q12 |
| SEC-23 | test-run §3 | npm audit: dompurify (critical), follow-redirects, vite, source-map-js, zod | Low (hạ mức) | đều có bản vá trong semver | A | Sửa |
| SEC-24 | AUTH-07, AUTH-13, TEN-09 | Access token dùng tiếp 15 phút sau khi khoá/xoá; feed iCal của tài khoản bị khoá vẫn chạy | Low | filter không đọc DB; `CalendarFeedService.ics:85` chỉ lọc `deletedAt` | G | Sửa |
| SEC-25 | AUTH-06 | Xoay refresh token không khoá dòng, không có thời gian ân hạn | Low | `AuthService.refresh` | G | Sửa |
| SEC-26 | AUTH-12 | Phiên refresh không có hạn tuyệt đối | Low | | G | Sửa |
| SEC-27 | AUTH-09 | Dò được tài khoản tồn tại qua timing và qua thứ tự trả 403/423 | Low | | H | Sửa |
| SEC-28 | AUTH-11 | Mật khẩu > 72 byte gây HTTP 500 | Low | | E | Sửa |
| SEC-29 | AUTH-08, CFG-14 (`ADMIN_RESET_PASSWORD`) | Mật khẩu reset từ env bị áp lại sau mỗi lần restart | Low | | E | Sửa |
| SEC-30 | CFG-05 | `ADMIN_INITIAL_PASSWORD` không qua `PasswordPolicy` | Low | | E | Sửa |
| SEC-31 | CFG-06 | Link reset mật khẩu nằm nguyên văn trong `email_deliveries.body_html` | Low | | E | Sửa |
| SEC-32 | TEN-07 | Hồ sơ học viên đã xoá mềm vẫn xem/sửa/ghi danh được | Low | | L | Sửa |
| SEC-33 | TEN-10, PRV-05 | Admin đăng nhập/sai/bị khoá và các thao tác đọc dữ liệu không có audit; audit không lưu IP | Low | | N | Sửa |
| SEC-34 | PUB-07 | Link `/pay/:token` không hết hạn, không thu hồi được, lộ STK sau khi phiếu đã đóng đủ | Low | | J | Sửa |
| SEC-35 | PAY-03 | Đối soát công khai gọi PayOS HTTP trong lúc giữ khoá dòng | Low | | J | Sửa |
| SEC-36 | PAY-04 | Huỷ được khoản thu PayOS đã nhận tiền thật | Low | | J | Chờ user Q8 |
| SEC-37 | INP-06 | Dòng phiếu học phí tràn `long`, nhận số lượng âm | Low | | L | Sửa |
| SEC-38 | INP-07 | `meetingUrl` không kiểm tra scheme | Low | | L | Sửa |
| SEC-39 | INP-08 | iCal không escape `\r` | Low | | L | Sửa |
| SEC-40 | INP-09 | List trong request body không có `@Size(max)`; thiếu `@Valid` ở share/publish | Low | | L | Sửa |
| SEC-41 | INP-10 (feedback, portfolio) | Loại ảnh chỉ kiểm theo header, không kiểm magic byte | Low | | K | Sửa |
| SEC-42 | CFG-07 | Backup không mã hoá, quyền tệp theo umask | Low | | A (script) + §4 | Sửa + Ngoài code |
| SEC-43 | CFG-08 | SMTP không bắt buộc STARTTLS | Low | | A | Sửa |
| SEC-44 | CFG-09 | CI: quyền `packages: write` lọt sang job deploy, `ssh-keyscan` tin host lần đầu, logout không chắc chạy | Low | | A + §4 | Sửa + Ngoài code |
| SEC-45 | CFG-10 | Log có PII (email người nhận, giá trị khoá khi vi phạm ràng buộc unique) | Low | | N | Sửa |
| SEC-46 | CFG-11 | Tesseract tải worker/WASM từ jsDelivr lúc chạy, không có SRI | Low | | B | Sửa |
| SEC-47 | CFG-12 | Không có access log; log Docker không giới hạn dung lượng | Low | | A | Sửa |
| SEC-48 | CFG-13 | `.gitignore`/`.dockerignore` không chặn `fe/.env*` | Low | | A | Sửa |
| SEC-49 | PRV-04 | Không có thời hạn lưu cho lead, tên người làm bài bằng link, ảnh góp ý | Low | | O | Chờ user Q12 |
| SEC-50 | PRV-06 | Chủ thể dữ liệu không tự tải được dữ liệu của mình | Low | | O | Chờ user Q12 |
| SEC-51 | AUTH-15 | TOTP so sánh không constant-time; đọc `settings` trước khi khoá dòng; recovery code SHA-256 không salt | Info | | E (2 ý đầu) | Sửa / Chấp nhận (recovery code) |
| SEC-52 | AUTH-16, CFG-14 | CORS localhost ở prod, log "generated security password", starter Redis không dùng, jjwt 0.11.5, image không pin digest | Info | | A (CORS, log), G (jjwt, tuỳ chọn), Q13 (Redis) | Sửa / Chấp nhận |
| SEC-53 | TEN-11 | Dò tên bạn cùng lớp qua quy tắc tên không trùng | Info | | — | Chấp nhận |
| SEC-54 | PAY-05 | Webhook học phí tin checksum key do chính giáo viên giữ | Info | | — | Chấp nhận (ghi tài liệu) |
| SEC-55 | PRV-07 | Chuyển dữ liệu ra nước ngoài, hồ sơ DPIA, quy trình báo vi phạm 72 giờ, Luật BVDLCN 2025 | Info | | §4 | Ngoài code |
| SEC-56 | TEN §4, test-run §2.3 | Khoảng 60 endpoint nhận ID chưa có test tenant-404 | Nợ test | code đã đúng | P | Sửa (chỉ viết test) |

---

## 3. Các gói sửa (theo thứ tự ưu tiên)

**Thứ tự chạy đề xuất:**

| Thời điểm | Gói |
|---|---|
| Chạy ngay | A → B → C → E → G → H (trừ H.5) → K → L → M.1 → N → P |
| Sau khi commit task admin PayOS | I → J (trừ J.3) |
| Sau khi user trả lời §5 | D (Q5, Q6), F (Q1), H.5 (Q4), J.3 (Q8), M.2 (Q7), O (Q10–Q12) |

**Quy tắc chung cho mọi gói:**
- Chạy pipeline theo `CLAUDE.md` §10. Coordinator copy mục của gói vào `.claude/PLAN.md` (hoặc trỏ coder tới mục này).
- Field mới trong request record: đặt cuối, kiểu bọc, null = giữ hành vi cũ, thêm constructor phụ với số tham số cũ (Jackson 3).
- Lỗi trả qua `ApiException` với message tiếng Việt.
- Gói đổi phiên bản dependency: tester phải chạy **toàn bộ** `./mvnw test` (và `npm run lint && npm run build` nếu đụng FE).
- Docs sau mỗi gói:
  - `CLAUDE.md` §2: thêm một dòng "Bảo mật · gói X".
  - `docs/PROGRESS.md` §1.
  - Thêm class mới → cập nhật bản đồ trong `.claude/rules/backend/architecture.md`.
  - Gặp bẫy mới → ghi vào rule đúng phạm vi.

---

### Gói A — Quick wins: cấu hình, header, phụ thuộc
- **Mục tiêu:** chuyển cấu hình sang fail-closed, vá thư viện, thêm header bảo mật cho SPA, siết deploy. Không đổi API.
- **Finding:** SEC-15, SEC-16, SEC-17 (phần header + CSP report-only), SEC-23, SEC-42 (script), SEC-43, SEC-44 (workflow), SEC-47, SEC-48, SEC-52 (CORS, log generated password).
- **Cỡ:** M. Nhiều file nhưng chỉ là cấu hình; có đổi phiên bản thư viện nên phải chạy toàn suite. coder=sonnet · tester=haiku · reviewer=sonnet.
- **Việc cần làm:**
  1. **POI (SEC-15):** xoá khối `poi-ooxml` 5.2.5 (`be/pom.xml:155-160`), giữ 5.5.1 (bản user đã duyệt). Chạy `./mvnw dependency:tree -Dincludes=org.apache.poi,org.apache.commons:commons-compress`. Nếu `commons-compress` vẫn < 1.26 thì pin `1.27.1` (hoặc bản mới nhất 1.x) trong `<dependencyManagement>`. Đây là nâng phiên bản dependency có sẵn, không phải dependency mới.
  2. **npm (SEC-23):** chạy `cd fe && npm audit fix` (không dùng `--force`); chỉ đổi `package-lock.json` và có thể `package.json` trong semver range. Chạy `npm audit` lại phải còn 0 critical/high.
  3. **Fail-closed (SEC-16):**
     - Bỏ `spring.profiles.default: dev` khỏi `be/src/main/resources/application.yml`.
     - Thêm `<configuration><profiles><profile>dev</profile></profiles></configuration>` vào `spring-boot-maven-plugin` trong `be/pom.xml`, để `./mvnw spring-boot:run` và `start-dev.bat` vẫn chạy dev như cũ.
     - Tạo `{BE}config/ProductionSafetyCheck.java` (`ApplicationRunner`, hoặc `@PostConstruct` chạy trước các runner khác). Ném `IllegalStateException` (app không khởi động) khi **không** có profile `dev`/`test` đang active và gặp một trong các trường hợp:
       - không có profile nào active;
       - `jwt-secret` chứa `dev-only`, `test-only`, `ĐIỀN_`, `change-me` hoặc ngắn hơn 32 byte;
       - `app-url` là https mà profile `dev` đang active.
     - Đổi placeholder trong `be/config/application.example.yml` thành `DOI_TOI` (< 32 ký tự, quên sửa thì app không khởi động).
  4. **Header SPA (SEC-17 phần 1):** khối `header` trong `fe/Caddyfile` thêm:
     - `Strict-Transport-Security "max-age=31536000; includeSubDomains"`
     - `X-Frame-Options DENY`
     - `Permissions-Policy "camera=(), microphone=(), geolocation=()"`
     - `-Server`
     - `Content-Security-Policy-Report-Only` với giá trị:
       ```
       default-src 'self'; script-src 'self' https://accounts.google.com https://cdn.jsdelivr.net; style-src 'self' 'unsafe-inline' https://fonts.googleapis.com https://accounts.google.com; font-src 'self' https://fonts.gstatic.com; img-src 'self' data: blob: https://img.vietqr.io https://*.googleusercontent.com; connect-src 'self' https://accounts.google.com https://cdn.jsdelivr.net; frame-src https://accounts.google.com; worker-src 'self' blob:; frame-ancestors 'none'; object-src 'none'; base-uri 'self'; form-action 'self'
       ```
     - CSP chạy ở chế độ report-only trước, gói B mới bật thật.
  5. **CORS (SEC-52):** `SecurityConfig.corsConfigurationSource` chỉ đăng ký khi profile `dev` đang active (`Environment.acceptsProfiles`). Ở prod, FE và API cùng origin qua Caddy nên không cần CORS.
  6. **Log "generated security password" (SEC-52):** exclude `UserDetailsServiceAutoConfiguration` (trong `@SpringBootApplication(exclude=…)` hoặc `spring.autoconfigure.exclude`).
  7. **SMTP (SEC-43):** `deploy/docker-compose.yml` thêm `SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED: "true"` và `SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_CHECKSERVERIDENTITY: "true"`.
  8. **Log (SEC-47):**
     - `deploy/docker-compose.yml` thêm `logging: {driver: json-file, options: {max-size: "20m", max-file: "5"}}` cho cả 3 service.
     - `fe/Caddyfile` thêm `log { output stdout; format filter { wrap json; fields { request>uri query delete } } }`.
     - Token trong path `/api/v1/public/**` vẫn lộ trong log. Nếu Caddy hỗ trợ thì dùng `replace` trên `request>uri` cho các prefix `/api/v1/public/attempts/`, `/public/calendar/`, `/public/invoice-payments/`, `/public/tests/`. Nếu không thì ghi vào §6 là chấp nhận.
  9. **.gitignore (SEC-48):**
     - `.gitignore` thêm `.env`, `.env.*`, `!.env.example`, `**/.env`.
     - `fe/.dockerignore` thêm `.env*`, `!.env.example`.
  10. **Backup (SEC-42 phần script):** `deploy/backup.sh` thêm `umask 077` ở đầu. Mã hoá + đẩy ra bucket: xem §4.
  11. **CI (SEC-44 phần code):** `.github/workflows/deploy.yml`:
      - Tách `permissions` theo job: job build `contents: read, packages: write`; job deploy `contents: read, packages: read`.
      - `docker logout` chạy trong `trap … EXIT` (hoặc nối bằng `;`), để luôn chạy kể cả khi lệnh trước lỗi.
      - Thay `ssh-keyscan` bằng secret `VM_KNOWN_HOSTS`. **Chỉ merge bước này sau khi đã tạo secret đó** (§4), nếu không deploy sẽ hỏng.
      - Pin action theo commit SHA (có comment ghi tag).
- **File (coder chỉ sửa các file này):**
  - `be/pom.xml`
  - `be/src/main/resources/application.yml`
  - `be/config/application.example.yml`
  - `{BE}config/ProductionSafetyCheck.java` (mới)
  - `{BE}auth/security/SecurityConfig.java`
  - `{BE}BeApplication.java` (hoặc `application.yml`, nếu exclude bằng cấu hình)
  - `fe/package-lock.json` (+ `fe/package.json` nếu npm sửa)
  - `fe/Caddyfile`
  - `fe/.dockerignore`
  - `.gitignore`
  - `deploy/docker-compose.yml`
  - `deploy/backup.sh`
  - `.github/workflows/deploy.yml`
  - Docs: `CLAUDE.md` §3 (dòng "profile mặc định `dev`" → "dev bật qua plugin Maven / start-dev.bat; IDE phải đặt `--spring.profiles.active=dev`"), `docs/README.md` § Chạy thử local, `docs/DEPLOY-GCP.md` (SMTP, known_hosts), `docs/TEST-CHECKLIST.md` (kiểm header bằng `curl -I`).
- **Migration / API / FE:** Không.
- **Rollout:**
  - VM vẫn dùng `SPRING_PROFILES_ACTIVE=prod` (đã có trong Dockerfile và compose).
  - Sau deploy, chạy `curl -I https://<domain>/` kiểm header, mở DevTools xem cảnh báo CSP report-only ở các màn: đăng nhập Google, OCR (`/app/materials` → quét), VietQR (`/learn/tuition`, `/pay/:token`), PayOS return. Ghi lại các vi phạm để gói B chỉnh.
  - Máy dev chạy bằng IDE phải thêm profile `dev`.
- **Test:**
  - `{T}ProductionSafetyCheckTest.java` (mới, unit, không cần DB):
    - `rejectsWhenNoProfileActive`
    - `rejectsDevPlaceholderSecretOutsideDev`
    - `rejectsExamplePlaceholderSecret`
    - `acceptsRandomSecretInProd`
    - `allowsDevSecretWhenDevProfileActive`
  - `{T}BeApplicationTests.java` thêm `poiVersionIsPatched`: `org.apache.poi.Version.getVersion()` ≥ 5.4.0.
  - Chạy **toàn bộ** `./mvnw test` (đổi phiên bản POI ảnh hưởng `ReportsAndMaterialsTest`, `ReportGradesTest`, `ReportPreviewTest`, `AssessmentTest` (.docx)).
  - `npm run lint && npm run build`.
- **Phụ thuộc:** không phụ thuộc gói nào. Gói B và I dùng `ProductionSafetyCheck`.

---

### Gói B — Chống XSS khi tải tệp + bật CSP
- **Mục tiêu:** không tệp do người dùng tải lên nào được chạy script trên origin của app.
- **Finding:** SEC-02, SEC-17 (bật CSP thật), SEC-46.
- **Cỡ:** M (BE material + util + FE + Caddy). coder=sonnet · tester=haiku · reviewer=opus (XSS, vượt tenant qua cổng học viên).
- **Việc cần làm:**
  1. Tạo `{BE}util/FileTypes.java`, hàm `sniff(byte[])` nhận diện bằng magic byte: PNG, JPEG, GIF, WEBP, PDF, ZIP/OOXML. Không nhận diện được thì trả `application/octet-stream`.
  2. `MaterialService.upload`: lưu `contentType` = kết quả sniff; nếu sniff ra ZIP/OOXML hoặc octet-stream thì giữ header client chỉ để hiển thị icon, cắt ≤ 150 ký tự và phải đúng dạng `type/subtype`. Nếu không, `application/octet-stream`.
  3. `MaterialController.isInline`: chỉ coi là inline khi nội dung **sniff lại lúc tải** thuộc whitelist `image/png|jpeg|gif|webp`, `application/pdf`, và trả `Content-Type` = kiểu đã sniff. Mọi kiểu khác (kể cả SVG, HTML, XML) trả `attachment` + `application/octet-stream`. Dữ liệu cũ không cần migration vì sniff lúc tải.
  4. `{BE}util/Downloads.java`: mọi response tệp thêm `X-Content-Type-Options: nosniff` và `Content-Security-Policy: default-src 'none'; img-src 'self' data:; style-src 'unsafe-inline'; sandbox`. Header này không cản xem PDF/ảnh inline, nhưng phải kiểm bằng screenshot.
  5. FE `{FE}lib/download.js`:
     - Chỉ mở tab khi `response.data.type` thuộc whitelist an toàn. Ngoài whitelist thì tải về như tệp.
     - Tạo lại blob bằng `new Blob([data], { type: safeType })`.
     - Ngay sau `window.open('', '_blank')` đặt `tab.opener = null`.
  6. FE `{FE}pages/student/StudentMaterialsPage.jsx:25` và `{FE}features/teacher/components/materials/MaterialModal.jsx:245`: thay `startsWith('image/')` bằng hàm whitelist dùng chung, export từ `lib/download.js` (`isPreviewable(contentType)`).
  7. **Tesseract tự host (SEC-46):** `{FE}lib/ocr.js` truyền `workerPath`, `corePath`, `langPath` trỏ tới `/ocr/...`. Thêm bước copy các tệp từ `node_modules/tesseract.js/dist`, `tesseract.js-core`, cùng traineddata `vie` + `eng` vào `fe/public/ocr/`. Cách copy: script npm `prebuild` bằng `node` thuần, không thêm dependency. Traineddata lấy từ đâu (gói npm có sẵn hay tải một lần rồi commit vào `public/ocr/`) thì coder kiểm tra `node_modules`. Nếu phải tải từ mạng thì ghi câu hỏi vào báo cáo và giữ CDN.
  8. **Bật CSP thật:** `fe/Caddyfile` đổi `Content-Security-Policy-Report-Only` → `Content-Security-Policy`, bỏ `https://cdn.jsdelivr.net` nếu bước 7 xong, chỉnh theo vi phạm đã ghi ở gói A.
- **File:**
  - `{BE}util/FileTypes.java` (mới)
  - `{BE}util/Downloads.java`
  - `{BE}controller/material/MaterialController.java`
  - `{BE}service/material/MaterialService.java`
  - `{FE}lib/download.js`
  - `{FE}pages/student/StudentMaterialsPage.jsx`
  - `{FE}features/teacher/components/materials/MaterialModal.jsx`
  - `{FE}lib/ocr.js`
  - `fe/package.json` (script `prebuild`)
  - `fe/scripts/copy-ocr-assets.mjs` (mới)
  - `fe/Caddyfile`
  - `.gitignore` (nếu `public/ocr/` sinh lúc build)
- **Migration:** Không. **API:** không đổi contract, chỉ đổi header response tệp.
- **FE:** chụp screenshot desktop + mobile:
  - `/learn/materials`: mở PDF, ảnh PNG; tệp SVG phải tải về chứ không mở tab.
  - `/app/materials`: xem trước, quét OCR.
  - Đăng nhập Google.
  - `/learn/tuition`, `/pay/:token`: VietQR hiển thị được khi CSP bật thật.
- **Rollout:** deploy rồi kiểm DevTools Console không có lỗi CSP ở các màn trên. Có lỗi thì tạm quay về report-only (sửa 1 dòng Caddyfile).
- **Test** (`{T}ReportsAndMaterialsTest.java`):
  - `svgMaterialIsServedAsAttachmentOctetStream`: upload `image/svg+xml`. Cả `/teacher/materials/{id}/file` và `/student/materials/{id}/file` phải trả `application/octet-stream`, `Content-Disposition: attachment`, có header CSP `sandbox` và `nosniff`.
  - `htmlDeclaredAsPngIsNotInline`
  - `realPngIsInlineWithSniffedType`
  - `pdfIsInline`
  - Unit `{T}FileTypesTest.java` (mới): mỗi magic byte + chuỗi rỗng/ngắn.
  - `npm run lint && npm run build`.
- **Phụ thuộc:** sau gói A (CSP report-only đã chạy một thời gian). Gói K dùng `FileTypes`.

---

### Gói C — Bài kiểm tra: khoá bài sau khi đóng, chuẩn hoá tên, khoá mã theo người nhập
- **Mục tiêu:** đóng hoặc xoá bài thì không ai sửa được bài nữa. Đáp án chỉ hiện khi không còn lượt nào đang làm. Mỗi tên chỉ có một bộ đếm lượt (bất kể biến thể Unicode). Một người không khoá được mã làm bài của cả lớp.
- **Finding:** SEC-04, SEC-05 (phần chuẩn hoá + đếm lượt), SEC-06.
- **Cỡ:** M (module assessment, không migration). coder=sonnet · tester=haiku · reviewer=sonnet.
- **Quyết định thiết kế:**
  - **Khoá mã theo cặp (link, IP):** 10 lần sai / 15 phút. Thêm ngưỡng tổng theo link **500** lần sai / 15 phút.
    - Khi chạm ngưỡng thì trả 429 **mà không so mã**. Báo cáo PUB-04 đề xuất "mã đúng vẫn qua khi chạm ngưỡng", nhưng đề xuất đó bị loại: nếu vẫn so mã thì kẻ tấn công nhìn 429 hay 200 là biết mã đúng, tức là vẫn có oracle.
    - Đánh đổi: học viên dùng chung NAT với kẻ phá (cùng wifi trường) vẫn bị chặn, nhưng phạm vi hẹp hơn hẳn so với chặn cả link.
  - **Bộ đếm in-memory dùng chung:** tạo `{BE}util/SlidingWindowLimiter.java` (`ConcurrentHashMap<String, Deque<Instant>>`, method `tryAcquire(key, max, window)` / `count`, dọn entry cũ định kỳ trong `@Scheduled` hoặc khi truy cập). Gói H dùng lại lớp này.
    - Đã loại phương án lưu bộ đếm trong DB: hiện chỉ có 1 instance, bộ đếm mất khi restart là chấp nhận được.
  - **Chuẩn hoá tên trước khi lưu và trước khi so:** dùng `AttemptAutoMatcher.normalizeName`: NFC, bỏ `\p{Cf}` (zero-width), gộp khoảng trắng, trim. Lưu `taker_name` đã chuẩn hoá (vẫn giữ hoa/thường để hiển thị). Repository so bằng `lower(normalize(taker_name, NFC)) = lower(:name)` (native query, PostgreSQL ≥ 13) để bắt cả dữ liệu cũ.
- **Việc cần làm:**
  1. `TestTakingService.requireInProgress(attempt, test)`: ngoài các kiểm tra hiện có, ném 409 "Bài kiểm tra đã đóng" khi gặp một trong:
     - `test.deletedAt != null`;
     - `testStatus != PUBLISHED`;
     - `closesAt != null && now - GRACE_SECONDS >= closesAt`.

     `saveAnswer` nạp `test` rồi truyền vào. `submit` vẫn chấm phần đã lưu, không ném lỗi.
  2. **Nộp các lượt dở khi đóng/xoá bài:** thêm `TestTakingService.finalizeAllInProgress(Test test)`:
     - khoá các lượt `IN_PROGRESS` của bài (`@Lock(PESSIMISTIC_WRITE)` query mới trong `TestAttemptRepository`), gọi `finalizeAttempt` cho từng lượt;
     - `TestService.setStatus` gọi hàm này khi chuyển sang `CLOSED`; `TestService.deleteTest` gọi trước khi xoá mềm;
     - nếu inject `TestTakingService` vào `TestService` tạo vòng phụ thuộc thì tách hàm sang bean mới `{BE}service/assessment/AttemptFinalizer.java`.
  3. `answersVisible(AFTER_CLOSE)`: chỉ true khi `testStatus == CLOSED`, hoặc `closesAt + GRACE_SECONDS <= now`. Job `submitExpired` đã nộp các lượt có deadline. Thêm điều kiện "không còn lượt `IN_PROGRESS` của bài" (truy vấn `exists`).
  4. `startByLink`: chuẩn hoá tên như trên. `countByTestAndName` đếm thêm các lượt link đã ghép vào học viên (`matched_student_id`) có cùng tên chuẩn hoá. `startForStudent`: giới hạn lượt đếm cả `student_id = ?` **và** `matched_student_id = ?` (theo mẫu query ở `architecture.md`).
  5. `checkPasscode(link, passcode, clientIp)`: dùng `SlidingWindowLimiter` với key `pass:<linkId>:<ip>` (10/15') và `pass:<linkId>` (500/15'). `TestTakingController.start` truyền `request.getRemoteAddr()` (forward headers đã bật). Xoá field `passcodeFailures`.
  6. **FE:** cảnh báo ở form bài kiểm tra giáo viên khi chọn "Hiện điểm và đáp án" cho bài có link: "Ai có link đều xem được đáp án ngay sau khi nộp". Mở rộng cảnh báo đã có từ gói 09, không đổi hành vi.
- **File:**
  - `{BE}service/assessment/TestTakingService.java`
  - `{BE}service/assessment/TestService.java`
  - `{BE}service/assessment/AttemptFinalizer.java` (mới, nếu cần tách)
  - `{BE}service/assessment/AttemptAutoMatcher.java` (cho `normalizeName` thành `public static` dùng chung)
  - `{BE}repository/assessment/TestAttemptRepository.java`
  - `{BE}controller/assessment/TestTakingController.java`
  - `{BE}util/SlidingWindowLimiter.java` (mới)
  - Form bài kiểm tra phía giáo viên ở FE: coder grep chuỗi cảnh báo của gói 09 ("Hiện điểm và đáp án") trong `{FE}features/teacher/components/tests/`.
- **Migration / API:** Không. Lỗi mới là 409 ở `PUT /public/attempts/{token}/answers` và `PUT /student/test-attempts/{id}/answers` (nếu có endpoint tương ứng).
- **Test** (`{T}AssessmentTest.java`):

  | Kịch bản | Kỳ vọng |
  |---|---|
  | `saveAnswerRejectedAfterManualClose` | 409 |
  | `saveAnswerRejectedAfterTestDeleted` | 409 hoặc 404 |
  | `saveAnswerRejectedAfterClosesAtPlusGrace` | chỉnh `closes_at` bằng JdbcClient, rồi 409 |
  | `closingTestSubmitsInProgressAttempts` | lượt dở chuyển `GRADED`/`SUBMITTED` |
  | `afterCloseAnswersHiddenWhileAttemptInProgress` | kết quả lượt A không có `correct` khi lượt B còn dở và `closesAt` vừa qua |
  | `nfdNameCountsTowardSameLimit` | `maxAttemptsPerTaker=1`: tên NFC rồi tên NFD → lần 2 trả 400 hết lượt |
  | `zeroWidthNameCountsTowardSameLimit` | tên chèn ký tự zero-width tính chung lượt với tên gốc |
  | `autoMatchedLinkAttemptsCountTowardStudentLimit` | |
  | `passcodeLockoutIsPerClient` | 10 lần sai từ IP 1.1.1.1 → IP 2.2.2.2 nhập đúng vẫn vào được (`.with(r -> { r.setRemoteAddr(...); return r; })`) |
  | `passcodeLockedClientGets429EvenWithRightCode` | 429 |
  | `existingResumeByNameStillWorks` | hồi quy cho tới khi gói D đổi hành vi |

- **Phụ thuộc:** không phụ thuộc gói nào. Gói D và H dựa trên gói này.

---

### Gói D — Bài kiểm tra: khoá tiếp tục lượt dở theo thiết bị + kiểm soát bài tự ghép (CHỜ USER Q5, Q6)
- **Mục tiêu:** chỉ thiết bị đã bắt đầu lượt (giữ `resumeKey`) mới tiếp tục được lượt dở. Thiết bị khác cần giáo viên bấm "Cho làm tiếp". Bài tự ghép theo tên không âm thầm vào bảng điểm (mức độ chặn theo Q6).
- **Finding:** SEC-03, SEC-05 (phần ghép/chuyển điểm).
- **Cỡ:** M (module assessment + migration + FE public + 1 endpoint mới). coder=sonnet · tester=haiku · reviewer=opus (bề mặt công khai, không cần đăng nhập).
- **Migration** `{MIG}V10__test_attempt_resume_key.sql`:
  ```sql
  -- Link attempts can be resumed only with the key handed to the browser that started them (hash only);
  -- NULL = released by the teacher (next start with the same name resumes and gets a new key) or a logged-in attempt.
  ALTER TABLE learning.test_attempts ADD COLUMN resume_key_hash CHAR(64);
  -- In-progress link attempts created before this change: lock them behind a random key (teacher can release)
  UPDATE learning.test_attempts
     SET resume_key_hash = encode(sha256((random()::text || id::text || clock_timestamp()::text)::bytea), 'hex')
   WHERE attempt_status = 'IN_PROGRESS' AND student_id IS NULL;
  ```
  Entity `TestAttempt` thêm field `resumeKeyHash`. Không thêm bảng (`DatabaseSchemaTest` giữ 84).
- **API:**

  | Method | Path | Role | Request | Response | Lỗi |
  |---|---|---|---|---|---|
  | POST | `/api/v1/public/tests/{linkToken}/start` | public (link + mã) | `StartByLinkRequest(passcode, takerName, String resumeKey /*mới, cuối, nullable*/)` | `AttemptSessionResponse` + `String resumeKey` (mới, cuối; chỉ có khi tạo lượt mới hoặc tiếp tục lượt đã được giáo viên mở) | 409 "Tên này đang có bài làm dở trên thiết bị khác. Nhờ thầy/cô bấm 'Cho làm tiếp' rồi thử lại." (không xoay token) |
  | POST | `/api/v1/teacher/test-attempts/{attemptId}/allow-resume` | TEACHER | — | `AttemptRowResponse` (hoặc DTO dòng bài làm đang dùng) | 404 khi bài làm không thuộc bài của giáo viên gọi; 400 khi lượt không phải lượt link `IN_PROGRESS` |

  Thêm constructor phụ cho `StartByLinkRequest` (2 tham số cũ) vì bẫy Jackson 3.
- **Logic `startByLink`:** tìm lượt dở cùng tên đã chuẩn hoá (gói C).
  - `resume_key_hash == sha256(request.resumeKey)`: tiếp tục, xoay token lượt, giữ key.
  - `resume_key_hash == null` (giáo viên đã mở): tiếp tục, sinh key mới (`SecureTokens.randomUrlToken()`), lưu hash, trả key.
  - Ngược lại: 409.

  Lượt mới: sinh key, lưu hash, trả key.
- **Q6:** mặc định đề xuất (chờ user):
  - modal chuyển điểm hiện "N bài tự ghép theo tên chưa xác nhận";
  - thêm tuỳ chọn "Bỏ qua bài tự ghép chưa xác nhận" (mặc định tắt);
  - `exportToGradebook` nhận cờ `skipUnconfirmedAutoMatches` (`Boolean`, cuối request, null = false);
  - danh sách bài làm đánh dấu học viên có nhiều bài hơn `maxAttemptsPerTaker`.

  Nếu user chọn phương án chặt hơn: mặc định bỏ qua `matched_by_user_id IS NULL`.
- **File:**
  - `{MIG}V10__test_attempt_resume_key.sql` (mới)
  - `{BE}entity/assessment/TestAttempt.java`
  - `{BE}dto/assessment/AssessmentDtos.java` (hoặc file DTO chứa `StartByLinkRequest`/`AttemptSessionResponse`/export request; coder grep)
  - `{BE}service/assessment/TestTakingService.java`
  - `{BE}service/assessment/TestService.java` (allow-resume, export)
  - `{BE}controller/assessment/TeacherAssessmentController.java`
  - `{FE}features/test-taking/api.js` (lưu và gửi `resumeKey` qua `localStorage`, key `eduscrib.resume.<linkToken>`; xoá khi nộp)
  - `{FE}pages/public/TakeTestPage.jsx` (thông báo 409)
  - `{FE}features/teacher/api.js` (`useAllowResume`, invalidate query danh sách bài làm)
  - `{FE}features/teacher/components/tests/AttemptModal.jsx` hoặc `{FE}pages/teacher/tests/TestDetailPage.jsx` (nút "Cho làm tiếp", cảnh báo nhiều bài)
  - Modal chuyển điểm (coder grep `export-to-gradebook` trong `{FE}features/teacher/`)
- **Test** (`{T}AssessmentTest.java`):
  - `linkResumeRequiresResumeKey`
  - `sameNameWithoutKeyGets409AndKeepsToken`: token cũ vẫn lưu được đáp án.
  - `teacherAllowResumeLetsNextStartResumeWithNewKey`
  - `allowResumeOfOtherTeachersAttemptIs404` (tenant)
  - `allowResumeOnSubmittedAttemptIs400`
  - `exportSkipsUnconfirmedAutoMatchWhenFlagSet`
  - Sửa test có sẵn ở `AssessmentTest:399` (tiếp tục lượt bằng tên) cho khớp hành vi mới.
  - `DatabaseSchemaTest` vẫn pass.
- **Phụ thuộc:** sau gói C. Chờ Q5, Q6. Screenshot `/test/:token` (409) và màn bài làm của giáo viên.

---

### Gói E — Tài khoản: chiếm trước qua Google, đổi mật khẩu, chính sách mật khẩu
- **Mục tiêu:** đóng lỗ chiếm trước tài khoản. Đổi mật khẩu phải đá được kẻ xâm nhập ra. Lỗi 500 do mật khẩu dài thành 400. Vá các điểm nhỏ của admin bootstrap và outbox.
- **Finding:** SEC-01, SEC-09, SEC-28, SEC-29, SEC-30, SEC-31, SEC-51 (2 ý đầu).
- **Cỡ:** L (auth). coder=opus · tester=sonnet · reviewer=opus.
- **Việc cần làm:**
  1. **SEC-01:** `GoogleAuthService.signIn`, nhánh `sameEmail` khi `user.getEmailVerifiedAt() == null`:
     - `setPasswordHash(null)`, `setMustChangePassword(false)`;
     - `authService.revokeAllSessions(userId)` **trước** `signIn`;
     - `PasswordResetTokenRepository.invalidateAll(userId)`;
     - audit `GOOGLE_LINK_RESET_CREDENTIALS`;
     - `EmailService.queue` gửi tới chính email Google, nội dung: "Tài khoản EduScrib đã liên kết Google. Mật khẩu đặt trước đó đã bị tắt vì email chưa được xác minh. Dùng 'Quên mật khẩu' nếu muốn đăng nhập bằng mật khẩu."

     Khi `emailVerifiedAt != null`: giữ hành vi cũ. Xác minh email lúc đăng ký: Q3 (gói riêng sau này).
  2. **SEC-09:**
     - `AuthController.changePassword` nhận `@CookieValue(REFRESH_COOKIE, required=false)`, `User-Agent`, `HttpServletResponse` và trả `AuthResponse` qua `withCookie`. Trước khi gọi service: nếu `authService.requiresCurrentPassword(userId)` (tức `!mustChangePassword`) thì gọi `passwordConfirmation.require(userId, request.currentPassword())` (ngoài transaction, sai thì đếm vào bộ đếm khoá).
     - `AuthService.changePassword` trả `AuthResult`: đặt hash, `revokeAllSessions` (gói G sẽ tăng `session_version` ở đây), `invalidateAll` token reset, `issueTokens(user, ua, null)`, gửi email "Mật khẩu vừa được đổi" khi có email.
     - FE `{FE}features/auth/api.js` `useChangePassword`: `.then((r) => startSession(r.data))` thay cho `refreshSession()`.
  3. **SEC-28:** `PasswordPolicy.validate`: nếu `password.getBytes(UTF_8).length > 72` thì 400 "Mật khẩu quá dài (tối đa 72 byte, khoảng 24–70 ký tự tuỳ dấu)".
  4. **SEC-29:** `AdminBootstrap.resetAdminPassword`:
     - tính `fingerprint = HMAC-SHA256(jwtSecret, raw)` (hex);
     - trước khi reset, kiểm `platform.audit_logs` đã có `PASSWORD_RESET_BY_SERVER` với `new_values->>'fingerprint'` bằng giá trị này chưa;
     - có rồi thì bỏ qua và `log.warn("ADMIN_RESET_PASSWORD đã được áp dụng; hãy xoá biến khỏi .env")`;
     - chưa có thì ghi fingerprint vào `new_values`.
  5. **SEC-30:** `AdminBootstrap.run` gọi `PasswordPolicy.validate(initialPassword)` trước khi tạo admin. Không đạt: ở prod ném lỗi khởi động, ở dev chỉ log lỗi (`Admin@123` phải qua được policy; coder kiểm danh sách chặn).
  6. **SEC-31:** `EmailService`:
     - sau khi gửi thành công, hoặc khi chuyển `FAILED` lần cuối, với template đặt lại mật khẩu (coder grep tên template trong `PasswordResetService`) thì đặt `body_html` = bản đã thay URL `/reset-password?token=…` bằng `[đã ẩn]`;
     - bật theo cờ mới `eduscrib.mail.redact-sensitive-bodies` (mặc định `true`; `application-dev.yml` = `false` để dev vẫn lấy link từ DB);
     - thêm field vào `EduscribProperties`.
  7. **SEC-51:** `Totp.verify` so sánh bằng `MessageDigest.isEqual`. `TwoFactorService.completeLogin` nạp `settings` **sau** `findLockedById`.
- **File:**
  - `{BE}auth/service/GoogleAuthService.java`
  - `{BE}auth/service/AuthService.java`
  - `{BE}auth/controller/AuthController.java`
  - `{BE}auth/service/PasswordPolicy.java`
  - `{BE}auth/service/PasswordResetService.java` (nếu cần public `invalidateAll`)
  - `{BE}auth/service/TwoFactorService.java`
  - `{BE}auth/security/Totp.java`
  - `{BE}service/administration/AdminBootstrap.java`
  - `{BE}service/notification/EmailService.java`
  - `{BE}config/EduscribProperties.java`
  - `be/src/main/resources/application.yml`, `application-dev.yml`
  - `{FE}features/auth/api.js`
  - `{FE}pages/auth/ChangePasswordPage.jsx`, `{FE}pages/teacher/settings/AccountSettingsPage.jsx` (chỉ khi phải sửa theo response mới)
  - `{FE}lib/auditLabels.js` (nhãn `GOOGLE_LINK_RESET_CREDENTIALS`)
- **Migration:** Không. **API:** `POST /api/v1/auth/change-password` trả `AuthResponse` + `Set-Cookie` (trước đây trả 200 rỗng). Lỗi: 400 sai mật khẩu, 423 đang khoá.
- **Test:**

  | File | Kịch bản |
  |---|---|
  | `{T}AccountFeaturesTest.java` | `googleLinkToUnverifiedEmailAccountDropsPasswordAndRevokesSessions`: đăng ký giáo viên bằng email, giữ cookie, mock `GoogleTokenVerifier` trả cùng email → đăng nhập mật khẩu cũ 401, refresh cookie cũ 401, có email outbox |
  | | `googleLinkToVerifiedEmailAccountKeepsPassword` |
  | | `changePasswordRevokesOtherRefreshTokensAndReturnsNewSession` |
  | | `wrongCurrentPasswordCountsTowardLockout`: sai 5 lần → 423 |
  | | `forcedChangeNeedsNoCurrentPassword` (hồi quy) |
  | | `passwordLongerThan72BytesIsRejectedWith400` (đăng ký, reset, đổi) |
  | | `serverResetIsNotReappliedAfterAdminChangesPassword` |
  | | `passwordResetEmailBodyIsRedactedAfterSend` |
  | `{T}AdminSecurityTest.java` | `weakInitialAdminPasswordIsRejected` (test service trực tiếp, không khởi động lại context) |

- **Phụ thuộc:** dùng `PasswordConfirmation` và `AuthDtos` của task admin PayOS: commit task đó trước, hoặc coder đọc bản trong working tree. Gói G nối tiếp (tăng `session_version`).

---

### Gói F — Đặt lại mật khẩu học viên username dùng chung (CHỜ USER Q1)
- **Mục tiêu:** giáo viên không âm thầm chiếm được tài khoản học viên đang học cả giáo viên khác.
- **Finding:** SEC-10.
- **Cỡ:** S theo phương án (a), M theo phương án (b). coder=sonnet · tester=haiku · reviewer=sonnet.
- **Việc cần làm theo đề xuất Q1 (b) + một phần (a):**
  - `resetStudentPassword`:
    - thông báo in-app cho học viên qua `NotificationService.notify(studentUserId, "PASSWORD_RESET_BY_TEACHER", "Thầy/cô <tên> vừa đặt lại mật khẩu của bạn", …)`;
    - audit ghi thêm `new_values = {teacherId}`;
    - nếu học viên đang ACTIVE ở > 1 giáo viên: vẫn cho đặt lại, nhưng gửi thêm thông báo in-app cho **các giáo viên còn lại**: "Mật khẩu của <tên HV> vừa được một giáo viên khác đặt lại" (không nêu tên giáo viên kia).
  - FE: lần đăng nhập đầu bằng mật khẩu tạm, màn đổi mật khẩu hiện banner "Mật khẩu vừa được thầy/cô X đặt lại". `MeResponse` thêm `String passwordResetByTeacherName` (cuối, nullable).
  - Nếu user chọn (a): `resetStudentPassword` trả 400 "Học viên đang học nhiều thầy/cô; nhờ quản trị viên hỗ trợ" khi số quan hệ ACTIVE > 1.
- **File:**
  - `{BE}service/user/TeacherStudentService.java`
  - `{BE}auth/dto/AuthDtos.java`
  - `{BE}auth/service/AuthService.java` (`toMe`)
  - `{FE}pages/auth/ChangePasswordPage.jsx`
  - `{FE}lib/labels.js` (nhãn thông báo, nếu có map)
- **Migration:** Không.
- **Test:**
  - `{T}TenantIsolationTest.java`: `sharedStudentIsNotifiedWhenATeacherResetsThePassword` (b), hoặc `teacherCannotResetPasswordOfStudentSharedWithAnotherTeacher` (a).
  - `otherTeacherOfSharedStudentIsNotified`.
- **Phụ thuộc:** chờ Q1. Không phụ thuộc gói khác. Gói G cũng sửa method này: nếu G chạy trước thì coder giữ phần tăng `session_version`.

---

### Gói G — Thu hồi phiên tức thì + gia cố refresh token
- **Mục tiêu:** khoá/xoá tài khoản, đổi hoặc reset mật khẩu, "Đăng xuất mọi nơi" có hiệu lực ngay, không chờ 15 phút. Feed iCal của tài khoản bị khoá ngừng chạy. Xoay refresh an toàn khi có request đồng thời. Phiên có hạn tuyệt đối.
- **Finding:** SEC-24, SEC-25, SEC-26, SEC-52 (jjwt, tuỳ chọn).
- **Cỡ:** L (auth, filter chạy ở mọi request, migration). coder=opus · tester=sonnet · reviewer=opus.
- **Migration** `{MIG}V11__session_version.sql`:
  ```sql
  -- Bumped whenever all sessions of a user must end (lock, delete, password change/reset, admin revoke);
  -- access tokens carry it as claim "sv" and are rejected when it no longer matches.
  ALTER TABLE identity.users ADD COLUMN session_version INT NOT NULL DEFAULT 0 CHECK (session_version >= 0);
  -- Absolute session lifetime: start of the rotation chain, copied to every rotated token
  ALTER TABLE identity.refresh_tokens ADD COLUMN family_started_at TIMESTAMPTZ;
  UPDATE identity.refresh_tokens r SET family_started_at = f.started
    FROM (SELECT token_family_id, min(issued_at) AS started FROM identity.refresh_tokens GROUP BY token_family_id) f
   WHERE f.token_family_id = r.token_family_id;
  ALTER TABLE identity.refresh_tokens ALTER COLUMN family_started_at SET NOT NULL,
                                      ALTER COLUMN family_started_at SET DEFAULT now();
  ```
  - Không cần đọc `min(issued_at)` lúc chạy: job retention xoá token cũ thì mốc tính sẽ trôi dần về sau.
  - Trigger `protect_system_admin` không chặn cột mới.
- **Việc cần làm:**
  1. **Entity:** `User.sessionVersion`, `RefreshToken.familyStartedAt`.
  2. **JwtService:**
     - thêm claim `sv` vào access token; `ParsedAccessToken.sessionVersion` (thiếu claim = 0, để token phát trước khi deploy vẫn dùng được);
     - tuỳ chọn: nâng jjwt 0.11.5 → 0.12.x (bản mới nhất), sửa API deprecated (`parserBuilder` → `parser().verifyWith`, `parseClaimsJws` → `parseSignedClaims`). Nếu nâng thì phải chạy toàn suite. Nâng lỗi thì bỏ, ghi lại trong báo cáo.
  3. **`{BE}auth/security/SessionStateCache.java`** (mới):
     - `ConcurrentHashMap<Long, Entry(sessionVersion, active, loadedAt)>`, TTL 60 giây;
     - `current(userId)` đọc PK qua `JdbcClient` (`select session_version, account_status, deleted_at`);
     - `invalidate(userId)`.
  4. **`JwtAuthenticationFilter`:** sau khi parse, nếu `token.sv != cache.current.sv` hoặc tài khoản không ACTIVE/PENDING_ONBOARDING hoặc đã xoá → không set authentication, ghi 401 problem `{"code":"SESSION_REVOKED"}`. FE axios interceptor đã thử refresh khi gặp 401; refresh thất bại thì logout.
  5. **`AuthService.revokeAllSessions(userId)`** thành điểm tập trung: thu hồi refresh token + `session_version = session_version + 1` + `cache.invalidate`.
     - Thay các chỗ gọi thẳng `refreshTokenRepository.revokeAllForUser` bằng hàm này: `AdminService.setLocked`/`forcePasswordChange`/`revokeSessions`/`unlinkGoogle`, `AccountCleanupService.softDeleteNow` (và mọi đường xoá tài khoản), `TeacherStudentService.resetStudentPassword`, `PasswordResetService.resetPassword`, `AuthService.changePassword` (gói E), `GoogleAuthService` (gói E).
     - Coder grep `revokeAllForUser` để bắt hết.
     - `issueTokens` đọc `sessionVersion` **sau** khi tăng.
  6. **SEC-24 iCal:**
     - `CalendarFeedService.ics` trả 404 khi `accountStatus` không phải `ACTIVE`/`PENDING_ONBOARDING`;
     - `AdminService.setLocked(locked=true)` gọi `calendarFeedService.revoke(userId)`;
     - xoá tài khoản cũng thu hồi feed (purge đã xoá bảng token, soft delete chưa).
  7. **SEC-25:**
     - `RefreshTokenRepository.findLockedByTokenHash` (`@Lock(PESSIMISTIC_WRITE)`) dùng trong `refresh`;
     - ân hạn 20 giây: token đã thu hồi mà có `replacedByTokenId != null` và `revokedAt > now - 20s` thì trả 401 nhưng **không** `revokeFamily`;
     - FE `{FE}lib/api.js`: bọc lệnh gọi refresh trong `navigator.locks.request('eduscrib-refresh', …)` khi trình duyệt hỗ trợ, ngược lại giữ cơ chế gom hiện tại.
  8. **SEC-26:**
     - `issueTokens` cho token mới: `familyStartedAt = now`;
     - khi xoay: copy `familyStartedAt` từ token cũ;
     - `refresh` trả 401 + `revokeFamily` khi `now > familyStartedAt + sessionMaxDays`;
     - cấu hình `eduscrib.security.session-max-days` (mặc định 30) trong `EduscribProperties` và `application.yml`.
- **File:**
  - `{MIG}V11__session_version.sql` (mới)
  - `{BE}auth/entity/User.java`
  - `{BE}auth/entity/RefreshToken.java` (coder kiểm tên)
  - `{BE}auth/repository/RefreshTokenRepository.java`
  - `{BE}auth/security/JwtService.java`
  - `{BE}auth/security/ParsedAccessToken.java`
  - `{BE}auth/security/JwtAuthenticationFilter.java`
  - `{BE}auth/security/SessionStateCache.java` (mới)
  - `{BE}auth/service/AuthService.java`
  - `{BE}auth/service/PasswordResetService.java`
  - `{BE}auth/service/GoogleAuthService.java`
  - `{BE}service/administration/AdminService.java`
  - `{BE}service/administration/AccountCleanupService.java`
  - `{BE}service/user/TeacherStudentService.java`
  - `{BE}service/calendar/CalendarFeedService.java`
  - `{BE}config/EduscribProperties.java`
  - `be/src/main/resources/application.yml`
  - `be/pom.xml` (chỉ khi nâng jjwt)
  - `{FE}lib/api.js`
- **API:** 401 mới có `code=SESSION_REVOKED` (problem+json). Không đổi contract.
- **Rollout:** migration tự chạy khi deploy. Token phát trước đó không có `sv` thì coi là 0, nên người dùng không bị đăng xuất hàng loạt.
- **Test:**

  | File | Kịch bản |
  |---|---|
  | `{T}AdminToolsTest.java` | `lockedUserAccessTokenIsRejectedImmediately`: giáo viên giữ access token → admin khoá → gọi `/teacher/classes` nhận 401 `SESSION_REVOKED` |
  | | `revokeSessionsKillsAccessTokenImmediately` |
  | `{T}AccountFeaturesTest.java` | `passwordResetKillsExistingAccessToken` |
  | | `calendarFeedOfLockedAccountReturns404` |
  | | `reusedRefreshTokenRevokesTheFamily` |
  | | `refreshReplayWithinGraceDoesNotRevokeFamily` |
  | | `refreshFailsAfterAbsoluteSessionLifetime` (sửa `family_started_at` bằng JdbcClient) |
  | | `tokenWithoutSvClaimStillAccepted` |
  | `{T}AdminConcurrencyTest.java` | `concurrentRefreshOfSameTokenYieldsOneChild` |

  `DatabaseSchemaTest` vẫn pass. Nếu nâng jjwt: toàn suite.
- **Phụ thuộc:** sau gói E (cùng sửa `AuthService`/`GoogleAuthService`). Không cần chờ gói F.

---

### Gói H — Rate limiting
- **Mục tiêu:** chặn dò mật khẩu hàng loạt, đăng ký rác, spam lead, dò mã lớp; giảm khả năng dò tài khoản. Không thêm dependency.
- **Finding:** SEC-07, SEC-27. Mục H.5 (đổi cách khoá tài khoản) chờ Q4.
- **Cỡ:** L (auth + public + filter). coder=opus · tester=sonnet · reviewer=opus.
- **Quyết định thiết kế:**
  - In-memory, dùng lại `util/SlidingWindowLimiter` từ gói C. Hiện chỉ có 1 instance BE.
    - Đã loại: Redis (chưa có hạ tầng; dựng thì phải hỏi user), bảng DB (thêm tải ghi mỗi request), Bucket4j (dependency mới, xem Q2).
  - IP lấy từ `request.getRemoteAddr()`. `SERVER_FORWARD_HEADERS_STRATEGY=framework` đã bật và chỉ Caddy đứng trước nên giá trị tin được.
  - Toàn bộ ngưỡng cấu hình qua `eduscrib.security.rate-limit.*`. Có cờ `enabled`: `application-test.yml` đặt `false`, vì mọi test MockMvc đều dùng IP 127.0.0.1 nên bật lên là cả suite bị chặn.
- **Việc cần làm:**
  1. **`{BE}auth/security/RateLimitFilter.java`** (mới, `OncePerRequestFilter`), đăng ký trong `SecurityConfig` trước `JwtAuthenticationFilter`.

     | Nhóm | Path | Ngưỡng mỗi IP (mặc định) |
     |---|---|---|
     | login | `POST /api/v1/auth/login`, `/auth/2fa/verify` | 20/phút, 100/giờ |
     | register | `POST /auth/register/*` | 10/giờ |
     | recovery | `POST /auth/forgot-password`, `/auth/reset-password` | 10/giờ |
     | google | `POST /auth/google` | 30/phút |
     | lead | `POST /public/teachers/*/leads` | 5/giờ, thêm 100/ngày theo slug |
     | test-start | `POST /public/tests/*/start` | 30/phút |
     | public-read | `GET /api/v1/public/**` | 300/phút |
     | loại trừ | `/api/v1/public/payos/webhooks/**` | không giới hạn |

     Vượt ngưỡng trả 429 `application/problem+json` "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút", kèm header `Retry-After`.
  2. **Lead (SEC-07, PUB-05):**
     - `LeadRequest` thêm `String website` (honeypot, cuối, nullable, `@Size(max=200)`, có constructor phụ). Có giá trị thì trả 200 và không lưu gì.
     - Chống trùng: cùng `teacher_id` + SĐT hoặc email trong 24 giờ thì cập nhật `message`/`updated_at` của lead cũ thay vì tạo mới.
     - Thông báo: đã có thông báo `LEAD_RECEIVED` chưa đọc của giáo viên thì không tạo thêm (thêm hàm `NotificationService.notifyOnce` hoặc kiểm tra trong `PortfolioService`).
     - FE `{FE}pages/public/TeacherPublicPage.jsx` thêm ô `website` ẩn (`aria-hidden`, `tabIndex=-1`, ẩn bằng class).
  3. **Mã lớp (TEN-08):**
     - `StudentPortalService.requestToJoin`: giới hạn theo `userId`, 10 lần mã sai/giờ, dùng `SlidingWindowLimiter` key `join:<userId>`.
     - Gộp 2 thông báo "Mã lớp không đúng" và "Lớp hiện không nhận học viên mới" thành một: "Mã lớp không đúng hoặc lớp không nhận học viên mới".
  4. **SEC-27:**
     - `AuthService.login`: không tìm thấy user thì vẫn chạy `passwordEncoder.matches(raw, DUMMY_HASH)` (hằng BCrypt tính sẵn).
     - Chuyển kiểm tra LOCKED/DISABLED (403) và khoá tạm (423) xuống **sau** khi mật khẩu đúng. Mật khẩu sai luôn trả 401 chung và vẫn `registerFailedAttempt`.
     - Sửa `AccountFeaturesTest.adminIsLockedAfterFiveWrongPasswords`: lần sai thứ 6 trả 401, lần nhập đúng sau đó trả 423.
  5. **H.5 (chờ Q4):** khoá theo (tài khoản, IP) in-memory, 5 lần sai / 15 phút / IP. Khoá DB (`locked_until`) chỉ khi tổng số lần sai của tài khoản từ mọi IP ≥ 30/giờ. `PasswordConfirmation` và 2FA dùng cùng cơ chế.
- **File:**
  - `{BE}auth/security/RateLimitFilter.java` (mới)
  - `{BE}auth/security/SecurityConfig.java`
  - `{BE}config/EduscribProperties.java`
  - `be/src/main/resources/application.yml`, `application-test.yml`
  - `{BE}auth/service/AuthService.java`
  - `{BE}service/portfolio/PortfolioService.java`
  - `{BE}dto/portfolio/PortfolioDtos.java`
  - `{BE}service/portal/StudentPortalService.java`
  - `{BE}service/notification/NotificationService.java` (nếu thêm `notifyOnce`)
  - `{FE}pages/public/TeacherPublicPage.jsx`
- **Migration:** Không. **API:** thêm 429 ở các endpoint trên; `LeadRequest` có thêm field tuỳ chọn.
- **Rollout:**
  - Ngưỡng chỉnh được qua env (`EDUSCRIB_SECURITY_RATELIMIT_*`).
  - Nếu sau này chạy nhiều instance BE thì bộ đếm phải chuyển sang Redis/DB. Ghi vào `docs/DEPLOY-KNOWLEDGE.md`.
- **Test:**
  - `{T}RateLimitTest.java` (mới, `@TestPropertySource(properties="eduscrib.security.rate-limit.enabled=true")`, ngưỡng nhỏ):
    - `loginIsThrottledPerIp` (`remoteAddr` 1.2.3.4, quá ngưỡng → 429 có `Retry-After`)
    - `otherIpNotThrottled`
    - `registerRateLimitedPerIp`
    - `leadRateLimitedPerClient`
    - `webhookIsNeverThrottled`
  - `{T}ScreenFeaturesTest.java`:
    - `duplicateLeadWithin24hMerged`
    - `honeypotLeadIsDroppedSilently`
    - `leadNotificationsAreCoalesced`
    - `joinCodeGuessingIsThrottled`
    - `closedClassAndWrongCodeGiveSameMessage`
  - `{T}AccountFeaturesTest.java`:
    - `lockedAccountWithWrongPasswordGetsGeneric401`
    - `temporarilyLockedAccountWithWrongPasswordGetsGeneric401`
    - sửa `adminIsLockedAfterFiveWrongPasswords`
  - H.5: `lockoutFromOneIpDoesNotBlockOwnerFromAnotherIp`.
- **Phụ thuộc:** sau gói C (`SlidingWindowLimiter`) và gói E (cùng sửa `AuthService`).

---

### Gói I — Tách khoá mã hoá dữ liệu khỏi JWT secret
- **Mục tiêu:** khoá mã hoá dữ liệu (TOTP admin, khoá PayOS giáo viên và hệ thống) tách khỏi `JWT_SECRET`. Ciphertext có phiên bản và AAD. Xoay được JWT secret mà không làm hỏng dữ liệu đã mã hoá.
- **Finding:** SEC-08.
- **Cỡ:** L (auth + tiền + chuyển đổi dữ liệu). coder=opus · tester=sonnet · reviewer=opus.
- **Quyết định thiết kế:**
  - Biến môi trường `DATA_ENCRYPTION_KEY` (Base64 của 32 byte) ↔ `eduscrib.security.encryption-key`.
  - Định dạng ciphertext: `v2:` + Base64(iv ‖ ct). Dữ liệu cũ không có tiền tố thì giải mã bằng khoá suy từ JWT secret như hiện nay.
  - AAD = chuỗi ngữ cảnh do nơi gọi truyền vào:
    - `user_two_factor_settings:<userId>`
    - `teacher_payos_accounts:<teacherId>:<cột>`
    - `system_payos_accounts:<cột>` (id chưa có khi insert)
  - Không cần migration. Độ dài cột đủ: `secret_encrypted VARCHAR(255)` chứa khoảng 85 ký tự, cột PayOS `VARCHAR(500)` chứa tối đa khoảng 310 ký tự.
- **Việc cần làm:**
  1. **`SecretCipher`:**
     - `encrypt(plain, context)` / `decrypt(encoded, context)` / `isLegacy(encoded)`;
     - giữ khoá legacy (suy từ JWT) chỉ để đọc;
     - xoá overload cũ không có context và sửa mọi chỗ gọi: `TwoFactorService`, `TeacherPayosAccountService`, `SystemPayosAccountService`, entity nếu có helper.
  2. **`EduscribProperties.Security.encryptionKey`:**
     - `application.yml`: `encryption-key: ${DATA_ENCRYPTION_KEY:}`;
     - `application-dev.yml`, `application-test.yml`: giá trị cố định khác `jwt-secret`;
     - `be/config/application.example.yml`, `deploy/docker-compose.yml` (`DATA_ENCRYPTION_KEY: ${DATA_ENCRYPTION_KEY}`), `deploy/.env.example`: có dòng hướng dẫn `openssl rand -base64 32`.
  3. **`ProductionSafetyCheck`** (gói A): ngoài profile `dev`/`test`, app không khởi động khi thiếu `encryption-key`, giải Base64 không ra đúng 32 byte, hoặc khoá trùng với khoá suy từ JWT secret.
  4. **`{BE}auth/security/SecretReencryptionRunner.java`** (mới, `ApplicationRunner`):
     - bọc trong `ScheduledJobLock`; chạy theo batch, mỗi batch một transaction;
     - duyệt `identity.user_two_factor_settings.secret_encrypted`, `finance.teacher_payos_accounts.{client_id,api_key,checksum_key}_encrypted`, `finance.system_payos_accounts.*_encrypted` (bỏ dòng NULL);
     - ciphertext legacy thì giải mã rồi mã hoá lại bằng v2;
     - chỉ log số lượng: `Re-encrypted N secrets, M legacy remaining`.
- **File:**
  - `{BE}auth/security/SecretCipher.java`
  - `{BE}auth/security/SecretReencryptionRunner.java` (mới)
  - `{BE}auth/service/TwoFactorService.java`
  - `{BE}service/payment/TeacherPayosAccountService.java`
  - `{BE}service/payment/SystemPayosAccountService.java`
  - `{BE}entity/payment/TeacherPayosAccount.java`, `SystemPayosAccount.java` (chỉ sửa Javadoc)
  - `{BE}config/EduscribProperties.java`
  - `{BE}config/ProductionSafetyCheck.java`
  - `be/src/main/resources/application.yml`, `application-dev.yml`, `application-test.yml`
  - `be/config/application.example.yml`
  - `deploy/docker-compose.yml`, `deploy/.env.example`
  - `docs/DEPLOY-GCP.md`, `docs/DEPLOY-KNOWLEDGE.md` (quy trình xoay khoá)
- **Rollout trên VM** (thứ tự bắt buộc):
  1. Tạo khoá `openssl rand -base64 32`, thêm `DATA_ENCRYPTION_KEY=…` vào `/opt/eduscrib/.env`, **giữ nguyên `JWT_SECRET`**. Lưu bản sao khoá ra ngoài VM (trình quản lý mật khẩu). Mất khoá này là mất khoá PayOS và 2FA admin.
  2. Deploy. Kiểm log `Re-encrypted … 0 legacy remaining`.
  3. Đăng nhập admin bằng 2FA, mở `/app/settings/payments` của một giáo viên có PayOS: trạng thái phải vẫn "Đã kết nối".
  4. Chỉ khi legacy còn 0 mới xoay `JWT_SECRET` (xem §4).
     - Refresh token không phải JWT nên người dùng không bị đăng xuất; access token cũ hết hiệu lực và FE tự refresh.
     - Sau khi xoay, ciphertext legacy còn sót sẽ không giải mã được nữa.
- **Test:**
  - `{T}SecretCipherTest.java` (mới, unit):
    - `v2RoundTrip`
    - `legacyCiphertextStillDecrypts`
    - `swappedContextIsRejected`
    - `isLegacyDetectsPrefix`
  - `{T}AdminSecurityTest.java`: `adminTwoFactorWorksAfterReencryption` (ghi ciphertext legacy bằng JdbcClient → chạy runner → đăng nhập 2FA được).
  - `{T}PayosPaymentTest.java`: `legacyTeacherPayosKeysAreReencryptedAndStillWork` (chữ ký webhook vẫn kiểm được).
  - `{T}ProductionSafetyCheckTest.java`: `rejectsMissingEncryptionKeyInProd`, `rejectsEncryptionKeyEqualToJwtDerivedKey`.
  - Chạy `PayosSignatureTest`, `PayosPaymentTest`, `AdminSecurityTest`, `AdminConcurrencyTest`, và `SystemPaymentSettingsTest` nếu task admin đã viết.
- **Phụ thuộc:** **sau khi commit task admin PayOS** (`SystemPayosAccountService` đang chưa commit) và sau gói A (`ProductionSafetyCheck`).

---

### Gói J — Thanh toán: xác nhận lại khi đổi tài khoản nhận tiền, link `/pay`, khoá dòng, huỷ khoản PayOS
- **Mục tiêu:** phiên bị lộ không đủ để chuyển hướng tiền học phí. Link thanh toán công khai không lộ STK vĩnh viễn. Đối soát không giữ khoá dòng trong lúc gọi PayOS.
- **Finding:** SEC-11, SEC-34, SEC-35. SEC-36 là mục J.3, chờ Q8.
- **Cỡ:** L (tiền). coder=opus · tester=sonnet · reviewer=opus.
- **Việc cần làm:**
  1. **SEC-11 (cách xác nhận cho tài khoản chỉ có Google: Q9, đề xuất làm như dưới):**
     - Tạo `{BE}auth/service/Reauthentication.java` (mới): `require(userId, currentPassword, googleCredential)`.
       - Tài khoản có `password_hash`: gọi `PasswordConfirmation.require`.
       - Tài khoản chỉ có Google: `GoogleTokenVerifier.verify(googleCredential)`; `subject` phải trùng identity đã liên kết và `iat` trong vòng 10 phút. Sai thì 400 "Xác nhận Google không hợp lệ".
     - Áp vào:
       - `PUT /teacher/payos` và `DELETE /teacher/payos`;
       - `POST /teacher/bank-accounts`;
       - `POST /teacher/bank-accounts/{id}/default`.
     - Thay đổi DTO:
       - `PayosConnectRequest`, `BankAccountRequest`: thêm `String currentPassword`, `String googleCredential` (cuối, nullable, có constructor phụ).
       - `POST …/default` và `DELETE /teacher/payos`: nhận body tuỳ chọn `ReauthRequest(currentPassword, googleCredential)` (record mới trong `AuthDtos` hoặc `FinanceDtos`).
     - Mọi lần đổi đều gửi email tới giáo viên: "Tài khoản nhận tiền vừa thay đổi: <ngân hàng/PayOS> ••••1234 lúc dd/MM/yyyy HH:mm. Không phải bạn? Đổi mật khẩu ngay." (`EmailService.queue`). Ghi audit như hiện tại.
     - `MeResponse` thêm `boolean hasPassword` (cuối).
     - FE:
       - chuyển `{FE}features/admin/components/PasswordConfirmDialog.jsx` → `{FE}components/ui/PasswordConfirmDialog.jsx` (sửa import ở các trang admin);
       - thêm chế độ "Xác nhận bằng Google" (dùng `{FE}features/auth/components/GoogleSignIn.jsx` để lấy credential) khi `!user.hasPassword`;
       - dùng ở `{FE}pages/teacher/settings/PaymentSettingsPage.jsx`.
  2. **SEC-34 (`InvoiceService.invoiceForPaymentToken` / `publicInvoice`):**
     - Phiếu `PAID`: trả bản rút gọn (số phiếu, trạng thái, ngày đóng, tên lớp), `payee`/`lines`/`note`/`vietQrUrl` = null.
     - Token hết hạn: `PAID` quá 30 ngày, hoặc `dueDate + 60 ngày` đã qua mà phiếu vẫn chưa đóng đủ. Hết hạn thì 404. Tính từ dữ liệu có sẵn, không cần migration.
     - Endpoint mới `DELETE /api/v1/teacher/invoices/{invoiceId}/payment-link`: đặt `public_payment_token = null`; 404 khi phiếu không thuộc giáo viên gọi. Gọi `POST …/payment-link` sau đó sẽ tạo token mới.
     - FE `{FE}features/teacher/api.js` (`useRevokeInvoicePaymentLink`) + nút "Thu hồi link" trong `{FE}features/teacher/components/InvoiceDetailModal.jsx` (dùng `ConfirmDialog`).
  3. **SEC-35:** `PayosCheckoutService.status`, `invoiceCheckout`, và luồng tạo link gói nếu cũng có, tách 3 bước:
     1. transaction ngắn: khoá dòng, kiểm/đặt `lastSyncedAt`, commit;
     2. gọi `PayosGateway` ngoài transaction;
     3. transaction mới: khoá lại, kiểm lại trạng thái, áp `reconcile` (đã idempotent) hoặc lưu link (nếu trong lúc đó đã có link đang mở thì huỷ link vừa tạo).

     `HttpPayosGateway`: read-timeout cho GET đối soát 5 giây.
  4. **J.3 SEC-36 (chờ Q8, đề xuất):** `InvoiceService.voidPayment` với `payment_method = PAYOS`:
     - bắt buộc có `reason` (400 "Nhập lý do huỷ khoản thu PayOS");
     - đặt checkout liên quan `NEEDS_REVIEW` + ghi chú;
     - `PaymentReminderService` bỏ qua phiếu có khoản PayOS bị huỷ trong 30 ngày.

     FE: `ConfirmDialog` cảnh báo "Tiền đã về tài khoản PayOS; chỉ huỷ khi đã hoàn tiền", ô lý do bắt buộc.
- **File:**
  - `{BE}auth/service/Reauthentication.java` (mới)
  - `{BE}auth/dto/AuthDtos.java`
  - `{BE}auth/service/AuthService.java` (`toMe.hasPassword`)
  - `{BE}dto/payment/PayosDtos.java`
  - `{BE}dto/finance/FinanceDtos.java`
  - `{BE}controller/payment/PayosController.java`
  - `{BE}controller/finance/TeacherFinanceController.java`
  - `{BE}service/payment/TeacherPayosAccountService.java`
  - `{BE}service/finance/EnrollmentTuitionService.java` (`addBankAccount`, `setDefaultBankAccount`)
  - `{BE}service/finance/InvoiceService.java`
  - `{BE}service/finance/PaymentReminderService.java` (J.3)
  - `{BE}service/payment/PayosCheckoutService.java`
  - `{BE}service/payment/HttpPayosGateway.java`
  - `{FE}components/ui/PasswordConfirmDialog.jsx` (chuyển từ `features/admin/components/`)
  - `{FE}pages/admin/*` đang import dialog (coder grep)
  - `{FE}pages/teacher/settings/PaymentSettingsPage.jsx`
  - `{FE}features/teacher/api.js`
  - `{FE}features/teacher/components/InvoiceDetailModal.jsx`
  - `{FE}pages/public/InvoicePaymentPage.jsx` (hiển thị bản rút gọn)
- **Migration:** Không.
- **API:**

  | Method | Path | Role | Request | Response | Lỗi |
  |---|---|---|---|---|---|
  | PUT | `/api/v1/teacher/payos` | TEACHER | `PayosConnectRequest` + `currentPassword` / `googleCredential` | như cũ | 400 sai mật khẩu/Google, 423 đang khoá |
  | DELETE | `/api/v1/teacher/payos` | TEACHER | `ReauthRequest` (body) | — | 400/423 |
  | POST | `/api/v1/teacher/bank-accounts` | TEACHER | `BankAccountRequest` + reauth | như cũ | 400/423 |
  | POST | `/api/v1/teacher/bank-accounts/{id}/default` | TEACHER | `ReauthRequest` | — | 404 tài khoản ngân hàng của giáo viên khác, 400/423 |
  | DELETE | `/api/v1/teacher/invoices/{invoiceId}/payment-link` | TEACHER | — | 204 | 404 phiếu của giáo viên khác |
  | GET | `/api/v1/public/invoice-payments/{token}` | public | — | `PublicInvoiceResponse` (rút gọn khi PAID) | 404 khi token bị thu hồi hoặc hết hạn |

- **Test:**
  - `{T}PayosPaymentTest.java`:
    - `connectRequiresPasswordConfirmation`
    - `connectSendsSecurityEmail`
    - `googleOnlyTeacherConnectsWithFreshGoogleCredential`
    - `staleGoogleCredentialRejected`
    - `publicInvoiceOfPaidInvoiceHidesPayee`
    - `revokedPaymentTokenReturns404`
    - `revokePaymentLinkOfOtherTeacherIs404` (tenant)
    - `expiredPaymentTokenReturns404`
    - `statusDoesNotHoldLockDuringGatewayCall` (mock `PayosGateway` chậm bằng latch; webhook cùng checkout chạy song song không bị chặn)
    - J.3: `voidingPayosPaymentRequiresReasonAndFlagsCheckout`
  - `{T}InvoiceRulesTest.java`:
    - `addBankAccountRequiresPasswordConfirmation`
    - `setDefaultBankAccountRequiresPasswordConfirmation`
    - `wrongPasswordFiveTimesLocks423`
- **Phụ thuộc:** **sau khi commit task admin PayOS** (`PasswordConfirmation`, `PasswordConfirmDialog`, `PayosCheckoutService` đang chưa commit). Đề xuất chạy sau gói I để tránh xung đột ở `TeacherPayosAccountService`.

---

### Gói K — Tệp & tài nguyên: tệp mồ côi, `extractedText`, zip bomb, kiểm magic byte
- **Mục tiêu:** upload thất bại không để lại tệp trên đĩa. Không phình DB hay đĩa ngoài quota. Tệp Office độc không gây OOM.
- **Finding:** SEC-12, SEC-13, SEC-14, SEC-41.
- **Cỡ:** M (storage, material, reporting, feedback, portfolio; mỗi chỗ sửa nhỏ, không đổi API). coder=sonnet · tester=haiku · reviewer=sonnet.
- **Việc cần làm:**
  1. **SEC-12 (`LocalDiskStorageService.store`):**
     - kiểm `contentType` **trước** khi ghi đĩa: ≤ 150 ký tự, khớp `^[\w.+-]+/[\w.+-]+$`; sai thì dùng `application/octet-stream`;
     - sau khi ghi, nếu đang có transaction thì `TransactionSynchronizationManager.registerSynchronization(afterCompletion: STATUS_ROLLED_BACK → Files.deleteIfExists)`;
     - thêm job `sweepOrphans()`: `@Scheduled` mỗi ngày, bọc `ScheduledJobLock`, duyệt `localRoot`, xoá tệp cũ hơn 24 giờ mà `storage_key` không có trong `platform.stored_files` (kiểm theo batch 500 key bằng `JdbcClient`).
  2. **SEC-13:** hằng `MaterialDtos.MAX_EXTRACTED_TEXT = 200_000`, dùng chung cho `MaterialUpdateRequest`. `MaterialService.upload` trả 400 "Nội dung nhận dạng tối đa 200.000 ký tự" khi vượt.
  3. **SEC-14:**
     - tách `QuestionBankService.checkNotZipBomb` thành `{BE}util/ZipLimits.java` (`check(byte[], maxEntries, maxUncompressedBytes)` + kiểm chữ ký `PK\x03\x04`);
     - `QuestionBankService` gọi lại `ZipLimits` (giữ 2.000 entry / 50 MB);
     - `ExcelTemplateEngine.open` gọi `ZipLimits.check(content, 1000, 50 MB)`; sau khi mở, từ chối khi số sheet > 20 hoặc một sheet nào có `getLastRowNum() > 20_000`, báo 400 "Tệp mẫu quá lớn".
  4. **SEC-41:** `FeedbackService` (ảnh đính kèm) và `TeacherPageService` (ảnh đại diện/ảnh bìa) từ chối khi `FileTypes.sniff` (gói B) không khớp whitelist ảnh.
- **File:**
  - `{BE}service/storage/LocalDiskStorageService.java`
  - `{BE}dto/material/MaterialDtos.java`
  - `{BE}service/material/MaterialService.java`
  - `{BE}util/ZipLimits.java` (mới)
  - `{BE}service/assessment/QuestionBankService.java`
  - `{BE}service/reporting/ExcelTemplateEngine.java`
  - `{BE}service/administration/FeedbackService.java`
  - `{BE}service/portfolio/TeacherPageService.java`
- **Migration / API:** Không.
- **Test:**
  - `{T}ReportsAndMaterialsTest.java`:
    - `rolledBackUploadLeavesNoFileOnDisk` (header part Content-Type dài 200 ký tự → upload vẫn thành công với octet-stream; ép rollback bằng `extractedText` quá dài → số tệp dưới `localRoot` không đổi)
    - `uploadRejectsOversizedExtractedText`
    - `reportTemplateZipBombIsRejected` (dùng `ZipOutputStream` tạo `xl/worksheets/sheet1.xml` > 50 MB khi giải nén)
    - `reportTemplateWithTooManyRowsIsRejected`
  - `{T}MaintenanceJobsTest.java`: `orphanFileSweepRemovesUnreferencedFiles`, `orphanSweepKeepsReferencedAndRecentFiles`.
  - `{T}AdminToolsTest.java`: `feedbackScreenshotWithHtmlBodyIsRejected`.
  - `{T}ScreenFeaturesTest.java`: `avatarWithNonImageBytesIsRejected`.
  - Hồi quy: `AssessmentTest` (import .docx).
- **Phụ thuộc:** sau gói B (`FileTypes`).

---

### Gói L — Validate input
- **Mục tiêu:** chặn tràn số tiền, URL nguy hiểm, chèn dòng vào iCal, request có list quá lớn, và việc dùng hồ sơ đã xoá mềm.
- **Finding:** SEC-32, SEC-37, SEC-38, SEC-39, SEC-40.
- **Cỡ:** M (DTO nhiều module + sửa service nhỏ). coder=sonnet · tester=haiku · reviewer=sonnet.
- **Việc cần làm:**
  1. **SEC-37:** `InvoiceLineRequest`: `@NotNull @Min(1) @Max(1000) Integer quantity`, `@NotNull @PositiveOrZero @Max(1_000_000_000L) Long unitAmount`. `InvoiceService.line` và `saveLinesAndTotals` dùng `Math.multiplyExact`/`Math.addExact`; gặp `ArithmeticException` thì 400 "Số tiền quá lớn".
  2. **SEC-38:** `ClassroomDtos`: `defaultMeetingUrl` (tạo/sửa lớp) và `meetingUrl` (buổi học) thêm `@Pattern(regexp = "^$|^https?://.+", message = "Liên kết phải bắt đầu bằng http:// hoặc https://")`. Dữ liệu cũ không sửa (React đã chặn `javascript:`, xem §6).
  3. **SEC-39:** `IcsWriter.property`: đổi `\r\n` và `\r` thành `\n` trước khi escape; bỏ mọi `\p{Cntrl}` trừ `\n` và `\t`.
  4. **SEC-40:** thêm `@Size(max)`:

     | Field | Max |
     |---|---|
     | `ShareRequest.classIds` | 200 |
     | `ShareRequest.studentIds` | 1000 |
     | `BulkMoveRequest.questionIds` | 500 |
     | `PublishMonthlyRequest.reportIds` | 500 |
     | `MarkAttendanceRequest.items` | 1000 |
     | `SaveScoresRequest.scores` | 5000 (lớp × đầu điểm) |
     | `UpdateDraftRequest.lines` | 100 |

     Thêm `@Valid` ở `MaterialController.share` và `ReportingController.publish`.
  5. **SEC-32:** `TeacherStudentService.requireRelation` nạp `Student` và ném `ApiException.notFound("học viên")` khi `deletedAt != null`. Kiểm lại `listStudents` vẫn chạy đúng.
- **File:**
  - `{BE}dto/finance/FinanceDtos.java`
  - `{BE}service/finance/InvoiceService.java`
  - `{BE}dto/classroom/ClassroomDtos.java`
  - `{BE}service/calendar/IcsWriter.java`
  - `{BE}dto/material/MaterialDtos.java`
  - `{BE}dto/assessment/AssessmentDtos.java`
  - `{BE}dto/reporting/ReportingDtos.java`
  - `{BE}dto/grading/GradingDtos.java`
  - `{BE}controller/material/MaterialController.java`
  - `{BE}controller/reporting/ReportingController.java`
  - `{BE}service/user/TeacherStudentService.java`
  - FE: kiểm form lớp/buổi hiện lỗi 400 cạnh ô link (`errorMessage` đã có).
- **Migration / API:** Không. Chỉ thêm các lỗi 400 mới.
- **Test:**
  - `{T}InvoiceRulesTest.java`: `draftLineRejectsNegativeQuantityAndOverflow`.
  - `{T}BusinessRulesTest.java`: `meetingUrlMustBeHttp`.
  - `{T}AccountFeaturesTest.java`: `icsEscapesCarriageReturn`.
  - `{T}ReportsAndMaterialsTest.java`: `shareRejectsOversizedLists`.
  - `{T}AssessmentTest.java`: `bulkMoveRejectsOversizedList`.
  - `{T}TenantIsolationTest.java`: `mergedSourceProfileIs404` (get / update / enroll / reset-password trên hồ sơ nguồn đã gộp đều trả 404).
- **Phụ thuộc:** không. Nên chạy sau gói F/G vì cùng sửa `TeacherStudentService`, hoặc coder chú ý merge.

---

### Gói M — Giới hạn gói
- **Mục tiêu:** đóng lỗ lách giới hạn học viên (M.1). Làm bảng giá khớp với hệ thống (M.2, chờ Q7).
- **Finding:** SEC-18 (M.1), SEC-19 (M.2).
- **Cỡ:** M. coder=sonnet · tester=haiku · reviewer=sonnet.
- **M.1 (làm ngay; giữ nguyên nghĩa "học viên đang học = quan hệ ACTIVE", không đổi view):**
  - `updateStudent`: đổi quan hệ sang `PAUSED` thì 400 "Hãy tạm dừng hoặc cho nghỉ ở các lớp trước khi tạm dừng học viên" nếu học viên còn ghi danh `ACTIVE`. `ENDED` → `PAUSED`: không cần kiểm suất.
  - `enroll`, `reviewJoinRequest` (chấp nhận), `convertLead` (qua `enroll`), cùng mọi đường ghi danh khác: gặp quan hệ khác `ACTIVE` (cả `PAUSED`) thì gọi `requireStudentSlot` rồi chuyển quan hệ sang `ACTIVE`. Coder grep `setRelationshipStatus` và các đường tạo `ClassEnrollment`.
  - Đã loại phương án đếm cả PAUSED vào giới hạn: giáo viên đang dùng "tạm dừng" để giải phóng suất trong kỳ nghỉ, và view usage cũng phải đổi theo (cần migration).
- **M.2 (chờ Q7, theo đề xuất):**
  - `MAX_RECEIPTS_PER_MONTH`: chỉ chặn **phát phiếu thu**. Ghi tiền vẫn được, PayOS không bao giờ bị chặn. Khi vượt giới hạn, khoản thu vẫn ghi nhưng `receipt_number` = null, FE hiện "Đã đạt giới hạn phiếu thu tháng này". Đếm theo `receipts_this_month` của view hiện có.
  - `TEACHER_PUBLIC_PAGE`: `PortfolioService.updateProfile` từ chối bật `profilePublic` khi gói không có tính năng (400). Trang công khai trả 404 khi gói không có tính năng: kiểm trong `PortfolioService` khi đọc slug, không sửa view.
  - `CUSTOM_GRADEBOOK`: theo Q7.
- **File:**
  - `{BE}service/user/TeacherStudentService.java`
  - `{BE}service/subscription/PlanQuotaService.java`
  - `{BE}service/classroom/ClassroomService.java` (nếu chứa `reviewJoinRequest`)
  - M.2: `{BE}service/finance/InvoiceService.java`, `{BE}service/portfolio/PortfolioService.java`, `{BE}service/grading/GradebookService.java`, `{FE}features/common/PlanCards.jsx`, `{FE}lib/labels.js`
- **Migration:** Không.
- **Test** (`{T}PlanQuotaTest.java`):
  - `pausingStudentWithActiveEnrollmentIsRejected`
  - `enrollPausedStudentRequiresSlotAndReactivates`
  - `approvingJoinRequestOfPausedStudentRequiresSlot`
  - M.2: `freePlanReceiptLimitStopsReceiptNumberButKeepsPayment`, `payosPaymentNeverBlockedByReceiptLimit`, `publicPageRequiresFeature`
- **Phụ thuộc:** M.1 không phụ thuộc. M.2 chờ Q7.

---

### Gói N — Audit admin & log không chứa PII
- **Mục tiêu:** mọi hành động của admin (kể cả đăng nhập và đọc dữ liệu) có audit kèm IP/user-agent. Log không chứa email hay giá trị khoá.
- **Finding:** SEC-33, SEC-45.
- **Cỡ:** M (migration + AuthService + AdminService + log). coder=sonnet · tester=haiku · reviewer=sonnet. Reviewer cần kiểm kỹ vì `AuditLogService` được gọi ở khắp nơi.
- **Migration** `{MIG}V12__audit_request_context.sql`:
  ```sql
  -- Where an audited action came from (filled for requests; NULL for jobs and server-side bootstrap)
  ALTER TABLE platform.audit_logs ADD COLUMN ip_address VARCHAR(45), ADD COLUMN user_agent VARCHAR(300);
  ```
  Trigger append-only chỉ chặn UPDATE/DELETE nên không cần sửa.
- **Việc cần làm:**
  1. `AuditLogService.record` tự lấy IP/UA từ `RequestContextHolder` (nếu có request; job thì null). Entity `AuditLog` thêm 2 field. Không đổi chữ ký `record` nên các chỗ gọi không phải sửa.
  2. `AuthService.login`, `TwoFactorService.completeLogin` / recovery code: với tài khoản ADMIN, ghi `ADMIN_LOGIN_SUCCEEDED`, `ADMIN_LOGIN_FAILED`, `ADMIN_2FA_FAILED`, `ADMIN_RECOVERY_CODE_USED`, `ADMIN_LOCKED_OUT`.
     - Bản ghi lần sai phải commit kể cả khi request ném lỗi: đi theo đường `registerFailedAttempt` (có `noRollbackFor`), hoặc ghi trong transaction riêng.
  3. `AdminService.userDetail` ghi `USER_VIEWED` (`entity_id = userId`, không ghi email). `users(...)` có từ khoá thì ghi `USERS_SEARCHED` với từ khoá đã che (`a***`). Xem ảnh góp ý của admin (`FeedbackService`) ghi `FEEDBACK_ATTACHMENT_VIEWED`.
  4. **SEC-45 (log):**
     - `EmailService:80,90`: log `deliveryId` + template, không log địa chỉ;
     - `GlobalExceptionHandler:81`: chỉ log tên constraint (lấy qua `org.hibernate.exception.ConstraintViolationException.getConstraintName()` nếu có, nếu không thì log class của cause).
  5. **FE:** nhãn audit mới trong `{FE}lib/auditLabels.js`; `/admin/audit` hiện cột IP (thêm field vào DTO trả về, đặt cuối).
- **File:**
  - `{MIG}V12__audit_request_context.sql` (mới)
  - `{BE}entity/audit/AuditLog.java` (coder kiểm tên)
  - `{BE}service/audit/AuditLogService.java`
  - `{BE}service/audit/AuditLogQueryService.java` + DTO
  - `{BE}auth/service/AuthService.java`
  - `{BE}auth/service/TwoFactorService.java`
  - `{BE}service/administration/AdminService.java`
  - `{BE}service/administration/FeedbackService.java`
  - `{BE}service/notification/EmailService.java`
  - `{BE}exception/GlobalExceptionHandler.java`
  - `{FE}lib/auditLabels.js`
  - Trang `/admin/audit` (coder grep `AdminAuditPage`)
- **Test:**
  - `{T}AdminSecurityTest.java`:
    - `adminWrongPasswordIsAudited`
    - `adminWrongTotpIsAudited`
    - `adminSuccessfulLoginIsAuditedWithIp` (`remoteAddr` 9.9.9.9)
  - `{T}AdminToolsTest.java`: `viewingUserDetailIsAudited`, `searchKeywordIsMasked`.
  - `DatabaseSchemaTest` vẫn pass.
- **Phụ thuộc:** sau gói E và H (cùng sửa `AuthService.login`). Nếu task admin PayOS chưa commit thì xung đột ở `auditLabels.js`.

---

### Gói O — Quyền riêng tư theo NĐ 13 / Luật BVDLCN (CHỜ USER Q10, Q11, Q12)
- **Mục tiêu:** có thông báo xử lý dữ liệu, đồng ý thực chất, xoá dữ liệu đúng như UI cam kết, có thời hạn lưu và chủ thể tự tải được dữ liệu.
- **Finding:** SEC-20, SEC-21, SEC-22, SEC-49, SEC-50.
- **Cỡ:** L (nhiều module, job định kỳ, pháp lý). Nên tách thành O1 (thông báo + đồng ý), O2 (purge + thời hạn lưu), O3 (xuất dữ liệu). coder=opus · tester=sonnet · reviewer=opus.
- **Phác thảo theo đề xuất** (chốt sau khi user trả lời; architect sẽ viết plan chi tiết lúc đó):
  - **O1:**
    - Trang tĩnh `/chinh-sach-bao-mat`, `/dieu-khoan` (nội dung do user/luật sư duyệt).
    - Câu đồng ý kèm link ở `RegisterPage`, form lead `/t/:slug`, `TakeTestPage`.
    - Bỏ tick sẵn ở `StudentFormModal.jsx:39`. BE bắt buộc `guardianConsentConfirmed=true` khi có thông tin phụ huynh hoặc tuổi < 16.
    - Học viên tự đăng ký: hỏi "Bạn dưới 16 tuổi?". Nếu có thì phải tick "Bố mẹ/người giám hộ đã đồng ý".
    - Migration **V13**: `identity.users.privacy_accepted_at timestamptz`, `privacy_policy_version varchar(20)`; `classroom.enrollment_leads.consent_at timestamptz`.
  - **O2:**
    - Purge giáo viên: ẩn danh hồ sơ học viên "chỉ quản lý" do giáo viên tạo (chưa claim); xoá `teacher_students.guardian_name/guardian_phone/private_note`, `enrollment_leads`, tệp qua `StorageService`, khoá PayOS + tài khoản ngân hàng; giữ phiếu/phiếu thu ở dạng ẩn danh trong N năm (Q12).
    - Purge học viên: null `guardian_*`/`private_note` ở mọi giáo viên, xoá tệp đã nộp, xoá `request_reason`.
    - `DataRetentionService` thêm `lead-days`, `anonymous-attempt-days`, `feedback-attachment-days`.
    - Audit không ghi `sourceName` (chỉ ghi ID).
    - Sửa chữ trên `DataDeletionCard`/`DeletionRequestsPanel` cho khớp.
  - **O3:** `GET /api/v1/student/me/data-export` và `GET /api/v1/teacher/me/data-export` → ZIP (JSON + Excel), giới hạn 1 lần/ngày.
- **Test (dự kiến):** `RemainingFeaturesTest.purgedTeacherLeavesNoStudentPii`, `purgeDoesNotTouchOtherTenants`, `ScreenFeaturesTest.managedProfileRequiresGuardianConsent`, `MaintenanceJobsTest.oldLeadsArePurged`, `ScreenFeaturesIsolationTest.dataExportContainsOnlyOwnData`.
- **Phụ thuộc:** chờ Q10–Q12 và `docs/README.md` câu hỏi mở #1–#2. Đụng `DataRetentionService` (đang sửa trong task admin PayOS), nên phải commit task đó trước.

---

### Gói P — Bổ sung test tenant-404 (chỉ viết test)
- **Mục tiêu:** khoá hồi quy cho khoảng 60 endpoint nhận ID mà code đã kiểm tra đúng nhưng chưa có test.
- **Finding:** SEC-56.
- **Cỡ:** M, không có coder. Chạy thẳng `tester` (sonnet), reviewer=sonnet. Coordinator tự ghi `PLAN.md` ngắn trỏ tới mục này.
- **Cách làm:** mỗi endpoint một ca `teacherB…Is404`: giáo viên B gọi với ID tài nguyên của giáo viên A → 404, và dữ liệu của A không đổi (kiểm bằng JdbcClient). Gom theo file:

  | File test | Endpoint |
  |---|---|
  | `{T}TenantIsolationTest.java` | classroom:<br>• `PUT /teacher/classes/{id}`<br>• `PUT /classes/{id}/schedule`<br>• `POST /classes/{id}/sessions` (cả `makeupForSessionId` thuộc lớp khác)<br>• `PUT /sessions/{id}`<br>• `POST /sessions/{id}/cancel`, `/restore`, `/reschedule`<br>• `PUT /sessions/{id}/attendance` (body `enrollmentId` của giáo viên khác)<br><br>user:<br>• `POST /students/{id}/merge-into/{target}`<br>• `POST /students/{id}/claim-invite`<br>• `POST /classes/{id}/enrollments` (body `studentId` lạ)<br>• `POST /enrollments/{id}/withdraw`, `/pause`<br>• `POST /join-requests/{id}/review` |
  | `{T}InvoiceRulesTest.java` | finance:<br>• `GET /invoices/{id}/pdf`<br>• `GET /invoices/{id}/payments/{pid}/receipt`<br>• `DELETE /invoices/{id}`<br>• `POST /enrollments/{id}/discounts`<br>• `DELETE /discounts/{id}`, `/class-discounts/{id}`, `/surcharges/{id}`, `/adjustments/{id}`<br>• `GET /classes/{id}/discounts`<br>• `POST /bank-accounts/{id}/default`<br>• `DELETE /bank-accounts/{id}` |
  | `{T}GradebookPublicationTest.java` | grading:<br>• `DELETE /grade-components/{id}`<br>• `POST /grade-components/{id}/items`<br>• `DELETE /grade-items/{id}`<br>• `PUT /classes/{id}/grade-scores` (body `gradeItemId`/`enrollmentId` lạ)<br>• `POST /classes/{id}/grade-templates`<br>• `POST /classes/{id}/grade-components/from-template/{tid}`<br>• `DELETE /grade-templates/{id}` |
  | `{T}AssessmentTest.java` | assessment:<br>• `DELETE /tests/{id}`<br>• `POST /tests/{id}/duplicate`, `/status`, `/share-links`<br>• `DELETE /test-share-links/{id}`<br>• `GET /tests/{id}/stats`<br>• `POST /tests/{id}/export-to-gradebook` (body `componentId` lạ)<br>• `POST /test-attempts/{id}/match` (body `studentId` lạ)<br>• `PUT /questions/{id}`<br>• `DELETE /questions/{id}`<br>• public `PUT /public/attempts/{token}/answers` với `testQuestionId` của bài khác / `choiceId` của câu khác (→ 404 / 400) |
  | `{T}ReportsAndMaterialsTest.java` | material:<br>• `PUT`/`DELETE /material-folders/{id}` (cả `parentFolderId` lạ)<br>• `POST /materials` (`folderId` lạ)<br>• `PUT /materials/{id}` (`tagIds`/`folderId`/`subjectId` lạ)<br>• `DELETE /materials/{id}`<br>• `PUT /materials/{id}/shares` (`classIds`/`studentIds` lạ)<br>• `GET /materials/{id}/file`<br>• `DELETE /material-tags/{id}`<br><br>reporting:<br>• `PUT`/`DELETE /report-templates/{id}`<br>• `GET /report-templates/{id}/file`<br>• `GET /report-exports/{id}/file`<br>• `GET`/`POST /monthly-reports?classId`, `/generate`<br>• `GET /monthly-reports/{id}`<br>• `PUT …/{id}/comment`<br>• `POST …/{id}/regenerate`<br>• `POST /monthly-reports/publish` (body `reportIds` lạ)<br>• `POST …/{id}/unpublish`<br>• `GET …/{id}/pdf`<br>• `GET /monthly-reports/pdf-zip?classId`<br>• student `GET /student/monthly-reports/{id}/pdf` |
  | `{T}ScreenFeaturesIsolationTest.java` | • `PUT /teacher/leads/{id}`<br>• `DELETE /teacher/profile/experiences/{id}`<br>• `GET /student/invoices/{id}/pdf` (cả `paymentId` của phiếu khác) |
  | `{T}RemainingFeaturesTest.java` | • `POST /notifications/{id}/read` (thông báo của người dùng khác) |

- **Ghi chú:** `SystemPaymentSettingsTest` thuộc task admin PayOS, không làm ở gói này. Nếu test phát hiện endpoint trả khác 404 thì đó là bug thật: tester ghi vào `.claude/TEST_REPORT.md` và Coordinator mở gói sửa riêng.
- **Phụ thuộc:** không phụ thuộc gói nào, chạy song song được. Nên chạy sớm để làm lưới an toàn cho các gói khác.

---

## 4. Việc ngoài code (VM / GitHub / pháp lý)

- [ ] **Commit task admin PayOS** (V9) trước khi chạy pipeline bảo mật (điều kiện ở đầu file).
- [ ] **Gói I:** tạo `DATA_ENCRYPTION_KEY` (`openssl rand -base64 32`), thêm vào `/opt/eduscrib/.env` trước khi deploy gói I. Lưu bản sao ở trình quản lý mật khẩu, **không** để cùng chỗ với backup.
- [ ] **Sau gói I** (log báo `0 legacy remaining`): xoay `JWT_SECRET` (`openssl rand -base64 48`), restart. Nếu từng nghi `JWT_SECRET` bị lộ thì xoay xong cũng nên bấm "Đăng xuất mọi nơi" cho admin.
- [ ] Kiểm `/opt/eduscrib/.env` không còn `ADMIN_RESET_PASSWORD` (SEC-29). Quyền tệp `.env` là `chmod 600`.
- [ ] **Backup (SEC-42):**
  - `chmod 600 /opt/eduscrib/backups/*`;
  - cài `age` (hoặc `gpg`) trên VM, mã hoá bằng public key; khoá riêng giữ ngoài VM;
  - tạo bucket Cloud Storage riêng có retention lock + service account chỉ có quyền ghi; cron đẩy bản mã hoá lên;
  - thử khôi phục 1 lần/quý;
  - phần script `backup.sh` (mã hoá + upload) làm sau khi chọn công cụ. Hiện gói A chỉ thêm `umask 077`.
- [ ] **GitHub (SEC-44):**
  - tạo secret `VM_KNOWN_HOSTS`: chạy `ssh-keyscan` từ máy tin cậy, đối chiếu fingerprint trong GCP console, **trước khi** merge phần workflow của gói A;
  - bật GitHub Environment `production` có required reviewer cho `workflow_dispatch`.
- [ ] **SMTP (SEC-43):** sau gói A, gửi thử 1 email thật (`MAIL_ENABLED=true`) để chắc nhà cung cấp hỗ trợ STARTTLS.
- [ ] **CSP:** theo dõi DevTools/console ở prod 1–2 tuần với report-only (gói A) rồi mới bật thật (gói B).
- [ ] **Pháp lý (SEC-55 / PRV-07), cần luật sư hoặc người phụ trách:**
  - xác minh văn bản hướng dẫn Luật BVDLCN 2025 (số 91/2025/QH15, hiệu lực 01/01/2026) và miễn trừ cho doanh nghiệp nhỏ/khởi nghiệp;
  - hồ sơ đánh giá tác động xử lý dữ liệu, và hồ sơ chuyển dữ liệu ra nước ngoài (VM ở `asia-southeast1`, Singapore);
  - quy trình + đầu mối báo vi phạm trong 72 giờ;
  - nội dung chính sách quyền riêng tư / điều khoản (đầu vào cho gói O1).
- [ ] **Tài liệu:** ghi PAY-05 (SEC-54) vào `docs/README.md` § Quyết định: khoản thu "qua PayOS" của học phí không phải bằng chứng độc lập. Không dùng làm doanh thu "đã xác minh".

---

## 5. Câu hỏi cho user

1. **Giáo viên đặt lại mật khẩu học viên username dùng chung (SEC-10, gói F).**
   - (a) Chặn khi học viên đang học > 1 giáo viên.
   - (b) Vẫn cho đặt lại, nhưng luôn thông báo in-app cho học viên + các giáo viên còn lại, và hiện banner "Mật khẩu vừa được thầy/cô X đặt lại" khi đăng nhập.
   - **Đề xuất: (b).** Với (a), học viên học nhiều giáo viên mà quên mật khẩu sẽ không ai đặt lại được (admin không có công cụ). (b) không chặn được hẳn việc chiếm tài khoản, nhưng ai cũng thấy được.
2. **Rate limit: in-memory hay thêm dependency (gói C/H).** Đề xuất: in-memory (`SlidingWindowLimiter`, không thêm dependency), vì hiện chỉ chạy 1 instance BE. Hệ quả: restart là mất bộ đếm; chạy nhiều instance thì phải chuyển sang Redis (cần dựng hạ tầng) hoặc Bucket4j (dependency mới).
3. **Xác minh email khi đăng ký bằng email/mật khẩu (SEC-01, dài hạn).** Gói E đã đóng lỗ chiếm trước: khi liên kết Google vào tài khoản chưa xác minh thì xoá mật khẩu và thu hồi phiên. Hệ quả: người tự đăng ký bằng mật khẩu, sau đó đăng nhập Google, sẽ mất đăng nhập bằng mật khẩu (có email báo, dùng lại được qua "Quên mật khẩu").
   - Có muốn thêm bước xác minh email (gửi link qua outbox, bảng token mới vì `email_verification_tokens` đã bị bỏ ở đợt gộp DB, cỡ M) không?
   - Đề xuất: **chấp nhận bản tối thiểu ngay**, xác minh email làm sau như một gói riêng nếu cần chống đăng ký rác.
4. **Cách khoá tài khoản khi nhập sai mật khẩu (H.5).** Hiện tại khoá tài khoản sau 5 lần sai (đã chốt ở gói 13), nên ai cũng khoá được tài khoản người khác, kể cả admin.
   - Đề xuất: khoá theo cặp (tài khoản, IP), 5 lần / 15 phút. Khoá thật cả tài khoản (DB) chỉ khi tổng ≥ 30 lần sai/giờ từ mọi IP.
   - Hệ quả: chủ tài khoản đăng nhập được từ IP khác trong lúc bị phá. Kẻ dò mật khẩu bằng nhiều IP có nhiều lượt thử hơn, nhưng vẫn bị trần 30/giờ.
5. **Tiếp tục lượt dở chỉ trên thiết bị đã bắt đầu (SEC-03, gói D).** Đề xuất: đồng ý. Hệ quả: học viên đổi máy hoặc xoá dữ liệu trình duyệt giữa giờ sẽ phải nhờ giáo viên bấm "Cho làm tiếp". Điều này đổi một phần hành vi của "Fix đợt 1 · gói 04" (tiếp tục bằng cách gõ lại tên).
6. **Bài tự ghép theo tên khi chuyển điểm (SEC-05, gói D).** Đề xuất: modal chuyển điểm báo "N bài tự ghép chưa xác nhận" + tuỳ chọn "Bỏ qua bài tự ghép chưa xác nhận" (mặc định tắt), và đánh dấu học viên có quá số lượt cho phép. Phương án chặt hơn: mặc định bỏ qua bài tự ghép chưa xác nhận; an toàn hơn nhưng giáo viên phải bấm xác nhận từng bài, mất bớt lợi ích của tính năng tự ghép (gói 08).
7. **Tính năng gói đang hiện trên bảng giá nhưng chưa chặn (SEC-19).** Đề xuất:
   - `MAX_RECEIPTS_PER_MONTH`: chặn **phát phiếu thu** (vẫn ghi tiền, không chặn PayOS).
   - `TEACHER_PUBLIC_PAGE`: chặn thật.
   - `CUSTOM_GRADEBOOK`: **bỏ khỏi bảng giá** hoặc định nghĩa lại là "mẫu bảng điểm + sao chép cấu trúc". Chặn tạo đầu điểm ở gói Free sẽ làm hỏng bảng điểm cơ bản.

   Hệ quả: giáo viên Free đang bật trang công khai sẽ bị ẩn trang. Cần báo trước theo chính sách đổi gói.
8. **Huỷ khoản thu PayOS đã nhận tiền thật (SEC-36).**
   - Đề xuất: vẫn cho huỷ, nhưng bắt buộc nhập lý do + cảnh báo "chỉ huỷ khi đã hoàn tiền" + đánh dấu checkout `NEEDS_REVIEW` + tạm dừng nhắc nợ tự động 30 ngày.
   - Phương án khác: cấm hẳn. Hệ quả: khi hoàn tiền thật thì không có cách sửa sổ sách.
9. **Xác nhận lại khi đổi tài khoản nhận tiền (SEC-11).** Đề xuất: tài khoản có mật khẩu thì nhập lại mật khẩu; tài khoản chỉ có Google thì đăng nhập Google lại (credential trong vòng 10 phút); luôn gửi email cảnh báo. Giáo viên sẽ thấy thêm 1 bước ở trang Cài đặt → Thanh toán.
10. **Nội dung chính sách quyền riêng tư / điều khoản (SEC-20).** Đề xuất: Claude soạn bản nháp theo NĐ 13 / Luật BVDLCN (vai trò EduScrib vừa là bên kiểm soát vừa là bên xử lý thay giáo viên, loại dữ liệu, thời hạn lưu, quyền của chủ thể), user hoặc luật sư duyệt. Chưa có nội dung đã duyệt thì không làm gói O1.
11. **Mức đồng ý của phụ huynh (SEC-21).** Đề xuất: bỏ tick sẵn; BE bắt buộc khi hồ sơ có thông tin phụ huynh hoặc tuổi < 16; học viên tự đăng ký thì hỏi "Bạn dưới 16 tuổi?" kèm ô xác nhận đã được bố mẹ đồng ý, chưa xác minh qua email phụ huynh. Mức chặt hơn (email xác nhận tới phụ huynh) cần migration và làm luồng đăng ký phức tạp hơn.
12. **Xoá và lưu dữ liệu (SEC-22/49/50; gắn với `docs/README.md` câu hỏi mở #1–#2).** Đề xuất:
    - purge giáo viên: ẩn danh mọi hồ sơ học viên "chỉ quản lý" của giáo viên đó, xoá lead/tệp/khoá PayOS/STK; giữ phiếu thu ẩn danh **5 năm** (nghĩa vụ kế toán, cần xác minh);
    - thời hạn lưu: lead đã đóng 365 ngày, tên người làm bài bằng link không ghép được 365 ngày, ảnh góp ý 180 ngày;
    - xuất dữ liệu cá nhân: làm cho học viên trước, giáo viên sau.
    - Hệ quả: dữ liệu bị xoá thì giáo viên không khôi phục được; UI phải sửa chữ cho khớp.
13. **Starter Redis không dùng (`spring-boot-starter-data-redis-reactive` + `-test`, SEC-52).** Đề xuất: giữ đến khi chốt Q2. Nếu chọn in-memory lâu dài thì xoá để bớt bề mặt phụ thuộc (Netty/Lettuce).
14. **Thứ tự làm việc.** Đề xuất: commit task admin PayOS trước, rồi chạy A → B → C → E → G → H → I → J → K → L → M.1 → N, gói P song song. Gói D/F/O chạy sau khi có câu trả lời. Có muốn thay đổi thứ tự không (ví dụ ưu tiên gói J vì liên quan tiền)?

---

## 6. Rủi ro chấp nhận / không sửa

| ID | Nội dung | Lý do chấp nhận |
|---|---|---|
| SEC-53 (TEN-11) | Đổi tên thử là biết trong lớp có ai | Đánh đổi có chủ đích: giáo viên cần phân biệt tên trong lớp. Lộ rất ít (chỉ tên bạn cùng lớp). |
| SEC-54 (PAY-05) | Giáo viên tự ký được webhook học phí của chính mình | Không vượt tenant, và giáo viên vốn đã ghi tay được khoản thu. Chỉ ghi tài liệu (§4). |
| SEC-51 (phần recovery code) | Recovery code admin băm SHA-256 không salt | Phải có cả DB lẫn mật khẩu admin. Đổi sang BCrypt phải sinh lại mã cho admin. Làm khi admin chủ động tạo lại mã. |
| SEC-52 (image digest, Caddy chạy root) | Image nền không pin digest | Chi phí cập nhật digest cao hơn lợi ích ở quy mô 1 VM. Xem lại khi có CI scan image. |
| SEC-38 (dữ liệu cũ) | `meetingUrl` cũ có thể có scheme lạ | React 19 chặn `javascript:` khi render. Validate mới chặn ghi tiếp. Không cần migration làm sạch. |
| SEC-24 (nhiều instance) | Cache phiên TTL 60 giây | Một instance thì có hiệu lực ngay nhờ `invalidate`. Nhiều instance thì trễ tối đa 60 giây, chấp nhận được. |
| Rate limit in-memory | Mất bộ đếm khi restart | 1 instance; kẻ tấn công không chủ động gây restart được. |
| SEC-47 (token trong path) | Nếu Caddy không lọc được `request>uri` theo prefix thì token công khai lộ trong access log | Log chỉ nằm trên VM, có xoay vòng; token lượt làm bài sống ngắn. |
| Khoá mã theo IP (gói C) | Cả lớp dùng chung NAT vẫn có thể bị một người phá | Phạm vi hẹp hơn hẳn chặn cả link; giáo viên tạo link mới được. Không có cách nào khác để giữ chặn dò mã 6 số mà không tạo oracle. |
