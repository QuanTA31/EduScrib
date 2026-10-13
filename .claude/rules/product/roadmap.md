# Lộ trình phát triển (ưu tiên)

Chi tiết từng module, quyết định đã chốt và câu hỏi mở: `docs/README.md`, `docs/features.md`. Trạng thái 2026-10-02: mục 1–9 đã có BE + FE + test, trừ Module 4 nâng cao (radar năng lực, bài tập bổ trợ — mục 6) và bảng trắng, trợ giảng (mục 9); cổng thanh toán tự động PayOS (học phí + gói) đã làm 2026-10-12; còn lại: AI (mục 10). Trạng thái hiện hành: `CLAUDE.md` §2.

1. **Nền tảng**: docker-compose, `application.yml` + profile, Flyway V1, Security + JWT, đăng ký/đăng nhập (giáo viên: Google/email; học viên: username/Google/email), admin duy nhất seed khi dựng hệ thống, FE: Tailwind + design tokens + component `ui/` + AppShell + landing page.
2. **Module 1**: lớp học, học viên (kể cả học viên giáo viên tự quản lý không tài khoản), ghi danh, lịch học + cảnh báo trùng, điểm danh, feed iCal.
3. **Module 6**: học phí (tháng/buổi/gói trả trước, giảm giá, điều chỉnh buổi), phiếu thu PDF + VietQR, nhắc nợ qua email; cấu hình gói/giới hạn giáo viên.
4. **Module 3**: ngân hàng câu hỏi, đề, làm bài (kể cả link + passcode không cần tài khoản), chấm tự động + rubric.
5. **Module G + R**: bảng điểm tuỳ biến (đầu điểm, trọng số, công bố theo đầu điểm), báo cáo Excel theo mẫu giáo viên tự tạo.
6. **Module 4 + 5**: bản đồ năng lực rule-based, đề xuất bài tập, cổng học viên (`/learn`, phụ huynh xem chung), báo cáo tháng.
7. **Module Z**: quản trị admin (feedback, đổi giá gói có thông báo trước 1 tháng, dọn tài khoản không hoạt động).
8. **Module 2**: drive tài liệu, tag, OCR bằng Tesseract.js.
9. **Portfolio** giáo viên, bảng trắng Excalidraw, trợ giảng (P3).
10. **AI** (tuỳ ngân sách): bật Spring AI, thêm implementation AI cho các interface trong `product/features-no-paid-ai.md`.

Làm từng module trọn vẹn (migration → entity → service → API → UI) trước khi sang module kế tiếp.
