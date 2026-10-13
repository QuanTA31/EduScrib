# Quy tắc làm việc cho Claude

- **Luôn trả lời user bằng tiếng Việt** (giải thích, tóm tắt, câu hỏi lại, báo cáo kết quả). Thuật ngữ kỹ thuật, tên file, tên class, lệnh và code giữ nguyên tiếng Anh.

- **Không bao giờ xoá, đổi tên hay di chuyển `docs/PROJECT-STRUCTURE.md`** (chỉ cập nhật nội dung khi cấu trúc dự án đổi). Chỉ ngoại lệ khi user yêu cầu rõ ràng xoá chính file đó.
- Giữ phạm vi thay đổi đúng yêu cầu; không tự refactor phần không liên quan.
- Trước khi thêm dependency mới (Maven/npm) ngoài danh sách đã quy định, hỏi user.
- Thay đổi database **không cần hỏi user trước** (user bỏ quy tắc này ngày 2026-10-01): đổi schema bằng Flyway migration mới (số lớn nhất hiện có + 1 — xem `CLAUDE.md` §2), không sửa migration đã có; khi báo kết quả, liệt kê rõ migration/bảng/cột đã thêm hoặc đổi.
- Task UI phải đáp ứng `frontend/ui-screenshot-verification.md`, `frontend/responsive.md`, `frontend/scroll-animation.md` — chưa đáp ứng thì chưa được coi là hoàn thành.
- Không bắt buộc chạy `npm run lint` hay `./mvnw test` sau khi sửa code (user bỏ quy tắc này ngày 2026-10-01) — chỉ chạy khi user yêu cầu.
- Không commit/push trừ khi user yêu cầu. Commit message dạng Conventional Commits (`feat(classroom): ...`, `fix(finance): ...`).
- Không commit secret, file `.env`, `Idea.docx`, ảnh tham khảo thiết kế.
- Comment code và tên biến bằng **tiếng Anh**; text hiển thị cho người dùng bằng **tiếng Việt**.
- Khi tạo UI mới, tuân thủ `frontend/design-system.md` — nếu cần một pattern chưa có, tạo component trong `components/ui/` để tái sử dụng.
