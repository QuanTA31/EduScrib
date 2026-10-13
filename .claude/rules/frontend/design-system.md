---
paths:
  - "fe/src/**"
---

# Frontend — Design system (theo Stitch "Educo Workspace")

Nguồn thiết kế gốc: `design-refs/stitch/` (gitignore) — `DESIGN.md` (token gốc từ Stitch), `screenshots/<slug>.png` + `html/<slug>.html` cho từng màn, `README.md` là bảng đối chiếu màn ↔ route. Người dùng chọn phong cách này ngày 01/10/2026, thay cho phong cách spade/ArchitectUI cũ.

Phong cách: **SaaS giáo dục hiện đại, mềm mại** — nền slate rất nhạt, card trắng bo lớn có viền mảnh + bóng tím rất nhẹ, hành động chính màu indigo dạng pill có glow, **một sidebar tím đậm (midnight violet) duy nhất cho mọi vai trò**, điểm nhấn cam đào dùng tiết chế.

## Màu (nguồn thật: `@theme` trong `fe/src/styles/index.css`)
```css
--color-paper:  #ffffff;  /* card, input */
--color-app:    #f8fafc;  /* nền trang (canvas) */
--color-ink:    #191c1e;  /* chữ chính */
--color-ink-muted: #5f6475; /* chữ phụ */
--color-line:   #e2e8f0;  /* viền, divider */
--color-table-head: #eef0f6;  /* header bảng (DataTable) */
--color-primary: #4f46e5; --color-primary-hover: #4338ca;
--color-primary-soft: #eef2ff; --color-primary-light: #818cf8;
--color-night: #1e0a45; --color-night-800: #2b0955; --color-night-700: #3b1a70; /* sidebar, panel tối */
--color-accent: #ff6b4a; --color-accent-strong: #ea580c; --color-accent-soft: #fff7ed; /* nhấn */
--color-lavender: #f5f3ff;
--color-success: #059669; --color-warning: #d97706; --color-danger: #dc2626; --color-info: #0284c7;
--shadow-card:  bóng tím rất nhẹ (Level 1);  --shadow-float: modal, thẻ nổi (Level 2);  --shadow-glow: glow indigo cho nút chính
```
- Utility `surface` = nền trắng + viền `rgb(226 232 240 / .8)` + `shadow-card`. Card/ô nội dung dùng `surface rounded-2xl` (card lớn `rounded-3xl`).
- Ô phụ bên trong card (khối lịch, điểm nhỏ, dòng danh sách): nền `#f1f5f9`, `rounded-2xl`, không viền.
- Màu trạng thái chỉ cho badge, số liệu, dải màu cạnh; không tô nền diện rộng (trừ thẻ hero indigo).
- **Không** dùng lại token cũ `cream`, `forest-*`, `lime`, `olive`, `umber` (đã xoá).

## Bố cục dashboard (`/app`, `/learn`, `/admin` — `components/layout/AppShell.jsx`)
- **Sidebar giống hệt nhau cho cả 3 vai trò**: nền `bg-night`, rộng 260px, logo + nhãn cổng (`PORTAL_LABEL`), **nhóm menu ngăn bằng đường kẻ mảnh `border-white/8` + tiêu đề chữ hoa nhỏ `text-white/40`, không bọc nhóm trong hộp** (không `bg-white/6 rounded-2xl`), mục thường `text-white/75`, mục active nền `bg-primary` chữ trắng có glow, cuối sidebar là **thẻ người dùng phẳng** (avatar + tên + vai trò + nút đăng xuất, không nền hộp). Trên mobile sidebar là drawer cùng màu. Không tạo sidebar trắng/xám riêng cho trang nào.
- Topbar trắng mờ (`bg-paper/85 backdrop-blur`), chuông thông báo + avatar tròn indigo + tên + chip vai trò.
- Học viên trên mobile có thanh điều hướng dưới (5 mục + "Thêm" mở drawer).
- Nội dung `max-w-7xl`; trang thường: `PageHeader` → hàng `StatCard` (4 ô) → lưới `xl:grid-cols-3` (nội dung chính 2 cột + cột phụ).

## Typography
- Một font duy nhất **Plus Jakarta Sans** (Google Fonts, có tiếng Việt). Token `font-mono` cũng trỏ về font này (giữ tên để không phá code cũ), số dùng `tabular-nums`.
- Tiêu đề trang 26/32px `font-bold`/`font-extrabold`, `tracking-tight`; tiêu đề card 16–18px `font-bold` (không viết hoa toàn bộ).
- Nhãn nhỏ (label chỉ số, header bảng): 11px `font-bold uppercase tracking-[0.06em] text-ink-muted`.
- Con số chỉ số: 28px `font-extrabold`.

## Thành phần (`components/ui/`)
- **Button**: pill `rounded-full`, `font-semibold`. `primary`/`solid` = indigo + glow; `soft` = nền `primary-soft` chữ indigo; `secondary` = trắng viền mảnh; `ghost`; `light` & `outline-dark` dùng trên nền tối/indigo; `accent`; `danger`, `danger-ghost`.
- **Card / CardHeader**: CardHeader có ô icon `rounded-xl bg-primary-soft`, tiêu đề câu thường, actions bên phải.
- **StatCard**: nhãn chữ hoa nhỏ + icon tròn pastel, số lớn; `edge` thêm dải màu bên trái (trang danh sách); `progress` thêm thanh tiến độ.
- **Badge**: pill pastel (nền nhạt + chữ đậm cùng tông).
- **Tabs / Segmented**: rãnh xám `#eef0f6` bo tròn, mục active nền trắng chữ indigo; `Segmented block` để chia đều toàn chiều ngang.
- **Field / Input**: `rounded-xl`, cao ~48px, focus ring indigo nhạt; `Input icon={...}` cho icon đầu ô; `PasswordInput` (hiện/ẩn) + `PasswordStrength`.
- **RadialProgress**: vòng tiến độ gradient indigo, `inverted` khi đặt trên nền indigo/tối.
- **Modal**: `rounded-3xl`, overlay `bg-night/45`; bottom sheet trên mobile.
- **ConfirmDialog**: bọc `Modal size="sm"`, nút Huỷ (`secondary`) + xác nhận (`danger`/`solid` theo `tone`); dùng thay `window.confirm`, không tự đóng.
- **DataTable**: header nền token table-head (#eef0f6, đậm hơn canvas một bậc để tách khỏi hàng bộ lọc) chữ hoa nhỏ, hover dòng `primary-soft`; mobile thành card.
- **Thẻ hero**: gradient `from-primary via-[#5b4ef0] to-[#7c3aed]` (hoặc `from-night` cho banner tối), chữ trắng, nút `light` — dùng cho "lớp học tiếp theo", phiếu học phí cần đóng, tổng kết điểm.
- Icon lucide 16–22px, stroke 1.6–2. Avatar chữ cái đầu (không dùng ảnh stock).
- Cần pattern mới → tạo component trong `components/ui/`.

## Trang công khai & đăng nhập
- Header trắng sticky (`MarketingHeader`), footer trắng nhiều cột (`Footer`), CTA cuối là panel gradient indigo (`landing/sections/FinalCta.jsx`).
- Landing: Hero (nền gradient lavender + thẻ xem trước dashboard) → 3 vấn đề & giải pháp → môn học → 5 module (bento) → cổng học viên/phụ huynh → cảm nhận → bảng giá (`features/common/PlanCards.jsx`) → CTA.
- Đăng nhập/đăng ký: `AuthLayout` (panel `bg-night` bên trái trên lg + form bên phải); các bước khác (quên/đặt lại/đổi mật khẩu, chào mừng, 2FA): `AuthCard` (card giữa trang có dải màu trên đỉnh).

## Nội dung — không đưa vào UI dù Stitch có vẽ
- Tính năng AI, Zalo ZNS, SMS, QR điểm danh động, chống chuyển tab, "giám sát AI" — sản phẩm chỉ có email + thông báo trong app (`product/features-no-paid-ai.md`).
- Không quảng cáo tính năng chưa có: tự luận/rubric, đề ma trận, bản đồ/radar năng lực, nhắc lịch tự động; badge gói không ghi "Phổ biến nhất" khi chưa có số liệu.
- Số liệu/chứng nhận bịa (số giáo viên tin dùng, % uptime, "chuẩn ISO", hotline giả); tên "Educo" — thương hiệu luôn là **EduScrib**.

## Chung
- Accessibility: tương phản WCAG AA, focus ring indigo 2px có offset, mọi input có label, vùng bấm ≥ 44px.
- Animation theo `frontend/scroll-animation.md`; hover dùng `transition-colors`.
- Ngôn ngữ giao diện: tiếng Việt. Tiền tệ VND (`vi-VN`), ngày giờ `dd/MM/yyyy HH:mm`, múi giờ `Asia/Ho_Chi_Minh`.
