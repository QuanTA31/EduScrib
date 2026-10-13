---
paths:
  - "fe/src/**"
---

# Frontend — Mobile-friendly (BẮT BUỘC)

- Thiết kế **mobile-first**: viết class cho mobile trước, rồi `sm:`/`md:`/`lg:` cho màn lớn hơn. Kiểm tra ở các kích thước 360, 390, 768, 1024, 1440px.
- **Không có thanh cuộn ngang** ở bất kỳ kích thước nào.
- Vùng bấm (nút, link, icon) tối thiểu **44×44px**; input cỡ chữ ≥ 16px (tránh iOS tự zoom).
- Heading hero nhỏ lại trên mobile (vd. `text-4xl md:text-7xl`); lưới nhiều cột thu về 1 cột.
- Dashboard: sidebar chuyển thành drawer (menu hamburger) trên mobile; cân nhắc thanh điều hướng dưới cho `/learn/*` vì học viên/phụ huynh chủ yếu dùng điện thoại.
- Bảng dữ liệu: trên mobile chuyển thành danh sách card, hoặc bọc trong vùng cuộn ngang riêng của bảng (không làm cả trang cuộn ngang).
- Modal thành bottom sheet toàn chiều ngang trên mobile. Form 1 cột, nút submit rộng toàn chiều ngang.
- Ảnh/minh hoạ responsive (`max-w-full h-auto`), dùng `loading="lazy"` cho ảnh dưới màn hình đầu tiên.
