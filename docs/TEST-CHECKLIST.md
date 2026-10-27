# Checklist kiểm thử theo chức năng — màn hình, URL, luồng

Tổng hợp **mọi màn hình, URL và luồng** FE đang có (đối chiếu `fe/src/app/router.jsx` và từng page/modal, 2026-10-01).
Mỗi luồng ghi: vai trò, URL đi qua, các bước, kết quả mong đợi. Đánh dấu `[x]` khi đã test đạt; ghi lỗi ngay dưới dòng.

Ký hiệu: **GV** = giáo viên, **HV** = học viên, **AD** = admin, `→` = bấm/chuyển sang. Tên nút/tab viết đúng chữ trên giao diện.

---

## 0. Chuẩn bị

1. Chạy BE (`cd be` → `.\mvnw.cmd spring-boot:run`, profile `dev`) và FE (`cd fe` → `npm run dev`) → mở http://localhost:5173.
2. Tài khoản demo (trang `/login` có nút điền nhanh khi chạy dev):

   | Vai trò | Đăng nhập | Mật khẩu | Dùng để test |
   |---|---|---|---|
   | AD | `admin@eduscrib.local` | `Admin@123` | Toàn bộ `/admin` |
   | GV | `gv.ha@eduscrib.local` | `Teacher@123` | 3 lớp (theo buổi / tháng / gói), HV có & không tài khoản, phiếu quá hạn, bảng điểm, lead, gói PRO sắp hết hạn |
   | GV | `gv.duc@eduscrib.local` | `Teacher@123` | Lớp Tiếng Anh, trùng giờ thứ 2 với Minh Anh; yêu cầu mua gói Basic đang chờ AD |
   | HV | `minhanh` | `Student@123` | Đăng nhập username, học 2 GV |
   | HV | `hs.linh@eduscrib.local` | `Student@123` | Đăng nhập email |
   | HV | `giahuy` | `Student@123` | Lớp gói buổi (số buổi còn lại), yêu cầu vào Toán 6A đang chờ duyệt |
   | HV | `hocvienmoi` | `Student@123` | Chưa vào lớp nào (thử mã lớp) |
   | HV | `hocviencu` | `Student@123` | Không hoạt động 13 tháng (test dọn tài khoản) |

3. **Link làm bài không cần tài khoản**: tìm dòng `Demo test link` trong log BE, mã `123456`.
4. **Email**: mặc định không gửi thật, chỉ ghi vào bảng `platform.email_deliveries` + log BE. Muốn xem email thật: bật `MAIL_ENABLED=true` (mailpit/SMTP).
4b. **Profile & header (bảo mật gói A)**: BE không còn profile mặc định — `./mvnw spring-boot:run` / `start-dev.bat` vẫn chạy `dev`; chạy từ IDE phải thêm `--spring.profiles.active=dev`. Sau deploy kiểm header: `curl -I https://<domain>/` phải có `Strict-Transport-Security`, `X-Frame-Options: DENY`, `Permissions-Policy`, `Content-Security-Policy-Report-Only`, không có `Server`; mở DevTools xem cảnh báo CSP ở đăng nhập Google, quét OCR, VietQR (`/learn/tuition`, `/pay/:token`), PayOS return.
5. **Google**: nút "Tiếp tục với Google" chỉ hiện khi có `GOOGLE_CLIENT_ID`; không có thì bỏ qua các mục Google.
6. Nên test mỗi màn ở **desktop (≥1280px)** và **mobile (390px)** — mobile có drawer menu, HV có thanh điều hướng dưới.

---

## 1. Bản đồ URL (tất cả màn hình)

### 1.1. Công khai (không cần đăng nhập)
| URL | Màn hình | Ghi chú |
|---|---|---|
| `/` | Landing page | Header: Tính năng (`/#tinh-nang`), Module (`/#module`), Học viên & phụ huynh (`/#hoc-vien`), Bảng giá |
| `/bang-gia` | Bảng giá + FAQ | Giá gói lấy từ DB |
| `/t/:slug` | Trang giới thiệu GV + form đăng ký học | VD slug của cô Hà: xem ở `/app/settings/profile` |
| `/test/:token` | Phòng thi bằng link + mã | Link trong log BE |
| `/pay/:token` | Trang thanh toán phiếu học phí (PayOS) | GV lấy bằng "Sao chép link thanh toán" trong modal phiếu (mục 11.3); cần GV đã bật PayOS |
| `/payment/result?ref=…` | Kết quả thanh toán PayOS | PayOS chuyển về sau khi trả/huỷ |
| `/reset-password?token=…` | Đặt lại mật khẩu | Link trong email quên mật khẩu |
| `/*` (URL bất kỳ không tồn tại) | 404 | |

### 1.2. Chỉ cho khách chưa đăng nhập (đã đăng nhập → tự về trang chủ của role)
| URL | Màn hình |
|---|---|
| `/login` | Đăng nhập (tab Giáo viên / Học viên, bước 2FA cho admin) |
| `/register` | Đăng ký (chọn Giáo viên / Học viên) |
| `/forgot-password` | Quên mật khẩu |

### 1.3. Cần đăng nhập (mọi role)
| URL | Màn hình |
|---|---|
| `/change-password` | Đổi mật khẩu (hoặc bắt buộc đổi khi có mật khẩu tạm) |
| `/welcome` | Đặt tên hiển thị (HV đăng ký bằng Google) |

### 1.4. Giáo viên (`/app`, role TEACHER)
| URL | Menu | Màn hình / tab con |
|---|---|---|
| `/app` | Bảng điều khiển | Dashboard |
| `/app/classes` | Lớp học | Danh sách lớp (tab Đang mở / Đã kết thúc / Tất cả) |
| `/app/classes/:classId` | — | Chi tiết lớp: tab Tổng quan · Buổi học · Học viên · Học phí · Bảng điểm |
| `/app/schedule` | Lịch dạy & điểm danh | Xem Tuần / Tháng |
| `/app/students` | Học viên | Tab Danh sách học viên · Yêu cầu vào lớp |
| `/app/tests` | Bài kiểm tra | Danh sách (Tất cả / Đang mở / Đã đóng / Bản nháp) |
| `/app/tests/new` | — | Wizard tạo bài thi 3 bước |
| `/app/tests/:testId` | — | Chi tiết bài: tab Đề thi · Chia sẻ · Bài làm · Thống kê |
| `/app/question-bank` (`?missing=1`) | Ngân hàng đề | Cây phân vùng + câu hỏi (chế độ Danh sách / Đặt đáp án nhanh) |
| `/app/materials` | Tài liệu | Thư mục, tag, quét OCR |
| `/app/reports` (`?tab=excel`) | Báo cáo | Tab Báo cáo tháng · Mẫu Excel của tôi |
| `/app/tuition` (`?filter=…`, `?view=students`) | Học phí | View Phiếu học phí / Theo học viên; lọc Tất cả · Nháp · Chưa đóng · Quá hạn · Đã đóng |
| `/app/billing` | Gói & thanh toán | Mua/gia hạn gói EduScrib |
| `/app/leads` | Đăng ký học | Lead từ trang giới thiệu |
| `/app/settings` (→ `profile`) | Cài đặt | 4 tab: `/app/settings/profile` (hồ sơ, ảnh, kinh nghiệm), `/payments` (VietQR, PayOS, nhắc phí), `/calendar` (iCal), `/account` (gói, đổi mật khẩu, xoá tài khoản) |
| `/app/history` | Nhật ký thay đổi | Audit log của GV |
| `/app/feedback` | Góp ý | Gửi góp ý, xem trả lời |

### 1.5. Học viên (`/learn`, role STUDENT)
| URL | Menu | Màn hình |
|---|---|---|
| `/learn` | Tổng quan | Lớp tiếp theo, học phí, 7 ngày tới, kết quả |
| `/learn/schedule` | Lịch học | Tuần / Tháng, xin nghỉ, chuyên cần |
| `/learn/tests` | Bài kiểm tra | Tab Cần làm / Đã làm / Lỡ hạn |
| `/learn/tests/:testId/take` | — | Làm bài |
| `/learn/grades` | Bảng điểm | |
| `/learn/tuition` | Học phí | Phiếu, VietQR, gói buổi |
| `/learn/materials` | Tài liệu | |
| `/learn/reports` | Báo cáo tháng | |
| `/learn/join` | Vào lớp mới | Mã lớp, mã nhận hồ sơ |
| `/learn/profile` | Hồ sơ | Tên, email PH, iCal, xoá tài khoản |
| `/learn/feedback` | Góp ý | |

### 1.6. Admin (`/admin`, role ADMIN)
| URL | Menu | Màn hình |
|---|---|---|
| `/admin` | Tổng quan | Chỉ số, doanh thu gói, đăng ký mới, cơ cấu gói, email, lưu trữ |
| `/admin/users` | Người dùng | Danh sách + modal chi tiết / xử lý sự cố |
| `/admin/feedback` | Góp ý & lỗi | Thống kê + danh sách + modal xử lý |
| `/admin/plans` | Gói & giá | Giá, giới hạn, tính năng |
| `/admin/payments` | Thanh toán gói | Tab Chờ xác nhận / Tất cả |
| `/admin/payment-settings` | Cài đặt thanh toán | PayOS hệ thống + tài khoản nhận tiền mua gói (VietQR) |
| `/admin/cleanup` | Dọn tài khoản | Tab Không hoạt động / Yêu cầu xoá dữ liệu (NĐ 13) |
| `/admin/audit` | Nhật ký quản trị | |
| `/admin/security` | Bảo mật | 2FA, đổi mật khẩu |

### 1.7. Thành phần chung trong khung app (`/app`, `/learn`, `/admin`)
- Sidebar (desktop) / drawer "Mở menu" (mobile); HV mobile có thanh dưới: Tổng quan · Lịch · Kiểm tra · Điểm · Học phí · Thêm.
- **Chuông thông báo**: số chưa đọc, "Đánh dấu đã đọc hết", bấm 1 thông báo → đánh dấu đọc + chuyển tới trang liên quan.
- **Menu tài khoản** (avatar góc phải): Đổi mật khẩu → `/change-password`; Đăng xuất → `/login`. Nút đăng xuất cũng có ở chân sidebar.
- **Banner vượt giới hạn gói** (chỉ GV, mọi trang `/app`): khi số HV đang học / lớp đang mở / dung lượng vượt giới hạn (vd. gói trả phí hết hạn về Free) → banner viền cam "Tài khoản đang vượt giới hạn gói … 25/20 học viên đang học · …" + nút "Xem gói" → `/app/billing`; về dưới giới hạn → banner tự ẩn. HV/AD không thấy.

---

## 2. Phân quyền & điều hướng (guard)

- [ ] Chưa đăng nhập mở `/app`, `/learn`, `/admin` → về `/login`; đăng nhập xong quay lại đúng trang đã mở (nếu cùng role).
- [ ] GV mở `/learn/...` hoặc `/admin/...` → bị đẩy về `/app`. HV mở `/app` → về `/learn`. AD mở `/app` → về `/admin`.
- [ ] Đã đăng nhập mở `/login`, `/register`, `/forgot-password` → về trang chủ của role.
- [ ] Tài khoản có mật khẩu tạm (`mustChangePassword`) mở bất kỳ trang role nào → bị ép về `/change-password`.
- [ ] HV Google chưa đặt tên (`needsDisplayName`) → bị ép về `/welcome`.
- [ ] URL không tồn tại (VD `/abc`) → trang 404: "Về trang chủ", "Quay lại trang trước", 3 liên kết hữu ích (`/app`, `/learn`, `/bang-gia`).
- [ ] Dữ liệu cô lập tenant: GV Đức không thấy lớp/HV/phiếu của cô Hà (thử mở `/app/classes/<id lớp cô Hà>` khi đăng nhập thầy Đức → lỗi/không có dữ liệu).

---

## 3. Công khai (khách)

### 3.1. Landing — `/`
- [ ] Header: các link cuộn đúng mục `/#tinh-nang`, `/#module`, `/#hoc-vien`; "Bảng giá" → `/bang-gia`; "Đăng nhập" → `/login`; "Dùng thử miễn phí" → `/register`.
- [ ] Mobile: nút menu mở/đóng, khoá cuộn trang khi menu mở.
- [ ] Các section: Hero, Vấn đề, Môn học, Module, Cổng học viên, Testimonials, Bảng giá (thẻ gói từ DB), CTA cuối, Footer; animation khi cuộn.
- [ ] Chữ không còn nhắc rubric/tự luận/ma trận/bản đồ năng lực/nhắc lịch tự động; thẻ "Học viên & phụ huynh" nói đúng thông báo in-app + iCal.
- [ ] Thẻ gói: FREE hiện "Miễn phí", gói chưa có giá hiện "Sắp công bố", nút "Bắt đầu miễn phí"/"Chọn gói …" → `/register`.

### 3.2. Bảng giá — `/bang-gia`
- [ ] Dòng "Mọi gói đều có:" phía trên lưới; badge PRO ghi "Đề xuất" (không còn "Phổ biến nhất").
- [ ] Thẻ gói (giá tháng/năm, giới hạn HV/lớp, tính năng), 3 cam kết, FAQ 5 câu, CTA cuối.

### 3.3. Trang giới thiệu GV & đăng ký học — `/t/:slug`
Luồng: khách `/t/:slug` → điền form → GV thấy ở `/app/leads`.
- [ ] Hiện: danh xưng + tên, slogan, ảnh đại diện/ảnh bìa, màu chủ đạo, link Facebook/YouTube/Website (nếu có), mục "Bằng cấp & kinh nghiệm", "Các lớp học đang mở ghi danh" (chỉ lớp bật "Hiện lớp trên trang cá nhân"; học phí chỉ hiện khi bật "Hiện học phí…"; "Còn N chỗ").
- [ ] Nút "Đăng ký" / anchor `#dang-ky`, `#lop-hoc`, `#kinh-nghiem` cuộn đúng.
- [ ] Form: Họ tên PH (bắt buộc), SĐT, Email, Tên HV & lớp, Lớp quan tâm, Mục tiêu → "Gửi thông tin đăng ký" → màn cảm ơn.
- [ ] Mở trang: ô "Lớp quan tâm" là "Chưa chọn"; bấm "Đăng ký tư vấn lớp này" trên thẻ lớp thứ 2 → cuộn tới form và chọn đúng lớp đó.
- [ ] Chỉ nhập họ tên → lỗi đỏ dưới ô SĐT + focus; nhập email → lỗi biến mất. SĐT `0912.345.678`, `(+84) 912-345-678` gửi được; `0912 abc 678` bị từ chối.
- [ ] `/t/khong-ton-tai` → khối "Không tìm thấy trang giáo viên" + 2 nút (Về trang chủ / Đăng ký EduScrib), chỉ 1 request.
- [ ] Để trống họ tên → báo lỗi. GV tắt "Công khai trang giới thiệu" ở Cài đặt → trang không mở được.
- [ ] GV cô Hà vào `/app/leads` → lead mới ở trạng thái "Mới", dashboard `/app` hiện "N đăng ký học mới".

### 3.4. Làm bài bằng link + mã — `/test/:token`
Luồng: GV tạo link (mục 9.4) → khách mở link → nhập tên + mã → làm → nộp → kết quả → GV xem ở tab Bài làm.
- [ ] Màn vào phòng thi: tên bài, GV, thời gian, số câu, hạn nộp, quy chế. Bài chưa mở → "Bài mở lúc …"; bài đã đóng → "Bài kiểm tra hiện không mở".
- [ ] Thiếu họ tên / mã → lỗi; sai mã → toast lỗi.
- [ ] Đúng mã → làm bài: đồng hồ đếm ngược (nếu có giới hạn), danh sách câu, mỗi câu lưu tự động ("đang lưu" → "đã lưu").
- [ ] **F5 giữa chừng** → vẫn làm tiếp đúng lượt (token lưu trên trình duyệt).
- [ ] **Mất phiên (đóng tab / trình duyệt khác)** → mở lại link, nhập đúng họ tên (không phân biệt hoa thường) + mã → toast "Tiếp tục bài làm dở", câu đã chọn còn nguyên, không tốn thêm lượt; tab cũ lưu/tải tiếp → "Bài làm đã được mở ở nơi khác". Lượt quá hạn không mở lại được (đã nộp tự động).
- [ ] **Mất mạng khi làm bài** (DevTools → Offline): chọn đáp án → sau vài giây "Chưa lưu N câu" + nút "Thử lại", ô số câu viền đỏ; bật mạng → Thử lại → "đã lưu". Nộp khi còn câu chưa lưu → hỏi xác nhận; hết giờ thì nộp luôn.
- [ ] Vào sát giờ đóng (giờ đóng sớm hơn bắt đầu + thời lượng) → khối cam cảnh báo chỉ còn khoảng N phút.
- [ ] "Nộp bài" (nút trên và nút cuối trang) khi còn câu trống → hỏi "Còn N câu chưa làm. Vẫn nộp bài?".
- [ ] **Khoá sau khi đóng:** GV bấm "Đóng bài" (hoặc xoá bài) khi HV đang làm → HV chọn thêm đáp án thấy toast "Bài kiểm tra đã đóng" và chuyển sang kết quả; lượt dở đã được nộp/chấm tự động ở tab Bài làm. Đặt giờ đóng rồi chờ qua giờ + 30 giây → không lưu được nữa.
- [ ] Bài "đáp án sau khi đóng đề": sau giờ đóng, người đã nộp chưa thấy đáp án nếu còn người khác đang làm dở; hết lượt dở mới thấy.
- [ ] Số lượt = 1: nhập "Nguyễn An" rồi cùng tên viết dạng khác (chèn khoảng trắng thừa, dán ký tự ẩn) → vẫn báo hết lượt.
- [ ] **Khoá mã:** nhập sai mã 10 lần liên tiếp từ một máy → "Nhập sai mã quá nhiều lần…" (kể cả khi lần 11 nhập đúng); máy/IP khác (ví dụ 4G) vẫn vào được bằng mã đúng.
- [ ] Form bài (chọn "Hiện điểm và đáp án", bài không yêu cầu đăng nhập) hiện cảnh báo "Ai có link đều xem được đáp án ngay sau khi nộp".
- [ ] Hết giờ → tự nộp (job BE chạy mỗi 60 giây nộp các bài quá hạn).
- [ ] Kết quả hiển thị theo cài đặt "Sau khi nộp, học viên thấy": Ẩn điểm / Chỉ điểm / Điểm + đáp án / Điểm ngay, đáp án sau khi đóng đề.
- [ ] "Làm bài khác / làm lại" → về màn nhập mã; vượt số lượt cho phép → báo lỗi.
- [ ] Khối "Quy chế làm bài" chỉ còn 3 ý trắc nghiệm 1 đáp án (không còn "tự luận"/"điền đáp án"). ⚠ Trang đăng nhập nhắc "chấm tự luận theo rubric" — trong khi Khảo thí đã đổi sang **chỉ trắc nghiệm 1 đáp án** (V7). Có thể là chữ cũ cần sửa.

---

## 4. Tài khoản & đăng nhập

### 4.1. Đăng ký giáo viên — `/register`
- [ ] Chọn "Tôi là giáo viên / gia sư" → Họ tên, Email, Mật khẩu (≥ 8 ký tự, thanh độ mạnh), Nhập lại → tạo → vào `/app`.
- [ ] Email trùng → lỗi; mật khẩu < 8 / nhập lại không khớp → lỗi form.
- [ ] GV mới có gói Free (xem `/app/settings/account`, `/app/billing`).

### 4.2. Đăng ký học viên — `/register`
- [ ] Chọn "Tôi là học viên / phụ huynh" → **Tên học viên** (hint nhắc phụ huynh nhập tên con), Cách đăng nhập: **Tên đăng nhập** (4–30 ký tự `a-z 0-9 . _`, tự chuyển chữ thường) hoặc **Email** → tạo → vào `/learn/join`.
- [ ] Username sai định dạng / trùng → lỗi.
- [ ] Link "Đăng nhập ngay" → `/login`.

### 4.3. Đăng ký / đăng nhập Google (khi có `GOOGLE_CLIENT_ID`)
- [ ] `/register` chọn role rồi bấm Google → tạo tài khoản đúng role.
- [ ] `/login` bấm Google với email chưa có tài khoản → modal "Tạo tài khoản mới — Bạn là…" (Giáo viên / Học viên).
- [ ] HV Google lần đầu → `/welcome` "Chào mừng bạn đến EduScrib!" → đặt Tên học viên → về `/learn`. Mở `/welcome` khi đã đặt tên → tự về trang chủ.
- [ ] Email Google trùng tài khoản email/mật khẩu sẵn có → đăng nhập vào tài khoản đó (liên kết).

### 4.4. Đăng nhập — `/login`
- [ ] Tab **Giáo viên**: nhãn "Email". Tab **Học viên**: nhãn "Tên đăng nhập hoặc email", gợi ý "Phụ huynh đăng nhập bằng tài khoản của con", ghi chú nhờ thầy cô đặt lại mật khẩu.
- [ ] Đăng nhập GV → `/app`; HV bằng username (`minhanh`) và bằng email (`hs.linh@…`) → `/learn`; AD → `/admin`.
- [ ] Sai mật khẩu → thông báo lỗi trên form. Tài khoản bị AD khoá → không đăng nhập được.
- [ ] Sai 5 lần liên tiếp (kể cả **admin**) → lần sau báo "Tài khoản tạm khoá do nhập sai nhiều lần, vui lòng thử lại sau 15 phút", kể cả khi nhập đúng; hết 15 phút đăng nhập lại được (dev: mở khoá nhanh `update identity.users set locked_until = null, failed_login_count = 0 where …`).
- [ ] HV đăng nhập bằng mật khẩu tạm → mọi API ngoài `/auth/**` trả 403 `PASSWORD_CHANGE_REQUIRED` cho tới khi đổi mật khẩu (FE tự đưa về `/change-password`).
- [ ] Link "Quên mật khẩu?" → `/forgot-password`; "Đăng ký ngay" → `/register`.
- [ ] Khối "tài khoản demo" (chỉ dev) điền sẵn đúng thông tin.

### 4.5. Xác thực 2 lớp khi đăng nhập (admin đã bật 2FA — mục 14.8)
- [ ] Đăng nhập AD → màn "Bước 2/2 · Xác thực 2 lớp" → nhập mã 6 số từ app → vào `/admin`.
- [ ] Nhập **mã khôi phục** thay mã 6 số → vào được; dùng lại mã khôi phục đó lần 2 → bị từ chối.
- [ ] Mã sai → lỗi; "Quay lại đăng nhập" → về form.
- [ ] Mã sai tính chung bộ đếm với mật khẩu: 5 mã sai (kể cả qua nhiều lần đăng nhập lại) → tạm khoá 15 phút, mã đúng lúc này cũng bị từ chối (423).

### 4.6. Quên / đặt lại mật khẩu — `/forgot-password` → email → `/reset-password?token=…`
- [ ] Nhập email → màn "Kiểm tra hộp thư" (không lộ email có tồn tại hay không).
- [ ] Lấy link trong email (hoặc `platform.email_deliveries`) → `/reset-password?token=…` → mật khẩu mới + xác nhận → về `/login`, đăng nhập bằng mật khẩu mới được.
- [ ] Dùng lại link lần 2 / link quá 60 phút → lỗi. Mở `/reset-password` không có token → "Liên kết không hợp lệ hoặc đã hết hạn".
- [ ] Sau đặt lại, phiên đăng nhập khác bị đăng xuất.
- [ ] Nhập **email admin** → vẫn màn "Kiểm tra hộp thư" nhưng không có email nào được gửi (`platform.email_deliveries` không có dòng `PASSWORD_RESET` cho admin). Khôi phục admin: env `ADMIN_RESET_PASSWORD` + khởi động lại 1 lần → đăng nhập bằng mật khẩu mới, bị buộc đổi, `/admin/audit` có `PASSWORD_RESET_BY_SERVER`.

### 4.7. Đổi mật khẩu — `/change-password`
- [ ] Từ menu avatar → "Đổi mật khẩu": nhập mật khẩu hiện tại + mới + xác nhận → về trang chủ role. Sai mật khẩu hiện tại → lỗi. "Quay lại" → trang trước.
- [ ] **Bắt buộc đổi** (HV có mật khẩu tạm từ GV, hoặc AD bấm "Buộc đổi"): màn "Chào mừng …! Bước bắt buộc · Không thể bỏ qua", không có ô mật khẩu hiện tại, chỉ có "Đăng xuất" thay cho "Quay lại".

### 4.8. Đăng xuất & thông báo
- [ ] Đăng xuất từ menu avatar và từ chân sidebar → `/login`; bấm Back không vào lại trang cũ được.
- [ ] Chuông: badge số chưa đọc (>9 hiện "9+"), danh sách, bấm item → chuyển trang + hết chấm xanh, "Đánh dấu đã đọc hết".

---

## 5. Giáo viên — Bảng điều khiển `/app`

- [ ] Lời chào theo giờ + tên, số buổi dạy hôm nay, số phiếu quá hạn.
- [ ] 4 thẻ: Học viên đang học (số lớp mở), Buổi dạy tuần này, Đã thu tháng này, Còn phải thu.
- [ ] Nút "Lập phiếu học phí" → `/app/tuition`; "Lịch dạy & điểm danh" → `/app/schedule`.
- [ ] "Lịch dạy & điểm danh hôm nay": buổi đầu nổi bật, nút "Điểm danh" → `/app/schedule`, "Vào lớp" mở link online; "Xem cả tuần".
- [ ] Biểu đồ "Học phí đã thu 6 tháng qua" (tooltip Đã thu/Đã lập phiếu).
- [ ] "Cần xử lý gấp": N yêu cầu vào lớp → `/app/students`; N đơn xin nghỉ → `/app/schedule`; N đăng ký học mới → `/app/leads`; phiếu quá hạn → `/app/tuition?filter=overdue`; "Xem tất cả N phiếu quá hạn".
- [ ] "Chuyên cần 30 ngày" (vòng %, nhãn Tốt/Khá/Cần chú ý), "Xem chi tiết theo lớp" → `/app/classes`.
- [ ] "Cảnh báo chuyên cần": HV vắng > 2 buổi trong tháng, SĐT PH, nút gọi `tel:`.

---

## 6. Giáo viên — Lớp học

### 6.1. Danh sách lớp — `/app/classes`
- [ ] 4 thẻ thống kê (lớp đang dạy, HV theo học, sĩ số TB, lớp gần đầy ≥ 90%).
- [ ] Tab Đang mở / Đã kết thúc / huỷ / Tất cả (có đếm); ô tìm theo tên hoặc mã lớp; không thấy → "Không tìm thấy lớp phù hợp".
- [ ] Thẻ lớp: trạng thái, chip mã lớp (bấm → sao chép), lịch tuần, buổi tiếp theo, địa điểm, tiến độ buổi, HV đã nộp học phí tháng này, sĩ số/sức chứa, học phí; "Chi tiết lớp" → `/app/classes/:id`.

### 6.2. Tạo lớp — `/app/classes` → "Tạo lớp học mới"
- [ ] Modal 4 phần: Thông tin lớp (tên*, môn có gợi ý, khối, ngày bắt đầu*, ngày kết thúc, sĩ số, link online, địa điểm) · Lịch hằng tuần (thêm/xoá dòng Thứ–Bắt đầu–Kết thúc, tối thiểu 1) · Học phí (Theo buổi / Theo tháng / Gói trả trước, mức phí, số buổi gói, hạn đóng, tính tiền buổi vắng có/không phép (theo buổi) hoặc "Buổi vắng có trừ vào gói không?" — trừ buổi vắng không phép/có phép vào gói (gói trả trước; mặc định không trừ), ưu đãi đóng sớm % hoặc số tiền + số ngày) · Hiển thị & tuyển sinh (giới thiệu công khai, ghi chú nội bộ, hiện lớp / hiện học phí trên trang cá nhân, nhận yêu cầu bằng mã lớp).
- [ ] Tạo xong → chuyển tới chi tiết lớp; buổi học tự sinh 8 tuần tới.
- [ ] Ưu đãi % > 100 → lỗi. Đủ giới hạn số lớp đang mở của gói → báo lỗi "Gói hiện tại chỉ cho phép tối đa N lớp đang mở (đang có M)…"; lớp đã kết thúc → "Mở lại lớp" khi đã đủ giới hạn cũng bị chặn (tạm dừng ↔ mở lại không bị chặn).
- [ ] Tạo lớp trùng giờ lớp khác → vẫn tạo, toast vàng "Lịch trùng giờ với: <lớp> (N buổi, từ dd/MM HH:mm)…" (tối đa 3 lớp); sửa lớp / "Sửa lịch học hằng tuần" trùng giờ cũng báo như vậy.

### 6.3. Chi tiết lớp — `/app/classes/:classId`
Đầu trang: breadcrumb "Lớp học" → `/app/classes`; badge trạng thái, "Mã lớp: XXX" (sao chép), sĩ số, học phí; nút "Điểm danh buổi học" (mở thẳng modal điểm danh của buổi hôm nay / buổi gần nhất chưa điểm danh, không có thì → tab Buổi học), "Thêm học viên" (→ tab Học viên).

**Tab Tổng quan**
- [ ] "Sửa" → modal Sửa thông tin lớp (không có phần lịch) → lưu.
- [ ] Chuyên cần 30 ngày qua.
- [ ] Lịch tuần → "Sửa lịch" (chỉ lớp ACTIVE) → modal: "Áp dụng từ ngày" (≥ hôm nay) + các dòng lịch → "Lưu lịch mới" → buổi tương lai sắp xếp lại, buổi đã qua/đã điểm danh giữ nguyên.
- [ ] Mã lớp: sao chép; "Tạo mã mới" (mã cũ hết hiệu lực — HV nhập mã cũ bị từ chối); "Tạm ngừng nhận học viên mới" / "Mở nhận học viên mới".
- [ ] Trạng thái lớp: "Tạm dừng lớp" → "Mở lại lớp" (sinh lịch tiếp); "Kết thúc lớp" (hộp xác nhận "Các buổi tương lai sẽ bị huỷ."); "Huỷ lớp" (hộp xác nhận đỏ "Không thể hoàn tác.") → "Lớp không còn hoạt động". Lỗi → toast, hộp vẫn mở.

**Tab Buổi học**
- [ ] Bảng buổi sắp tới; "Xem buổi đã qua" / "Xem buổi sắp tới".
- [ ] "Thêm buổi" → Loại: Buổi dạy thêm / Buổi dạy bù (chỉ bật khi có buổi đã huỷ, chọn buổi cần bù) + ngày, giờ, nội dung, phòng → tạo; trùng giờ → toast cảnh báo nêu lớp trùng.
- [ ] Bấm 1 buổi → **modal điểm danh** (xem 6.4).

**Tab Học viên**
- [ ] "Thêm học viên có sẵn" → modal tìm theo tên → "Thêm" (không hiện HV đã trong lớp hoặc đã nghỉ hẳn).
- [ ] "Học viên mới" → modal Thêm học viên không tài khoản (lớp chọn sẵn).
- [ ] Mỗi dòng: Tài khoản (Có/Không), ngày vào lớp, có mặt/vắng, trạng thái; "Học phí riêng" (6.5), "Tạm nghỉ" ↔ "Học lại", "Nghỉ học" → hộp xác nhận có ô **Ngày nghỉ** (mặc định hôm nay, không chọn được ngày tương lai hay trước ngày vào lớp — BE trả 400) + ghi chú "phiếu đã lập không tự thay đổi"; nghỉ từ giữa tháng → lập phiếu tháng sau không có phiếu cho HV đó. Mobile: hộp là bottom sheet.
- [ ] Vượt giới hạn HV của gói → báo lỗi.

**Tab Học phí**
- [ ] "Giảm giá cả lớp": "Thêm giảm giá" (Giảm theo % / Giảm số tiền / Miễn phí số buổi, giá trị, lý do, từ ngày, đến ngày) → hiện trong danh sách; xoá (confirm).
- [ ] "Sao chép học phí" → chọn lớp nguồn (xem trước mức phí) → áp dụng từ hôm nay.
- [ ] "Lập phiếu theo kỳ" → modal (6.6); danh sách phiếu của lớp; bấm phiếu → modal chi tiết phiếu (11.3).

**Tab Bảng điểm** — xem mục 6.7.

- [ ] Tạm dừng lớp rồi "Mở lại lớp": các buổi tương lai bị huỷ do tạm dừng quay lại "Đã lên lịch"; buổi GV tự huỷ vẫn huỷ. Tab Buổi học: nhóm "Chưa điểm danh" (14 ngày gần nhất) ở đầu danh sách + dòng "N buổi chưa điểm danh".

### 6.4. Modal điểm danh (dùng chung ở chi tiết lớp và `/app/schedule`)
- [ ] Tiêu đề lớp · ngày, giờ, loại buổi, phòng. Sửa "Nội dung buổi học", "Phòng học", "Ghi chú".
- [ ] Mỗi HV 4 nút: Có / Trễ / Phép / Vắng; "Tất cả có mặt" chỉ điền HV chưa chọn và bỏ qua HV tạm nghỉ (badge "Tạm nghỉ"); HV có đơn nghỉ đã duyệt hiện sẵn "Phép"; đếm "N học viên chưa điểm danh" (không tính HV tạm nghỉ).
- [ ] Mobile: danh sách HV nằm trên cùng, khối "Nội dung & ghi chú buổi" gập sẵn, "Huỷ buổi học" ở cuối thân modal.
- [ ] HV có đơn xin nghỉ: badge "Xin nghỉ · Chờ duyệt", lý do, nút "Duyệt" / "Từ chối".
- [ ] "Lưu điểm danh" → buổi chuyển "Đã điểm danh", số liệu chuyên cần cập nhật.
- [ ] "Huỷ buổi học" (chỉ khi chưa điểm danh ai) → lý do (tuỳ chọn) → "Xác nhận huỷ" → buổi CANCELLED; mở lại → "Khôi phục buổi học".
- [ ] "Dời giờ" (cạnh "Huỷ buổi học", chỉ khi buổi chưa điểm danh/chưa huỷ) → chọn ngày + giờ → buổi đổi giờ, dòng "Đã dời từ dd/MM/yyyy HH:mm"; trùng giờ buổi khác → toast cảnh báo; dời về đúng giờ gốc → mất dòng "Đã dời"; mở lại lớp (tạm dừng → mở) không sinh buổi ở giờ gốc.
- [ ] Sửa điểm danh đã lưu → ghi vào Nhật ký thay đổi (`/app/history`).

### 6.5. Modal "Học phí riêng · <tên HV>"
- [ ] Đầu modal: lớp, cách tính, học phí lớp, học phí HV này (gói: còn/nợ N buổi).
- [ ] Tab **Mức học phí**: học phí riêng (trống = theo lớp), vắng không phép / có phép: Theo lớp / Có tính / Không tính (ẩn với lớp theo tháng), ghi chú → "Lưu học phí riêng"; "Dùng mức của lớp".
- [ ] Tab **Tăng / giảm**: Giảm học phí (%, số tiền, miễn phí số buổi — "miễn phí số buổi" chỉ có ở lớp theo buổi; khoản cũ ở lớp tháng/gói ghi "(không áp dụng cho lớp theo tháng/gói)") / Tăng học phí (%, số tiền), giá trị, từ–đến ngày, lý do → thêm; xoá từng khoản.
- [ ] Tab **Thêm / bớt buổi**: Thêm buổi / Bớt buổi, số buổi (1–50), đơn giá (bắt buộc với lớp theo tháng; theo buổi trống = học phí mỗi buổi; gói thì không có), ngày, lý do* → khoản "Đã tính vào phiếu" không xoá được.
- [ ] Tab **Gói buổi** (chỉ lớp gói): Đã mua / Đã học / Thêm-bớt / Còn lại (hoặc Nợ), danh sách gói; hết gói → cảnh báo; "Lập phiếu gói mới" → tạo phiếu gói nháp (phát hành ở `/app/tuition`).

### 6.6. Modal "Lập phiếu học phí theo kỳ"
- [ ] Lớp: mặc định **"Tất cả lớp đang mở"** khi mở từ `/app/tuition` (lớp đang lọc nếu có; mở từ chi tiết lớp → chọn sẵn lớp đó), Từ ngày, Đến ngày (mặc định tháng trước; nút nhanh "Tháng trước" / "Tháng này") → "Tạo phiếu nháp" → toast "Đã tạo N phiếu nháp [ở K lớp] · bỏ qua: X đã có phiếu trùng/chồng kỳ, Y đang tạm nghỉ, Z không có buổi tính tiền, W còn buổi trong gói" (chỉ hiện lý do khác 0); không tạo được phiếu nào → "Không có phiếu mới — bỏ qua: …"; không có HV nào trong kỳ → "Không có học viên nào cần lập phiếu trong kỳ này".
- [ ] "Tất cả lớp đang mở": chỉ lập cho lớp Đang học + Tạm dừng (lớp Kết thúc/Huỷ không có phiếu mới — chọn đích danh lớp đã kết thúc vẫn lập được); lớp chưa thiết lập học phí → bỏ qua + toast cảnh báo "Chưa thiết lập học phí: Lớp A, Lớp B"; GV không có lớp mở → lỗi "Bạn chưa có lớp đang mở"; lập lại cùng kỳ → không trùng phiếu. Chọn đích danh lớp chưa có học phí → lỗi "Lớp chưa thiết lập học phí".
- [ ] HV tạm nghỉ không có phiếu; lớp theo buổi: HV không điểm danh tính tiền và không có điều chỉnh → không có phiếu (không còn phiếu 0 đ); lập lại kỳ chồng lấn kỳ cũ (vd. 15 → 14 tháng sau) → bỏ qua "đã có phiếu trùng/chồng kỳ"; huỷ phiếu cũ rồi lập lại được.
- [ ] Kiểm tra số tiền: theo buổi = số buổi tính tiền × đơn giá (± quy tắc vắng); theo tháng = mức tháng; dòng giảm giá lớp/riêng, tăng, thêm/bớt buổi xuất hiện đúng.

### 6.7. Bảng điểm (tab trong chi tiết lớp)
- [ ] Lớp chưa có đầu điểm: "Sao chép từ lớp khác", "Dùng mẫu của tôi", "Thêm đầu điểm".
- [ ] "Đầu điểm" → modal: tên*, trọng số %*, mô tả, cách lấy điểm: Giáo viên nhập / Tự tính từ điểm danh (chuyên cần, tối đa 1/lớp, không đổi sau khi tạo), "Bỏ 1 điểm thấp nhất".
- [ ] Phụ đề hiện tổng trọng số; ≠ 100% → "cần đủ 100% để tính điểm tổng".
- [ ] Mỗi đầu điểm: Công bố / Ẩn (icon mắt; công bố → HV nhận thông báo in-app), thêm cột điểm (+), sửa, xoá (confirm). Xoá cột điểm khi đầu điểm có > 1 cột.
- [ ] Nhập điểm 0–10 (chấp nhận `7,5` và `7.5`), ô đã sửa tô màu; Enter/↑/↓ chuyển HV, ←/→ ở mép ô chuyển cột; **dán vùng điểm từ Excel** (Ctrl+V) điền nhiều ô.
- [ ] Icon bóng thoại → "Nhận xét cho điểm" (≤ 500 ký tự; cần có điểm trước).
- [ ] "Lưu điểm (N)"; điểm ngoài 0–10 → "Điểm phải từ 0 đến 10".
- [ ] Cột TB mỗi đầu điểm, Điểm tổng (làm tròn 2 chữ số, chỉ khi đủ điểm/100%).
- [ ] "Công bố điểm tổng" / "Ẩn điểm tổng". Còn đầu điểm chưa công bố → nút khoá + gợi ý "Công bố các đầu điểm trước: …"; ẩn một đầu điểm (hoặc thêm đầu điểm) khi điểm tổng đang công bố → điểm tổng tự ẩn (toast báo).
- [ ] Công bố khi còn điểm chưa lưu → toast "Lưu điểm trước khi công bố"; công bố đầu điểm/điểm tổng có hộp xác nhận (số HV, số HV nhận thông báo).
- [ ] Gõ điểm rồi bấm tab khác / menu bên trái / F5 → hỏi "Còn N điểm chưa lưu…"; lưu xong thì không hỏi.
- [ ] Ô trống trong cột đã có điểm tô vàng (aria "thiếu điểm"); "—" ở Điểm tổng có tooltip lý do (thiếu đầu điểm nào / trọng số ≠ 100%); phụ đề "· N học viên còn thiếu điểm"; cột Điểm tổng cố định khi cuộn ngang.
- [ ] Học viên (`/learn/grades`) không thấy điểm tổng khi còn đầu điểm ẩn (kể cả lớp demo "Luyện thi vào 10 – Toán" sau V14).
- [ ] "Xuất Excel" → tải `bang-diem.xlsx`.
- [ ] "Lưu thành mẫu" (tên mẫu; trùng tên ghi đè) → lớp khác "Dùng mẫu của tôi" → chọn "Dùng mẫu này" / xoá mẫu.
- [ ] Đầu điểm chuyên cần tự tính đúng: 10 × (có mặt + trễ) / số buổi đã điểm danh, bỏ buổi vắng có phép.
- [ ] Modal đầu điểm có "Kỳ chấm điểm" (Không theo kỳ / Ngày / Tuần / Tháng / Quý / Năm / Chương trình học): Ngày, Tuần = ô ngày (Tuần: "Tính từ Thứ 2 đến Chủ nhật"); Tháng = chọn tháng + năm; Quý = chọn quý + năm; Năm = ô năm; Chương trình học = Từ ngày / Đến ngày (đến < từ → "Ngày kết thúc phải bằng hoặc sau ngày bắt đầu"; thiếu ngày → lỗi). Lưu → tiêu đề cột có badge kỳ ("Tháng 09/2026", "Tuần 38/2026", "Quý 3/2026", "05/09 – 20/12/2026"); mở lại modal giữ đúng kỳ; chọn "Không theo kỳ" → badge mất.
- [ ] "Sao chép từ lớp khác" / "Dùng mẫu của tôi" từ lớp có kỳ → đầu điểm lớp mới không có badge kỳ.

---

## 7. Giáo viên — Lịch dạy & điểm danh `/app/schedule`

- [ ] Điều hướng Tuần trước/sau, Tháng trước/sau, "Hôm nay", chuyển Tuần ↔ Tháng giữ ngày đang chọn.
- [ ] Thẻ tiến độ: "Đã điểm danh x/y buổi", % hoàn thành, số buổi trùng giờ ("hệ thống chỉ cảnh báo, không chặn").
- [ ] Panel ngày đang chọn: từng buổi (giờ, loại, "Trùng giờ", lớp, nội dung, phòng, trạng thái), "Vào lớp", "Điểm danh"/"Chi tiết" → modal điểm danh (6.4).
- [ ] Buổi đã dời giờ hiện dòng "Đã dời từ dd/MM HH:mm" trong panel ngày.
- [ ] Lưới tuần: chip buổi (màu theo trạng thái), bấm ngày để chọn, bấm chip mở modal. Lịch tháng: chọn ngày.
- [ ] "Thống kê chuyên cần tuần/tháng".
- [ ] **Đơn xin nghỉ**: danh sách chờ duyệt, "Xem cả đơn đã xử lý", "Duyệt" / "Từ chối". Duyệt đơn buổi đã bắt đầu → ghi "vắng có phép" ngay; buổi tương lai → chỉ ghi nhận.
- [ ] Cảnh báo chuyên cần (như dashboard).
- [ ] Thầy Đức: buổi thứ 2 của lớp Tiếng Anh và lớp cô Hà của Minh Anh — kiểm tra hiển thị trùng giờ ở phía HV (mục 13.2).

---

## 8. Giáo viên — Học viên `/app/students`

### 8.1. Danh sách
- [ ] 4 thẻ: Học viên đang học (+ mới trong tháng), Điểm TB ≥ 8, Cần hỗ trợ, Học phí chưa đóng.
- [ ] Tìm theo tên, mã HV, SĐT PH; lọc lớp; lọc học tập (Điểm TB ≥ 8 / Cần hỗ trợ / Vắng > 2 buổi/30 ngày); lọc học phí (Còn nợ / Có phiếu quá hạn / Đã đóng đủ); "Xoá bộ lọc".
- [ ] Cột: HV (mã, cách đăng nhập, PH), lớp đang học, Điểm TB (badge "Cần hỗ trợ" < 6,5), chuyên cần %, học phí còn nợ.
- [ ] "Xuất Excel" → `hoc-vien.xlsx` theo bộ lọc hiện tại.

### 8.2. Thêm / sửa học viên
- [ ] "Thêm học viên mới" → modal "Thêm học viên (không cần tài khoản)": tên*, ngày sinh, mã HV (trống = tự sinh HV-0001…), tên PH, SĐT PH (kiểm tra định dạng), email PH, thêm vào lớp, ghi chú riêng, ô "Phụ huynh đã đồng ý…" (NĐ 13).
- [ ] Icon bút → sửa: HV có tài khoản **không sửa được tên** (ô bị khoá); sửa mã HV, PH, trạng thái học với bạn (Đang học / Tạm nghỉ / Đã nghỉ), ghi chú; HV do GV tạo có ô "Gửi email nhắc cho phụ huynh".
- [ ] Đủ giới hạn học viên đang học của gói: thêm HV mới, chuyển HV "Đã nghỉ"/"Tạm nghỉ" về "Đang học", thêm HV đã nghỉ vào lớp, duyệt yêu cầu vào lớp của HV mới → báo lỗi "Gói hiện tại chỉ cho phép tối đa N học viên đang học (đang có M)…". Thêm HV đã nghỉ vào lớp khi còn chỗ → HV tự thành "Đang học".

### 8.3. Thao tác tài khoản HV
- [ ] HV đăng nhập bằng username → icon chìa khoá "Đặt lại mật khẩu" → confirm → modal mật khẩu tạm (Sao chép, hạn dùng) → HV đăng nhập bằng mật khẩu tạm → bị buộc đổi (4.7).
- [ ] HV do GV tạo, không tài khoản → icon link "Mã nhận hồ sơ" → modal mã 8 ký tự + hạn → HV dùng ở `/learn/join` (13.9).
- [ ] Icon gộp "Gộp hồ sơ" → chọn HV đích → lớp, điểm danh, học phí, điểm, bài làm chuyển sang; hồ sơ nguồn bị xoá. Hai hồ sơ cùng học 1 lớp → báo lỗi.

### 8.4. Tab Yêu cầu vào lớp
- [ ] Danh sách (HV, lớp xin vào, giờ gửi), badge số lượng trên tab; "Duyệt" → HV vào lớp; "Từ chối" → HV thấy "Bị từ chối" + lý do ở `/learn/join`.
- [ ] Ghi chú "Duyệt yêu cầu sẽ tính vào giới hạn số học viên của gói".

---

## 9. Giáo viên — Ngân hàng đề & Bài kiểm tra

### 9.1. Ngân hàng đề — `/app/question-bank`
- [ ] 3 thẻ: tổng số câu, câu thiếu đáp án, số phân vùng.
- [ ] **Phân vùng** (tối đa 5 cấp): tạo cấp 1 (icon thư mục +), chọn phân vùng → "Phân vùng con", "Sửa / chuyển" (đổi tên, đổi cha — không chọn được chính nó/con của nó, đổi môn; trống = thừa kế môn cha), "Xoá" (còn phân vùng con → không xoá được; có câu → chọn nơi chuyển câu).
- [ ] Cây: "Tất cả câu hỏi", các phân vùng (đếm gồm phân vùng con, chấm cam = có câu thiếu đáp án), "Chưa phân vùng".
- [ ] **Thêm câu hỏi**: phân vùng, độ khó 1–5, nội dung*, 2–6 phương án (thêm/xoá), bấm chữ cái chọn đáp án đúng (có thể để trống), lời giải, khối lớp, nguồn → "Lưu câu hỏi" / "Lưu & thêm câu tiếp".
- [ ] Sửa câu **đã dùng trong bài thi**: không thêm/bớt phương án, bắt buộc có đáp án. Đổi đáp án của câu đã có lượt trả lời → toast "Chấm lại" → bài làm cũ được chấm lại.
- [ ] Nhân bản, xoá câu (bài thi đã tạo vẫn giữ câu).
- [ ] **Dán nhanh nhiều câu**: chọn phân vùng, dán văn bản ("Điền ví dụ mẫu"), "Phân tích" → xem trước, sửa đáp án, bỏ câu lỗi định dạng (badge đỏ), câu chưa có đáp án (badge vàng) → "Lưu N câu vào ngân hàng" / "Sửa văn bản". Văn bản không nhận ra câu nào → báo lỗi.
- [ ] **Quét ảnh / file** (nút header, hoặc khối "Hoặc quét ảnh / file" trong Dán nhanh): ảnh chụp đề (điện thoại: nút "Chụp ảnh"), PDF có chữ (xuất từ Word), PDF scan, PDF > 30 trang (cảnh báo), `.docx` có bảng + danh sách tự đánh số, `.doc` (báo lỗi), `.txt`; chọn nhiều tệp → chữ nối đúng thứ tự; "Dừng" giữa chừng giữ phần đã đọc; đóng modal khi đang quét không lỗi console; sau đó "Phân tích" như thường.
- [ ] Lọc: tìm nội dung, độ khó, "Chỉ câu thiếu đáp án"; `/app/question-bank?missing=1` bật sẵn lọc này.
- [ ] Chế độ **Đặt đáp án nhanh**: bấm chữ cái → lưu ngay; đếm câu còn thiếu.
- [ ] Chọn nhiều câu (checkbox) → "Chuyển phân vùng", "Xoá", **"Tạo bài thi từ các câu này"** → `/app/tests/new` có sẵn các câu.
- [ ] Badge sử dụng: "N bài thi · x% đúng / y lượt".

### 9.2. Danh sách bài kiểm tra — `/app/tests`
- [ ] Thẻ: tổng số đề (đang mở/đã đóng/nháp), lượt làm tháng này (so tháng trước), điểm TB, Ngân hàng đề (bấm → `/app/question-bank` hoặc `?missing=1` nếu có câu thiếu đáp án).
- [ ] Tìm theo tên; tab Tất cả / Đang mở / Đã đóng / Bản nháp; cột tên & lớp (hoặc "Link tự do"; trên mobile card cũng hiện lớp / "Link tự do"), cấu trúc, thời gian & hạn, bài nộp, trạng thái; bấm dòng → `/app/tests/:id`.
- [ ] Nút "Ngân hàng đề", "Tạo đề thi mới" → `/app/tests/new`.

### 9.3. Tạo bài thi — `/app/tests/new` (wizard 3 bước)
- [ ] **Bước 1 Thông tin bài thi**: tên*, hướng dẫn, giao cho lớp (chip nhiều lớp), thời gian (trống = không giới hạn), số lượt mỗi người (1–20), mở từ / đóng lúc, "Sau khi nộp, học viên thấy" (mặc định "Hiện điểm ngay, đáp án sau khi đóng đề"; chưa đặt giờ đóng → ghi chú đáp án chỉ hiện khi bấm "Đóng bài"; chọn "Hiện điểm và đáp án" + số lượt > 1 → hộp cảnh báo vàng thay ghi chú, vẫn lưu được), "Điểm đưa vào bảng điểm" (Lượt cao nhất / gần nhất), trộn câu, trộn phương án, "Chỉ học viên đăng nhập của lớp". Thiếu tên → không qua bước 2.
- [ ] **Bước 2 Chọn câu hỏi**: "Chọn từ ngân hàng" (cây phân vùng, tìm, tick từng câu, "Chọn tất cả câu có đáp án (N)") hoặc "Lấy ngẫu nhiên" (dòng: phân vùng × độ khó × số câu, "Gồm cả phân vùng con", "Thêm dòng", "Bốc câu"; thiếu câu → danh sách "Ngân hàng chưa đủ câu"). Panel phải liệt kê câu đã chọn, bỏ từng câu; câu thiếu đáp án → "chỉ lưu nháp được".
- [ ] **Bước 3 Xem lại đề & điểm**: điểm mặc định 10 chia đều, sửa điểm từng câu, "Chia đều 10 điểm", lên/xuống, bỏ câu.
- [ ] "Lưu nháp" / "Lưu & phát hành" (bị khoá khi có câu thiếu đáp án hoặc điểm không hợp lệ) → chuyển `/app/tests/:id`. Phát hành bài giao lớp → HV nhận thông báo.
- [ ] Stepper bấm quay lại bước trước; "Huỷ" ở bước 1 → `/app/tests`.

### 9.4. Chi tiết bài — `/app/tests/:testId`
Đầu trang: trạng thái, lớp, thời gian, số câu/điểm, hạn đóng, số câu thiếu đáp án, chế độ hiện kết quả, chính sách điểm, trộn.
- [ ] "Cài đặt" → modal Cài đặt bài thi (cùng trường bước 1) → lưu.
- [ ] "Nhân bản" → mở bài mới (nháp).
- [ ] "Phát hành" (khoá khi chưa có câu/thiếu đáp án) ↔ "Đóng bài" ↔ "Mở lại".
- [ ] Xoá bài → modal nêu số bài làm bị ảnh hưởng (bài đang phát hành có bài làm: nút "Đóng bài thay vì xoá") → "Xoá bài" → về `/app/tests`.
- [ ] **Tab Đề thi**: xem đề kèm đáp án đúng; chưa ai làm → "Sửa đề" (Chọn câu hỏi / Sắp xếp & điểm → "Lưu đề"); đã có bài làm → badge "Đã khoá".
- [ ] **Tab Chia sẻ**: bài "Chỉ học viên đăng nhập" → chỉ có ghi chú hướng dẫn. Tắt tuỳ chọn đó → "Tạo link làm bài": mã tự đặt (chữ/số ≤ 12) hoặc trống = 6 số ngẫu nhiên → hiện link + mã **một lần**, sao chép link, "Sao chép tin nhắn gửi Zalo"; danh sách "Link đang hoạt động" → "Thu hồi" (người chưa làm không vào được). Bài chưa phát hành → ghi chú.
- [ ] **Tab Bài làm**: bảng người làm (bài qua link: "Làm qua link, chưa ghép học viên" hoặc "→ tên HV"), nộp lúc, thời gian làm, số câu đúng, điểm, thang 10, trạng thái. Bấm dòng → modal bài làm (đáp án đúng/sai/bỏ trống từng câu; với bài qua link: chọn "Người làm là học viên nào?" để ghép). Bài giao lớp: tên nhập khớp đúng 1 học viên (hoa/thường, khoảng trắng thừa không ảnh hưởng) → tự ghép, hiện "→ tên (tự ghép)"; trùng tên / không khớp / bài "Link tự do" → không ghép. Nút "Ghép tự động" chạy lại cho bài cũ (toast số bài ghép/chưa khớp). Mobile: thấy tên người làm + học viên đã ghép.
- [ ] "Chuyển điểm vào bảng điểm" lần 2 cùng đầu điểm → cập nhật đúng cột cũ (không thêm cột), modal báo "Đã chuyển vào cột …"; chọn đầu điểm khác của cùng lớp → lỗi 409 nêu cột cũ; có bài tự ghép → modal nhắc kiểm tra. Chấm lại câu hỏi của bài đã chuyển điểm → toast nhắc chuyển lại.
- [ ] "Xuất Excel" → `ket-qua.xlsx`.
- [ ] "Chuyển điểm vào bảng điểm": chọn lớp (nếu nhiều lớp), đầu điểm, tên cột → "Chuyển điểm" → toast số điểm chuyển, số bài bỏ qua (chưa ghép HV) → kiểm tra cột mới trong tab Bảng điểm của lớp.
- [ ] **Tab Thống kê**: hoàn thành %, điểm TB/cao nhất/thấp nhất (thang 10), phổ điểm, bảng theo từng câu (số lượt chọn mỗi phương án, tỉ lệ đúng, điểm TB).

---

## 10. Giáo viên — Tài liệu `/app/materials`

- [ ] "Tải lên" (chọn nhiều tệp) hoặc **kéo thả** vào khung → toast từng tệp; vượt dung lượng gói → lỗi.
- [ ] Thư mục: "Tất cả tài liệu", "Chưa xếp thư mục", cây thư mục (tạo thư mục mới — trong thư mục đang chọn, đổi tên, xoá). Đang ở 1 thư mục → "Tải cả thư mục (.zip)".
- [ ] Dung lượng đã dùng / giới hạn + phân loại Tài liệu / Ảnh quét / Khác.
- [ ] Tìm theo tên, mô tả, **chữ trong tài liệu**; lọc tag.
- [ ] **Quét tài liệu**: "Chụp / chọn ảnh" (mobile mở camera), bỏ trang, "Nhận dạng chữ" (Tesseract trên trình duyệt, thanh tiến độ; lần đầu cần mạng), sửa chữ nhận dạng, tên → "Lưu thành PDF" → tài liệu có badge "Có nội dung chữ"; tìm được theo chữ đã nhận dạng.
- [ ] Bấm tài liệu → modal: tab **Thông tin** (tên, thư mục, môn, mô tả, chọn tag / "Tag mới" → "Thêm", "Gợi ý tag" theo từ khoá, chữ trong tài liệu, "Xoá tài liệu", "Lưu thay đổi"); tab **Chia sẻ** (chọn cả lớp và/hoặc từng HV có tài khoản → "Lưu chia sẻ" → HV nhận thông báo); "Mở / tải tệp" (PDF/ảnh mở tab mới).
- [ ] Badge lượt xem/tải tăng sau khi HV mở tài liệu (mục 13.7).
- [ ] **Bảo mật tệp:** tải lên tệp `.svg` (hoặc `.html`) → ở `/learn/materials` bấm mở thì **tải về**, không mở tab; PDF/PNG thật vẫn mở tab. `curl -I` (kèm token) tới `/api/v1/teacher/materials/{id}/file` và `/api/v1/student/materials/{id}/file`: có `X-Content-Type-Options: nosniff` và `Content-Security-Policy: … sandbox`; tệp HTML đặt đuôi `.png` trả `application/octet-stream` + `attachment`.

---

## 11. Giáo viên — Học phí `/app/tuition`

### 11.1. View "Phiếu học phí"
- [ ] 4 thẻ: Tổng phải thu, Đã thu thành công (%), Chưa thanh toán (kèm số phiếu nháp), Quá hạn cần thu. Chọn "Kỳ thu tháng …" → thẻ lấy số liệu tổng hợp của kỳ.
- [ ] Lọc tab Tất cả / Nháp / Chưa đóng / Quá hạn / Đã đóng (URL `?filter=DRAFT|unpaid|overdue|PAID`), lọc kỳ thu, lọc lớp.
- [ ] Cột: mã phiếu, HV & lớp, kỳ, hạn đóng (đỏ khi quá hạn), phải đóng (+ "Đóng sớm: x đến ngày"), còn lại, trạng thái.
- [ ] "Phát hành N phiếu nháp" (theo lớp đang lọc) → hộp xác nhận "Học viên có tài khoản nhận thông báo; học viên không tài khoản cần bạn gửi tin nhắn/PDF" → "Phát hành" → HV nhận thông báo; lỗi → hộp vẫn mở.
- [ ] "Xuất Excel" → `hoc-phi.xlsx`; "Lập phiếu học phí kỳ mới" → modal 6.6.

### 11.2. View "Theo học viên" (`?view=students`)
- [ ] Mỗi HV/lớp: cách tính, học phí (mức riêng gạch mức lớp), khoản tăng/giảm, "+N buổi chờ tính", "Còn/Nợ N buổi" (gói), chưa đóng; "Điều chỉnh" / bấm dòng → modal Học phí riêng (6.5).

### 11.3. Modal chi tiết phiếu
- [ ] **Nháp**: "Sửa phiếu" (sửa dòng: loại, nội dung, số lượng, đơn giá; thêm/xoá dòng; ghi chú; tổng mới) → "Lưu phiếu nháp"; "Xoá nháp" (hộp xác nhận "Không thể hoàn tác."); "Phát hành" → HV có tài khoản: toast "…gửi thông báo cho học viên"; HV không tài khoản: toast nhắc bấm "Sao chép tin nhắn" để gửi phụ huynh. Sửa nháp giữ dòng "Thêm/bớt buổi" → khoản điều chỉnh vẫn "Đã tính vào phiếu"; xoá dòng đó → khoản điều chỉnh xoá được và được tính lại ở phiếu sau.
- [ ] **Đã phát hành**: phiếu kèm VietQR (theo tài khoản ngân hàng mặc định ở Cài đặt); "In"; "Tải PDF".
- [ ] Phiếu Chưa đóng / Đóng một phần còn nợ: **"Sao chép tin nhắn"** → clipboard có đoạn "Thông báo học phí – <lớp>", HV, kỳ, số tiền còn phải đóng, (giá đóng sớm), hạn đóng, ngân hàng – STK – chủ TK, nội dung chuyển khoản = số phiếu, link QR, tên GV; không có clipboard → ô chữ chỉ đọc để tự chọn; chưa có tài khoản ngân hàng → toast cảnh báo thêm ở Cài đặt. "Mở ảnh QR" mở ảnh VietQR ở tab mới. Mobile: nút footer xếp dọc, ≥ 44px.
- [ ] "Ghi nhận thanh toán": số tiền (mặc định giá ưu đãi đóng sớm nếu còn hạn), **Ngày thu** (mặc định hôm nay, không chọn được ngày tương lai; chọn ngày trước → khoản thu ghi ngày đó, ưu đãi đóng sớm xét theo ngày thu), hình thức (Chuyển khoản / Tiền mặt / Khác), mã giao dịch → "Ghi nhận" → tạo phiếu thu; đóng một phần → "Đóng một phần"; đủ → "Đã đóng". Mobile: form 1 cột, nút "Ghi nhận" rộng toàn chiều ngang.
- [ ] Danh sách đã thanh toán: "Phiếu thu PDF", "Huỷ khoản thu" (hộp xác nhận nêu số tiền + ngày, ô "Lý do huỷ (tuỳ chọn)"). Khoản tự ghi qua PayOS hiện hình thức "PayOS". Huỷ khoản thu của phiếu đã áp "Ưu đãi đóng sớm" → dòng ưu đãi biến mất, tổng phải đóng trở lại như cũ, phiếu về "Chưa đóng"/"Đóng một phần", giá ưu đãi hiện lại nếu còn hạn.
- [ ] Hình thức ghi tay không có "PayOS". GV đã bật PayOS + phiếu còn nợ → khối "Sao chép link thanh toán" → link `/pay/<token>` (bấm lại → cùng link).
- [ ] "Huỷ phiếu" (chỉ khi chưa có khoản thu nào) → hộp xác nhận đỏ có ô "Lý do huỷ (tuỳ chọn)" (để trống → không ghi lý do).
- [ ] Vượt "Phiếu thu mỗi tháng" của gói → lỗi.
- [ ] Mọi sửa học phí/thanh toán xuất hiện ở `/app/history`.

---

## 12. Giáo viên — Báo cáo, Gói, Đăng ký học, Cài đặt, Nhật ký, Góp ý

### 12.1. Báo cáo tháng — `/app/reports`
- [ ] Chọn lớp, tháng (mặc định tháng trước, không quá tháng hiện tại) → "Tạo / cập nhật báo cáo" → bảng HV (chuyên cần, điểm tổng, nhận xét, Nháp/Đã gửi, "Không tài khoản · tải PDF gửi").
- [ ] Bấm dòng → modal: nhận xét GV → "Lưu nhận xét"; "Cập nhật số liệu"; "Lưu & gửi" → HV nhận thông báo; báo cáo đã gửi → "Thu hồi"; "PDF".
- [ ] Nội dung báo cáo: Chuyên cần (buổi, có mặt, vắng, %; danh sách buổi), Điểm đã công bố (+ điểm tổng), Bài kiểm tra trong tháng, Mức độ nắm vững theo phần kiến thức (Yếu/Trung bình/Tốt), Học phí, Nhận xét.
- [ ] "Gửi N báo cáo" mở hộp xác nhận nêu rõ bao nhiêu HV có tài khoản (nhận thông báo + email) và bao nhiêu HV không tài khoản (không nhận — tải PDF gửi); xác nhận → gửi hàng loạt các bản nháp.
- [ ] Modal báo cáo nháp: "Lưu & sang em tiếp theo" lưu nhận xét rồi mở em kế (em cuối: nút ẩn); "Em trước"/"Em sau" không lưu; đang có nhận xét chưa lưu mà đóng/chuyển em → hộp "Bỏ nhận xét chưa lưu?" ("Bỏ thay đổi" / "Tiếp tục viết").
- [ ] "Tải PDF cả lớp (.zip)" (chỉ hiện khi có báo cáo): tải file .zip, mỗi HV một PDF, bản nháp có hậu tố " (nhap)", tên trùng thêm (2), (3); lớp chưa tạo báo cáo → 400.

### 12.2. Mẫu Excel — `/app/reports?tab=excel`
- [ ] "Cách tạo mẫu": chọn loại dữ liệu → "Tải mẫu gợi ý", bảng các ô `{{...}}` hợp lệ.
- [ ] "Tải mẫu lên": tên, loại dữ liệu, tệp `.xlsx` → hợp lệ (toast xanh) hoặc lưu kèm lỗi (danh sách `Sheet!Ô: lỗi`). Mẫu demo có 1 mẫu cố ý lỗi → nút "Xuất" bị khoá.
- [ ] "Sửa" (đổi tên/loại/tệp), "Tải mẫu", xoá; vượt số mẫu của gói → lỗi; đếm "Đã dùng x/y mẫu".
- [ ] "Xuất" → chọn lớp / bài kiểm tra / khoảng ngày tuỳ loại → "Xem trước" (bảng xem trước, đổi tham số thì ẩn) → "Xuất Excel" → tải tệp.
- [ ] Mẫu loại "Bảng điểm" → "Xuất": dưới ô Lớp có "Đầu điểm đưa vào báo cáo" — chip từng đầu điểm (kèm badge kỳ); bấm lần lượt → số thứ tự 1, 2…; bấm lại bỏ chọn (số dồn lại); chọn quá 10 → "Chọn tối đa 10 đầu điểm"; "Bỏ chọn". Đổi lớp → bỏ hết lựa chọn. "Chọn theo kỳ" (loại kỳ + từ/đến ngày → "Chọn") chọn các đầu điểm có kỳ nằm trong khoảng, theo thứ tự thời gian; không có → toast thông tin. Lớp chưa có đầu điểm → "Lớp chưa có đầu điểm — báo cáo để trống các cột điểm."
- [ ] "Xem trước" mẫu gợi ý Bảng điểm (tải lại mẫu gợi ý mới có dòng `{{component_N.period}}`): cột điểm theo đúng thứ tự đã chọn, dòng trên tiêu đề cột là nhãn kỳ, HV chưa có điểm ở đầu điểm → ô trống; không chọn → theo thứ tự bảng điểm. "Báo cáo đã xuất" ghi "N đầu điểm". "Cách tạo mẫu" (Bảng điểm): đoạn giải thích đầu điểm thứ N + dòng `{{component_4…10.*}}`.
- [ ] "Báo cáo đã xuất" (giữ 24 giờ): trạng thái, "Tải" / "Hết hạn" / lỗi.

### 12.3. Gói & thanh toán — `/app/billing` (liên quan AD 14.5)
- [ ] Thẻ gói hiện tại (hiệu lực đến, giá đang giữ). Gói trả phí quá `current_period_end`: thẻ hiện Free + dòng "Gói X đã hết hạn ngày …" và nút "Gia hạn" (cuộn tới danh sách gói); `/app/settings/account` có dòng tương tự.
- [ ] Các gói: giới hạn, tính năng, badge "Đang dùng"; "Chọn gói tháng"/"Chọn gói năm" hoặc "Gia hạn 1 tháng/1 năm" → tạo yêu cầu → thẻ "Yêu cầu đang chờ thanh toán": QR VietQR, ngân hàng, STK, chủ TK, số tiền, nội dung CK (`ES…`), kỳ sử dụng; "Huỷ yêu cầu".
- [ ] Đang có yêu cầu chờ → nút mua khác bị khoá. Thầy Đức: đã có yêu cầu Basic đang chờ.
- [ ] "Lịch sử thanh toán": trạng thái Chờ xác nhận / Đã xác nhận / Không thành công (+ ghi chú AD).
- [ ] Sau khi AD xác nhận → gói đổi, nhận thông báo; gia hạn sớm cộng nối kỳ (không mất ngày còn lại).
- [ ] Panel "Mức sử dụng": học viên đang học / lớp đang mở / dung lượng (đã dùng / giới hạn; "Không giới hạn" khi gói không đặt); chi tiết dung lượng: tài liệu, mẫu báo cáo Excel, ảnh trang giới thiệu; dòng "Gói X: … + mua thêm: …". ≥ 80% → chip "Sắp đầy" (cam) + "Sắp hết dung lượng…"; = 100% → "Đã đầy" (đỏ) "không thể …"; > 100% → "Vượt giới hạn" + câu giữ dữ liệu.
- [ ] Thẻ "Dung lượng mua thêm": AD chưa tạo add-on và GV chưa có → "Chưa có gói dung lượng mua thêm". **Gói trả phí** (cô Hà): nút "Mua · <giá theo ngày còn lại> đến <hết kỳ gói>" (gói còn < 1 ngày → nút khoá + "Gói sắp hết hạn — gia hạn gói trước"); add-on đang có ghi "Gia hạn cùng gói". **Gói Free**: "Theo tháng …" / "Theo năm …"; add-on đang có có nút "Gia hạn tháng/năm". Mọi nút khoá khi có yêu cầu chờ.
- [ ] Catalog 4 bậc (DB sạch): thẻ hiện "Thêm 5/10/25/50 GB" (15.000/29.000/59.000/99.000 đ/tháng; năm 150.000/290.000/590.000/990.000 đ) theo thứ tự, mỗi thẻ có dòng "≈ … / GB / tháng", lưới 4 cột ở màn rộng. `/bang-gia`: bảng "Cần thêm dung lượng?" 5 dòng — dòng Free (dung lượng gói Free, 0đ, không có nút mua) + 4 bậc; ẩn khi chưa có add-on; mobile không cuộn ngang. DB dev cũ: sửa/tạo bậc ở `/admin/plans` (seeder không chạy lại); `/admin/plans` có cột "Giá/GB".
- [ ] Mua add-on → thẻ "Yêu cầu đang chờ thanh toán" mô tả "Dung lượng Thêm 5 GB · …" + dòng add-on; trả qua VietQR hoặc PayOS (nếu bật) → sau xác nhận giới hạn dung lượng tăng ngay, thông báo "Đã kích hoạt dung lượng mua thêm".
- [ ] Gia hạn gói khi đang có add-on: thẻ gói ghi "Kèm dung lượng mua thêm: +…/tháng hoặc +…/năm"; ô "Gia hạn kèm dung lượng mua thêm" (mặc định bật; bỏ chọn → chỉ trả giá gói). Sau xác nhận add-on hết hạn cùng kỳ gói mới.
- [ ] "Lịch sử thanh toán": cột Gói hiển thị mô tả ("Gói Pro · theo tháng + dung lượng Thêm 5 GB", "Dung lượng Thêm 5 GB · đến dd/MM/yyyy").

### 12.4. Đăng ký học — `/app/leads`
- [ ] 4 thẻ: Tổng đăng ký (+7 ngày), Chưa liên hệ, Đã ghi danh, Tỉ lệ chuyển đổi.
- [ ] Tìm tên/SĐT/email, lọc lớp quan tâm, lọc trạng thái; "Xuất Excel" → `dang-ky-hoc.xlsx`; "Xem trang giới thiệu" → `/t/:slug` tab mới.
- [ ] Thẻ lead: nút gọi `tel:` / `mailto:`, đổi trạng thái (Mới / Đã liên hệ / Đã ghi danh / Không học).
- [ ] "Thêm thành học viên" → tên HV, ghi danh vào lớp → tạo HV không tài khoản (PH = người liên hệ), lead → "Đã ghi danh", badge "Đã thành học viên"; HV xuất hiện ở `/app/students`.

### 12.5. Cài đặt — `/app/settings/*`
- [ ] `/app/settings` tự chuyển sang `/app/settings/profile`; thanh tab (Hồ sơ & trang giới thiệu · Thu học phí · Đồng bộ lịch · Gói & tài khoản) đổi trang con, tab active đúng khi tải lại URL; mobile: thanh tab cuộn ngang trong chính nó, trang không tràn ngang.
- [ ] **Tab Hồ sơ (`/profile`)**:
  - **Hồ sơ & trang giới thiệu**: họ tên*, email (khoá), SĐT, đường dẫn (slug — trùng → lỗi), danh xưng, số năm KN, slogan, giới thiệu ngắn/chi tiết, Facebook/YouTube/Website (phải `http(s)://`), màu chủ đạo, "Công khai trang giới thiệu" → "Lưu hồ sơ"; "Xem trang" → `/t/:slug` phản ánh thay đổi.
  - **Ảnh đại diện & ảnh bìa**: tải lên (JPG/PNG/WebP ≤ 5 MB; sai loại/quá lớn → lỗi), đổi, xoá.
  - **Bằng cấp & kinh nghiệm**: thêm/sửa/xoá (tên*, nơi, từ năm, đến năm, mô tả) → hiện trên trang công khai.
- [ ] **Tab Thu học phí (`/payments`)** — **Tài khoản nhận học phí (VietQR)**: thêm (ngân hàng, STK, chủ TK, mặc định), "Đặt làm mặc định", xoá → phiếu học phí dùng TK mặc định.
  - **Thanh toán online PayOS** (mục 18): chưa kết nối → giải thích + form Client ID / API Key / Checksum Key → "Kết nối"; đã kết nối → khoá dạng `••••1234`, URL webhook + "Sao chép", badge "chờ xác minh webhook" / "Đang hoạt động", lỗi gần nhất + "Xác minh lại", "Nhập khoá mới", "Ngắt kết nối" (confirm); danh sách "Thanh toán cần kiểm tra".
  - **Nhắc học phí tự động**: bật/tắt, nhắc trước hạn, nhắc quá hạn sau, lặp lại mỗi, số lần tối đa → "Lưu"; dòng ghi chú theo gói (có/không email).
- [ ] **Tab Gói & tài khoản (`/account`)** — **Gói đang dùng**: giá, hạn, thanh sử dụng (HV, lớp, phiếu thu/tháng, mẫu báo cáo); "Nâng cấp / gia hạn gói" → `/app/billing`.
- [ ] **Tab Đồng bộ lịch (`/calendar`)** — **Đồng bộ lịch (iCal)**: "Bật đồng bộ lịch" → link `…/api/v1/public/calendar/<token>.ics` hiện 1 lần, sao chép; thêm vào Google Calendar ("Từ URL") thấy buổi dạy; "Tạo liên kết mới" (link cũ ngừng), "Tắt đồng bộ". Có nút "Thêm vào Lịch iPhone" (`webcal://`; chỉ thử được ở môi trường deploy HTTPS) và hướng dẫn Google Calendar trên máy tính.
- [ ] **Tab Gói & tài khoản** — **Mật khẩu**: "Đổi mật khẩu" → `/change-password`.
- [ ] **Tab Gói & tài khoản** — **Xoá tài khoản & dữ liệu cá nhân**: "Yêu cầu xoá tài khoản" → lý do → "Gửi yêu cầu" → trạng thái "Đã gửi, chờ xử lý"; "Rút yêu cầu" (khi chưa xử lý). Xem mục 15.8.

### 12.6. Nhật ký thay đổi — `/app/history`
- [ ] Tab Tất cả / Điểm danh / Điểm / Học phí / Học viên / Gói; lọc lớp; phân trang Trước/Sau.
- [ ] Sau khi sửa điểm danh, sửa điểm, ghi nhận/huỷ thanh toán, sửa HV → thấy dòng mới (thời gian, thay đổi, lớp · HV, cũ → mới, người làm). Không có nút sửa/xoá.

### 12.7. Góp ý — `/app/feedback` (giống `/learn/feedback`)
- [ ] Loại (Báo lỗi / Góp ý tính năng / Câu hỏi), tiêu đề*, nội dung*, tối đa 3 ảnh PNG/JPG/WebP ≤ 5 MB (chọn tệp hoặc **dán Ctrl+V** vào form) → "Gửi góp ý".
- [ ] "Góp ý của bạn": trạng thái, ảnh đã gửi (mở xem), trả lời của "Quản trị viên".
- [ ] Gửi liên tục nhiều lần → bị giới hạn chống spam.

---

## 13. Học viên — `/learn`

### 13.1. Tổng quan — `/learn`
- [ ] HV chưa vào lớp (`hocvienmoi`) → "Bạn chưa ở lớp nào" → "Vào lớp bằng mã" → `/learn/join`.
- [ ] Thẻ "Lớp học tiếp theo" (hôm nay/ngày mai/thứ…, giờ, GV, "Trùng giờ với lớp khác", "Vào phòng học", "Xem tài liệu" → `/learn/materials`).
- [ ] "Thông báo học phí" (tổng chưa đóng, số phiếu quá hạn) → "Mở mã VietQR chuyển khoản" → `/learn/tuition`.
- [ ] "Buổi học 7 ngày tới" → "Xem lịch" → `/learn/schedule`.
- [ ] "Kết quả học tập": vòng chuyên cần, "Sổ điểm"/"Bảng điểm" → `/learn/grades`, "Bài kiểm tra" → `/learn/tests`.

### 13.2. Lịch học — `/learn/schedule`
- [ ] Gộp lịch mọi GV; Tuần/Tháng, trước/sau; lọc theo thầy cô/lớp (chỉ hiện khi học ≥ 2 lớp).
- [ ] Mỗi buổi: giờ, lớp, GV, loại buổi, phòng, ghi chú điểm danh, "Nghỉ" (buổi huỷ), trạng thái điểm danh, "Trùng giờ" (Minh Anh thứ 2), "Đã dời từ dd/MM HH:mm" (buổi GV dời giờ), nút vào phòng online.
- [ ] "Xin nghỉ" (buổi sắp tới, chưa kết thúc) → lý do* → "Gửi đơn" → badge "Đơn nghỉ · Chờ duyệt"; "Rút đơn xin nghỉ"; sau khi GV duyệt → "Đã duyệt", không xin lại được.
- [ ] "Chuyên cần của bạn": tỉ lệ, số Đúng giờ / Đi muộn / Có phép / Không phép, lịch sử ("Xem tất cả N buổi" / "Thu gọn").

### 13.3. Bài kiểm tra — `/learn/tests` → `/learn/tests/:testId/take`
- [ ] Tab Cần làm / Đã làm (bài đã chấm còn lượt nằm ở đây, vẫn có "Làm lại") / Lỡ hạn (chỉ hiện khi có bài); lọc lớp/GV.
- [ ] Thẻ bài: lớp, hạn (đỏ chỉ khi còn < 24 giờ; quá hạn ghi "Đã đóng …"; chưa mở có "Mở lúc …"), trạng thái lượt cuối, thời gian, "Lượt x/y", điểm lượt cuối /10; "Bài chưa mở hoặc đã đóng".
- [ ] "Làm bài ngay" / "Làm lại" → `/learn/tests/:id/take` hiện màn "Bắt đầu làm bài?" (thời gian, số câu, lượt thứ x/y, hạn, cách tính điểm, cảnh báo trừ lượt/lượt cuối) — kể cả mở thẳng URL; chưa bấm "Bắt đầu làm bài" thì GV chưa thấy lượt mới; "Để sau" về danh sách. "Làm tiếp" (lượt dở còn hạn) vào thẳng bài không hỏi; lượt dở quá hạn không hiện "Làm tiếp". Làm như 3.4 (lưu từng câu, đếm giờ, nộp) → kết quả theo cài đặt hiển thị; "← Bài kiểm tra" quay lại.
- [ ] "Xem kết quả" → modal kết quả.
- [ ] Bài hết lượt / quá hạn → không còn nút làm. Bài "chỉ HV đăng nhập" mà HV không thuộc lớp → không thấy.

### 13.4. Bảng điểm — `/learn/grades`
- [ ] Mỗi lớp: tên lớp, GV, điểm tổng (hoặc "Chưa công bố điểm tổng"), vòng "Cột đã công bố x/y".
- [ ] Luôn thấy tên + trọng số đầu điểm; đầu điểm chưa công bố → "Chưa công bố" (không lộ điểm); đã công bố → TB, các điểm nhỏ, nhận xét của GV.
- [ ] GV ẩn lại đầu điểm → HV không thấy điểm nữa.

### 13.5. Học phí — `/learn/tuition`
- [ ] Thẻ tổng: Tổng học phí, Đã đóng (%), Còn phải đóng (quá hạn) — gộp mọi GV.
- [ ] "Gói buổi": còn/nợ N buổi, đã mua/đã học/điều chỉnh (`giahuy`).
- [ ] Phiếu chưa đóng: số tiền, hạn, lớp · GV, "Quá hạn"; "Mở mã VietQR chuyển khoản" → modal phiếu có QR đúng số tiền + nội dung; "In phiếu", "Tải PDF"; từng khoản đã đóng → "Phiếu thu" PDF.
- [ ] "Lịch sử phiếu học phí". Không có phiếu nào cần đóng → "Bạn đã đóng đủ học phí". Phiếu nháp không hiện với HV.

### 13.6. Báo cáo tháng — `/learn/reports`
- [ ] Danh sách theo tháng (lớp, GV, chuyên cần, điểm tổng); bấm → modal nội dung báo cáo + "Tải PDF". GV thu hồi → báo cáo biến mất.

### 13.7. Tài liệu — `/learn/materials`
- [ ] Danh sách tài liệu được chia sẻ (GV, dung lượng, ngày, lớp hoặc "Chia sẻ riêng"), tìm, lọc; bấm → mở/tải (PDF/ảnh mở tab mới). GV xoá/bỏ chia sẻ → không còn thấy.

### 13.8. Vào lớp mới — `/learn/join`
- [ ] "Mã lớp (6 ký tự)" → "Gửi yêu cầu vào lớp" → "Yêu cầu đã gửi": Chờ duyệt / Đã vào lớp / Bị từ chối (+ lý do) / Đã huỷ.
- [ ] Mã sai / mã đã đổi / lớp tạm ngừng nhận → lỗi. Gửi trùng khi đang chờ → lỗi.

### 13.9. Nhận hồ sơ — `/learn/join` mục "Mã nhận hồ sơ"
- [ ] Nhập mã 8 ký tự GV tạo (8.3) → "Đã nhận hồ sơ, lịch sử học được giữ nguyên" → lớp, điểm danh, học phí, điểm của hồ sơ cũ hiện trong tài khoản; tên hiển thị là tên HV tự đặt. Mã hết hạn/đã dùng → lỗi.

### 13.10. Hồ sơ — `/learn/profile`
- [ ] Sửa tên hiển thị*, email phụ huynh → "Lưu thay đổi" → GV thấy tên mới.
- [ ] Mục Đăng nhập: cách đăng nhập (email hoặc username), hướng dẫn quên mật khẩu, "Đổi mật khẩu" → `/change-password`.
- [ ] Đồng bộ lịch iCal (như 12.5, lịch của mọi lớp).
- [ ] Sau "Bật đồng bộ lịch": hiện nút "Thêm vào Lịch iPhone" (`webcal://`) + hướng dẫn Google Calendar trên máy tính (webcal chỉ thử được ở môi trường deploy HTTPS, không thử được ở localhost).
- [ ] HV chưa có lớp (`hocvienmoi`): Lịch, Bài kiểm tra, Bảng điểm, Tài liệu, Báo cáo, Học phí đều hiện "Bạn chưa ở lớp nào" + nút "Vào lớp bằng mã"; có lớp nhưng rỗng thì giữ empty state riêng.
- [ ] Lịch tuần trên mobile (390px) chỉ liệt kê ngày có buổi + dòng "Không có buổi: …"; cả tuần trống → "Tuần này không có buổi học"; desktop vẫn lưới 7 ô.
- [ ] Thẻ "Chuyên cần của bạn" đổi số theo bộ lọc thầy cô/lớp; không lọc thì khớp số ở Tổng quan (kể cả khi GV huỷ buổi đã điểm danh); HV học > 1 thầy cô thấy tên thầy ở từng dòng.
- [ ] Không chữ bị cắt ở 390px: tên lớp hero Bảng điểm, "Buổi học 7 ngày tới", kỳ phiếu học phí (kỳ nguyên tháng hiện "Tháng MM/yyyy").
- [ ] Yêu cầu xoá tài khoản (như 12.5).

### 13.11. Góp ý — `/learn/feedback`
- [ ] Như 12.7.

### 13.12. Mobile học viên
- [ ] Thanh dưới 5 mục + "Thêm" (mở drawer có Tài liệu, Báo cáo tháng, Vào lớp mới, Hồ sơ, Góp ý).

---

## 14. Admin — `/admin`

### 14.1. Tổng quan — `/admin`
- [ ] 4 thẻ: Giáo viên, HV có tài khoản, Lớp học, Việc cần xử lý (= thanh toán chờ + yêu cầu xoá đang mở + góp ý mới; đỏ khi có yêu cầu xoá sắp/quá hạn).
- [ ] Card "Việc cần xử lý": 3 dòng (Thanh toán gói chờ xác nhận / Yêu cầu xoá dữ liệu kèm "Hạn gần nhất" + badge Sắp/quá hạn / Góp ý mới) với nút "Xem" tới màn tương ứng (yêu cầu xoá → `/admin/cleanup?tab=requests`); cả 3 = 0 → "Không có việc tồn đọng".
- [ ] "Doanh thu gói 6 tháng" (tooltip số thanh toán, GV mới); có yêu cầu chờ → nút "N chờ xác nhận · số tiền" → `/admin/payments`.
- [ ] "Tài khoản đăng ký mới" 30 ngày; "Cơ cấu gói" (tên gói, %, vòng tỉ lệ gói trả phí).
- [ ] "Email hệ thống" 30 ngày (đã gửi / lỗi / đang chờ); "Lưu trữ & hoạt động" (dung lượng theo loại tệp, HV hoạt động 7/30 ngày).
- [ ] AD **không** thấy dữ liệu điểm danh/học phí/điểm chi tiết của GV.

### 14.2. Người dùng — `/admin/users`
- [ ] Tìm email/tên đăng nhập, lọc vai trò, trạng thái (Đang hoạt động / Đã khoá / Chưa hoàn tất đăng ký / Đã vô hiệu), gói; phân trang; "Xuất Excel" → `nguoi-dung.xlsx`.
- [ ] "Chi tiết" / bấm dòng → modal: email, username, mật khẩu (đã đặt/chỉ Google), Google, phiên đang mở, thời điểm tạo/đăng nhập/hoạt động, dung lượng; GV thêm gói, số lớp, số HV.
- [ ] "Buộc đổi" (khoá khi chưa có mật khẩu/đã chờ đổi) → người dùng đăng nhập lần sau bị ép đổi (4.7).
- [ ] "Thu hồi phiên" → phiên khác hết hạn trong ≤ 15 phút.
- [ ] "Gỡ Google" (chỉ khi có liên kết).
- [ ] "Khoá" → người dùng không đăng nhập được → "Mở khoá" → đăng nhập lại được.
- [ ] Tài khoản admin không khoá/xoá được (không xuất hiện thao tác hoặc bị từ chối).
- [ ] Mọi thao tác ghi vào `/admin/audit`.

### 14.3. Góp ý & lỗi — `/admin/feedback`
- [ ] Thẻ thống kê (tổng, đang mở, báo lỗi, tính năng/câu hỏi), biểu đồ theo tháng theo loại, "Trang được báo nhiều nhất".
- [ ] Tab trạng thái Tất cả / Mới / Đang xem xét / Đã xử lý / Không xử lý; "Hiện cả góp ý đã gộp…".
- [ ] Bấm góp ý → modal: loại, trang gửi, ảnh chụp (mở xem), nội dung, các trả lời; "Gửi trả lời" → người gửi nhận thông báo + thấy ở trang Góp ý của họ.
- [ ] Đổi trạng thái + ghi chú nội bộ → "Lưu trạng thái" (người gửi thấy trạng thái, không thấy ghi chú).
- [ ] "Gộp vào góp ý trùng" → chọn góp ý gốc → "Gộp" (ẩn khỏi danh sách, góp ý gốc đếm "N trùng"); "Bỏ gộp".

### 14.4. Gói & giá — `/admin/plans`
- [ ] 4 gói Free/Basic/Pro/Studio: giá tháng/năm hiện hành, giá sắp áp dụng ("Giá mới … từ … (đã báo …)"), giới hạn, tính năng, số GV đang dùng.
- [ ] "Đặt / đổi giá": gói chưa có giá cho chu kỳ → áp dụng ngay; đã có giá → "Áp dụng từ ngày" phải ≥ hôm nay + 31 ngày → "Lên lịch giá mới" → GV đang dùng gói nhận thông báo (in-app + email), nhắc lại trước 7 ngày; GV trong kỳ đã trả giữ giá cũ.
- [ ] "Sửa giới hạn" (trống = không giới hạn; "Dung lượng lưu trữ (MB)" nhập theo MB, 1 GB = 1024 MB; thẻ gói hiển thị "5 GB") → kiểm tra GV bị chặn đúng khi vượt (số HV, lớp, dung lượng, phiếu thu/tháng, mẫu báo cáo). Giá trị âm → lỗi.
- [ ] Mục "Gói dung lượng mua thêm" dưới lưới gói: bảng tên, mã, dung lượng, giá tháng, giá năm, số GV đang dùng, trạng thái Đang bán/Ngừng bán; "Thêm gói dung lượng" (mã chữ in hoa — trùng mã → lỗi, tên, dung lượng GB, giá tháng/năm, thứ tự, đang bán); "Sửa" (không đổi mã). Ngừng bán → không còn ở `/bang-gia` và thẻ mua của GV; GV đang dùng vẫn gia hạn được.
- [ ] "Tính năng" (tick) → VD bỏ "Nhắc học phí qua email" → Cài đặt của GV ghi "chỉ nhắc trong ứng dụng".

### 14.5. Thanh toán gói — `/admin/payments` (đi cặp 12.3)
- [ ] Tab "Chờ xác nhận": GV, gói · chu kỳ, số tiền, nội dung CK, kỳ, thời điểm; "Xác nhận" (nhập mã GD ngân hàng tuỳ chọn) → gói GV được kích hoạt/gia hạn + thông báo; "Từ chối" (lý do GV thấy).
- [ ] Tab "Tất cả": lọc trạng thái, tháng; "Xuất Excel" → `thanh-toan-goi.xlsx` (cột Gói = mô tả). Cột "Hình thức": PayOS (tự động) / Chuyển khoản.
- [ ] Thanh toán dung lượng mua thêm: nhãn "Dung lượng" + mô tả "Dung lượng Thêm 5 GB · …"; Xác nhận → add-on của GV hoạt động; Từ chối → không tạo add-on.
- [ ] "Xác minh webhook PayOS" → toast kết quả + URL webhook hệ thống (chưa cấu hình ở Cài đặt thanh toán hoặc env → lỗi "Chưa cấu hình PayOS hệ thống"). Nút "Cài đặt thanh toán" → `/admin/payment-settings`.

### 14.5b. Cài đặt thanh toán — `/admin/payment-settings`
- [ ] Menu "Gói & doanh thu" → "Cài đặt thanh toán". Card "PayOS hệ thống": badge nguồn (Chưa cấu hình / Đang hoạt động + "Cấu hình trong app" hoặc "Biến môi trường"), khoá chỉ hiện `••••1234`, URL webhook (nút Sao chép), số link thanh toán gói đang mở.
- [ ] "Kết nối PayOS"/"Nhập khoá mới" → nhập 3 khoá → "Xác minh & lưu" → hộp nhập mật khẩu quản trị. Mật khẩu sai → lỗi "Mật khẩu không đúng", hộp vẫn mở (5 lần sai → khoá 15 phút như đăng nhập). Khoá sai/không có URL public → lỗi "Không xác minh được với PayOS: …", không lưu gì, cấu hình cũ vẫn chạy. Đúng (cần ngrok) → "Cấu hình trong app".
- [ ] "Xác minh lại webhook" → toast kết quả. "Ngắt kết nối" (chỉ khi cấu hình trong app) → hộp mật khẩu nêu số link sẽ huỷ + rơi về env hoặc chỉ còn VietQR.
- [ ] Card "Tài khoản nhận tiền mua gói": thẻ tài khoản hiện tại + chip nguồn (env trống → "Chưa có tài khoản nhận tiền"). Chọn ngân hàng (hoặc "Ngân hàng khác…" → nhập BIN 6 số + tên), STK, chủ TK (tự viết hoa khi rời ô) → QR xem trước đổi theo. BIN/STK sai → lỗi cạnh ô.
- [ ] "Lưu tài khoản" → hộp mật khẩu (nêu số yêu cầu chuyển khoản đang chờ) → lưu → GV `/app/billing` thấy tài khoản mới và QR mới. "Dùng cấu hình môi trường" → xoá cấu hình trong app.
- [ ] `/admin/audit` có "Kết nối PayOS hệ thống", "Ngắt PayOS hệ thống", "Đổi tài khoản nhận tiền gói", "Xoá tài khoản nhận tiền gói" — không chứa khoá hay STK đầy đủ.
- [ ] Mobile 390px: không cuộn ngang (URL webhook xuống dòng), hộp mật khẩu là bottom sheet.

### 14.6. Dọn tài khoản — `/admin/cleanup`
- [ ] "Chạy thử" → modal xem trước (không lưu gì): sẽ đánh dấu, chờ duyệt, sẽ xoá hẳn.
- [ ] "Quét ngay" → hộp xác nhận hiện "Sẽ đánh dấu N tài khoản… gửi email cảnh báo M" → bấm "Quét ngay" → toast "Đánh dấu N, gửi cảnh báo M" → `hocviencu` xuất hiện trạng thái "Đã cảnh báo".
- [ ] "Giữ lại" (Đã đánh dấu / Đã cảnh báo). "Duyệt xoá" chỉ bật sau 30 ngày kể từ cảnh báo ("Duyệt được từ …") → "Đã xoá mềm" (người dùng không đăng nhập được) → "Khôi phục" trong 30 ngày.
- [ ] "Hiện cả hồ sơ đã đóng".
- [ ] Người dùng bị cảnh báo **đăng nhập lại** → hồ sơ tự đóng (giữ tài khoản).
- [ ] Không bị đánh dấu: admin, GV có gói trả phí, HV còn học lớp nào.

### 14.7. Yêu cầu xoá dữ liệu (NĐ 13) — tab trong `/admin/cleanup`
- [ ] Danh sách yêu cầu (tài khoản, vai trò, gửi lúc, **Hạn xử lý** = gửi + 20 ngày kèm "còn N ngày"/"quá N ngày", badge đỏ ≤ 3 ngày, vàng ≤ 7 ngày; lý do, trạng thái); "Hiện cả yêu cầu đã xử lý".
- [ ] Người dùng gửi yêu cầu (4.x / `/app/settings/account`, `/learn/profile`) → admin nhận thông báo + email "Có yêu cầu xoá dữ liệu mới" (không kèm lý do), người gửi nhận thông báo "Đã nhận yêu cầu xoá dữ liệu" + thẻ hiện "Hạn phản hồi".
- [ ] Hộp xác nhận (`ConfirmDialog`) thay `window.confirm` ở "Duyệt xoá" (14.6) và modal người dùng (Buộc đổi / Gỡ Google / Khoá / Mở khoá).
- [ ] "Bắt đầu xử lý" → Đang xử lý; "Từ chối" (lý do bắt buộc → gửi thông báo + email); "Xoá tài khoản" (lời nhắn tuỳ chọn) → xoá mềm, khôi phục được ở tab Không hoạt động trong 30 ngày.

### 14.8. Nhật ký quản trị — `/admin/audit`
- [ ] Lọc thao tác (khoá/mở khoá, buộc đổi mật khẩu, thu hồi phiên, gỡ Google, xoá mềm, giữ lại, khôi phục, xoá hẳn, xác nhận/từ chối thanh toán, bật/tắt 2FA); phân trang; không sửa/xoá được.
- [ ] Action mới (gói 05): đổi giới hạn một gói ở `/admin/plans` → dòng "Đổi giới hạn gói" hiện "Học viên tối đa: 30 → 50" (null = "Không giới hạn"); đổi tính năng → "Đổi tính năng gói" (danh sách có dấu phẩy); đặt giá mới → "Đặt giá gói mới"; bấm Lưu không đổi gì → không thêm dòng; "Xuất Excel" ở `/admin/users` → "Xuất danh sách người dùng"; "Quét ngay" ở `/admin/cleanup` → "Quét tài khoản không hoạt động"; trả lời / đổi trạng thái / gộp góp ý → "Trả lời/Cập nhật/Gộp góp ý" (không lộ nội dung); admin đổi mật khẩu → "Đổi mật khẩu quản trị"; "Gỡ liên kết Google" ghi email đã che (`s***@gmail.com`); từ chối yêu cầu xoá dữ liệu không ghi lý do vào nhật ký.
- [ ] Gọi API thiếu/sai kiểu tham số (vd. `/teacher/monthly-reports` thiếu `classId`) → 400 với thông báo tiếng Việt, không có stack trace.

### 14.9. Bảo mật — `/admin/security`
- [ ] "Bắt đầu thiết lập" → khoá bí mật (nhóm 4 ký tự) + link otpauth → nhập mã 6 số → "Xác nhận và bật" → 8 mã khôi phục ("Sao chép mã khôi phục", "Đã lưu") → badge "Đang bật".
- [ ] Đăng xuất → đăng nhập lại phải qua bước 2FA (4.5).
- [ ] "Tắt xác thực 2 lớp" bằng mã hiện tại hoặc mã khôi phục (chỉ khi cờ bắt buộc tắt — dev mặc định).
- [ ] "Đổi mật khẩu" → `/change-password`.
- [ ] **Bắt buộc 2FA** (prod; dev thử: chạy BE với env `EDUSCRIB_ADMIN_REQUIRETWOFACTOR=true`, admin chưa bật 2FA): đăng nhập AD → tự vào `/admin/security`, banner vàng "Bắt buộc bật xác thực 2 lớp…", mô tả ghi "bắt buộc"; gõ `/admin/users` → bị đưa về `/admin/security`; API `/api/v1/admin/**` trả 403 `TWO_FACTOR_SETUP_REQUIRED`; chuông thông báo vẫn chạy. Thiết lập xong → lưu mã khôi phục → vào `/admin` được. Đã bật: không có khối "Tắt xác thực 2 lớp".
- [ ] Thẻ "Mật khẩu" ghi rõ tạm khoá 15 phút sau 5 lần sai và cách khôi phục bằng `ADMIN_RESET_PASSWORD`.

---

## 15. Luồng liên vai trò (end-to-end)

Mỗi luồng cần 2 trình duyệt/cửa sổ ẩn danh (1 GV/AD + 1 HV) để quan sát cả hai phía.

- [ ] **15.1 HV vào lớp bằng mã**: GV `/app/classes/:id` sao chép mã → HV `hocvienmoi` `/learn/join` gửi yêu cầu → GV thấy ở dashboard + `/app/students` tab "Yêu cầu vào lớp" → Duyệt → HV `/learn` có lớp, lịch, (thông báo chuông).
- [ ] **15.2 Nhận hồ sơ do GV tạo trước**: GV tạo HV không tài khoản + điểm danh vài buổi → "Mã nhận hồ sơ" → HV mới đăng ký `/register` → `/learn/join` nhập mã → thấy lịch sử; GV thấy HV giờ "Có tài khoản".
- [ ] **15.3 Lịch & điểm danh**: GV huỷ buổi / thêm buổi bù / đổi lịch tuần → HV `/learn/schedule` cập nhật (buổi "Nghỉ", buổi bù) và iCal tự cập nhật.
- [ ] **15.4 Xin nghỉ**: HV xin nghỉ → GV dashboard "N đơn xin nghỉ" → `/app/schedule` hoặc modal điểm danh → Duyệt/Từ chối → HV thấy trạng thái đơn; duyệt buổi đã bắt đầu → điểm danh "Phép".
- [ ] **15.5 Học phí**: GV lập phiếu kỳ → nháp → phát hành → HV `/learn/tuition` thấy phiếu + VietQR + thông báo → GV ghi nhận thanh toán → HV thấy "Đã đóng", tải phiếu thu PDF → dashboard GV "Đã thu tháng này" tăng.
- [ ] **15.6 Gói buổi trả trước** (`giahuy`): điểm danh trừ buổi → HV thấy "Còn N buổi" giảm → hết gói → GV "Lập phiếu gói mới" → phát hành.
- [ ] **15.7 Bài kiểm tra**: GV soạn câu → tạo bài giao lớp → phát hành → HV nhận thông báo, `/learn/tests` làm bài → GV tab Bài làm/Thống kê → "Chuyển điểm vào bảng điểm" → công bố đầu điểm → HV `/learn/grades` thấy điểm.
- [ ] **15.8 Bài làm bằng link**: GV tạo link + mã → khách làm ở `/test/:token` → GV ghép bài với HV → chuyển điểm → điểm vào bảng điểm + báo cáo tháng.
- [ ] **15.9 Chấm lại**: sau khi có bài làm, GV đổi đáp án đúng 1 câu trong ngân hàng → "Chấm lại" → điểm bài làm đổi; điểm đã chuyển vào bảng điểm cần chuyển lại.
- [ ] **15.10 Bảng điểm**: GV nhập điểm (chưa công bố) → HV chỉ thấy tên đầu điểm → công bố → HV thấy điểm + nhận xét → công bố điểm tổng → HV thấy điểm tổng.
- [ ] **15.11 Tài liệu**: GV tải lên + chia sẻ lớp / từng HV → HV nhận thông báo, mở được → GV thấy lượt xem/tải.
- [ ] **15.12 Báo cáo tháng**: GV tạo → nhận xét → gửi → HV `/learn/reports` xem + PDF → GV thu hồi → HV không còn thấy.
- [ ] **15.13 Tuyển sinh**: khách gửi form `/t/:slug` → GV `/app/leads` → đổi trạng thái → "Thêm thành học viên" → HV vào lớp.
- [ ] **15.14 Mua gói**: GV `/app/billing` tạo yêu cầu → AD `/admin/payments` xác nhận → GV gói mới + thông báo; AD từ chối → GV thấy "Không thành công" + lý do.
- [ ] **15.20 Mua dung lượng**: AD tạo add-on ở `/admin/plans` → GV Free (thầy Đức, huỷ yêu cầu Basic trước) mua "Theo tháng" → AD xác nhận → GV giới hạn dung lượng = gói + add-on, tải thêm tài liệu được; GV gói trả phí (cô Hà) mua → giá theo ngày còn lại, add-on hết hạn cùng gói; gia hạn gói kèm add-on → add-on kéo dài theo kỳ mới.
- [ ] **15.21 Vượt giới hạn sau hết hạn**: AD hạ giới hạn gói Free (vd. `MAX_OPEN_CLASSES` dưới số lớp của thầy Đức) hoặc để gói trả phí/add-on hết hạn → GV thấy banner vượt giới hạn; lớp/HV/tài liệu vẫn nguyên, vẫn điểm danh, thu học phí, HV vẫn tải tài liệu; tạo lớp/HV mới, tải tệp → báo lỗi; giảm bớt (kết thúc lớp, xoá tệp) → banner ẩn. Khôi phục giới hạn sau khi thử.
- [ ] **15.15 Đổi giá gói**: AD lên lịch giá mới → GV đang dùng gói nhận thông báo; GV đang trong kỳ đã trả vẫn giữ giá cũ (xem `/app/billing`, `/app/settings/account`).
- [ ] **15.16 Góp ý**: GV/HV gửi góp ý kèm ảnh → AD xem, trả lời, đổi trạng thái → người gửi nhận thông báo + thấy trả lời.
- [ ] **15.17 Xoá tài khoản theo NĐ 13**: HV/GV gửi yêu cầu → AD tab "Yêu cầu xoá dữ liệu" → Xoá tài khoản → người dùng không đăng nhập được → AD khôi phục trong 30 ngày.
- [ ] **15.18 Mật khẩu tạm**: GV đặt lại mật khẩu HV username → HV đăng nhập → buộc đổi → vào `/learn`.
- [ ] **15.19 HV học 2 GV** (`minhanh`): lịch gộp + đánh dấu trùng giờ, bộ lọc thầy cô/lớp ở lịch/điểm/bài kiểm tra/báo cáo/tài liệu; học phí tổng hợp theo cả 2 GV; GV này không thấy dữ liệu của GV kia.

---

## 16. Job tự động (giờ Việt Nam) — kiểm tra bằng log BE / dữ liệu

| Giờ chạy | Job | Kiểm tra |
|---|---|---|
| mỗi 60 giây | Tự nộp bài quá giờ | Bỏ ngang bài có giới hạn thời gian → sau hết giờ bài thành "Hết giờ"/đã chấm |
| mỗi 30 giây | Gửi email trong hàng đợi | `platform.email_deliveries` chuyển trạng thái; AD Tổng quan "Email hệ thống" |
| 00:30 hằng ngày | Sinh buổi học tới 8 tuần cho lớp đang mở | Lịch luôn có buổi 8 tuần tới |
| 03:00 hằng ngày | Dọn tài khoản không hoạt động (đánh dấu, cảnh báo, xoá hẳn sau 30 ngày xoá mềm) | `/admin/cleanup` |
| 03:30 hằng ngày | Xoá dữ liệu hết hạn lưu giữ | Log "Data retention deleted …" |
| mỗi giờ (phút 17) | Xoá tệp tạm hết hạn (VD báo cáo Excel đã xuất > 24 giờ) | "Báo cáo đã xuất" → "Hết hạn" |
| 07:30 hằng ngày | Nhắc gia hạn gói, hết hạn → về Free; nhắc gia hạn dung lượng mua thêm (chỉ GV gói Free, trước 7 ngày), add-on hết hạn → "Hết hạn" + thông báo | Cô Hà gói PRO hết hạn sau 5 ngày → thông báo nhắc; quá hạn → Free; add-on +5 GB của cô Hà hết hạn cùng gói |
| 08:00 hằng ngày | Nhắc học phí (trước hạn / quá hạn theo cài đặt GV) | HV nhận thông báo + email (nếu gói có tính năng email); HV không tài khoản không nhận |
| 08:00 hằng ngày | Nhắc đổi giá gói trước 7 ngày | GV nhận thông báo |
| 06:00 ngày 1 hằng tháng | Tạo bản nháp báo cáo tháng (không gửi) | `/app/reports` có bản nháp tháng trước |

---

## 17. Kiểm tra chung cho mọi màn

- [ ] Responsive 390px: không tràn ngang, bảng chuyển dạng thẻ trên mobile, vùng bấm ≥ 44px, modal cuộn được.
- [ ] Animation khi cuộn / chuyển trang không làm nội dung bị ẩn.
- [ ] Trạng thái rỗng (EmptyState), đang tải (skeleton), lỗi API (thông báo + thử lại) hiển thị đúng.
- [ ] Định dạng: tiền `vi-VN` (VD `150.000 ₫`), ngày `dd/MM/yyyy`, giờ `HH:mm`, điểm dùng dấu phẩy (`7,75`).
- [ ] Không lộ chữ kỹ thuật (`undefined`, `NaN`, mã enum như `PER_SESSION`, `FREE`).
- [ ] Mọi nút "Xuất Excel" / "Tải PDF" tải được tệp mở bằng Excel/trình đọc PDF, tiếng Việt không lỗi font.

---

## 18. Thanh toán PayOS (cần tài khoản PayOS thật hoặc sandbox)
Chuẩn bị: PayOS phải gọi được webhook → chạy ngrok trỏ cổng 5173 (Vite proxy `/api`), đặt `APP_URL` = `PAYOS_WEBHOOK_BASE_URL` = URL ngrok rồi chạy lại BE. Gói qua PayOS cần khoá tài khoản hệ thống: nhập ở `/admin/payment-settings` (được ưu tiên) hoặc đặt env `PAYOS_CLIENT_ID`, `PAYOS_API_KEY`, `PAYOS_CHECKSUM_KEY`.
- [ ] GV `/app/settings/payments` → "Thanh toán online PayOS" → nhập 3 khoá → "Kết nối" → badge "Đang hoạt động". Khoá sai → badge "chờ xác minh" + lỗi; "Xác minh lại".
- [ ] HV `/learn/tuition`: phiếu còn nợ có nút "Thanh toán qua PayOS" (thẻ phiếu + modal) → trang PayOS → trả → về `/payment/result` → "Thanh toán thành công" → "Về trang học phí": phiếu Đã đóng (hoặc Đóng một phần), có phiếu thu; GV nhận thông báo "Đã nhận … qua PayOS".
- [ ] Huỷ ở trang PayOS → `/payment/result?…cancel=true` → "Bạn đã huỷ thanh toán"; phiếu không đổi.
- [ ] Thêm `&status=PAID` vào URL kết quả của link chưa trả → vẫn "Đang chờ" (không tin query).
- [ ] VietQR trên điện thoại (`/learn/tuition` modal phiếu + `/pay/:token`): QR nằm trên bảng; có Ngân hàng / STK / Chủ TK / Số tiền / Nội dung CK, nút Chép hiện toast "Đã chép"; "Lưu ảnh QR" tải ảnh (hoặc mở tab ảnh khi bị chặn); "Gửi cho bố mẹ" chỉ hiện khi trình duyệt hỗ trợ; thẻ phiếu chưa đóng có dòng "Đóng trước …" khi còn ưu đãi; ô tiền không gãy dòng.
- [ ] Link công khai `/pay/:token` (mở ẩn danh): phiếu, học viên, kỳ, hạn đóng, VietQR, nút PayOS; phiếu đã đóng → "Phiếu đã được thanh toán đủ"; phiếu huỷ / token sai → "Link thanh toán không hợp lệ hoặc phiếu đã huỷ".
- [ ] GV ghi tay đủ tiền rồi người trả vẫn trả bằng link PayOS cũ → không ghi thêm, thẻ PayOS ở Cài đặt có dòng "Thanh toán cần kiểm tra" + thông báo GV.
- [ ] Gói: `/app/billing` → tạo yêu cầu → "Thanh toán qua PayOS" → trả → gói tự kích hoạt, lịch sử ghi "PayOS (tự động)"; khối VietQR vẫn hiện dưới "Hoặc chuyển khoản thủ công". Huỷ yêu cầu khi link PayOS đang mở → huỷ được. Admin "Xác minh webhook PayOS" ở `/admin/payments`.
- [ ] "Ngắt kết nối" → HV không còn nút PayOS; webhook cũ trả 404.
