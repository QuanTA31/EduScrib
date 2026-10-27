# Tài liệu sản phẩm EduScrib

`docs/` là **nguồn sự thật cho quyết định sản phẩm**. Quy tắc kỹ thuật + bản đồ code ở `.claude/rules/`; tóm tắt cho mỗi phiên làm việc ở `CLAUDE.md` (không cần đọc file này khi bắt đầu phiên — chỉ mở đúng mục khi cần). Hai nơi mâu thuẫn → hỏi người dùng, không tự chọn.

| File | Dùng khi |
|---|---|
| `README.md` (file này) | Cách chạy, tài khoản demo, **quyết định đã chốt**, câu hỏi còn mở |
| `PROGRESS.md` | Lịch sử, phạm vi đã làm theo module, migration, việc tiếp theo (bản đồ code + bẫy kỹ thuật đã chuyển vào `.claude/rules/`) |
| `features.md` | Đặc tả hành vi từng module (A, 1, 6, H, 5, 3, 4, 2, G, R, Z, X) |
| `auth.md` | Đặc tả đăng nhập, 3 dạng học viên, mật khẩu, làm bài bằng link + mã |
| `TEST-CHECKLIST.md` | **Kiểm thử thủ công:** bản đồ URL mọi màn hình + checklist từng chức năng/luồng theo vai trò |
| `PROJECT-STRUCTURE.md` | Cấu trúc dự án và chức năng từng thư mục/package (không được xoá file này) |

Ký hiệu: `P1` = MVP, `P2` = sau MVP, `P3` = tuỳ chọn; `?` = còn cần quyết.

## Chạy thử local
1. PostgreSQL có DB `eduscrib` (dev) và `eduscrib_test` (test). Mật khẩu DB đặt trong **`be/config/application.yml`** (copy từ `be/config/application.example.yml`; file này **đã gitignore, không commit**) hoặc qua env `DB_PASSWORD` (env được ưu tiên).
2. Backend: `cd be` → `./mvnw spring-boot:run` (PowerShell: `.\mvnw.cmd spring-boot:run`). Phải chạy từ thư mục `be/` để Spring Boot nạp `config/application.yml`. Profile `dev`: Flyway tạo schema, tạo admin duy nhất, seed dữ liệu demo nếu chưa có giáo viên nào.
3. Frontend: `cd fe` → `npm run dev` → http://localhost:5173 (Vite proxy `/api` → `localhost:8080`, cùng origin cho cookie refresh HttpOnly).
4. Làm mới dữ liệu demo: xoá 15 schema + `public.flyway_schema_history` trong `eduscrib`, chạy lại backend.
5. Test BE: `./mvnw test` (dùng mật khẩu trong `be/config/application.yml`; URL tự chuyển sang `eduscrib_test`). Screenshot UI (chạy bằng PowerShell để Git Bash không đổi đường dẫn `/app`): `node scripts/screenshot-app.mjs <tài khoản> <mật khẩu> /app '/app/tests/1@@Bài làm'` (`@@Tên nút/tab` = bấm trước khi chụp); landing: `node scripts/screenshot.mjs`; luồng làm bài bằng link: `node scripts/screenshot-test-link.mjs <link> 123456`.
6. Biến môi trường tuỳ chọn (thiếu vẫn chạy):

   | Biến | Tác dụng |
   |---|---|
   | `MAIL_ENABLED=true`, `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` | Gửi email thật. Mặc định chỉ ghi vào `platform.email_deliveries` + log |
   | `GOOGLE_CLIENT_ID` | Bật nút "Tiếp tục với Google" (OAuth client Web, origin `http://localhost:5173`). Trống = ẩn nút |
   | `BILLING_BANK_BIN`, `BILLING_BANK_NAME`, `BILLING_ACCOUNT_NUMBER`, `BILLING_ACCOUNT_HOLDER` | Tài khoản nhận tiền mua gói (VietQR). Dev có tài khoản demo BIDV. Dự phòng — cấu hình ở `/admin/payment-settings` được ưu tiên |
   | `APP_URL` | Địa chỉ web trong link email/iCal/bài test (mặc định `http://localhost:5173`). Bắt đầu bằng `https://` thì cookie refresh có cờ `Secure` |
   | `DB_POOL_SIZE` | Số kết nối DB tối đa mỗi instance (mặc định 10; số instance × pool phải nhỏ hơn `max_connections` của Postgres) |
   | `PAYOS_CLIENT_ID`, `PAYOS_API_KEY`, `PAYOS_CHECKSUM_KEY` | Tài khoản PayOS **của hệ thống** (my.payos.vn → Kênh thanh toán) để giáo viên trả tiền gói qua PayOS, gói tự kích hoạt. Trống (và chưa nhập ở app) = chỉ VietQR + admin xác nhận tay. Dự phòng — khoá admin nhập ở `/admin/payment-settings` được ưu tiên. Học phí dùng PayOS riêng của giáo viên (nhập trong app) |
   | `PAYOS_API_BASE_URL` | API PayOS (mặc định `https://api-merchant.payos.vn`) |
   | `PAYOS_WEBHOOK_BASE_URL` | Địa chỉ public PayOS gọi webhook về (mặc định = `APP_URL`). Dev cần URL public (vd. ngrok trỏ cổng 5173) mới nhận được webhook |
   | `STORAGE_ROOT` | Thư mục lưu tệp (mặc định `be/data/storage`, đã gitignore) |

### Deploy
- **Docker + CI/CD (máy nhà sau Cloudflare Tunnel, đang dùng):** `deploy/docker-compose.yml` + `.github/workflows/deploy.yml`; Dockerfile ở `be/`, `fe/`. Không service nào publish 80/443 — `cloudflared` ở `D:\HomeServer\edge` gọi vào `eduscrib-web:80` qua network ngoài `edge`, Cloudflare lo HTTPS nên `DOMAIN=:80`. Job `build` chạy trên GitHub (đẩy image lên GHCR), job `deploy` chạy trên self-hosted runner của máy nhà (nhãn `eduscrib`), không cần secret SSH nào. `.env` thật ở `D:\HomeServer\eduscrib\.env` (mẫu `deploy/.env.example`, không commit); DB `eduscrib` trống, profile `prod` (không seed demo), admin duy nhất tạo từ `ADMIN_EMAIL`/`ADMIN_INITIAL_PASSWORD`. Postgres publish `127.0.0.1:5433` (5432 để cho PostgreSQL dev trên máy). Backup: `deploy/backup.ps1` (Task Scheduler). Hướng dẫn: `docs/DEPLOY-HOME.md`, phần cài đặt máy ở `D:\HomeServer\README.md`.
- **Docker + CI/CD (Google Cloud VM):** phương án cũ, vẫn dùng lại được nếu có VM IP tĩnh. Khi đó `DOMAIN` là tên miền thật (Caddy tự xin Let's Encrypt), `.env` ở `/opt/eduscrib/.env`, deploy qua SSH với secret `VM_HOST`, `VM_USER`, `VM_SSH_KEY`, backup bằng `deploy/backup.sh` + cron. Hướng dẫn từng bước cho người mới dùng Google Cloud (đưa cho Claude chat để được dẫn dắt): `docs/DEPLOY-GCP.md`. Lưu ý: `.github/workflows/deploy.yml` hiện đã bỏ phần SSH, muốn quay lại phải lấy từ git history.
- Cách chạy thủ công (không Docker):
- Build: `cd be && ./mvnw clean package -DskipTests` → `target/be-*.jar`.
- Trên server: đặt `config/application.yml` (copy từ `be/config/application.example.yml`, điền DB, `jwt-secret`, admin, `app-url`, SMTP, billing) **cạnh file .jar**, rồi chạy `java -jar be-*.jar --spring.profiles.active=prod`. Có thể thay file bằng biến môi trường (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`…).
- **Bắt buộc `prod`**: app không còn profile mặc định — thiếu profile, hoặc `jwt-secret` là giá trị mẫu / ngắn dưới 32 byte thì không khởi động (`ProductionSafetyCheck`). Profile `dev` (seed dữ liệu demo, admin `Admin@123`) tự bật khi chạy `./mvnw spring-boot:run` / `start-dev.bat` (cấu hình trong plugin Maven); chạy từ IDE hoặc `java -jar` cục bộ phải thêm `--spring.profiles.active=dev`. Profile `prod` (`application-prod.yml`) tắt seed và giảm log.
- **PayOS:** đăng ký webhook hệ thống `{PAYOS_WEBHOOK_BASE_URL}/api/v1/public/payos/webhooks/system` — tự đăng ký khi admin kết nối khoá ở `/admin/payment-settings` (xác minh trước khi lưu nên cần URL public); dùng khoá env thì bấm "Xác minh lại webhook" ở `/admin/payment-settings` hoặc "Xác minh webhook PayOS" ở `/admin/payments`, hoặc nhập ở my.payos.vn. Webhook giáo viên được đăng ký tự động khi giáo viên kết nối ở `/app/settings`.
- **Admin bắt buộc 2FA ở `prod`:** trước khi deploy, chuẩn bị điện thoại có app Authenticator (Google/Microsoft Authenticator…) — lần đăng nhập đầu admin bị đưa vào `/admin/security` để thiết lập, lưu 8 mã khôi phục.
- **Quên mật khẩu admin** (không đặt lại qua email được): thêm `ADMIN_RESET_PASSWORD=<mật khẩu mới>` vào `/opt/eduscrib/.env` (hoặc env của jar), khởi động lại BE **một lần**, đăng nhập rồi đổi mật khẩu, sau đó **xoá biến** (log WARN nhắc). Mất cả điện thoại lẫn mã khôi phục 2FA: chạy SQL `delete from identity.two_factor_recovery_codes where user_id = (select id from identity.users where role = 'ADMIN'); delete from identity.user_two_factor_settings where user_id = (select id from identity.users where role = 'ADMIN');` rồi đăng nhập và thiết lập lại 2FA.
- **Rủi ro đã biết (bảo mật admin):** (a) ai biết email admin có thể cố ý nhập sai để khoá tạm admin lặp lại (5 lần → 15 phút, lặp mãi) — hướng xử lý sau: khoá/giới hạn theo IP hoặc thiết bị (chưa làm, cần hạ tầng); (b) `ADMIN_RESET_PASSWORD` **không gỡ 2FA** — mất cả điện thoại lẫn mã khôi phục thì chỉ còn cách sửa DB (SQL ở trên); quên xoá biến thì mỗi lần khởi động lại sau khi admin đổi mật khẩu sẽ đặt lại mật khẩu về giá trị trong biến (log WARN nhắc). Biến có mật khẩu không đạt chính sách thì bị bỏ qua (log ERROR), app vẫn khởi động.
- **Đổi `JWT_SECRET`** làm mất khả năng giải mã khoá PayOS của giáo viên (phải nhập lại ở Cài đặt), khoá PayOS hệ thống admin nhập trong app (rơi về env, nhập lại ở `/admin/payment-settings`) và secret 2FA của admin.
- Cookie refresh token tự bật cờ `Secure` khi `app-url` bắt đầu bằng `https://` (`AuthController.refreshCookie`); dev `http://localhost` không bật.

### Tài khoản demo (chỉ dev; trang /login có nút điền nhanh)
| Vai trò | Đăng nhập | Mật khẩu | Ghi chú |
|---|---|---|---|
| Admin (duy nhất) | admin@eduscrib.local | Admin@123 | dev không bắt đổi mật khẩu, không bắt 2FA; prod bắt buộc cả hai (`ADMIN_EMAIL`, `ADMIN_INITIAL_PASSWORD`) |
| Giáo viên | gv.ha@eduscrib.local | Teacher@123 | 3 lớp (theo buổi / tháng / gói), học viên có & không tài khoản, phiếu quá hạn, bảng điểm, lead, gói PRO hết hạn sau 5 ngày |
| Giáo viên | gv.duc@eduscrib.local | Teacher@123 | Lớp Tiếng Anh (Minh Anh học 2 giáo viên, trùng giờ thứ 2); yêu cầu mua gói Basic chờ admin |
| Học viên | minhanh | Student@123 | Đăng nhập bằng username |
| Học viên | hs.linh@eduscrib.local | Student@123 | Đăng nhập bằng email |
| Học viên | giahuy | Student@123 | Lớp gói buổi (Toán 3, xem số buổi còn lại); yêu cầu vào Toán 6A chờ duyệt |
| Học viên | hocvienmoi | Student@123 | Chưa vào lớp nào (thử mã lớp) |
| Học viên | hocviencu | Student@123 | Không hoạt động 13 tháng → admin bấm "Quét ngay" ở Dọn tài khoản |

Dữ liệu demo khác: bài "Kiểm tra 15 phút – Phân số" (Toán 6A) có bài làm của Minh Anh và bài làm bằng link "Hoàng Nam" chờ chấm tự luận; **link làm bài in trong log backend** (dòng `Demo test link`, mã `123456`); ngân hàng 12 câu / 3 chủ đề; bài "Luyện tập số nguyên" sinh ngẫu nhiên (nháp); 3 tài liệu chia sẻ cho lớp; 4 mẫu Excel (1 mẫu cố ý lỗi); báo cáo tháng trước Toán 6A (đã gửi Minh Anh, Bảo Lâm); học phí riêng (Đức Anh mức riêng, Tuấn Kiệt phụ thu, Khánh Linh thêm 2 buổi); giá gói demo 99k/199k/399k (chỉ dev).

## Quyết định đã chốt (người dùng xác nhận)
**Sản phẩm & vai trò**
- **Làm bài bằng link — vào lại lượt dở (2026-10-13):** nhập lại đúng họ tên + mã thì tiếp tục lượt đang dở trong thời gian làm bài; chấp nhận rủi ro bạn cùng lớp biết mã nhập tên người khác. Chi tiết: `docs/auth.md` §4.
- Khách trả tiền duy nhất là **giáo viên/gia sư tự do VN**; học viên miễn phí. Tiếng Việt, VND, `Asia/Ho_Chi_Minh`.
- Role `TEACHER`, `STUDENT`, `ADMIN`, mỗi tài khoản một role. **Không có role phụ huynh**: phụ huynh xem chung tài khoản học viên; email phụ huynh (tuỳ chọn) chỉ để nhận thông báo.
- Học viên là thực thể toàn cục, học nhiều giáo viên; dữ liệu giáo viên A không lộ cho giáo viên B. Ngân hàng câu hỏi riêng từng giáo viên.

**Danh tính & đăng nhập**
- Giáo viên: **Google hoặc email + mật khẩu** (không username). Học viên: **username + mật khẩu (không cần email)**, Google, hoặc email + mật khẩu; username duy nhất toàn hệ thống, chỉ học viên dùng.
- Học viên Google/email tự khôi phục mật khẩu; học viên chỉ có username thì **giáo viên đặt mật khẩu tạm**.
- Tên hiển thị do học viên tự đặt (Google buộc đặt lại ở `/welcome`); giáo viên không sửa, trừ hồ sơ do giáo viên tự tạo.
- **Hai ngoại lệ không cần đăng nhập:** (1) học viên không tài khoản do giáo viên tạo ("chỉ quản lý", **không nhận thông báo nào**); (2) làm bài bằng **link + mã + nhập tên**.

**Lớp, lịch, học phí**
- Tạo lớp = tạo lịch tuần (sửa được); lớp chạy tới khi giáo viên huỷ, ngày kết thúc tuỳ chọn. Buổi huỷ = `CANCELLED`, buổi bù tuỳ chọn.
- Học phí theo lớp: theo tháng / theo buổi / gói trả trước. Giáo viên tự quyết trừ buổi vắng (mặc định **không trừ**).
- **Học phí riêng từng học viên (2026-09-30):** mức riêng, tăng/giảm (% hoặc số tiền, theo khoảng ngày), thêm/bớt buổi **theo mô hình**: theo buổi = × đơn giá; theo tháng = giáo viên nhập đơn giá mỗi buổi, cộng/trừ vào phiếu tháng; gói trả trước = cộng/trừ số buổi còn lại, không tính tiền.

**Bảng điểm (Module G)**
- Thang 10; đầu điểm có **trọng số %**, gồm các điểm nhỏ do giáo viên tạo. Học viên luôn thấy tên đầu điểm; **điểm chỉ hiện khi giáo viên công bố theo từng đầu điểm, cho cả lớp**.
- Không xếp loại. Sửa điểm sau công bố không báo. Công bố chỉ thông báo in-app. Điểm tổng làm tròn **2 chữ số**.

**Khảo thí (Module 3, 2026-10-01 — đã làm, V7):** chỉ câu **trắc nghiệm 1 đáp án đúng**; ngân hàng đề chia **phân vùng dạng thư mục lồng nhau, thay "chủ đề"** (mỗi câu thuộc 1 phân vùng, mức nắm vững tính theo phân vùng); **bỏ** câu điền/tự luận/rubric/chấm tay, câu đúng/sai thành trắc nghiệm 2 phương án; điểm mặc định **10 chia đều**, giáo viên chỉnh được từng câu.

- **Tự ghép bài làm bằng link (2026-10-13, user chốt):** bài giao lớp, khi nộp nếu tên tự nhập khớp đúng 1 học viên đang học lớp được giao (không phân biệt hoa thường/khoảng trắng thừa) thì tự ghép; trùng tên/không khớp → giáo viên ghép tay; giáo viên đổi/bỏ ghép được. Không làm phương án "chọn tên trong danh sách lớp khi mở link" (lộ danh sách lớp).

**Báo cáo Excel (Module R, 2026-09-30):** giáo viên tự tạo `.xlsx`; cú pháp **`{{...}}`** — ô đơn `{{class.name}}`, dòng lặp `{{row.student_name}}`; thư viện Apache POI.

**Admin (Module Z)**
- **Chỉ 1 admin**, có sẵn từ lúc dựng hệ thống, không ai xoá/khoá/sửa; không có admin phụ.
- **Admin bắt buộc 2FA ở production (user chốt 13/10/2026):** cờ `eduscrib.admin.require-two-factor` (bật ở `prod`, tắt ở `dev`/`test`); admin chưa bật 2FA bị đưa vào `/admin/security` và API ngoài `/auth/**` trả 403 `TWO_FACTOR_SETUP_REQUIRED` cho tới khi bật xong; khi bắt buộc thì không tắt được 2FA. Admin cũng bị khoá tạm 15 phút sau 5 lần sai liên tiếp (mật khẩu + mã 2FA tính chung).
- **Admin không tự đặt lại mật khẩu qua email (13/10/2026):** khôi phục ngoài ứng dụng bằng `ADMIN_RESET_PASSWORD` (đặt biến, khởi động lại 1 lần, xoá biến) — mật khẩu mới phải đổi ở lần đăng nhập sau, mọi phiên cũ bị đăng xuất, ghi audit `PASSWORD_RESET_BY_SERVER`.
- Feedback chỉ từ người đã đăng nhập, có giới hạn chống spam.
- **Đổi giá:** người đang trong kỳ đã trả giữ giá cũ tới hết kỳ; thông báo **trước ≥ 1 tháng** (in-app + email, nhắc lại trước 7 ngày).
- **Dọn tài khoản (2026-09-30):** không hoạt động **12 tháng** → đánh dấu + cảnh báo → sau **30 ngày** admin duyệt xoá mềm → **30 ngày** sau xoá hẳn. Không đánh dấu: admin, giáo viên có gói trả phí, học viên còn học lớp nào. Đăng nhập lại = giữ tài khoản.

**Gói:** 4 mức Free / Basic / Pro / Studio; giá, giới hạn, tính năng cấu hình trong DB (admin chỉnh), **giá thật chưa chốt**.
- **Dung lượng — mô hình lai (2026-10-12):** mỗi gói có giới hạn học viên đang học + lớp đang mở + **dung lượng cơ bản** (`MAX_STORAGE_BYTES`); giáo viên **mua thêm gói dung lượng** (add-on, vd +5 GB / +20 GB; danh mục + giá VND do admin cấu hình) kèm **bất kỳ gói nào**. Add-on **gia hạn cùng kỳ gói chính**; gói Free không có kỳ → add-on có kỳ riêng tháng/năm. Luồng mua giống mua gói (yêu cầu → VietQR hoặc PayOS → admin xác nhận). Giới hạn hiệu lực = dung lượng gói + tổng add-on còn hạn (gói không đặt dung lượng = không giới hạn). Lý do: học viên là thước đo giá trị, dung lượng là chi phí thật.
- **Vượt giới hạn sau khi hết hạn/hạ gói (2026-10-12):** giữ nguyên dữ liệu, không xoá/khoá; vẫn xem, điểm danh, thu học phí, học viên vẫn tải tài liệu. **Chỉ chặn thêm mới** (học viên mới / kích hoạt lại, lớp mới / mở lại lớp, tải tệp) cho tới khi về dưới giới hạn; app giáo viên hiện **banner cảnh báo**.
- **Tệp tính vào dung lượng (2026-10-12):** tệp giáo viên tự tải lên — tài liệu, mẫu Excel báo cáo, ảnh đại diện/ảnh bìa trang công khai. **Không** tính tệp hệ thống sinh (phiếu thu PDF, file báo cáo xuất ra, PDF báo cáo tháng) và ảnh góp ý.

**Thanh toán tự động PayOS (2026-10-12):** làm cả hai luồng — **học phí** qua tài khoản PayOS **riêng của từng giáo viên** (tiền vào thẳng tài khoản giáo viên; webhook báo thành công → tự ghi nhận thanh toán + phiếu thu bằng luồng "Ghi nhận thanh toán" sẵn có; giáo viên chưa kết nối thì giữ VietQR thủ công) và **mua/gia hạn gói** qua tài khoản PayOS **của hệ thống** (env; tự kích hoạt/gia hạn; admin xác nhận tay ở `/admin/payments` giữ làm dự phòng; chưa cấu hình thì VietQR như cũ). Gọi PayOS bằng HTTP tự viết (`RestClient` + HMAC-SHA256 của JDK), **không** SDK `payos-java` hay dependency mới.

**Admin cấu hình thanh toán trong app (2026-10-16):** admin nhập khoá PayOS hệ thống và tài khoản nhận tiền mua gói ở `/admin/payment-settings`; cấu hình trong DB **ưu tiên** env (`PAYOS_*`, `BILLING_*` chỉ là dự phòng). Khoá PayOS được **xác minh với PayOS trước khi lưu** (sai → không lưu, cấu hình cũ vẫn chạy). 4 thao tác ghi (kết nối/ngắt PayOS, lưu/xoá tài khoản nhận tiền) bắt **nhập lại mật khẩu admin**, sai tính vào bộ đếm khoá đăng nhập; ghi audit không có khoá/STK đầy đủ. Mỗi link thanh toán gói **nhớ tài khoản PayOS đã tạo nó** — đổi khoá cùng Client ID thì link cũ chuyển sang khoá mới; khác Client ID thì link đang mở bị huỷ, khoá cũ giữ 7 ngày để nhận tiền đến muộn rồi xoá.

**Cơ sở dữ liệu (2026-10-13):** gộp migration V1–V17 thành baseline V1–V8 (mọi DB — dev, test, VM — reset một lần; riêng đợt này được sửa/xoá migration cũ, từ V9 lại không sửa migration đã chạy). Bố cục **6 schema**: `identity` (tài khoản + hồ sơ), `classroom` (lớp, lịch, điểm danh, lead), `learning` (khảo thí, bảng điểm, tài liệu, báo cáo), `finance` (học phí + PayOS), `subscription` (gói, dung lượng), `platform` (admin, audit, thông báo, tệp). Nguyên tắc: không gộp bảng nếu làm mất FK/CHECK — giữ 3 bảng giảm giá/phụ thu và bảng giới hạn/tính năng gói (không JSONB); bảng 1-1 chỉ có vài cột trạng thái thì gộp thành cột (nhắc nợ, phiếu thu, mã lớp, đáp án chọn); bảng không dùng thì bỏ (`email_verification_tokens`, `user_notification_preferences`, `teacher_student_comments`). Giữ tên `question_topics` (= phân vùng).

**Dependency đã duyệt (2026-09-30):** Apache POI, OpenPDF (BE); tesseract.js, jspdf (FE); `pdfjs-dist` (FE, duyệt 2026-10-12). Dependency khác phải hỏi trước.

## Câu hỏi còn mở
Code đang chạy theo **đề xuất** của Claude ở các điểm dưới đây; người dùng chưa xác nhận riêng.
1. **Xoá hẳn tài khoản học viên:** hiện giữ tên học viên trong dữ liệu học tập của giáo viên, chỉ xoá thông tin đăng nhập/liên hệ.
2. **Admin xem nội dung dữ liệu giáo viên** khi xử lý sự cố, hay chỉ số liệu tổng (hiện: chỉ số liệu tổng)? Giáo viên tự xuất/xoá toàn bộ dữ liệu?
3. **Bảng điểm:** điểm đầu điểm = trung bình điểm nhỏ; điểm tổng chỉ tính khi đủ điểm; điểm tổng có nút công bố riêng (đang làm như vậy).
4. **Module R:** xuất PDF từ mẫu, gửi báo cáo Excel qua email (chưa làm).
5. **Học phí:** màn học phí gộp mọi giáo viên cho học viên (hiện xem theo từng giáo viên).
6. **Làm bài bằng link:** mã sinh riêng mỗi link (6 số, giáo viên đặt được), mặc định 1 lượt/người, giáo viên chọn hiện kết quả — đang làm như vậy.
7. **Pháp lý NĐ 13/2023** (dữ liệu trẻ em, đồng ý phụ huynh): hiện có ô "đã có đồng ý của phụ huynh" khi giáo viên tạo hồ sơ; cần luật sư xác minh.
8. **Phạm vi:** bài tập về nhà, nhắn tin, Excalidraw, trợ giảng — giữ P3 hay bỏ; giá gói cụ thể.
9. **Bảng điểm — mâu thuẫn với quyết định đã chốt (2026-10-01):** màn Stitch có làm tròn tuỳ chọn và "điểm đạt"; quyết định cũ là *làm tròn 2 chữ số, không xếp loại*. BE đã có `PUT /teacher/classes/{id}/grade-settings` (0–2 chữ số, điểm đạt → Đạt/Chưa đạt) nhưng **mặc định giữ đúng quyết định cũ**. Cần chốt: giữ tuỳ chọn này hay bỏ? Bộ lọc học viên "Giỏi ≥ 8 / Cần hỗ trợ < 6.5" chỉ giáo viên thấy — có coi là xếp loại không?
11. **PayOS (2026-10-12), đang làm theo đề xuất:** (a) PayOS học phí dùng được ở mọi gói, kể cả Free (muốn giới hạn → thêm tính năng `PAYOS_TUITION` theo gói); (b) link thanh toán PayOS hết hạn sau 24 giờ (`eduscrib.payos.link-ttl-hours`); (c) thanh toán gói qua PayOS thiếu tiền → giữ chờ xác nhận cho admin xử lý tay, thừa tiền → vẫn kích hoạt và ghi chú; hoàn tiền làm thủ công ngoài hệ thống; (d) tiền PayOS đến phiếu đã đóng/đã huỷ hoặc vượt số còn phải thu → không ghi tự động, đánh dấu "cần kiểm tra" và báo giáo viên.
10. **Đề xuất của Claude khi làm theo màn hình (2026-10-01), cần xác nhận:** đầu điểm chuyên cần không tính buổi vắng có phép; ưu đãi đóng sớm chỉ áp khi phần còn nợ ≤ mức ưu đãi và thanh toán trong hạn; duyệt đơn xin nghỉ cho buổi tương lai chỉ ghi nhận (giáo viên vẫn điểm danh), buổi đã bắt đầu thì ghi "vắng có phép" ngay; job ngày 1 hằng tháng tự tạo bản nháp báo cáo tháng (không gửi).
12. **Dung lượng mua thêm (2026-10-12), đang làm theo đề xuất:** (a) admin đổi giá add-on áp dụng ngay cho yêu cầu mới, không báo trước 30 ngày như giá gói (kỳ đã trả giữ giá); (b) mua add-on giữa kỳ gói trả phí tính giá theo số ngày còn lại của kỳ, làm tròn lên 1.000 đ; (c) gia hạn/mua gói mặc định gộp mọi add-on đang dùng (giáo viên bỏ chọn được); (d) giáo viên chỉ có add-on (gói Free) vẫn có thể bị đánh dấu dọn tài khoản không hoạt động; (e) **catalog 4 bậc (2026-10-13):** +5/+10/+25/+50 GB, giá tháng 15k/29k/59k/99k, giá năm = 10× giá tháng, giá/GB giảm dần; `/bang-gia` thêm dòng "Free" chỉ hiển thị (dung lượng gói Free, 0đ, không mua được, không lưu DB). Đây là giá seed dev — giá thật chưa chốt, admin chỉnh ở `/admin/plans`; Free + bậc 50 GB (99k) rẻ hơn gói Pro (199k) nên cân nhắc tăng giá bậc cao nếu muốn tránh "né" nâng gói.
