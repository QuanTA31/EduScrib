# Handoff — Quét ảnh/file thành text cho Ngân hàng đề (2026-10-12)

Yêu cầu user: "ở chức năng ngân hàng đề, thêm chức năng scan ảnh, file để chuyển thành text". Cỡ **M**, chạy pipeline multi-agent (CLAUDE.md §10).

## Quyết định user đã chốt
1. Text quét được đổ vào textarea của modal **"Dán nhanh nhiều câu"** → bấm "Phân tích" → dùng parser có sẵn (không viết parser mới). Header trang ngân hàng đề có thêm nút **"Quét ảnh / file"**, mở cùng modal đó ở chế độ quét.
2. **Duyệt thêm npm `pdfjs-dist`** (đã cài bản `6.4.299`, ghim cứng phiên bản). PDF đọc trên FE: trang có lớp chữ thì lấy chữ, trang quét thì render canvas rồi OCR. Tối đa 30 trang.
3. Ảnh dùng Tesseract.js `vie+eng` (trên trình duyệt) · `.docx` do BE đọc bằng Apache POI · `.txt` đọc trên trình duyệt.

## Trạng thái pipeline
| Phase | Trạng thái |
|---|---|
| Baseline `agent-diff.sh start` | xong (`931accaa…`) |
| 1 architect | xong — `.claude/PLAN.md` (đọc mục "Test plan" trong đó) |
| 2 coder | xong — BE `clean compile` qua, FE `npm run build` qua, `eslint src` 0 lỗi; đã chụp screenshot (`fe/screenshots/app-question-bank-*.png`); docs đã cập nhật |
| 3 tester | xong — BE 65/65 pass; sau vòng sửa review thì AssessmentTest 18/18; FE lint + build pass |
| 4 reviewer | xong — **APPROVE** ở vòng 2 (vòng 1 có 1 lỗi MAJOR về zip bomb + 7 lỗi MINOR, đều đã sửa) |

**Lưu ý:** phiên PayOS chạy song song đã ghi đè `.claude/PLAN.md` và baseline `agent-diff.sh`. Plan của tính năng quét không còn nữa, file này là nguồn duy nhất. **Còn lại:** chỉ còn mục 3 (kiểm tra tay trên trình duyệt) và mục 4 (báo user, chờ commit).

## File đã đổi
- **BE:** mới `service/assessment/DocxTextExtractor.java` · sửa `QuestionBankService.java` (`extractText`, giới hạn 10 MB / 200.000 ký tự, từ chối `.doc`), `TeacherAssessmentController.java`, `AssessmentDtos.java` (`ExtractedTextResponse`).
- **Endpoint:** `POST /api/v1/teacher/questions/extract-text` (TEACHER, multipart `file`, chỉ nhận `.docx`) → `{ "text": "..." }`. Không có migration, không đổi DB, không lưu tệp.
- **FE:** mới `lib/ocr.js`, `lib/pdfText.js`, `features/teacher/components/question-bank/ScanTextPanel.jsx` · sửa `PasteImportModal.jsx` (prop chế độ quét), `pages/teacher/question-bank/QuestionBankPage.jsx` (nút header, state `importMode`), `features/teacher/api.js` (`useExtractDocxText`), `materials/ScanModal.jsx` (chuyển sang dùng `lib/ocr.js`), `package.json`, `package-lock.json`.
- **Docs:** CLAUDE.md §2, `rules/backend/architecture.md`, `rules/frontend/stack-and-structure.md`, `docs/PROGRESS.md` §1, `docs/TEST-CHECKLIST.md` §9.1, `docs/features.md`, `docs/PROJECT-STRUCTURE.md`, `docs/README.md`.

## Việc còn lại (làm tiếp theo thứ tự)
1. **Tester (haiku):** viết test BE theo "Test plan" trong PLAN.md, thêm vào `AssessmentTest.java`. File .docx dựng ngay trong test bằng POI XWPF, có cả bảng. Các ca cần có: đoạn văn + bảng ra đúng thứ tự; tệp không phải docx hoặc `.doc` → 400; tệp rỗng → 400; STUDENT → 403; ẩn danh → 401. Chạy `./mvnw test -Dtest=AssessmentTest`, rồi chạy cả bộ; FE chạy `npm run lint` + `npm run build`. Có ca fail thì ghi `.claude/TEST_REPORT.md` và gửi cho coder sửa.
2. **Reviewer (sonnet):** review diff (`bash .claude/scripts/agent-diff.sh diff`).
3. **Kiểm tra tay (chưa ai thử):** khởi động lại BE để có endpoint mới. Sau đó thử thật trên trình duyệt: OCR ảnh, PDF có chữ, PDF scan (pdf.js render trang), `.docx`, `.txt`. Kiểm tra text đổ vào ô Dán nhanh rồi phân tích ra câu hỏi.
4. Báo kết quả cho user. Không tự commit. Sau khi user commit thì xoá `.claude/PLAN.md`, `.claude/TEST_REPORT.md` và file này.

## Ghi chú / rủi ro
- `be/pom.xml` khai báo `poi-ooxml` 2 lần (5.5.1 và 5.2.5). Lỗi có từ trước, nằm ngoài phạm vi task nên chưa sửa; code chỉ dùng API có ở cả 5.2.5.
- Worker pdf.js được import qua `pdfjs-dist/build/pdf.worker.min.mjs?url`; `page.render` truyền cả `canvas` lẫn `canvasContext`.
- Coder chỉ so với rule design-system, chưa mở ảnh Stitch để so.
