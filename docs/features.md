# Đặc tả module & chức năng EduScrib

Đặc tả hành vi từng module. Quyết định đã chốt và câu hỏi còn mở: `README.md`; phần nào đã làm/chưa làm: `PROGRESS.md`. Ưu tiên: `P1` = MVP, `P2` = sau MVP, `P3` = tuỳ chọn. `?` = chưa chốt.

| Module | Trạng thái (2026-10-01) |
|---|---|
| A, 1, 6, H, 5, 3, 2, G, R, Z | Đã làm (BE + FE + test) |
| 4 | Một phần: mức nắm vững theo chủ đề trong báo cáo tháng; chưa có radar chart, bài tập bổ trợ |
| X | Chưa làm |

## 0. Quyết định nghiệp vụ đã chốt (ảnh hưởng toàn hệ thống)

1. **Học viên là thực thể toàn cục, học nhiều môn, nhiều giáo viên.** Học viên (`STUDENT`) có tài khoản/hồ sơ riêng; mỗi giáo viên thấy học viên qua *quan hệ* "giáo viên–học viên". Dữ liệu do giáo viên A tạo (điểm danh, học phí, nhận xét, điểm) **không** hiển thị cho giáo viên B. Học viên thấy tổng hợp của tất cả giáo viên của mình.
   **Không có tài khoản/role phụ huynh:** phụ huynh xem chung trên tài khoản (hoặc thiết bị) của học viên, cùng quyền với học viên. Role hệ thống: `TEACHER`, `STUDENT`, `ADMIN`. Email phụ huynh (tuỳ chọn, nằm trong hồ sơ học viên) chỉ để nhận nhắc lịch/học phí/báo cáo tháng.
2. **Học phí do giáo viên tự quyết:** có trừ tiền buổi vắng hay không (mặc định: **không trừ**), giảm học phí cho từng học viên, **điều chỉnh tay số buổi (+/−)** (dạy thêm ngoài lịch, hoặc lịch thay đổi chưa cập nhật).
3. **Lịch học:** tạo lớp là tạo luôn lịch tuần (sửa được). Lớp chạy **không giới hạn** cho tới khi giáo viên huỷ/kết thúc; ngày kết thúc là **tuỳ chọn**. Sinh buổi học theo cửa sổ trượt (job), dừng khi lớp bị huỷ/hết hạn.
4. Một role duy nhất mỗi tài khoản; ngân hàng câu hỏi riêng từng giáo viên; V1 = nền tảng + Module 1 + Module 6.
5. **Học viên vào hệ thống (đăng nhập) bắt buộc có tài khoản**, với 3 cách: **username + mật khẩu (không cần email/Gmail)** cho trẻ nhỏ, Google, hoặc email + mật khẩu. Giáo viên chỉ dùng Google hoặc email + mật khẩu. Học viên Google/email tự lấy lại mật khẩu; học viên chỉ có username thì giáo viên đặt lại. **Không có phiên không tài khoản.**
   Hai ngoại lệ không cần đăng nhập: (a) **giáo viên tạo lớp và quản lý học viên không tài khoản** (điểm danh, học phí, tự thông báo qua kênh ngoài, chỉ giáo viên đó thấy hồ sơ); (b) **làm bài test bằng link + passcode + nhập tên**, không cần tài khoản. Hồ sơ do giáo viên tạo có thể được học viên "nhận" sau bằng link mời. Chi tiết trong `auth.md`.
6. **Tên hiển thị do chính học viên đặt** (học viên có tài khoản); giáo viên không sửa. Đăng nhập Google chỉ để xác thực: học viên **bắt buộc đặt lại tên hiển thị** ở lần đăng nhập đầu. Ngoại lệ duy nhất: hồ sơ học viên **do giáo viên tạo (chưa có tài khoản)** dùng tên giáo viên nhập; khi học viên nhận hồ sơ thì chuyển sang tên học viên tự đặt. Một tên hiển thị dùng chung cho mọi giáo viên của học viên đó.

---

## Module A — Nền tảng & tài khoản (P1)
- Đăng ký/đăng nhập theo role (JWT + refresh token), đổi/quên mật khẩu qua email.
- **Đăng nhập bằng Google (OAuth/OpenID)** cho giáo viên và học viên; lần đầu chọn role, liên kết với tài khoản email cùng địa chỉ nếu có. Bảng danh tính đăng nhập riêng (một người có thể có cả Google lẫn mật khẩu).
- Giáo viên: chỉ Google hoặc email + mật khẩu. Học viên: thêm username + mật khẩu (không cần email).
- Hồ sơ cá nhân; giáo viên có hồ sơ công khai (xem Module H).
- **Học viên vào lớp:**
  - Giáo viên **tạo học viên không tài khoản** ngay trong lớp (chỉ nhập tên) và tự thông báo qua kênh ngoài; hồ sơ này chỉ giáo viên tạo thấy. Đây là **chế độ "chỉ quản lý"**: giáo viên dùng điểm danh, lịch, học phí, phiếu thu PDF/VietQR mà học viên không cần biết đến hệ thống; **không gửi thông báo nào** cho học viên loại này (hiện tại: không gửi gì).
  - Giáo viên có thể tạo **link/mã mời một lần, có hạn** để học viên có tài khoản "nhận" hồ sơ đó; lịch sử điểm danh/học phí giữ nguyên.
  - Mỗi lớp có **mã lớp**: học viên **đã đăng nhập** nhập mã → giáo viên duyệt; giáo viên đổi mã, tắt/bật nhận học viên mới.
- **Tên hiển thị (do học viên tự đặt):** trường `display_name` thuộc hồ sơ học viên có tài khoản; giáo viên chỉ xem, không sửa. Đăng nhập Google lần đầu → bắt buộc "đặt tên hiển thị" trước khi dùng tiếp (tên Google không hiển thị cho người khác). Trong cùng một lớp, tên hiển thị **không được trùng**: nếu trùng, hệ thống yêu cầu thêm chi tiết (vd. "Minh A", "Minh B"). Tên Google/email chỉ dùng xác thực, không lộ cho giáo viên khác.
- Thông tin liên hệ phụ huynh trong hồ sơ học viên (email tuỳ chọn, do học viên/giáo viên nhập) để gửi thông báo; **không có tài khoản phụ huynh**.
- Quan hệ giáo viên–học viên (trạng thái: đang học / tạm nghỉ / đã nghỉ).
- Thông báo in-app + email; nhật ký thao tác (audit log) cho dữ liệu tiền và điểm danh.
- Quản trị ADMIN (quản lý dữ liệu, dọn tài khoản không hoạt động): xem Module Z.

## Module 1 — Lớp học, lịch, điểm danh (P1)
- CRUD lớp: tên, môn, cấp độ, sĩ số tối đa, link Meet/Zoom, học phí (xem Module 6), ngày bắt đầu, **ngày kết thúc (tuỳ chọn)**, trạng thái (đang mở / tạm dừng / đã huỷ).
- Lịch tuần của lớp (nhiều khung/tuần, ví dụ T2 18h, T5 19h), sửa lịch có hiệu lực từ một ngày (không đổi buổi đã qua).
- Sinh buổi học tự động (cửa sổ trượt, vd. 8 tuần); huỷ lớp thì dừng sinh và huỷ các buổi tương lai.
- Buổi học: huỷ, **dời giờ một buổi** (chỉ khi chưa điểm danh/chưa huỷ; buổi hiện "Đã dời từ …", HV cũng thấy; đổi lịch tuần sẽ xếp lại cả buổi đã dời), **thêm buổi ngoài lịch**, **buổi bù** (liên kết buổi gốc), ghi chú/nội dung buổi học, link phòng riêng cho từng buổi.
- Cảnh báo trùng lịch cho giáo viên (cảnh báo, không chặn cứng) — khi thêm buổi, dời buổi, tạo/sửa lớp và đổi lịch tuần; cảnh báo trùng lịch cho học viên học nhiều giáo viên `?` (chỉ học viên thấy).
- Ghi danh: thêm/bớt học viên vào lớp (học viên có tài khoản hoặc học viên giáo viên tự quản lý), tạm nghỉ, ngày bắt đầu/kết thúc, giảm giá riêng. **"Nghỉ học" chọn ngày nghỉ** (mặc định hôm nay; không ở tương lai, không trước ngày vào lớp; gọi lại = sửa ngày) — kỳ thu sau ngày nghỉ không lập phiếu cho học viên đó; phiếu đã lập không tự thay đổi.
- Thao tác khó hoàn tác (kết thúc/huỷ lớp, cho nghỉ học) hỏi xác nhận bằng hộp thoại trong app.
- Điểm danh từng buổi: có mặt / vắng / đi trễ / vắng có phép; sửa sau có ghi log.
- Lịch: xem tuần/tháng cho giáo viên, học viên (gộp mọi giáo viên); feed iCal có token bí mật.
- Xuất danh sách lớp/điểm danh ra Excel — P2, thực hiện qua Module R (Excel mẫu do giáo viên tự tạo).

## Module 6 — Học phí (P1)
- Mô hình theo lớp: theo tháng / theo buổi / gói buổi trả trước.
- **Chính sách vắng do giáo viên chọn** (mặc định không trừ); cấu hình ở mức lớp, ghi đè ở mức học viên. Áp cho lớp theo buổi (tính tiền buổi vắng) và lớp gói ("trừ buổi vắng vào gói" — chọn ngay ở form tạo/sửa lớp).
- **Học phí riêng từng học viên:** mức riêng, tăng (phụ thu) / giảm theo % hoặc số tiền trong khoảng ngày; thêm/bớt buổi tính theo mô hình (xem `README.md`). Gói trả trước tự trừ buổi theo điểm danh, cho phép "nợ buổi".
- **Điều chỉnh số buổi (+/−) có lý do** cho từng học viên/kỳ (dạy thêm, lịch chưa cập nhật); có lịch sử.
- **Giảm học phí:** theo % hoặc số tiền, theo học viên/lớp, có thời hạn hoặc vĩnh viễn; miễn phí một số buổi.
- Lập phiếu học phí theo kỳ (tự tính từ điểm danh + điều chỉnh + giảm giá, giáo viên xem/sửa trước khi chốt); số tiền lưu snapshot. Học viên **tạm nghỉ** không được lập phiếu theo kỳ (kể cả lớp theo buổi có buổi đã học — mở lại "Đang học" rồi lập lại); lớp theo buổi bỏ qua học viên không có buổi tính tiền và không có điều chỉnh; lớp tháng/buổi không cho kỳ thu **chồng lấn** kỳ đã lập. "Miễn phí N buổi" chỉ dùng cho lớp theo buổi (lớp tháng dùng giảm %/số tiền, lớp gói dùng "Thêm/bớt buổi").
- **Lập phiếu "Tất cả lớp đang mở"** (mặc định ở màn Học phí): một lần lập cho mọi lớp Đang học + Tạm dừng của giáo viên (lớp Kết thúc/Huỷ chỉ lập khi chọn đích danh); lớp chưa thiết lập học phí được bỏ qua và báo tên; kết quả kèm số phiếu theo từng lớp. Nút nhanh "Tháng trước" / "Tháng này".
- **"Sao chép tin nhắn"** ở phiếu đã phát hành còn nợ: đoạn văn soạn sẵn (lớp, học viên, kỳ, số tiền còn phải đóng, giá đóng sớm, hạn, ngân hàng – STK – chủ TK, nội dung chuyển khoản, link ảnh VietQR, tên giáo viên) để giáo viên tự gửi qua kênh ngoài (hệ thống không gửi Zalo/SMS); "Mở ảnh QR" để lưu/chia sẻ ảnh. Phát hành phiếu của học viên không tài khoản → nhắc giáo viên gửi tin nhắn.
- Xoá nháp, huỷ phiếu, huỷ khoản thu (ô lý do tuỳ chọn), phát hành hàng loạt đều hỏi xác nhận bằng hộp thoại trong app.
- Ghi nhận thanh toán (chuyển khoản/tiền mặt/khác) kèm **ngày thu** (không được ở tương lai), thanh toán một phần, đánh dấu đã đóng. Huỷ một khoản thu → gỡ dòng "Ưu đãi đóng sớm" (nếu có) và xét lại ưu đãi theo các khoản còn lại.
- Phiếu thu PDF + mã VietQR (cần tài khoản ngân hàng của giáo viên); học viên (và phụ huynh xem chung) xem học phí của từng giáo viên.
- **Thanh toán online PayOS (2026-10-12):** giáo viên kết nối tài khoản PayOS riêng ở Cài đặt (tiền vào thẳng tài khoản giáo viên; khoá lưu mã hoá, chỉ hiện 4 ký tự cuối; hệ thống tự đăng ký webhook riêng của giáo viên, chỉ bật cho học viên khi webhook đã xác minh). Học viên bấm "Thanh toán qua PayOS" ở `/learn/tuition`; giáo viên gửi link công khai `/pay/:token` cho người trả (kể cả học viên không tài khoản). Khi PayOS báo nhận tiền (webhook có chữ ký, hoặc đối soát khi người trả quay về trang kết quả) → tự ghi thanh toán hình thức "PayOS" + phiếu thu, cập nhật Đóng một phần/Đã đóng, áp ưu đãi đóng sớm, thông báo giáo viên + học viên. Một khoản tiền chỉ ghi một lần. Tiền đến phiếu đã đóng/đã huỷ hoặc vượt số còn phải thu → không ghi, đánh dấu "cần kiểm tra" (danh sách ở thẻ PayOS trong Cài đặt) và báo giáo viên để ghi tay/hoàn tiền. Giáo viên không ghi tay được hình thức PayOS. Chưa kết nối → VietQR thủ công như cũ.
- Nhắc nợ tự động (email + in-app) trước/sau hạn, giáo viên tuỳ chỉnh.
- Báo cáo doanh thu, công nợ; xuất Excel — P2, thực hiện qua Module R (Excel mẫu do giáo viên tự tạo).

## Module H — Trang giáo viên & tuyển sinh (P1/P2)
- Trang public `/t/:slug`: giới thiệu, kinh nghiệm, lớp đang mở.
- Form đăng ký học → tạo lead; quản lý lead (mới/đã liên hệ/đã ghi danh/bỏ) — P2.
- Tuỳ biến giao diện — P3.

## Module 5 — Cổng học viên `/learn` (P2, phụ huynh xem chung)
- Học viên có tài khoản xem: lịch, điểm danh, học phí, phiếu thu/VietQR, thông báo. Phụ huynh dùng chung tài khoản/thiết bị nên thấy giống hệt.
- Học viên không tài khoản (do giáo viên quản lý) **không đăng nhập** nên không có cổng này; giáo viên gửi thông tin qua kênh ngoài hoặc email phụ huynh nếu có.
- Tổng hợp nhiều giáo viên trên một màn hình, lọc theo giáo viên/môn.
- Báo cáo tháng từ template (chuyên cần, điểm, nhận xét giáo viên) → web + PDF + email; lưu snapshot bất biến. Giáo viên viết nhận xét lần lượt từng em ("Lưu & sang em tiếp theo", hỏi khi bỏ nhận xét chưa lưu), tải PDF cả lớp một lần (.zip, mỗi HV một PDF); học viên không tài khoản không nhận báo cáo, giáo viên tải PDF gửi.
- Nhận xét của giáo viên cho từng học viên (chỉ giáo viên đó và học viên thấy).

## Module 3 — Khảo thí (P2)
> **Đã thiết kế lại 2026-10-01 (V7, có BE + FE):** chỉ trắc nghiệm 1 đáp án đúng, phân vùng lồng nhau thay "chủ đề", tạo bài thi kèm đề, thang 10 chia đều (quyết định ở `README.md`, mục "Khảo thí"). Các dòng bên dưới về loại câu điền/tự luận/rubric **không còn áp dụng**.

- Ngân hàng câu hỏi riêng của giáo viên: môn, chủ đề, độ khó, loại (trắc nghiệm/đúng-sai/điền/tự luận).
- Nhập câu hỏi từ ảnh/PDF/Word/.txt: trích chữ (Tesseract.js, pdf.js trên trình duyệt; `.docx` bằng Apache POI) rồi đi qua "Dán nhanh nhiều câu".
- Tạo đề thủ công hoặc random theo ma trận; giao đề cho lớp/học viên, hẹn giờ, hạn nộp.
- Làm bài online, chấm tự động; tự luận chấm theo rubric.
- **Chia sẻ test bằng link + passcode:** người làm không cần tài khoản, nhập passcode rồi nhập tên; giáo viên cấu hình thời gian mở/đóng, số lần làm, bắt buộc đăng nhập hay không, cho xem kết quả hay không; kết quả ẩn danh được **tự ghép** vào học viên lớp được giao khi tên khớp đúng 1 người, nếu không giáo viên ghép tay (chi tiết `auth.md` mục 4). Chuyển điểm vào bảng điểm nhiều lần chỉ cập nhật một cột cho mỗi (lớp, bài).
- Bài tập về nhà (đính kèm file, nộp bài, nhận xét) `?` — phổ biến ở đối thủ, hiện chưa có trong tài liệu gốc.

## Module 4 — Phân tích học tập (P2, phụ thuộc Module 3)
- Bản đồ năng lực rule-based theo chủ đề (Yếu <50%, TB 50–79%, Tốt ≥80%), radar chart.
- Đề xuất bài bổ trợ từ chủ đề yếu.
- Lưu ý: với học viên nhiều giáo viên, năng lực tính theo dữ liệu của từng giáo viên, không trộn `?`.

## Module 2 — Học liệu (P3)
- Drive theo môn/lớp, tag thủ công + gợi ý theo từ khoá, tìm kiếm full-text.
- Chia sẻ tài liệu cho lớp/học viên; quota dung lượng theo giáo viên (2026-10-12): dung lượng gói + dung lượng mua thêm còn hạn; tính tài liệu + mẫu Excel báo cáo + ảnh đại diện/bìa trang công khai (không tính phiếu thu PDF, file báo cáo xuất ra, PDF báo cáo tháng, ảnh góp ý). Vượt giới hạn (vd. add-on hết hạn) → giữ tệp, học viên vẫn tải được, chỉ chặn tải thêm.
- OCR Tesseract.js trên trình duyệt (vie+eng), ghép ảnh thành PDF.

## Module G — Bảng điểm tuỳ biến (P2)
Giáo viên tự định nghĩa các **đầu điểm** và **trọng số %** để hệ thống tính điểm tổng; học viên chỉ xem những đầu điểm giáo viên đã **công bố**.

**Cấu hình đầu điểm (theo từng lớp)**
- Giáo viên tạo/sửa/xoá đầu điểm trong lớp: tên (vd. "Miệng", "15 phút", "Giữa kỳ", "Cuối kỳ"), **trọng số %**, thứ tự hiển thị, ghi chú. **Thang điểm cố định 10** (không cho đổi).
- **Mỗi đầu điểm gồm số điểm nhỏ do giáo viên tự tạo** (không giới hạn cố định; vd. đầu điểm "15 phút" có 3 điểm nhỏ). Điểm của đầu điểm = **trung bình các điểm nhỏ** rồi nhân trọng số (đề xuất, đang dùng).
- Kiểm tra tổng trọng số = 100% trước khi tính điểm tổng; đang nhập dở thì cho phép lưu nháp và cảnh báo.
- Chỉ công bố được điểm tổng khi mọi đầu điểm đã công bố; ẩn một đầu điểm hoặc thêm đầu điểm mới thì điểm tổng tự ẩn (học viên không suy ra được điểm chưa công bố).
- Sao chép cấu hình đầu điểm từ lớp khác hoặc từ mẫu của giáo viên để tạo lớp nhanh hơn (không mang kỳ chấm điểm — đầu điểm chép sang là "Không theo kỳ").
- **Kỳ chấm điểm** (2026-10-13): mỗi đầu điểm có thể gắn một kỳ — Không theo kỳ / Ngày / Tuần (Thứ 2 → Chủ nhật) / Tháng / Quý / Năm / Chương trình học (tự chọn từ–đến). Giáo viên chọn một ngày bất kỳ trong kỳ, hệ thống tự lấy trọn kỳ; tiêu đề cột bảng điểm hiện nhãn kỳ ("Tháng 09/2026", "Tuần 38/2026", "Quý 3/2026"…). Kỳ chỉ là nhãn để chọn khi xuất báo cáo — điểm vẫn tính từ các cột điểm của đầu điểm (kể cả chuyên cần: tính trên mọi buổi).

**Nhập điểm**
- Bảng nhập điểm dạng lưới (học viên × đầu điểm/điểm nhỏ), nhập nhanh bằng bàn phím, dán từ Excel. Điểm từ 0 đến 10.
- **Thiếu điểm thì giáo viên tự thêm điểm:** hệ thống không tự suy ra hay chia lại trọng số; ô thiếu được đánh dấu cảnh báo, và **điểm tổng chỉ tính khi đủ mọi điểm** (đề xuất, đang dùng).
- Có thể **lấy điểm từ bài test** (Module 3) làm một điểm nhỏ, và ghi chú nhận xét cho từng điểm.
- Điểm tổng làm tròn **2 chữ số thập phân** (làm tròn thông thường), cố định cho toàn hệ thống.
- Lịch sử chỉnh sửa điểm (ai, lúc nào, giá trị cũ/mới) ghi audit log.

**Công bố điểm (public) — theo từng đầu điểm, cho cả lớp**
- Mỗi đầu điểm của một lớp có trạng thái **ẩn / đã công bố**. Công bố áp dụng cho **cả lớp cùng lúc** (không công bố riêng từng học viên).
- Học viên **luôn thấy tên các đầu điểm và trọng số** của lớp mình, nhưng **chỉ thấy điểm** (điểm thành phần và điểm nhỏ) của đầu điểm **đã công bố**; đầu điểm ẩn hiển thị "chưa công bố".
- **Điểm tổng cũng chỉ hiện khi giáo viên công bố** (có nút công bố riêng cho "điểm tổng"). Học viên không suy ra được điểm chưa công bố từ điểm tổng.
- Giáo viên có thể rút lại công bố (ẩn lại) một đầu điểm.
- **Sửa điểm sau khi đã công bố không gửi thông báo** cho học viên; học viên xem giá trị mới nhất khi mở bảng điểm. Mọi lần sửa vẫn ghi audit log cho giáo viên tra lại.
- Khi **công bố** một đầu điểm mới, chỉ gửi **thông báo trong app** (không email); học viên không tài khoản không nhận thông báo và không xem được, chỉ có trong báo cáo Excel của giáo viên.
- Học viên xem bảng điểm của mình theo lớp và theo giáo viên; chỉ thấy điểm của chính mình, **không thấy điểm bạn khác**.

**Liên kết với module khác**
- Xuất bảng điểm qua **Excel mẫu** (Module R): trường `{{grades...}}`, điểm tổng (không có xếp loại).
- Bản đồ năng lực (Module 4) có thể dùng điểm của đầu điểm; báo cáo tháng (Module 5) chỉ đưa vào các điểm đã công bố.

## Module R — Báo cáo tuỳ biến bằng Excel mẫu (P2)
Giáo viên tự thiết kế file Excel mẫu theo cách họ muốn; hệ thống đổ dữ liệu thật vào mẫu và trả về file `.xlsx` hoàn chỉnh. Thay thế mục "xuất Excel" cố định ở Module 1/6 bằng một cơ chế tổng quát.

**Luồng**
1. Giáo viên tạo file `.xlsx` trong Excel/Google Sheets, giữ nguyên định dạng (màu, viền, công thức, logo…) và chèn **trường dữ liệu** vào ô, ví dụ `{{class.name}}`, `{{period.from}}`.
2. Tải mẫu lên hệ thống, đặt tên, chọn **nguồn dữ liệu** (lớp/kỳ/học viên).
3. Chọn tham số (lớp, tháng, học viên…) → hệ thống điền dữ liệu → **xem trước** (dữ liệu mẫu hoặc thật) → tải về.
4. Mẫu được lưu để dùng lại; có thể tạo nhiều mẫu; sửa/thay file mẫu; xoá mẫu.

**Trường dữ liệu & vùng lặp**
- Trường đơn: thông tin lớp, kỳ, giáo viên, tổng hợp (tổng buổi, tổng tiền…).
- **Dòng lặp**: dòng có ô `{{row.*}}` (vd. `{{row.student_name}}`) được nhân bản cho mỗi bản ghi; công thức trong dòng được chép theo, dòng tổng phía dưới được đẩy xuống.
- Nguồn dữ liệu đề xuất: danh sách lớp/học viên; **điểm danh** theo kỳ (từng buổi, tổng có mặt/vắng); **học phí** (phiếu, đã đóng, còn nợ, giảm giá, điều chỉnh buổi); **bảng điểm** (các đầu điểm, điểm tổng — Module G); **kết quả bài test** (P2); tổng hợp năng lực (sau Module 4).
- **Nguồn Bảng điểm — chọn đầu điểm khi xuất** (2026-10-13): giáo viên chọn 1–10 đầu điểm (vd. tháng 9 + tháng 10 để so sánh), **thứ tự chọn = cột** `{{row.component_1}}`, `{{row.component_2}}`…; không chọn = theo thứ tự bảng điểm. Có lối tắt "Chọn theo kỳ" (loại kỳ + khoảng ngày). Trường `{{component_N.period}}` = nhãn kỳ của đầu điểm. Học viên chưa có điểm ở đầu điểm → ô trống; có điểm một phần → trung bình các cột đã nhập; `{{row.final_score}}` vẫn là điểm tổng của cả bảng điểm (không tính lại theo tập chọn). Không có cột chênh lệch tự động.
- Trang "Từ điển trường dữ liệu" trong app liệt kê mọi placeholder hợp lệ kèm ví dụ và nút sao chép; có **tải mẫu khởi đầu** để giáo viên sửa.
- Định dạng số/ngày theo tiếng Việt (`vi-VN`, `dd/MM/yyyy`, VND); giáo viên chỉnh định dạng ô ngay trong Excel.
- Placeholder sai/không tồn tại: báo lỗi rõ theo ô (kiểm tra mẫu ngay khi tải lên), không âm thầm để trống.

**Ràng buộc & bảo mật**
- Chỉ nhận `.xlsx` (không macro `.xlsm`, không `.xls`); giới hạn dung lượng, số dòng/cột, số mẫu theo gói; tính vào quota lưu trữ (thay file chỉ tính phần chênh lệch; xoá mẫu giải phóng dung lượng).
- Quét cấu trúc file (chống file nén bom, liên kết ngoài, đối tượng nhúng); **không thực thi** macro/công thức từ file mẫu ngoài việc giữ nguyên công thức Excel thường.
- Chống chèn công thức từ dữ liệu người dùng: giá trị bắt đầu bằng `=`, `+`, `-`, `@` (ví dụ tên học viên) được thoát/coi là văn bản khi điền.
- Dữ liệu chỉ lấy của **giáo viên đang đăng nhập** (tenant isolation); giáo viên không thể chỉ định dữ liệu của người khác qua tham số.
- File sinh ra lưu tạm và tự xoá sau thời gian ngắn; báo cáo lớn chạy nền, báo khi xong.
- Ghi audit log khi xuất báo cáo chứa dữ liệu học phí.
- Thư viện: tự viết bộ điền trên Apache POI (`ExcelTemplateEngine`). Chưa làm: xuất PDF từ mẫu, gửi email báo cáo.

## Module Z — Quản trị hệ thống ADMIN (P2)
Mục tiêu: quản lý dữ liệu toàn hệ thống và dọn tài khoản không còn hoạt động. ADMIN không phải "tenant", nên cần quy tắc riêng, không phá tenant isolation của giáo viên.

**Quản lý người dùng & dữ liệu**
- Danh sách/tìm kiếm/lọc tài khoản (giáo viên, học viên) theo vai trò, trạng thái, gói, lần đăng nhập cuối, ngày tạo.
- Xem tổng quan từng tài khoản: gói đang dùng, số lớp/học viên, dung lượng file, lần hoạt động cuối; **không** xem nội dung nhạy cảm (điểm danh, học phí chi tiết, bài làm); ngoại lệ khi xử lý sự cố còn mở.
- Khoá/mở khoá tài khoản; buộc đổi mật khẩu; thu hồi mọi phiên đăng nhập; gỡ liên kết Google khi có sự cố.
- **Thanh toán gói qua PayOS hệ thống (2026-10-12):** khi cấu hình `PAYOS_*`, giáo viên trả yêu cầu gói qua PayOS → gói tự kích hoạt/gia hạn (hình thức "PayOS (tự động)"); thiếu tiền → giữ chờ xác nhận + ghi chú, tiền đến yêu cầu đã huỷ/từ chối/đã xác nhận → "cần kiểm tra" + thông báo admin. Admin vẫn xác nhận/từ chối tay được (link PayOS đang mở bị huỷ), nút "Xác minh webhook PayOS" ở `/admin/payments`.
- **Dung lượng & giới hạn gói (2026-10-12):** admin đặt giới hạn học viên đang học / lớp đang mở / dung lượng (`MAX_STORAGE_BYTES`, nhập theo MB) cho từng gói ở `/admin/plans`, và quản lý **danh mục dung lượng mua thêm** (mã, tên, dung lượng GB, giá tháng/năm, thứ tự, đang bán) ngay dưới lưới gói. Thanh toán dung lượng mua thêm nằm chung hàng chờ `/admin/payments` (nhãn "Dung lượng", cột Gói hiển thị mô tả) — xác nhận/từ chối như thanh toán gói; PayOS hệ thống dùng được cho cả hai.
- **Giáo viên (`/app/billing`):** panel "Mức sử dụng" (học viên đang học, lớp đang mở, dung lượng — tài liệu / mẫu Excel / ảnh trang GT; cảnh báo ≥ 80% / đầy / vượt); thẻ "Dung lượng mua thêm" (gói trả phí: mua đến hết kỳ gói, giá theo ngày còn lại, gia hạn cùng gói — ô "Gia hạn kèm dung lượng mua thêm" khi gia hạn gói; gói Free: mua/gia hạn theo tháng hoặc năm). Đủ giới hạn → chặn thêm học viên (kể cả kích hoạt lại, ghi danh học viên đã nghỉ, duyệt yêu cầu vào lớp), tạo/mở lại lớp, tải tệp. Vượt giới hạn sau hết hạn/hạ gói → giữ dữ liệu, banner cảnh báo trên mọi trang giáo viên.
- Quản lý gói/đăng ký của giáo viên (đổi gói, gia hạn, giá founder) — cấu trúc gói: `README.md` (mục "Gói"); giá thật chưa chốt.
- Thống kê hệ thống: số tài khoản, hoạt động theo thời gian, dung lượng lưu trữ, số email gửi.
- Nhật ký thao tác của ADMIN (ai làm gì, lúc nào) không xoá được.

**Dọn tài khoản không hoạt động**
- "Không hoạt động" = không đăng nhập **12 tháng**; không tính admin, giáo viên đang có gói trả phí, học viên còn học lớp nào.
- Quy trình (đã chốt): (1) job gắn cờ + **cảnh báo** email/in-app, đăng nhập lại = giữ tài khoản; (2) sau **30 ngày** ADMIN duyệt; (3) **xoá mềm**, khôi phục được; (4) **xoá hẳn sau 30 ngày** nữa.
- Xoá tài khoản giáo viên: xử lý dữ liệu đi kèm (lớp, học viên do giáo viên tạo, học phí, file, bài test). Đề xuất: cho giáo viên **xuất dữ liệu** trước; dữ liệu thuộc giáo viên bị xoá cùng; học viên có tài khoản riêng vẫn giữ hồ sơ của mình.
- Xoá tài khoản học viên: xoá thông tin định danh; giữ lại dữ liệu giáo viên đã ghi (điểm danh, phiếu thu) để không làm sai sổ sách (hiện giữ cả tên học viên — chờ người dùng xác nhận).
- Hồ sơ học viên do giáo viên tạo (không tài khoản): xoá cùng giáo viên hoặc khi giáo viên xoá học viên.
- Có thể chạy thử (dry run) để xem trước sẽ xoá gì; chạy định kỳ bằng job; có nút khôi phục trong thời gian xoá mềm.
- Đáp ứng yêu cầu xoá dữ liệu cá nhân (NĐ 13/2023): người dùng có thể yêu cầu xoá, ADMIN xử lý theo cùng quy trình. Yêu cầu xoá: admin nhận thông báo + email; hạn xử lý nội bộ 20 ngày, cảnh báo khi còn ≤ 3 ngày; `/admin` có card "Việc cần xử lý" gom thanh toán chờ, yêu cầu xoá, góp ý mới.

**Tài khoản ADMIN (đã chốt): chỉ có duy nhất 1 admin, không có admin phụ**
- Tài khoản admin có sẵn từ lúc dựng hệ thống (tạo bằng cấu hình/seed khi khởi động lần đầu, mật khẩu ban đầu lấy từ biến môi trường, buộc đổi ở lần đăng nhập đầu; không có luồng đăng ký hay tạo thêm admin).
- Không ai xoá, khoá, hạ quyền hoặc sửa email/mật khẩu của tài khoản này (kể cả chính nó); job dọn tài khoản không hoạt động **không bao giờ** đụng tới ADMIN.
- Nếu mất mật khẩu: khôi phục ngoài ứng dụng — đặt biến `ADMIN_RESET_PASSWORD`, khởi động lại 1 lần, xoá biến (buộc đổi mật khẩu ở lần đăng nhập sau, thu hồi mọi phiên, ghi audit). "Quên mật khẩu" qua email không áp dụng cho admin.
- **Xác thực 2 lớp bắt buộc ở production** (user chốt 13/10/2026; cờ `eduscrib.admin.require-two-factor`, dev/test tắt): admin chưa bật 2FA chỉ vào được `/admin/security` để thiết lập; khi bắt buộc không tắt được 2FA. Sai mật khẩu/mã 2FA 5 lần liên tiếp → tạm khoá 15 phút (áp cả admin; không phải "khoá" tài khoản theo nghĩa trạng thái LOCKED).
- Ở mức database cần ràng buộc đảm bảo chỉ có một tài khoản ADMIN và không thể xoá (kể cả khi lỗi ở tầng ứng dụng).

**Nhận feedback của người dùng & sửa lỗi hệ thống**
- Giáo viên/học viên **đã đăng nhập** gửi **feedback** ngay trong app (có giới hạn số lượng mỗi ngày chống spam; loại: báo lỗi, góp ý tính năng, câu hỏi; nội dung, ảnh chụp màn hình tuỳ chọn, trang đang xem; tự đính kèm thông tin trình duyệt, không đính kèm dữ liệu nhạy cảm.
- Admin xem hộp thư feedback: lọc theo loại/trạng thái/người gửi, đánh trạng thái (mới / đang xem xét / đã sửa / không xử lý), ghi chú nội bộ, **trả lời người gửi** (thông báo in-app/email nếu có).
- Quản lý lỗi hệ thống: xem nhật ký lỗi tổng hợp (không chứa dữ liệu cá nhân) để chẩn đoán; gắn feedback với lỗi.
- Gộp các feedback trùng nhau; thống kê feedback theo thời gian, theo tính năng.

**Điều chỉnh giá các gói (đã chốt quy tắc)**
- Admin sửa giá các gói (cấu trúc gói: `README.md` mục "Gói"; giá/giới hạn cấu hình trong DB).
- Giáo viên đang trong kỳ đã trả **giữ nguyên giá cho tới hết kỳ hiện tại** (hết tháng; với gói năm thì hết năm đã trả), sau đó mới chuyển sang giá mới.
- **Phải thông báo trước ít nhất 1 tháng** cho giáo viên đang dùng (in-app + email, nhắc lại trước 7 ngày khi hiệu lực) rồi mới áp dụng giá mới; giá mới chỉ có hiệu lực từ ngày ≥ 30 ngày sau khi thông báo và chỉ áp dụng cho kỳ gia hạn bắt đầu từ ngày đó trở đi.
- Giá đã thông báo lưu theo phiên bản (có ngày hiệu lực) để tra lại được lịch sử; sửa lại giá đã thông báo chưa hiệu lực thì phải thông báo lại.

**Bảo mật ADMIN**
- Xác thực hai lớp TOTP cho ADMIN (bật ở `/admin/security`, có mã khôi phục).
- Mọi thao tác nhạy cảm ghi audit log (kèm ai làm); xoá hàng loạt cần xác nhận lại.
- ADMIN không "đóng vai" (impersonate) giáo viên/học viên.

## Bổ sung theo màn hình Stitch (đã làm 2026-10-01, BE + FE)
Chức năng thêm từ việc đối chiếu 71 màn thiết kế (`design-refs/stitch/`). Các điểm còn cần xác nhận: `README.md` Câu hỏi mở #9, #10.
- **Lớp & điểm danh:** địa điểm/phòng học (lớp, buổi); tiến độ buổi và tình trạng thu học phí tháng trên danh sách lớp; cảnh báo học viên vắng quá ngưỡng; thống kê chuyên cần; **đơn xin nghỉ** (học viên gửi → giáo viên duyệt, buổi đã bắt đầu thì ghi "vắng có phép").
- **Học viên:** mã học viên (`HV-0001`, sửa được), tên + SĐT phụ huynh, chỉ số (điểm TB, % chuyên cần, nợ), bộ lọc, xuất Excel.
- **Học phí:** ưu đãi đóng sớm theo lớp, tổng hợp kỳ thu, sao chép học phí từ lớp khác.
- **Khảo thí:** một đề cho nhiều lớp, trộn câu/đáp án, chính sách lấy điểm (cao nhất / lần cuối), hiện đáp án sau khi đóng đề, khối lớp + nguồn câu hỏi, thống kê sử dụng câu, gán chủ đề hàng loạt, phổ điểm, xuất bài làm.
- **Bảng điểm:** đầu điểm chuyên cần tự tính, bỏ điểm thấp nhất, sao chép đầu điểm từ lớp khác, xuất Excel; làm tròn 0–2 chữ số + điểm đạt (**BE có, FE chưa, mặc định giữ quyết định cũ — chờ chốt**).
- **Báo cáo tháng:** slogan/hotline giáo viên trên PDF; job 06:00 ngày 1 hằng tháng tạo bản nháp (không tự gửi).
- **Tài liệu:** lượt xem/tải, tải thư mục `.zip`, dung lượng theo loại.
- **Trang giáo viên & lead:** ảnh đại diện/bìa, danh xưng, slogan, MXH, bằng cấp/kinh nghiệm, màu chủ đạo; lọc/xuất lead, chuyển lead thành học viên + ghi danh.
- **Admin:** doanh thu gói 6 tháng, lọc người dùng theo gói/trạng thái, lọc/xuất thanh toán gói.

## Chưa đạt so với đặc tả trên
Trạng thái từng mục ở `PROGRESS.md` (mục 1 "Trạng thái" và mục 6 "Việc tiếp theo"). Còn lại sau phiên 2026-10-01: **giao đề cho từng học viên**, **Module 4 nâng cao** (radar chart năng lực, tự giao bài tập bổ trợ), **nhật ký lỗi hệ thống cho admin**, làm tròn / điểm đạt ở bảng điểm (BE có, FE chờ Câu hỏi mở #9), nhập câu hỏi từ Excel và in đề PDF.

## Module X — Bổ sung (P3)
- Bảng trắng Excalidraw nhúng (cân nhắc bỏ).
- Trợ giảng/nhiều giáo viên trong một lớp.
- Chat/nhắn tin trong app; tích hợp Google/Zoom API; SMS/Zalo ZNS (trả phí).
- Xuất/xoá dữ liệu theo yêu cầu và đồng ý xử lý dữ liệu trẻ em (Nghị định 13/2023 — cần xác minh pháp lý).

---

## Câu hỏi còn mở
Xem `README.md` → "Câu hỏi còn mở" (một danh sách duy nhất cho toàn dự án).
