# Kiến thức deploy EduScrib (Docker + GitHub Actions + Google Cloud VM)

Tài liệu giải thích **luồng hoạt động và cách vận hành** sau khi đã deploy. Hướng dẫn thao tác từng bước từ đầu nằm ở `docs/DEPLOY-GCP.md`; file cấu hình thật ở `be/Dockerfile`, `fe/Dockerfile`, `fe/Caddyfile`, `deploy/`, `.github/workflows/deploy.yml`.

## 1. Bức tranh tổng thể

```
 Máy bạn ──push code──▶ GitHub (repo QuanTA31/EduScrib)
                           │  bấm "Run workflow" (thủ công)
                           ▼
                    GitHub Actions (máy chủ tạm của GitHub)
                     ├─ job build : đóng gói code thành 2 Docker image
                     │      eduscrib-be (Spring Boot), eduscrib-web (React + Caddy)
                     │      └─▶ đẩy lên GHCR (kho image của GitHub, private)
                     └─ job deploy: SSH vào VM ──▶ "kéo image mới và chạy"
                                                    │
 Người dùng ──https://tên-miền──▶ IP tĩnh ──▶ VM trên Google Cloud
                                                 ├─ web (Caddy) :80/:443 ──▶ be (:8080) ──▶ db (PostgreSQL)
                                                 └─ dữ liệu nằm trong volume trên ổ đĩa VM
```

Ba nơi tách biệt: **code** ở GitHub, **máy chạy thật** ở Google Cloud, **người nối hai bên** là GitHub Actions.

## 2. Hạ tầng (làm một lần)

| Thành phần | Là gì | Vì sao cần |
|---|---|---|
| Project `eduscrib` | "Thư mục" chứa tài nguyên và hoá đơn | Gom chi phí và quyền một chỗ |
| Billing + Budget alert | Gắn thẻ/credit, cảnh báo chi phí | Tránh bị trừ tiền ngoài ý muốn (budget chỉ báo email, không tự tắt máy) |
| VM `eduscrib-vm` | Máy Ubuntu 24.04 chạy 24/7 (`e2-medium`, 30 GB, Singapore) | Nơi app chạy thật; ban đầu là máy trống |
| IP tĩnh `eduscrib-ip` | Địa chỉ IP cố định gắn vào VM | IP thường đổi khi tắt/bật máy, tên miền cần địa chỉ không đổi |
| Firewall Allow HTTP/HTTPS | Mở cổng 80, 443 | Để người dùng truy cập |
| DNS bản ghi A (Mắt Bão) | Tra cứu "tên miền → IP" | Trình duyệt biết tới đâu; phải đúng trước lần deploy đầu để Caddy xin được chứng chỉ |

## 3. Chuẩn bị VM

- **Cặp khoá SSH:** khoá công khai (`.pub`) dán vào Metadata của Google Cloud (ổ khoá); khoá bí mật nằm trên máy bạn và trong GitHub Secret `VM_SSH_KEY` (chìa khoá). Nhờ đó bạn và GitHub Actions đăng nhập user `deploy` không cần mật khẩu.
- **Docker + Compose:** đóng gói app thành *image*, chạy image thành *container*; Compose chạy nhiều container theo một file mô tả. Không cài Java, Node, PostgreSQL trực tiếp lên VM.
- **`/opt/eduscrib`** chứa 2 file: `docker-compose.yml` (workflow tự chép lên mỗi lần deploy) và `.env` (bạn tạo một lần, chứa mật khẩu DB, `JWT_SECRET`, email admin; **chỉ nằm trên VM**, không lên GitHub).
- **Swap 2 GB:** dùng ổ đĩa làm RAM dự phòng, tránh chết đột ngột khi RAM 4 GB bị đầy.

## 4. Các file trong repo

**Dockerfile = công thức đóng gói** (2 giai đoạn):
- `be/Dockerfile`: giai đoạn 1 dùng Maven + Java biên dịch ra `.jar`; giai đoạn 2 dùng Java JRE nhẹ, chỉ chép `.jar` và chạy bằng user không phải root. Image cuối nhỏ vì không chứa Maven hay mã nguồn.
- `fe/Dockerfile`: giai đoạn 1 dùng Node chạy `npm run build` ra `dist/`; giai đoạn 2 chép `dist/` vào image Caddy.

**Caddy (`fe/Caddyfile`) là cửa ngõ duy nhất:** tự xin chứng chỉ HTTPS (Let's Encrypt) cho `DOMAIN`; trả file React cho mọi đường dẫn không bắt đầu bằng `/api`; chuyển `/api/*` sang `be:8080`. Giao diện và API cùng origin nên cookie refresh (`SameSite=Strict`) hoạt động mà không cần CORS.

**`deploy/docker-compose.yml` = sơ đồ 3 container:**

| Container | Chạy gì | Ra internet? |
|---|---|---|
| `web` | Caddy + giao diện React | Có (80, 443) |
| `be` | Spring Boot API | Không, chỉ `web` gọi được |
| `db` | PostgreSQL 16 | Không; chỉ mở `127.0.0.1:5432` trên chính VM (để SSH tunnel) |

Các container tìm nhau theo tên (`be`, `db`) trong mạng nội bộ Docker. Thứ tự khởi động: `db` healthy → `be` chạy → `be` healthy → `web` chạy. Dữ liệu nằm trong **volume** (`pgdata`, `storage`, `caddy_data`), nằm ngoài container.

`db` dùng thẳng image `postgres:16-alpine` có sẵn nên **không có job build** cho nó (workflow chỉ build `eduscrib-be` và `eduscrib-web`).

## 5. GitHub Actions (`.github/workflows/deploy.yml`)

Chỉ chạy khi bấm tay: **Actions → Build and deploy → Run workflow** (chọn nhánh `main`). Push code không tự deploy.

**Job `build`** (máy ảo tạm của GitHub): tải code, đăng nhập GHCR bằng `GITHUB_TOKEN` tự cấp, build hai image, đẩy lên GHCR với hai tag `latest` và mã commit (để quay lại bản cũ).

**Job `deploy`** (sau khi build xong): dùng `VM_SSH_KEY` SSH vào `VM_HOST` bằng `VM_USER` → chép `docker-compose.yml` và `backup.sh` lên `/opt/eduscrib/` → gửi token tạm cho VM đăng nhập GHCR → `docker compose pull web be` → `docker compose up -d` → đăng xuất GHCR, dọn image cũ.

Ba secret cần có trong repo: `VM_HOST` (IP tĩnh), `VM_USER` (`deploy`), `VM_SSH_KEY` (toàn bộ khoá bí mật). Quyền workflow: Read and write.

## 6. Điều xảy ra ở lần deploy đầu

1. `db` khởi động, tạo database `eduscrib` trống bằng mật khẩu từ `.env`.
2. `be` khởi động, **Flyway** chạy các migration tạo bảng (log: "Successfully applied N migrations").
3. `AdminBootstrap` tạo admin duy nhất từ `ADMIN_EMAIL` + `ADMIN_INITIAL_PASSWORD` (log: "Created the system admin account"). Không có dữ liệu demo hay tài khoản ghi sẵn.
   Ngay sau đó `PlanDefaultsBootstrap` (chỉ profile `prod`) điền sẵn 4 gói: Free (20 HV, 3 lớp, 500 MB), Basic 99k/th (80 HV, 20 lớp, 5 GB), Pro 199k/th (200 HV, 50 lớp, 20 GB), Studio 399k/th (không giới hạn HV/lớp, 50 GB), giá năm = 10 x giá tháng, kèm tính năng; và nâng giá add-on dung lượng lên +5 GB 35k, +10 GB 65k, +25 GB 150k, +50 GB 299k mỗi tháng (năm = 10 x). Chỉ điền chỗ còn trống/còn giá seed nên chỉnh sửa của admin ở `/admin/plans` không bị ghi đè. DB đã deploy trước đó cũng được cập nhật ở lần khởi động `be` kế tiếp (log: "Seeded default ...", "Raised price of add-on ...").
4. `web` khởi động, Caddy xin chứng chỉ HTTPS (cần DNS đúng IP + cổng 80/443 mở).
5. Vào `https://<domain>`, đăng nhập admin, đổi mật khẩu, cài 2FA.

## 7. Vòng đời hằng ngày

```
Sửa code → commit + push (server chưa đổi gì) → vào Actions bấm Run workflow
→ build image mới → VM kéo về → thay container be/web
→ db và dữ liệu giữ nguyên → người dùng thấy bản mới (gián đoạn vài giây)
```
Migration mới tự chạy khi `be` khởi động. Sửa `.env` thì không cần build: SSH vào VM, `cd /opt/eduscrib && docker compose up -d`.

## 8. An toàn dữ liệu

| Dữ liệu | Nằm ở | Khi deploy lại |
|---|---|---|
| Database | volume `eduscrib_pgdata` | giữ nguyên |
| File upload (tài liệu, mẫu Excel) | volume `eduscrib_storage` | giữ nguyên |
| Chứng chỉ HTTPS | volume `eduscrib_caddy_data` | giữ nguyên |

Build lại / deploy lại **không mất dữ liệu**. Chỉ mất khi: `docker compose down -v`, `docker volume rm ...`, `docker system prune --volumes`, xoá VM hoặc ổ đĩa, hoặc một migration viết sai. Vì dữ liệu chỉ nằm trên một ổ đĩa:
- Cron `deploy/backup.sh` lúc 03:00 (`pg_dump` + tar file upload, giữ 14 ngày).
- Bật thêm **scheduled snapshot** của ổ đĩa trên GCP để có bản sao ngoài VM.
- Mật khẩu `POSTGRES_PASSWORD` chỉ áp dụng lần đầu tạo DB; đổi `.env` sau đó không đổi mật khẩu thật.
- Đổi `JWT_SECRET` làm mất khoá PayOS của giáo viên, khoá PayOS hệ thống admin nhập ở `/admin/payment-settings` (app rơi về khoá env `PAYOS_*` nếu có) và secret 2FA của admin.
- Khoá PayOS hệ thống và tài khoản nhận tiền mua gói có thể nhập trong app (`/admin/payment-settings`, lưu DB, ưu tiên hơn `PAYOS_*`/`BILLING_*` trong `.env`). Kết nối PayOS trong app cần `PAYOS_WEBHOOK_BASE_URL`/`APP_URL` là domain public vì khoá được xác minh trước khi lưu.

### Reset DB khi đổi baseline (bắt buộc một lần sau đợt gộp migration 2026-10-13)

Ngày 2026-10-13 các migration V1–V17 được gộp thành baseline mới V1–V8 (6 schema `identity`, `classroom`, `learning`, `finance`, `subscription`, `platform`). Image mới chạy trên DB cũ **không khởi động được** (Flyway báo lệch checksum / "applied migration not resolved locally") — không hỏng dữ liệu, nhưng phải reset DB trước. **Toàn bộ dữ liệu trên VM sẽ mất** (tài khoản, lớp, học phí…), nên làm khi chưa có người dùng thật hoặc đã báo trước.

1. Sao lưu: `cd /opt/eduscrib && ./backup.sh` (giữ lại bản `pg_dump` để tra cứu nếu cần).
2. Dừng app: `docker compose stop be`.
3. Xoá + tạo lại DB:
   ```bash
   docker compose exec db psql -U eduscrib -d postgres -c "DROP DATABASE eduscrib WITH (FORCE);" -c "CREATE DATABASE eduscrib OWNER eduscrib;"
   ```
4. Xoá tệp cũ trong volume `eduscrib_storage` (tệp mồ côi khi DB mới — metadata trong `platform.stored_files` đã mất), dùng image `postgres:16-alpine` có sẵn trên VM: `docker run --rm -v eduscrib_storage:/data --entrypoint sh postgres:16-alpine -c 'rm -rf /data/* && ls -la /data'` (tên volume kiểm bằng `docker volume ls | grep storage`). Đừng dùng `docker compose run ... be`: nó kéo image `be` từ GHCR mà VM chỉ đăng nhập GHCR trong lúc workflow chạy → `unauthorized`.
5. Deploy image mới qua GitHub Actions (Run workflow) — Flyway chạy V1–V8 (log "Successfully applied 8 migrations"), `AdminBootstrap` tạo lại admin từ `.env`, `PlanDefaultsBootstrap` seed giá/giới hạn/tính năng 4 gói.
6. Đăng nhập admin, đổi mật khẩu, bật lại 2FA; giáo viên (nếu có) đăng ký lại và kết nối lại PayOS; admin nhập lại khoá PayOS hệ thống + tài khoản nhận tiền ở `/admin/payment-settings` (hoặc giữ trong `.env`).

## 9. Xem dữ liệu DB bằng DBeaver (SSH tunnel)

PostgreSQL không bao giờ mở ra internet và **không mở cổng 5432 trên firewall của Google Cloud**. Compose chỉ publish `127.0.0.1:5432` (chỉ chính VM). Từ máy bạn dùng đường hầm SSH:

```
DBeaver ──▶ localhost:5433 (máy bạn) ══ SSH ══▶ VM ──▶ 127.0.0.1:5432 ──▶ container db
```

1. Đảm bảo VM đã áp dụng cổng này (`docker compose ps` thấy `127.0.0.1:5432->5432/tcp`; lần Run workflow gần nhất đã bao gồm).
2. Mở PowerShell, giữ cửa sổ đó (đứng im là bình thường, `Ctrl+C` để đóng):
   ```powershell
   ssh -i "$HOME\.ssh\eduscrib_deploy" -o ServerAliveInterval=60 -L 5433:127.0.0.1:5432 deploy@<IP_TĨNH> -N
   ```
   Kiểm tra: `Test-NetConnection localhost -Port 5433` → `TcpTestSucceeded : True`. Dùng cổng 5433 để không đụng PostgreSQL cài trên máy (5432).
3. DBeaver Community (dbeaver.io/download): Database → New Database Connection → PostgreSQL. Host `localhost`, Port `5433`, Database `eduscrib`, User/Password theo bảng dưới. Test Connection (lần đầu tải driver).
4. Duyệt: Schemas (`identity`, `profile`, `classroom`, `finance`...) → Tables → nhấp đúp → tab Data. Gõ SQL: `Ctrl+]`, chạy `Ctrl+Enter`.

**Hai tài khoản DB, hai mật khẩu khác nhau:**

| User | Mật khẩu | Dùng khi |
|---|---|---|
| `eduscrib` | `DB_PASSWORD` trong `/opt/eduscrib/.env` (`grep DB_PASSWORD /opt/eduscrib/.env`) | Tài khoản chính, đọc + ghi; app dùng tài khoản này |
| `viewer` | mật khẩu bạn đặt khi tạo (xem lệnh dưới) | Chỉ đọc, để xem dữ liệu an toàn |

Tạo user chỉ đọc (trên VM) và đổi mật khẩu sau này:
```bash
cd /opt/eduscrib
docker compose exec db psql -U eduscrib -d eduscrib -c "create role viewer login password 'MAT_KHAU_MANH'; grant pg_read_all_data to viewer;"
docker compose exec db psql -U eduscrib -d eduscrib -c "alter role viewer password 'MAT_KHAU_MOI';"
```
Xem nhanh không cần DBeaver: `docker compose exec db psql -U eduscrib -d eduscrib` rồi `\dn` (ra 6 schema `classroom`, `finance`, `identity`, `learning`, `platform`, `subscription` + `public` chứa `flyway_schema_history`), `\dt identity.*`, `\d identity.users`, `\q`.

Khi phải sửa dữ liệu thật: chạy `backup.sh` trước, dùng Manual Commit trong DBeaver (hoặc `begin; ...; rollback;` để thử trước `commit;`). Đừng sửa tay các cột đã mã hoá (khoá PayOS, secret 2FA).

DBeaver tự mở tunnel (không cần cửa sổ PowerShell): tab SSH → Use SSH Tunnel, Host = IP tĩnh, Port 22, User `deploy`, Public Key = file `eduscrib_deploy`; tab Main để Host `localhost`, Port `5432`. Báo `invalid privatekey` thì đổi Implementation sang SSHJ, hoặc quay lại dùng tunnel PowerShell.

## 10. Bẫy đã gặp và cách xử lý

| Triệu chứng | Nguyên nhân / cách xử lý |
|---|---|
| `be` luôn `unhealthy`, `web` không khởi động | Healthcheck dùng `/dev/tcp` nhưng `CMD-SHELL` chạy `sh` (dash trên Ubuntu) không có `/dev/tcp`. Đã sửa: `["CMD", "bash", "-c", "exec 3<>/dev/tcp/127.0.0.1/8080"]` |
| Log `be` có "Using generated security password" | Cảnh báo vô hại của Spring, app dùng JWT riêng |
| Pull báo `denied` / `unauthorized` | GitHub → Packages → `eduscrib-be`/`eduscrib-web` → Package settings → Manage Actions access → thêm repo quyền Read |
| Actions lỗi `Permission denied (publickey)` | Sai `VM_HOST`/`VM_USER`/`VM_SSH_KEY` (thiếu dòng BEGIN/END) hoặc public key chưa vào Metadata |
| Trình duyệt báo chứng chỉ lỗi | DNS chưa trỏ đúng IP, hoặc VM chưa bật Allow HTTP/HTTPS; xem `docker compose logs web` |
| `be` restart liên tục | `docker compose logs be`; thường thiếu biến trong `.env` (`JWT_SECRET`, `DB_PASSWORD`, `ADMIN_*`) |
| Đăng nhập xong bị văng | `APP_URL` sai (phải `https://<domain>`) hoặc truy cập bằng địa chỉ khác (IP, `www`) |
| `docker: permission denied` trên VM | Chưa thoát SSH vào lại sau `usermod -aG docker deploy` |
| DBeaver `Connection refused` | Cửa sổ tunnel đã đóng, hoặc VM chưa mở `127.0.0.1:5432` |
| `channel 2: open failed: connect failed` ở cửa sổ tunnel | `db` chưa publish cổng 5432 trên VM; deploy lại hoặc `docker compose up -d db` |
| `bind: Address already in use` | Đổi cổng 5433 sang 5434 ở cả lệnh `ssh -L` và DBeaver |
| `password authentication failed` | Nhầm cặp user/mật khẩu (`eduscrib` ↔ `DB_PASSWORD`, `viewer` ↔ mật khẩu riêng) |
| `be` không khởi động, log Flyway "Validate failed" / "Detected applied migration not resolved locally" | DB còn lịch sử migration cũ (trước baseline 2026-10-13) → làm mục 8 "Reset DB khi đổi baseline" |
| `docker compose run/pull ... be` trên VM báo `error from registry: unauthorized` | VM chỉ đăng nhập GHCR trong lúc workflow deploy chạy (xong là logout) → không kéo image bằng tay; việc cần image thì dùng image đã có sẵn (vd. `postgres:16-alpine`) hoặc chạy qua workflow |
| Repo GitHub đã đổi tên | Remote hiện là `https://github.com/QuanTA31/EduScrib.git`; tên image GHCR lấy từ chủ repo (`ghcr.io/quanta31/...`) nên không đổi |
| Deploy xong nhưng `/robots.txt` vẫn trả `index.html` (`content-type: text/html`), trong khi `/sitemap.xml` đã đúng | Cloudflare cache theo đuôi file: `.txt` nằm trong danh sách cache mặc định, `.xml` thì không. Bản cũ (SPA fallback) bị giữ lại `max-age=14400`. Kiểm tra bằng `curl -sI https://eduscrib.id.vn/robots.txt \| grep -i cf-cache-status` (thấy `HIT` kèm `Age`) và `curl -s "https://eduscrib.id.vn/robots.txt?cb=1"` (có query thì không dính cache, ra bản đúng). Xử lý: Cloudflare → Caching → Configuration → Purge Cache → **Custom Purge** → URL → `https://eduscrib.id.vn/robots.txt`. Gặp lại mỗi khi đổi nội dung một file tĩnh có đuôi nằm trong danh sách cache của Cloudflare |
| File tĩnh **mới thêm** (ảnh, icon) deploy xong vẫn trả `text/html` | Cùng gốc với bẫy trên nhưng nguy hiểm hơn: Caddy có `try_files {path} /index.html` nên **trước khi deploy**, URL chưa tồn tại vẫn trả 200 + `index.html` — ai (hoặc lệnh `curl` kiểm tra nào) chạm vào URL đó sẽ khiến Cloudflare cache luôn bản HTML sai, deploy xong vẫn `HIT` bản cũ. Gặp 2026-10-25 với `/favicon-96.png`, `/icon-512.png`, `/og-image.png` (riêng `/favicon.ico`, `/apple-touch-icon.png`, `/icon-192.png` chưa ai gọi nên lên đúng ngay). Phân biệt: `curl -sI '<url>?v=1'` ra `image/png` còn URL trần ra `text/html` ⇒ chỉ là cache, origin không sai. Xử lý: Custom Purge đúng các URL đó. **Tránh:** đừng `curl` URL file tĩnh mới trước khi deploy xong |
| Bing hiện kết quả `eduscrib.id.vn › app` với dòng "the site won't allow us" (2026-10-27) | `robots.txt` từng `Disallow: /app` nên bot không đọc được trang, không thấy `noindex` (thẻ meta do JS gắn) → URL bị index "mù". Đã sửa: bỏ `Disallow` cho `/app`, `/learn`, `/admin` và Caddy trả header `X-Robots-Tag: noindex, nofollow` cho các đường dẫn đó. Kiểm tra: `curl -sI https://eduscrib.id.vn/app \| grep -i x-robots-tag`. Sau deploy: purge cache `robots.txt` (bẫy ở trên), rồi Bing Webmaster → URL Inspection `/app` → Request indexing để Bing gỡ. **Không** thêm lại `Disallow` cho đường dẫn đang muốn gỡ khỏi index |
| Bing báo trang chủ thiếu `<h1>` | Bing đọc HTML gốc, chưa chạy JS. `fe/index.html` có sẵn khối tĩnh ẩn (sr-only) trong `#root` chứa `<h1>` + mô tả + link; React thay khối này khi mount. Đổi tiêu đề trang chủ thì sửa cả khối này |
| Job `indexnow` báo `403` / `key not valid` | Bing không tải được `https://eduscrib.id.vn/<key>.txt`. Gần như luôn là hai bẫy cache `.txt` ở trên: Cloudflare giữ lại bản `index.html` fallback thay vì file khoá. `fe/scripts/ping-indexnow.mjs` kiểm tra URL khoá **trước** khi gửi và in sẵn URL cần Custom Purge. Muốn thử script mà không chạm production: `npm run indexnow -- --dry-run` |

## 11. Vận hành

- Xem log: `docker compose logs -f --tail=200 be` (hoặc `web`, `db`); trạng thái: `docker compose ps`.
- Khởi động lại một service: `docker compose restart be`.
- Quay lại bản cũ: trên VM `TAG=<sha commit cũ> docker compose up -d` (tag image là SHA commit, xem ở GitHub Packages).
- Tiết kiệm credit: **Stop** VM khi chưa dùng; ổ đĩa và IP tĩnh vẫn tính phí nhẹ. Hết 90 ngày dùng thử, Google yêu cầu nâng cấp tài khoản nếu không VM bị dừng.
- Không bao giờ dán mật khẩu, `JWT_SECRET`, khoá SSH bí mật hay nội dung `.env` vào chat hay commit lên GitHub.
