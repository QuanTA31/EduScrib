---
paths:
  - "be/**"
---

# Backend — Đa người dùng (tenant isolation) — BẮT BUỘC

- Mọi dữ liệu nghiệp vụ (lớp, buổi học, điểm danh, học phí, đề, bài làm, ghi chú) thuộc về một `teacher_id`. Mọi query của TEACHER phải lọc theo giáo viên đang đăng nhập (lấy từ `SecurityContext`, **không** tin `teacherId` từ client).
- Học viên (`students`) là thực thể toàn cục, có thể học nhiều giáo viên. Giáo viên chỉ thấy học viên qua quan hệ `teacher_students` của mình; dữ liệu giáo viên A tạo không hiển thị cho giáo viên B. Hồ sơ học viên do giáo viên tạo (chưa có tài khoản) chỉ giáo viên tạo thấy.
- STUDENT chỉ truy cập dữ liệu của chính mình (tổng hợp mọi giáo viên của mình). Kiểm tra quyền ở tầng service.
- Không có role `PARENT`: phụ huynh xem chung trên tài khoản học viên.
- `ADMIN` là tài khoản duy nhất, không thuộc tenant nào. Mặc định chỉ xem số liệu tổng, không đọc nội dung dữ liệu nghiệp vụ của giáo viên (điểm danh, học phí, bài làm) — chi tiết còn chờ chốt trong `docs/features.md` (Module Z). Mọi thao tác admin ghi audit log.
- Bài test chia sẻ bằng link + passcode: token phiên làm bài chỉ cho phép đọc đề, lưu đáp án và nộp của đúng lượt làm đó; không gửi đáp án đúng xuống client khi đang làm.
- Viết test cho trường hợp "user A không đọc được dữ liệu user B" với mỗi endpoint mới.
