---
paths:
  - "fe/**"
---

# Frontend — Chụp screenshot & so sánh với design gốc (BẮT BUỘC)

Một task UI chưa đáp ứng quy tắc này (cùng `responsive.md` và `scroll-animation.md`) thì chưa được coi là hoàn thành.

Design gốc: các màn Stitch trong `design-refs/stitch/screenshots/<slug>.png` (tra màn ↔ route trong `design-refs/stitch/README.md`; màn `…m` là bản mobile) và token trong `design-refs/stitch/DESIGN.md`.

Sau **mỗi thay đổi lớn** về UI (trang mới, section mới, đổi layout/màu/typography, component `ui/` mới):
1. Chạy `npm run dev` (FE), và BE nếu trang cần dữ liệu.
2. Chụp screenshot bằng Playwright qua script có sẵn trong `fe/scripts/` — `screenshot-app.mjs` (trang cần đăng nhập: `node scripts/screenshot-app.mjs <user> <pass> /app '/app/tests/1@@Tên nút'`), `screenshot.mjs` (trang public), `screenshot-test-link.mjs` (làm bài bằng link); chạy bằng PowerShell hoặc Git Bash với `MSYS_NO_PATHCONV=1`. Chụp full page ở **2 kích thước — desktop 1440×900 và mobile 390×844**, lưu vào `fe/screenshots/<tên-trang>-<desktop|mobile>.png` (thư mục này phải nằm trong `.gitignore`). Chờ animation chạy xong trước khi chụp (scroll hết trang hoặc bật `reducedMotion: 'reduce'`) để không chụp phải section đang ẩn.
3. Dùng tool Read mở screenshot và màn Stitch tương ứng, so sánh theo checklist:
   - Màu: canvas `app`, card `surface`, indigo cho hành động chính, sidebar `bg-night` giống nhau ở mọi vai trò, cam đào chỉ để nhấn — đúng `frontend/design-system.md`.
   - Typography: Plus Jakarta Sans, cỡ/độ đậm tiêu đề trang, nhãn chữ hoa nhỏ, con số chỉ số.
   - Khoảng trắng, nhịp độ các section, căn lề container.
   - Button, card, viền, bo góc, không đổ bóng thừa.
   - Bản mobile: không tràn ngang, chữ không quá to/nhỏ, không có phần tử chồng lên nhau.
4. Sửa các điểm lệch rồi chụp lại. Khi báo hoàn thành, liệt kê ngắn gọn những gì đã so sánh và đã chỉnh.
