---
paths:
  - "be/pom.xml"
  - "be/src/main/resources/application*"
  - "be/src/main/java/**/config/**"
  - "be/**/auth/security/**"
---

# Backend — Cấu hình & dependency

## Cấu hình
- `application.yml` + profile `dev` (mặc định: seed demo, admin `Admin@123`), `test` (DB `eduscrib_test`), `prod` (bắt buộc khi deploy: tắt seed, giảm log). Cấu hình riêng của app nằm dưới `eduscrib.*` (`EduscribProperties`).
- Secret (DB password, JWT secret, SMTP…) đọc từ biến môi trường hoặc `be/config/application.yml` (Spring Boot tự nạp `./config/`; file đã gitignore, mẫu: `be/config/application.example.yml`), **không commit**. Profile `prod` (`application-prod.yml`) dùng khi deploy.

## Dependency đã thêm (người dùng duyệt 2026-09-30)
- `org.apache.poi:poi-ooxml` — Excel (mẫu báo cáo Module R, xuất danh sách phiếu).
- `com.github.librepdf:openpdf` 3.x (package `org.openpdf.text`) — PDF phiếu học phí/phiếu thu/báo cáo tháng; font Be Vietnam Pro nhúng ở `src/main/resources/fonts` (OFL).

## Biến môi trường
DB (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`), `JWT_SECRET`, admin (`ADMIN_EMAIL`, `ADMIN_INITIAL_PASSWORD`), email (`MAIL_ENABLED`, `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM`), `GOOGLE_CLIENT_ID`, tài khoản nhận tiền gói (`BILLING_*`), PayOS hệ thống (`PAYOS_*`), `APP_URL`, `STORAGE_ROOT`. Chi tiết: `docs/README.md`.
- `BILLING_*` và khoá `PAYOS_CLIENT_ID`/`PAYOS_API_KEY`/`PAYOS_CHECKSUM_KEY` chỉ là **giá trị dự phòng**: cấu hình admin nhập ở `/admin/payment-settings` (lưu DB) được ưu tiên; đọc qua `SystemPayosAccountService` / `BillingAccountService`, không đọc `properties.payos()`/`billing()` trực tiếp. `PAYOS_API_BASE_URL`, `PAYOS_WEBHOOK_BASE_URL`, `link-ttl-hours` vẫn chỉ từ env.

## Lưu ý dependency hiện tại
- `jjwt` đang là `0.11.5` (API cũ) — nếu nâng lên `0.12.x` thì API builder/parser thay đổi.
- `spring-boot-starter-data-redis-reactive` có trong `pom.xml` nhưng code chưa dùng Redis (app chạy Spring MVC blocking). Nên đổi sang `spring-boot-starter-data-redis` nếu không có lý do dùng reactive — hỏi user trước khi đổi.
- Spring AI đang bị comment — giữ nguyên cho đến giai đoạn AI (xem `product/features-no-paid-ai.md`).
