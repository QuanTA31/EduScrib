---
paths:
  - "be/src/**"
  - "fe/src/**"
---

# Tính năng & phương án KHÔNG dùng AI trả phí

Nguyên tắc: MVP **không phụ thuộc API AI trả phí**. Mọi chỗ "AI" được thiết kế sau một interface (vd. `OcrService`, `InsightService`) với implementation miễn phí/rule-based trước; sau này có thể thêm implementation dùng Spring AI mà không đổi code gọi.

| Module | Tính năng gốc | Phương án MVP (miễn phí) | Nâng cấp sau |
|---|---|---|---|
| 1. Vận hành & Lịch | Quản lý lớp, sĩ số, hồ sơ, tiến độ | CRUD lớp/học viên, ghi danh, **điểm danh** từng buổi | — |
| | TKB thông minh, cảnh báo trùng lịch | Buổi học lặp theo tuần; kiểm tra trùng lịch bằng query khoảng thời gian (`start < otherEnd AND end > otherStart`) cho giáo viên | — |
| | Link phòng học online | Lưu link Meet/Zoom cho lớp/buổi học | Tạo link tự động qua Google/Zoom API |
| | Đồng bộ Google Calendar | **Feed iCal (`.ics`)** có token bí mật — Google Calendar subscribe được, không cần OAuth | Google Calendar API 2 chiều |
| 2. Học liệu | AI Scan & OCR | **Tesseract.js** trên trình duyệt (ngôn ngữ `vie`+`eng`), chụp ảnh bằng camera/upload; ghép ảnh thành PDF bằng `jspdf` | OCR/Vision AI cho chữ viết tay |
| | Cloud Drive, tự phân loại/gắn tag | Thư mục theo môn/cấp độ + tag thủ công + **gợi ý tag bằng từ khoá** (rule); tìm kiếm full-text PostgreSQL | Phân loại bằng AI |
| | Lưu trữ file | Interface `StorageService`: local disk (dev) / MinIO-S3 (prod); giới hạn dung lượng theo giáo viên | — |
| 3. Khảo thí (thiết kế lại V7) | Ngân hàng đề | Chỉ câu **trắc nghiệm 1 đáp án đúng** (2–6 phương án), xếp vào **phân vùng lồng nhau** (thay "chủ đề"), độ khó 1–5; tạo đề chọn tay hoặc **bốc ngẫu nhiên** theo phân vùng × độ khó; dán nhanh nhiều câu | Sinh đề bằng AI |
| | Làm bài & chấm tự động | Làm bài online có hẹn giờ, tự lưu, tự nộp khi hết giờ; tự chấm theo đáp án (đã bỏ câu điền/tự luận/rubric/chấm tay) | — |
| 4. Phân tích học tập | Bản đồ năng lực | **Rule-based** (`TopicMasteryService`): tỉ lệ đúng theo từng phân vùng → `< 50%` Yếu, `50–79%` Trung bình, `≥ 80%` Tốt; radar chart (chưa làm) | Nhận xét bằng AI |
| | Đề xuất lộ trình (chưa làm) | Chọn câu hỏi trong ngân hàng thuộc phân vùng yếu nhất, độ khó ngang/thấp hơn 1 bậc, chưa làm gần đây → giao "bài tập bổ trợ" | Cá nhân hoá bằng AI |
| 5. Học viên (phụ huynh xem chung, không có tài khoản phụ huynh) | Nhắc lịch, hạn nộp bài | Thông báo **in-app** + **email** (Spring Mail) qua job `@Scheduled`, gửi cho học viên có tài khoản (và email phụ huynh nếu có trong hồ sơ). Học viên do giáo viên tự quản lý (không tài khoản) không nhận thông báo | SMS / Zalo ZNS (trả phí) |
| | Báo cáo định kỳ | Báo cáo tháng sinh từ **template** (chuyên cần, điểm TB, topic mạnh/yếu, nhận xét giáo viên) → trang web + PDF + email | Nhận xét tự động bằng AI |
| 6. Tài chính | Theo dõi học phí | Học phí theo khoá/tháng/buổi (tính từ điểm danh); trạng thái Chưa đóng / Đã đóng / Quá hạn; xuất Excel (Apache POI) | — |
| | Hoá đơn | **Phiếu thu PDF** (không phải hoá đơn điện tử pháp lý) + **mã VietQR** (img.vietqr.io, miễn phí) để phụ huynh chuyển khoản | Hoá đơn điện tử, đối soát ngân hàng |
| | Nhắc nợ | Job `@Scheduled` gửi email/in-app lịch sự trước và sau hạn | SMS/Zalo |
| Bổ sung | Lớp học trực tuyến | Link Meet/Zoom; bảng trắng nhúng **Excalidraw** (open-source) | Tích hợp sâu Zoom/Meet SDK |
| | Landing page cá nhân | Trang public `/t/:slug`: giới thiệu, kinh nghiệm, lớp đang mở, form đăng ký học → tạo "lead" cho giáo viên | Tuỳ biến giao diện |
| | Bảng điểm tuỳ biến (Module G) | Đầu điểm + trọng số %, điểm nhỏ do giáo viên tạo, thang 10; học viên chỉ xem điểm đã công bố theo từng đầu điểm | — |
| | Báo cáo Excel theo mẫu (Module R) | Giáo viên tự tạo file `.xlsx` mẫu với placeholder, hệ thống đổ dữ liệu (Apache POI) | Xuất PDF từ mẫu |
| | Quản trị (Module Z) | Admin duy nhất: feedback, đổi giá gói (báo trước 1 tháng), dọn tài khoản không hoạt động | — |
