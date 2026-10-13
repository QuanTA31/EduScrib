# Đặc tả xác thực & danh tính

Đã làm theo đặc tả này (2026-09-30). Quyết định đã chốt và câu hỏi còn mở: `README.md`. Ai đăng nhập hệ thống đều có tài khoản (không có phiên ẩn danh); hai ngoại lệ không cần đăng nhập ở mục 2. Bảng dữ liệu thật: migration Flyway `be/src/main/resources/db/migration/` (schema `identity`, `profile`, `assessment`).

## 1. Nguyên tắc
- Role hệ thống: `TEACHER`, `STUDENT`, `ADMIN`. **Không có tài khoản/role phụ huynh** — phụ huynh xem chung trên tài khoản học viên.
- **Giáo viên:** bắt buộc tài khoản; chỉ đăng nhập bằng **Google hoặc email + mật khẩu**; email luôn có và được xác minh.
- **Học viên vào hệ thống (đăng nhập) bắt buộc có tài khoản.** Ba cách: **username + mật khẩu (không cần email/Gmail)**, Google, hoặc email + mật khẩu. Chỉ học viên được dùng username; username duy nhất toàn hệ thống.
- Tên hiển thị do học viên tự đặt; đăng nhập Google buộc đặt lại tên hiển thị.
- Phụ huynh: email liên hệ (tuỳ chọn) trong hồ sơ học viên chỉ để nhận thông báo, không đăng nhập.

## 2. Ba dạng "học viên" trong hệ thống
| Dạng | Đăng nhập? | Ai tạo | Tên | Dùng để |
|---|---|---|---|---|
| **A. Học viên có tài khoản** | Có | Học viên tự đăng ký (hoặc nhận hồ sơ từ giáo viên, xem dưới) | Học viên tự đặt | Xem lịch, học phí, bài tập; làm bài; thông báo trong app |
| **B. Học viên do giáo viên quản lý (không tài khoản)** | Không | Giáo viên tạo trong lớp | Giáo viên nhập | Giáo viên điểm danh, tính học phí, ghi chú; **giáo viên tự thông báo qua kênh ngoài** (Zalo…). Chỉ giáo viên tạo thấy hồ sơ này |
| **C. Người làm bài ẩn danh** | Không | Tự vào bằng link test | Tự nhập khi làm bài | Chỉ làm một bài test cụ thể (mục 4); không có hồ sơ |

**Chế độ "chỉ quản lý" (giáo viên dùng hệ thống như sổ quản lý):** giáo viên chỉ cần tạo lớp + nhập tên học viên (dạng B) là dùng được toàn bộ điểm danh, lịch, học phí, phiếu thu. Không yêu cầu email, SĐT, ngày sinh hay tài khoản. **Hệ thống không gửi bất kỳ thông báo nào** (in-app, email, nhắc lịch, nhắc nợ) cho học viên dạng B: hiện không có tuỳ chọn bật. Giáo viên xuất phiếu thu PDF + mã VietQR để tự gửi qua kênh ngoài. Học viên/phụ huynh không biết và không cần biết hệ thống tồn tại.

Chuyển B → A ("nhận hồ sơ"): giáo viên tạo **link/mã mời dùng một lần, có hạn** cho hồ sơ B; học viên đã đăng nhập mở link → tài khoản được gắn vào hồ sơ, toàn bộ điểm danh/học phí cũ giữ nguyên. Sau khi nhận, tên hiển thị là tên học viên tự đặt (giáo viên không sửa nữa). Giáo viên có thể **gộp** hồ sơ tự tạo vào một hồ sơ khác (chuyển lớp, điểm danh, phiếu, điểm, bài làm, tài liệu; không gộp khi cả hai cùng học một lớp).

Học viên A vào lớp bằng cách nào: (i) giáo viên mời (link/mã cho hồ sơ B hoặc mời trực tiếp), hoặc (ii) học viên đã đăng nhập nhập **mã lớp** → giáo viên duyệt.

## 3. Đăng nhập & mật khẩu
| Hạng mục | Đề xuất |
|---|---|
| Username (chỉ học viên) | 4–30 ký tự `a-z 0-9 . _`, duy nhất toàn hệ thống, không phân biệt hoa thường; chặn username nhạy cảm (admin, teacher…); không hiển thị cho người khác. Lỗi đăng nhập luôn chung "sai tên đăng nhập hoặc mật khẩu" |
| Mật khẩu | Tối thiểu 8 ký tự, không ép chữ hoa/ký tự đặc biệt, chặn danh sách mật khẩu phổ biến/lộ; băm bcrypt/Argon2 (theo NIST 800-63B) |
| Chống dò | Khoá tạm 15 phút sau 5 lần sai liên tiếp (gồm admin, gồm mã 2FA — mật khẩu đúng nhưng còn bước 2FA không xoá bộ đếm); **chưa** rate limit theo IP (cần hạ tầng/dependency). Chấp nhận rủi ro người ngoài cố ý nhập sai để khoá admin 15 phút (khoá ngắn, email admin không công khai) |
| Bước bắt buộc | "Buộc đổi mật khẩu" và "admin bắt buộc 2FA" được chặn ở BE: access token mang claim `pwd`/`tfa`, mọi API ngoài `/auth/**`, `/public/**`, `/notifications` trả 403 `PASSWORD_CHANGE_REQUIRED` / `TWO_FACTOR_SETUP_REQUIRED`; đổi mật khẩu / bật 2FA xong FE refresh để lấy token mới. Access token cũ còn hiệu lực tới 15 phút |
| Admin | 2FA bắt buộc ở `prod` (cờ `eduscrib.admin.require-two-factor`); không đặt lại mật khẩu qua email — khôi phục bằng `ADMIN_RESET_PASSWORD` trên máy chủ (`docs/README.md` § Deploy) |
| Token | Access JWT 15–30 phút + refresh token (cookie HttpOnly/Secure/SameSite), xoay khi dùng, lưu hash, thu hồi được. Ngưỡng cụ thể chỉnh khi triển khai |
| Google | Xác thực OIDC/ID token, khoá danh tính là `sub`; chỉ liên kết với tài khoản cùng email khi `email_verified=true`; lần đầu bắt buộc onboarding (chọn role, đặt tên hiển thị) |
| Quên mật khẩu — Google/email | Học viên tự khôi phục qua email, không cần giáo viên |
| Quên mật khẩu — chỉ username | **Giáo viên đang có em trong lớp** (bất kỳ giáo viên nào) bấm "Đặt lại mật khẩu" → mật khẩu tạm dùng một lần, hết hạn ngắn; em bắt buộc đổi ngay khi đăng nhập; giáo viên không thấy/không chọn mật khẩu lâu dài; ghi audit log; thu hồi các phiên cũ của em. Học viên username có thể thêm email sau để tự khôi phục |

## 4. Làm bài test bằng link + passcode (dạng C, hoặc A không cần đăng nhập)
Giáo viên tạo bài test, nhận **link** để gửi qua kênh ngoài. Người làm bài mở link → nhập **passcode** → nhập **tên** → làm bài; không cần tài khoản.
- **Link:** chứa token ngẫu nhiên dài (≥128 bit), không đoán được; thu hồi/tạo lại được.
- **Passcode:** mỗi link một mã, giáo viên đặt hoặc hệ thống sinh 6 số; chặn dò 10 lần sai / 15 phút.
- **Phiên làm bài:** token riêng cho từng lượt làm, ngắn hạn (hết hạn khi hết giờ làm + đệm nhỏ), quyền chỉ gồm: đọc đề của lượt đó, lưu đáp án, nộp. Không có refresh dài hạn; F5 vẫn tiếp tục được (token trong `sessionStorage`). Mất phiên (đóng tab, trình duyệt khác, thiết bị khác): mở lại link, nhập **đúng họ tên + mã** → tiếp tục lượt đang dở (không tính thêm lượt; token cũ bị vô hiệu, phiên cũ báo "đã mở ở nơi khác"). Chỉ tiếp tục lượt còn trong thời gian làm bài (bài không giới hạn giờ: lượt bắt đầu trong 3 giờ); lượt quá hạn được nộp tự động và tính 1 lượt. Chấp nhận rủi ro người biết mã nhập tên người khác (quyết định 2026-10-13).
- **Cấu hình mỗi test (giáo viên):** thời gian mở/đóng, giới hạn thời gian làm, số lần làm/tên (mặc định 1), bắt buộc đăng nhập hay không, cho xem kết quả sau khi nộp (không/điểm/đáp án).
- **Người đã đăng nhập (học viên A)** mở link: dùng tên hiển thị của mình và kết quả gắn vào hồ sơ; test có thể cấu hình "chỉ học viên đã đăng nhập".
- **Ghép kết quả ẩn danh:** bài giao cho lớp — khi nộp, nếu tên tự nhập (không phân biệt hoa thường, bỏ khoảng trắng thừa) khớp **đúng 1** học viên đang học các lớp được giao thì hệ thống **tự ghép** (hiện "(tự ghép)" ở tab Bài làm); trùng tên hoặc không khớp thì giáo viên ghép tay; giáo viên luôn đổi/bỏ ghép được, và bấm "Ghép tự động" để chạy lại cho bài cũ. Bài "link tự do" (không giao lớp) không tự ghép. Ghép rồi thì lượt làm tính vào điểm/lịch sử của học viên đó; không ghép thì chỉ là kết quả riêng của bài test.
- Không tin tên tự nhập: tên chỉ là nhãn hiển thị cho giáo viên; trùng tên cùng bài thì hệ thống yêu cầu thêm chi tiết; tên cũng là khoá để vào lại lượt dở.
- Bảo vệ đề: đáp án đúng không gửi xuống trình duyệt khi đang làm; chỉ gửi câu hỏi của lượt làm sau khi nhập đúng passcode.

## 5. Ma trận quyền
| | Giáo viên | Học viên có tài khoản (kể cả phụ huynh dùng chung) | HS do GV quản lý / người làm test ẩn danh |
|---|---|---|---|
| Lịch, điểm danh, học liệu | Toàn bộ lớp mình | Của mình | Không đăng nhập; giáo viên thông báo qua kênh ngoài |
| Học phí, phiếu thu, VietQR | Toàn bộ | Của mình | Không đăng nhập (giáo viên gửi phiếu ngoài hệ thống; email phụ huynh nếu có) |
| Làm bài test | Tạo/chấm | Có | Có, chỉ qua link + passcode của bài đó |
| Dữ liệu giáo viên khác | Không thấy | Tổng hợp của mình | Không |

## 6. Luồng chính
1. **Giáo viên tạo lớp, thêm học viên không tài khoản (dạng B):** nhập tên → điểm danh, học phí như bình thường → tự thông báo ngoài hệ thống.
2. **Học viên nhận hồ sơ:** giáo viên tạo link/mã mời → học viên đăng nhập (hoặc đăng ký) → mở link → tài khoản gắn vào hồ sơ, lịch sử giữ nguyên.
3. **Học viên tự vào lớp:** đăng nhập → nhập mã lớp → giáo viên duyệt (nếu bật) → thấy lớp trong lịch.
4. **Test bằng link:** giáo viên tạo test → chia sẻ link + passcode ngoài hệ thống → người làm nhập passcode và tên → làm bài → nộp → giáo viên chấm/xem kết quả, tuỳ chọn ghép vào học viên.
5. **Đặt lại mật khẩu học viên username:** giáo viên bấm đặt lại → mật khẩu tạm → học viên đăng nhập và đổi ngay.
6. **Google lần đầu:** tra `sub` → tạo/liên kết user → onboarding bắt buộc (role + tên hiển thị) → cấp JWT.

## 7. Rủi ro & pháp lý
- **Passcode ngắn:** dễ bị đoán → rate limit theo link, khoá tạm, link dài ngẫu nhiên là lớp bảo vệ chính; giáo viên đổi passcode/thu hồi link khi bị lộ.
- **Tên tự nhập có thể giả:** người khác gõ đúng tên một học viên thì bài vẫn được tự ghép vào học viên đó → giáo viên kiểm tra nhãn "(tự ghép)" trước khi chuyển điểm và bỏ ghép nếu sai. Cần chắc chắn thì đặt test "bắt buộc đăng nhập".
- **Hồ sơ B và gộp hồ sơ khi nhận:** rủi ro gắn nhầm tài khoản → link mời dùng một lần, hết hạn ngắn, giáo viên thu hồi được.
- **Phụ huynh dùng chung tài khoản:** em và phụ huynh cùng thấy học phí; chấp nhận theo quyết định sản phẩm.
- **NĐ 13/2023/NĐ-CP (cần luật sư xác minh):** dữ liệu trẻ em cần đồng ý của cha mẹ (từ 7 tuổi cần cả sự đồng ý của trẻ). Với dạng B, chính giáo viên nhập dữ liệu trẻ nên giáo viên là bên thu thập — hiện có ô "đã có đồng ý của phụ huynh" khi giáo viên tạo hồ sơ; cần thêm điều khoản sử dụng. Với test ẩn danh, chỉ thu tên tự nhập, không lưu IP/thiết bị định danh.

## 8. Đã áp dụng theo đề xuất (người dùng chưa xác nhận riêng)
- Mã lớp cho học viên đã đăng nhập, giáo viên duyệt.
- Mã làm bài riêng mỗi link; mặc định 1 lượt/người; giáo viên chọn hiện kết quả (ẩn / điểm / điểm + đáp án).
- Gộp hồ sơ đã làm (không chờ sau MVP).
- Học viên không tài khoản: không gửi bất kỳ thông báo nào (kể cả email phụ huynh).
- Mọi giáo viên đang có em trong lớp đều đặt được mật khẩu tạm (30 phút, bắt đổi khi đăng nhập).
