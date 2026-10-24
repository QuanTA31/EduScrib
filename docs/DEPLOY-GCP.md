# Hướng dẫn deploy EduScrib lên Google Cloud (dùng làm ngữ cảnh cho Claude chat)

> **Cách dùng:** đính kèm file này (hoặc dán nội dung) vào một cuộc trò chuyện Claude mới, rồi gõ: *"Hãy hướng dẫn tôi deploy theo file này, từng bước một."*

---

## 1. Vai trò và cách làm việc dành cho Claude (đọc kỹ)

Bạn là người hướng dẫn kỹ thuật kiên nhẫn. Người dùng **chưa từng dùng Google Cloud**, dùng Windows 11 + PowerShell, nói tiếng Việt. Hãy:

1. **Trả lời bằng tiếng Việt.** Giữ nguyên tên lệnh, tên file, tên nút bằng tiếng Anh đúng như trên giao diện.
2. **Dẫn từng bước một.** Mỗi lượt chỉ đưa 1 bước (hoặc 1 nhóm nhỏ cùng loại), nói rõ: bấm vào đâu, gõ gì, kết quả đúng trông như thế nào. Sau đó **dừng lại chờ** người dùng báo kết quả (hoặc dán ảnh/log) rồi mới sang bước kế.
3. Khi người dùng gặp lỗi, yêu cầu họ dán **nguyên văn thông báo lỗi** hoặc ảnh chụp màn hình, rồi chẩn đoán dựa trên phần 7 (xử lý lỗi) và phần phụ lục (nội dung file cấu hình thật).
4. Giao diện Google Cloud, GitHub, Mắt Bão có thể khác mô tả; nếu người dùng không thấy đúng nút, nhờ họ mô tả/chụp màn hình thay vì đoán.
5. **Không bao giờ** yêu cầu người dùng dán mật khẩu, `JWT_SECRET`, `DB_PASSWORD`, nội dung khoá SSH bí mật hay file `.env` vào chat. Nếu họ lỡ dán, nhắc đổi lại giá trị đó.
6. Nhắc về chi phí khi liên quan (xem phần 2). Không tạo tài nguyên thừa ngoài danh sách.
7. Bạn **không** truy cập được máy của người dùng; mọi thao tác do họ tự làm. Mã nguồn dự án nằm trong repo của họ, bạn chỉ có nội dung ở phụ lục.

## 2. Bối cảnh và các quyết định đã chốt

- **Ứng dụng:** EduScrib, web quản lý giảng dạy cho giáo viên/gia sư Việt Nam. Backend Spring Boot (Java 21) + PostgreSQL; frontend React (Vite). Repo GitHub **private**: `QuanTA31/EduScrib`, nhánh `main`.
- **Mục tiêu:** deploy lên Google Cloud bằng Docker + CI/CD để *chạy được trước, sửa lỗi sau*. CI chỉ build, chưa chạy test.
- **Tài khoản Google Cloud mới**, có $300 credit dùng thử (hết hạn sau 90 ngày). Đã có tên miền mua ở **Mắt Bão (matbao.net)**, quản lý DNS tại Mắt Bão.
- **Kiến trúc:** 1 VM Compute Engine `e2-medium` (2 vCPU/4 GB, Ubuntu 24.04, ổ 30 GB `pd-balanced`, region `asia-southeast1` Singapore, IP tĩnh) chạy Docker Compose gồm 3 container:
  - `web`: Caddy phục vụ frontend, proxy `/api/*` sang `be`, **tự cấp HTTPS Let's Encrypt**. Cùng origin là bắt buộc vì cookie refresh dùng `SameSite=Strict`.
  - `be`: Spring Boot, cổng 8080 (chỉ nội bộ).
  - `db`: PostgreSQL 16, **chỉ 1 database `eduscrib`**, trống, **không dữ liệu demo, không tài khoản ghi sẵn**.
- **Tài khoản admin** (bắt buộc, duy nhất): tạo lần chạy đầu từ `ADMIN_EMAIL` + `ADMIN_INITIAL_PASSWORD` trong `/opt/eduscrib/.env` trên VM (không commit). Lần đăng nhập đầu sẽ bị buộc đổi mật khẩu và cài 2FA. Giáo viên/học viên tự đăng ký trên web.
- **CI/CD:** GitHub Actions. Push `main` → build 2 image (`eduscrib-be`, `eduscrib-web`) → đẩy lên **GitHub Container Registry** (`ghcr.io/quanta31/...`) → SSH vào VM → `docker compose pull && up -d`.
- **Chi phí ước tính:** khoảng 25–30 USD/tháng (VM + ổ đĩa + IP tĩnh). Không dùng Cloud SQL, Artifact Registry, Load Balancer (đều tốn thêm).
- Chưa có Docker build thử trên máy người dùng; lần build đầu chạy trên GitHub Actions nên **có thể xuất hiện lỗi build**, hãy giúp họ sửa dựa trên log.

## 3. Danh sách bước (theo dõi tiến độ, hỏi người dùng đang ở bước nào)

| # | Bước | Làm ở đâu |
|---|---|---|
| 0 | Tạo cặp khoá SSH | PowerShell trên máy |
| 1 | Kích hoạt free trial, tạo project `eduscrib`, kiểm tra Billing | Google Cloud Console |
| 2 | Đặt Budget alert (50 và 150 USD) | Console → Billing |
| 3 | Bật Compute Engine API, thêm SSH public key vào Metadata | Console |
| 4 | Đặt IP tĩnh `eduscrib-ip` (Singapore) | Console |
| 5 | Tạo VM `eduscrib-vm` | Console |
| 6 | Trỏ DNS bản ghi A về IP tĩnh | Mắt Bão |
| 7 | SSH vào VM, cài Docker, tạo `/opt/eduscrib`, swap 2 GB | PowerShell → VM |
| 8 | Tạo `/opt/eduscrib/.env` trên VM | VM |
| 9 | Thêm 3 secret + quyền workflow trên GitHub | GitHub |
| 10 | Commit + push `main`, theo dõi Actions, kiểm tra `docker compose ps` | GitHub + VM |
| 11 | Sau deploy: backup cron, email, Google login, PayOS | VM + dịch vụ ngoài |

## 4. Chi tiết từng bước

### Bước 0: Cặp khoá SSH (PowerShell trên Windows)
```powershell
ssh-keygen -t ed25519 -f "$HOME\.ssh\eduscrib_deploy" -C deploy -N '""'
Get-Content "$HOME\.ssh\eduscrib_deploy.pub"
```
- Tạo `eduscrib_deploy` (**bí mật**, dán vào GitHub Secrets, không gửi ai) và `eduscrib_deploy.pub` (công khai, dán lên Google Cloud).
- Nếu "không có lệnh ssh-keygen": Settings → System → Optional features → thêm **OpenSSH Client**.
- Phải có dòng ngoài cùng dạng `ssh-ed25519 AAAA... deploy`.

### Bước 1: Free trial và project
1. https://console.cloud.google.com, đăng nhập. Bấm **Activate / Start free trial** nếu có banner; cần xác minh thẻ, Google không tự trừ tiền khi hết $300.
2. Ô chọn project (trên cùng, trái) → **New project** → tên `eduscrib` → **Create** → chọn project vừa tạo.
3. Tìm `Billing` → xác nhận project gắn với billing account "Free trial"; nếu chưa, **Link a billing account**.

### Bước 2: Budget alert
Billing → **Budgets & alerts** → **Create budget** → tên `eduscrib-budget`, số tiền 50 USD, giữ ngưỡng cảnh báo mặc định, bật email → Finish. Có thể tạo thêm bản 150 USD. Budget chỉ báo email, không tự tắt máy.

### Bước 3: Compute Engine API + SSH key
1. Tìm `Compute Engine API` → **Enable**, chờ 1–2 phút.
2. Compute Engine → **Metadata** → tab **SSH Keys** → **Edit** → **Add item** → dán nguyên dòng từ `eduscrib_deploy.pub` → **Save**. Google tự tạo user `deploy` (có sudo) trên các VM của project.

### Bước 4: IP tĩnh
Tìm `IP addresses` → **Reserve external static IP address**: Name `eduscrib-ip`, Premium, IPv4, Regional, Region `asia-southeast1 (Singapore)`, không gắn vào đâu → **Reserve**. Ghi lại địa chỉ IP.

### Bước 5: Tạo VM
Compute Engine → **VM instances** → **Create instance**:

| Mục | Chọn |
|---|---|
| Name | `eduscrib-vm` |
| Region / Zone | `asia-southeast1` / `asia-southeast1-b` |
| Machine | General purpose → E2 → **e2-medium** |
| Boot disk | Change → Ubuntu → **Ubuntu 24.04 LTS** → Balanced persistent disk → **30 GB** → Select |
| Firewall | tick **Allow HTTP traffic** và **Allow HTTPS traffic** |

Advanced options → Networking → Network interfaces → default → **External IPv4 address** = `eduscrib-ip` → Done → **Create**. Chờ dấu tích xanh, kiểm tra cột External IP đúng IP tĩnh.

### Bước 6: DNS ở Mắt Bão
Quản lý tên miền → mục DNS / Bản ghi DNS. Thêm bản ghi **A**, host `@`, giá trị = IP tĩnh, TTL 300 (hoặc nhỏ nhất). Muốn dùng `www` thì thêm A `www` cùng IP (cấu hình Caddy hiện tại chỉ cấp HTTPS cho `DOMAIN`, `www` cần thêm khối redirect nếu muốn). Xoá bản ghi A cũ trỏ parking. Kiểm tra:
```powershell
nslookup ten-mien-cua-ban.vn
```
Phải ra đúng IP tĩnh **trước khi** chạy deploy lần đầu (nếu không Caddy không lấy được chứng chỉ).

### Bước 7: SSH vào VM và cài đặt
```powershell
ssh -i "$HOME\.ssh\eduscrib_deploy" deploy@<IP_TĨNH>
```
Gõ `yes` khi hỏi fingerprint. Lỗi `Permission denied (publickey)`: kiểm tra đã dán đúng dòng `.pub` vào Metadata, chờ 1 phút.

Trên VM:
```bash
sudo apt-get update && sudo apt-get install -y ca-certificates curl
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo $VERSION_CODENAME) stable" | sudo tee /etc/apt/sources.list.d/docker.list
sudo apt-get update && sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-compose-plugin
sudo usermod -aG docker deploy
sudo mkdir -p /opt/eduscrib && sudo chown deploy:deploy /opt/eduscrib
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
```
Gõ `exit`, SSH lại, kiểm tra `docker run --rm hello-world` ra "Hello from Docker!".

### Bước 8: File `/opt/eduscrib/.env` trên VM
Sinh secret (người dùng tự ghi lại, **không dán vào chat**):
```bash
openssl rand -base64 48   # JWT_SECRET
openssl rand -base64 24   # DB_PASSWORD
```
`nano /opt/eduscrib/.env` với nội dung (thay giá trị):
```
DOMAIN=ten-mien-cua-ban.vn
APP_URL=https://ten-mien-cua-ban.vn
IMAGE_PREFIX=ghcr.io/quanta31
TAG=latest
DB_PASSWORD=<chuỗi ngẫu nhiên>
JWT_SECRET=<chuỗi ngẫu nhiên>
ADMIN_EMAIL=<email thật>
ADMIN_INITIAL_PASSWORD=<mật khẩu mạnh ≥ 12 ký tự>
MAIL_ENABLED=false
```
Lưu trong nano: `Ctrl+O`, `Enter`, `Ctrl+X`. Rồi `chmod 600 /opt/eduscrib/.env`. Biến tuỳ chọn khác (email, Google, PayOS) xem `deploy/.env.example` ở phụ lục. Cảnh báo: **đổi `JWT_SECRET` về sau** làm mất khoá PayOS của giáo viên và secret 2FA của admin.

### Bước 9: GitHub
- Repo → **Settings → Secrets and variables → Actions → New repository secret**, tạo:
  - `VM_HOST` = IP tĩnh
  - `VM_USER` = `deploy`
  - `VM_SSH_KEY` = toàn bộ nội dung file khoá **bí mật** `eduscrib_deploy` (mở bằng Notepad, copy cả dòng `-----BEGIN...` đến `-----END...`, giữ dòng trống cuối)
- **Settings → Actions → General → Workflow permissions** → **Read and write permissions** → Save.

### Bước 10: Push và theo dõi
1. Người dùng commit và push nhánh `main` (các file `be/Dockerfile`, `fe/Dockerfile`, `fe/Caddyfile`, `deploy/`, `.github/workflows/deploy.yml` đã có sẵn trong repo). Repo có nhiều file chưa commit từ trước; nhắc họ xem lại danh sách và **không commit** `be/config/application.yml` (đã gitignore).
2. Tab **Actions** → workflow **Build and deploy**. Job `build` 5–10 phút lần đầu; sau đó job `deploy`.
3. Khi xanh, trên VM:
   ```bash
   cd /opt/eduscrib && docker compose ps
   docker compose logs -f be
   ```
   `web`, `be`, `db` phải `running`; `be`, `db` là `healthy` (`be` mất 1–2 phút do Flyway tạo schema).
4. Mở `https://<domain>` (Caddy cần vài chục giây lấy chứng chỉ lần đầu), đăng nhập admin, đổi mật khẩu, cài 2FA.

### Bước 11: Sau khi chạy ổn
- **Backup:** `crontab -e` thêm `0 3 * * * /opt/eduscrib/backup.sh >> /opt/eduscrib/backups/backup.log 2>&1`. Nên bật thêm *scheduled snapshot* của ổ đĩa ở Compute Engine → Snapshots, vì backup nằm trên chính VM.
- **Email:** điền `MAIL_ENABLED=true`, `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` vào `.env`, rồi `docker compose up -d`.
- **Đăng nhập Google:** tạo OAuth Client ID (Web) ở Google Cloud → APIs & Services → Credentials, thêm Authorized JavaScript origin `https://<domain>`, điền `GOOGLE_CLIENT_ID` vào `.env`.
- **PayOS:** điền `PAYOS_CLIENT_ID`, `PAYOS_API_KEY`, `PAYOS_CHECKSUM_KEY`; đăng ký webhook `https://<domain>/api/v1/public/payos/webhooks/system` (nút "Xác minh webhook PayOS" ở trang admin Thanh toán gói).
- Sau mỗi lần sửa `.env`: `cd /opt/eduscrib && docker compose up -d`.

## 5. Vận hành hằng ngày
- Deploy: chỉ cần push `main`. Rollback: trên VM `TAG=<sha cũ> docker compose up -d` (image tag là SHA commit; xem ở GitHub Packages).
- Xem log: `docker compose logs -f --tail=200 be` (hoặc `web`, `db`).
- Khởi động lại: `docker compose restart be`.
- **Bật CSP thật (sau lần deploy gói bảo mật B):** CSP đang ở `Content-Security-Policy-Report-Only` (`fe/Caddyfile`). Mở DevTools Console ở: đăng nhập Google, quét OCR (`/app/materials`), VietQR (`/learn/tuition`, `/pay/:token`), xem PDF/ảnh tài liệu, PayOS return, và quét OCR một ảnh + một PDF scan (Tesseract chạy WebAssembly trong worker, pdfjs-dist cũng có thể dùng wasm; CSP đã có `'wasm-unsafe-eval'`). Không còn cảnh báo CSP thì đổi tên header thành `Content-Security-Policy`, build lại image `web` và deploy. `object-src` đang là `blob:` (xem PDF mở bằng blob URL): thử đổi sang `'none'`, giữ `'none'` nếu PDF trong tab blob vẫn hiển thị.
- Tiết kiệm credit: **Stop** VM khi chưa dùng (Compute Engine → VM instances); ổ đĩa và IP tĩnh vẫn tính phí nhẹ. Hết 90 ngày dùng thử Google yêu cầu nâng cấp tài khoản, nếu không VM bị dừng.
- Dữ liệu nằm trong volume Docker (`eduscrib_pgdata`, `eduscrib_storage`, `eduscrib_caddy_data`); **không** chạy `docker compose down -v` vì sẽ xoá sạch dữ liệu và chứng chỉ.

## 6. Hệ thống dữ liệu cần biết khi gỡ lỗi
- Profile `prod` tắt seed demo; DB trống, Flyway tự chạy các migration khi `be` khởi động.
- Healthcheck của `be` chỉ kiểm tra cổng TCP 8080 (image không có curl/wget).
- Cookie refresh có cờ `Secure` khi `APP_URL` bắt đầu bằng `https://`.
- Ứng dụng không có Redis (dependency có nhưng chưa dùng) nên compose không cần Redis.

## 7. Xử lý lỗi thường gặp

| Triệu chứng | Nguyên nhân thường gặp / cách xử lý |
|---|---|
| Actions: lỗi ở `Prepare SSH` hoặc `Permission denied (publickey)` | Sai `VM_HOST`/`VM_USER`/`VM_SSH_KEY` (thiếu dòng BEGIN/END), hoặc public key chưa vào Metadata |
| Pull báo `denied` / `unauthorized` | GitHub → Packages → `eduscrib-be`/`eduscrib-web` → Package settings → Manage Actions access → thêm repo với quyền Read |
| Build `be` lỗi Maven | Xem log bước `build-push-action`; lỗi nằm ở `be/Dockerfile` hoặc code |
| Build `fe` lỗi `npm ci` | `package-lock.json` lệch `package.json`; chạy `npm install` trong `fe/` rồi commit lockfile |
| Trình duyệt báo chứng chỉ lỗi / không mở được | DNS chưa đúng IP, VM chưa bật Allow HTTP/HTTPS, hoặc cổng 80/443 bị chặn; xem `docker compose logs web` |
| `be` restart liên tục | `docker compose logs be`: thường thiếu biến trong `.env` (`JWT_SECRET`, `DB_PASSWORD`, `ADMIN_EMAIL`, `ADMIN_INITIAL_PASSWORD`) |
| `be` OOM / VM chậm | Kiểm tra `free -h`, swap đã bật chưa; `be` bị giới hạn 1536 MB trong compose |
| Đăng nhập xong bị văng ra | `APP_URL` sai (phải đúng `https://<domain>`), hoặc truy cập bằng địa chỉ khác (IP, `www`) |
| `docker: permission denied` trên VM | Chưa thoát SSH và vào lại sau `usermod -aG docker` |

---

# Phụ lục: nội dung các file cấu hình thật trong repo

Dùng để chẩn đoán lỗi; nếu người dùng đã sửa file thì bản của họ là bản đúng.


## `be/Dockerfile`

```dockerfile
# syntax=docker/dockerfile:1
# EduScrib backend image. Build context: be/   (docker build -t eduscrib-be be)

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
# Resolve dependencies first so they stay cached until pom.xml changes
RUN --mount=type=cache,target=/root/.m2 mvn -B -q dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -DskipTests package \
    && cp target/be-*.jar /app.jar

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --create-home app \
    && mkdir -p /data/storage \
    && chown -R app:app /data
WORKDIR /app
COPY --from=build --chown=app:app /app.jar app.jar
USER app

ENV SPRING_PROFILES_ACTIVE=prod \
    STORAGE_ROOT=/data/storage \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError"
VOLUME /data/storage
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
```

## `fe/Dockerfile`

```dockerfile
# syntax=docker/dockerfile:1
# EduScrib web image: static React build served by Caddy, which also proxies /api to the backend
# and obtains the HTTPS certificate. Build context: fe/   (docker build -t eduscrib-web fe)

FROM node:22-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY . .
RUN npm run build

FROM caddy:2-alpine
COPY Caddyfile /etc/caddy/Caddyfile
COPY --from=build /src/dist /srv
EXPOSE 80 443
```

## `fe/Caddyfile`

```text
# DOMAIN comes from the compose environment: a real domain (automatic Let's Encrypt HTTPS)
# or "localhost" (Caddy's local certificate) when testing the stack on a dev machine.
{$DOMAIN} {
	encode zstd gzip

	# Same origin as the SPA: the refresh cookie is SameSite=Strict, so no CORS is needed
	handle /api/* {
		reverse_proxy be:8080
	}

	handle {
		root * /srv
		# Client-side routes (/app/..., /learn/..., /t/:slug) fall back to index.html
		try_files {path} /index.html
		file_server
	}

	# Vite fingerprints everything under /assets; index.html must always be revalidated
	@assets path /assets/*
	header @assets Cache-Control "public, max-age=31536000, immutable"
	@html path / /index.html
	header @html Cache-Control "no-cache"

	header {
		X-Content-Type-Options nosniff
		Referrer-Policy strict-origin-when-cross-origin
	}
}
```

## `deploy/docker-compose.yml`

```yaml
# EduScrib production stack: web (Caddy + React build, HTTPS) -> be (Spring Boot) -> db (PostgreSQL).
# Lives on the server as /opt/eduscrib/docker-compose.yml next to a .env file (template: .env.example).
# Only `web` is reachable from the internet; `be` and `db` stay on the internal compose network.
name: eduscrib

services:
  web:
    image: ${IMAGE_PREFIX}/eduscrib-web:${TAG:-latest}
    restart: unless-stopped
    environment:
      DOMAIN: ${DOMAIN}
    ports:
      - "80:80"
      - "443:443"
      - "443:443/udp"
    volumes:
      - caddy_data:/data      # Let's Encrypt certificates: keep, or issuance limits can lock you out
      - caddy_config:/config
    depends_on:
      be:
        condition: service_healthy

  be:
    image: ${IMAGE_PREFIX}/eduscrib-be:${TAG:-latest}
    restart: unless-stopped
    mem_limit: 1536m
    environment:
      SPRING_PROFILES_ACTIVE: prod
      # Caddy terminates TLS and forwards X-Forwarded-* headers
      SERVER_FORWARD_HEADERS_STRATEGY: framework
      DB_URL: jdbc:postgresql://db:5432/eduscrib
      DB_USERNAME: eduscrib
      DB_PASSWORD: ${DB_PASSWORD}
      JWT_SECRET: ${JWT_SECRET}
      ADMIN_EMAIL: ${ADMIN_EMAIL}
      ADMIN_INITIAL_PASSWORD: ${ADMIN_INITIAL_PASSWORD}
      APP_URL: ${APP_URL}
      MAIL_ENABLED: ${MAIL_ENABLED:-false}
      MAIL_HOST: ${MAIL_HOST:-localhost}
      MAIL_PORT: ${MAIL_PORT:-587}
      MAIL_USERNAME: ${MAIL_USERNAME:-}
      MAIL_PASSWORD: ${MAIL_PASSWORD:-}
      MAIL_FROM: ${MAIL_FROM:-no-reply@eduscrib.vn}
      SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH: "true"
      SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE: "true"
      SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED: "true"          # refuse to send mail without TLS
      SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_CHECKSERVERIDENTITY: "true"    # verify the SMTP server certificate
      GOOGLE_CLIENT_ID: ${GOOGLE_CLIENT_ID:-}
      BILLING_BANK_BIN: ${BILLING_BANK_BIN:-}
      BILLING_BANK_NAME: ${BILLING_BANK_NAME:-}
      BILLING_ACCOUNT_NUMBER: ${BILLING_ACCOUNT_NUMBER:-}
      BILLING_ACCOUNT_HOLDER: ${BILLING_ACCOUNT_HOLDER:-}
      PAYOS_CLIENT_ID: ${PAYOS_CLIENT_ID:-}
      PAYOS_API_KEY: ${PAYOS_API_KEY:-}
      PAYOS_CHECKSUM_KEY: ${PAYOS_CHECKSUM_KEY:-}
    volumes:
      - storage:/data/storage
    depends_on:
      db:
        condition: service_healthy
    healthcheck:
      # Plain TCP probe: the image has no curl/wget; Flyway runs before the port opens
      test: ["CMD-SHELL", "exec 3<>/dev/tcp/127.0.0.1/8080"]
      interval: 15s
      timeout: 5s
      retries: 10
      start_period: 90s

  db:
    image: postgres:16-alpine
    restart: unless-stopped
    environment:
      POSTGRES_DB: eduscrib
      POSTGRES_USER: eduscrib
      POSTGRES_PASSWORD: ${DB_PASSWORD}
      TZ: Asia/Ho_Chi_Minh
    volumes:
      - pgdata:/var/lib/postgresql/data
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U eduscrib -d eduscrib"]
      interval: 10s
      timeout: 5s
      retries: 10

volumes:
  pgdata:
  storage:
  caddy_data:
  caddy_config:
```

## `deploy/.env.example`

```text
# Template for /opt/eduscrib/.env on the server. Copy, fill in, then `chmod 600 .env`.
# NEVER commit the real file. Generate secrets with: openssl rand -base64 48

# --- Domain / images ---
DOMAIN=ten-mien-cua-ban.vn
APP_URL=https://ten-mien-cua-ban.vn
# GHCR owner in lowercase, e.g. ghcr.io/quanta31 (images: eduscrib-be, eduscrib-web)
IMAGE_PREFIX=ghcr.io/ten-github-viet-thuong
TAG=latest

# --- Secrets ---
# Changing JWT_SECRET later makes teachers' stored PayOS keys and the admin 2FA secret unreadable
DB_PASSWORD=
JWT_SECRET=

# --- The single admin account, created on first start only (no demo data in production) ---
ADMIN_EMAIL=
ADMIN_INITIAL_PASSWORD=

# --- Email (optional; without it emails are only logged) ---
MAIL_ENABLED=false
MAIL_HOST=
MAIL_PORT=587
MAIL_USERNAME=
MAIL_PASSWORD=
MAIL_FROM=no-reply@ten-mien-cua-ban.vn

# --- Optional integrations ---
GOOGLE_CLIENT_ID=
BILLING_BANK_BIN=
BILLING_BANK_NAME=
BILLING_ACCOUNT_NUMBER=
BILLING_ACCOUNT_HOLDER=
PAYOS_CLIENT_ID=
PAYOS_API_KEY=
PAYOS_CHECKSUM_KEY=
```

## `deploy/backup.sh`

```bash
#!/usr/bin/env bash
# Daily backup of the EduScrib database and uploaded files into /opt/eduscrib/backups (14 days kept).
# Install on the server:  crontab -e  ->  0 3 * * * /opt/eduscrib/backup.sh >> /opt/eduscrib/backups/backup.log 2>&1
# Copy backups off the VM too (Cloud Storage bucket or a GCP scheduled disk snapshot).
set -euo pipefail

APP_DIR=/opt/eduscrib
OUT_DIR="$APP_DIR/backups"
STAMP=$(date +%Y%m%d-%H%M%S)
mkdir -p "$OUT_DIR"
cd "$APP_DIR"

docker compose exec -T db pg_dump -U eduscrib eduscrib | gzip > "$OUT_DIR/db-$STAMP.sql.gz"
docker run --rm -v eduscrib_storage:/data:ro -v "$OUT_DIR":/out alpine \
  tar czf "/out/storage-$STAMP.tar.gz" -C /data .

find "$OUT_DIR" -type f \( -name 'db-*.sql.gz' -o -name 'storage-*.tar.gz' \) -mtime +14 -delete
echo "$(date -Is) backup $STAMP done"
```

## `.github/workflows/deploy.yml`

```yaml
# Build the backend + web images, push them to GitHub Container Registry, then deploy to the VM over SSH.
# Required repository secrets: VM_HOST (static IP), VM_USER (deploy), VM_SSH_KEY (private key).
name: Build and deploy

on:
  push:
    branches: [main]
  workflow_dispatch:

concurrency:
  group: deploy
  cancel-in-progress: false

permissions:
  contents: read
  packages: write

jobs:
  build:
    runs-on: ubuntu-latest
    strategy:
      fail-fast: true
      matrix:
        include:
          - image: eduscrib-be
            context: be
          - image: eduscrib-web
            context: fe
    steps:
      - uses: actions/checkout@v4

      - uses: docker/setup-buildx-action@v3

      - uses: docker/login-action@v3
        with:
          registry: ghcr.io
          username: ${{ github.actor }}
          password: ${{ secrets.GITHUB_TOKEN }}

      # GHCR image names must be lowercase
      - name: Compute image name
        id: name
        run: echo "ref=ghcr.io/${GITHUB_REPOSITORY_OWNER,,}/${{ matrix.image }}" >> "$GITHUB_OUTPUT"

      - uses: docker/build-push-action@v6
        with:
          context: ${{ matrix.context }}
          push: true
          tags: |
            ${{ steps.name.outputs.ref }}:${{ github.sha }}
            ${{ steps.name.outputs.ref }}:latest
          labels: |
            org.opencontainers.image.source=https://github.com/${{ github.repository }}
          cache-from: type=gha,scope=${{ matrix.image }}
          cache-to: type=gha,mode=max,scope=${{ matrix.image }}

  deploy:
    needs: build
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4

      - name: Prepare SSH
        env:
          VM_SSH_KEY: ${{ secrets.VM_SSH_KEY }}
          VM_KNOWN_HOSTS: ${{ secrets.VM_KNOWN_HOSTS }}
        run: |
          install -m 700 -d ~/.ssh
          printf '%s\n' "$VM_SSH_KEY" > ~/.ssh/id_deploy
          chmod 600 ~/.ssh/id_deploy
          # Host key pinned in the VM_KNOWN_HOSTS secret (no ssh-keyscan: it would trust whatever answers first)
          printf '%s\n' "$VM_KNOWN_HOSTS" > ~/.ssh/known_hosts
          chmod 644 ~/.ssh/known_hosts

      - name: Copy compose file and backup script
        env:
          VM_HOST: ${{ secrets.VM_HOST }}
          VM_USER: ${{ secrets.VM_USER }}
        run: |
          scp -i ~/.ssh/id_deploy deploy/docker-compose.yml deploy/backup.sh "$VM_USER@$VM_HOST:/opt/eduscrib/"
          ssh -i ~/.ssh/id_deploy "$VM_USER@$VM_HOST" "chmod +x /opt/eduscrib/backup.sh"

      # The short-lived GITHUB_TOKEN is sent over stdin only for this pull and removed afterwards
      - name: Pull images and restart
        env:
          VM_HOST: ${{ secrets.VM_HOST }}
          VM_USER: ${{ secrets.VM_USER }}
          GHCR_TOKEN: ${{ secrets.GITHUB_TOKEN }}
          GHCR_USER: ${{ github.actor }}
          TAG: ${{ github.sha }}
        run: |
          printf '%s' "$GHCR_TOKEN" | ssh -i ~/.ssh/id_deploy "$VM_USER@$VM_HOST" \
            "trap 'docker logout ghcr.io' EXIT; \
             docker login ghcr.io -u '$GHCR_USER' --password-stdin \
             && cd /opt/eduscrib \
             && TAG='$TAG' docker compose pull web be \
             && TAG='$TAG' docker compose up -d --remove-orphans \
             && docker image prune -f \
             && docker compose ps"
```

Bản trên là rút gọn; file thật `.github/workflows/deploy.yml` còn tách `permissions` theo job (build: `packages: write`, deploy: `packages: read`) và pin action theo commit SHA.

**Secret `VM_KNOWN_HOSTS` (bắt buộc trước khi chạy workflow):** từ một máy tin cậy chạy `ssh-keyscan -H <VM_HOST>`, đối chiếu fingerprint với GCP console (Serial console / `ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub` trên VM), rồi dán toàn bộ output vào GitHub → Settings → Secrets → `VM_KNOWN_HOSTS`. Tạo lại secret khi VM bị dựng lại (host key đổi).

**Profile:** ứng dụng không còn profile mặc định. Compose đặt `SPRING_PROFILES_ACTIVE=prod`; thiếu profile, `jwt-secret` ngắn dưới 32 byte hoặc còn giá trị mẫu (`dev-only`, `DOI_TOI`, `change-me`…) thì BE không khởi động (`ProductionSafetyCheck`).
