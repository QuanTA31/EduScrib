---
paths:
  - "fe/src/**"
---

# Frontend — Animation khi scroll (BẮT BUỘC)

Dùng **một** component dùng chung `components/ui/Reveal.jsx` (bọc `motion.div` với `whileInView`) — không tự viết animation riêng lẻ trong từng trang. Mặc định:
- `initial={{ opacity: 0, y: 24 }}` → `whileInView={{ opacity: 1, y: 0 }}`
- `viewport={{ once: true, amount: 0.2 }}`, `transition={{ duration: 0.5, ease: [0.22, 1, 0.36, 1] }}`
- Có biến thể `stagger` cho danh sách/lưới card (các con trễ nhau ~0.08s).

## Phạm vi
- Mỗi `<section>` trên landing page, portfolio `/t/:slug` và các khối nội dung trong dashboard đều phải bọc `Reveal`.
- Trong dashboard (`/app`, `/learn`) animation **nhẹ hơn** (`y: 12`, `duration: 0.3`) để không làm chậm thao tác; không animate lại khi dữ liệu refetch.
- Nội dung đầu trang (hero, phần nhìn thấy ngay khi mở) animate khi load, không đợi scroll.

## Hiệu năng & accessibility
- Chỉ animate `opacity` và `transform` (không animate width/height/margin) để giữ mượt trên điện thoại yếu.
- Bắt buộc tôn trọng `prefers-reduced-motion`: dùng `useReducedMotion()` hoặc `<MotionConfig reducedMotion="user">` ở provider gốc — khi bật thì hiển thị ngay, không chuyển động.
