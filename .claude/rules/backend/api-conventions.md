---
paths:
  - "be/**/controller/**"
  - "be/**/dto/**"
  - "be/**/exception/**"
  - "be/**/util/**"
---

# Backend — Quy ước API

- Prefix `/api/v1` + vùng theo người gọi (chặn role ở `SecurityConfig`): `/teacher/**` (TEACHER), `/student/**` (STUDENT), `/admin/**` (ADMIN), `/public/**` và `/auth/**` (không cần đăng nhập), còn lại (`/account/**`, `/notifications/**`, `/feedback/**`) cần đăng nhập. REST, danh từ số nhiều: `/api/v1/teacher/classes/{classId}/sessions`. Endpoint → controller: bảng trong `backend/architecture.md`.
- Danh tính lấy từ `AuthenticatedUser.currentUserId()` — không nhận `teacherId`/`studentId` từ client.
- Phân trang: `?page=0&size=20&sort=createdAt,desc` → trả `PageResponse<T>` (`content`, `page`, `size`, `totalElements`, `totalPages`) cho danh sách có thể lớn (một số danh sách cũ còn trả `List` — xem `docs/PROGRESS.md` §6).
- Lỗi: ném `ApiException` (`notFound`/`badRequest`/`conflict`/`forbidden`) → `GlobalExceptionHandler` trả `ProblemDetail` (RFC 9457). Message lỗi hiển thị cho user bằng tiếng Việt. Validate bằng `@Valid` + Bean Validation trên record.
- Auth: JWT access token 15 phút (`Authorization: Bearer`) + refresh token 7 ngày trong cookie HttpOnly (lưu DB, xoay vòng; cờ `Secure` khi `app-url` là https). Stateless; FE gọi qua Vite proxy cùng origin, CORS cho `http://localhost:5173`.
- Tải tệp: `ResponseEntity<byte[]>` qua `util/Downloads` (tên tệp UTF-8).
