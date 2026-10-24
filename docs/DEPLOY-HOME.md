# Deploy EduScrib lên máy nhà

Bản này thay `DEPLOY-GCP.md` khi chạy trên máy cá nhân (Windows + Docker Desktop) đứng sau
Cloudflare Tunnel. `DEPLOY-GCP.md` vẫn đúng nếu sau này quay lại VM có IP tĩnh.

Phần cài đặt chung cho cả máy (Cloudflare, DNS, self-hosted runner, tắt/bật máy, sao lưu)
nằm ở `D:\HomeServer\README.md` trên máy chủ. File này chỉ ghi phần riêng của
EduScrib.

## Khác gì so với bản GCP

| | GCP | Máy nhà |
|---|---|---|
| Vào từ internet | publish 80/443, IP tĩnh | Cloudflare Tunnel, không publish port nào |
| HTTPS | Caddy tự xin Let's Encrypt | Cloudflare lo; Caddy chạy HTTP trần (`DOMAIN=:80`) |
| Deploy | GitHub Actions → `ssh` vào VM | GitHub build → self-hosted runner trên máy `up -d` |
| Sao lưu | `backup.sh` + cron | `backup.ps1` + Task Scheduler |

## Không đụng môi trường dev

Stack production chạy Postgres **trong container**, volume `eduscrib_pgdata`. PostgreSQL 18
cài sẵn trên máy (`localhost:5432`) vẫn là DB dev của `start-dev.bat`, không bị chạm tới.

Vì 5432 đã bị bản cài sẵn giữ, container publish ra **`127.0.0.1:5433`** — chỉ để mở
pgAdmin/psql xem DB production khi cần, bỏ hẳn cũng không sao. Backend trong container nối tới
`db:5432` qua mạng Docker, không qua cổng này.

Backend và frontend production không publish cổng nào, nên `start-dev.bat` (8080 + 5173) chạy
song song với production thoải mái.

## Những gì phải có trên máy

- Docker Desktop đang chạy.
- Network dùng chung: `docker network create edge` (chạy một lần).
- File `.env` thật ở `D:\HomeServer\eduscrib\.env` — **ngoài repo**, vì runner checkout code sẽ ghi
  đè thư mục làm việc. Mẫu: [deploy/.env.example](../deploy/.env.example).
  Muốn để chỗ khác thì đặt repository variable `STACK_ENV_FILE`.
- Self-hosted runner đã đăng ký cho repo này với nhãn `eduscrib`.

Trong `.env`, giá trị khác bản GCP:

```
DOMAIN=:80                              # Cloudflare lo TLS, Caddy đừng xin chứng chỉ
APP_URL=https://ten-mien-cua-ban.vn     # vẫn là tên miền thật, dùng cho email và OAuth
IMAGE_PREFIX=ghcr.io/quanta31
```

`DOMAIN=:80` nghĩa là Caddy nhận mọi Host trên cổng 80 trong mạng Docker. Nếu đổi thành tên
miền thật, Caddy sẽ cố xin Let's Encrypt và thất bại, vì máy không nhận được inbound 80/443.

## Deploy

GitHub → **Actions** → **Build and deploy** → **Run workflow** → `main`.

Máy đang tắt thì job xếp hàng chờ, bật máy lên runner nhận tiếp.

Chạy tay trên máy (khi không muốn qua Actions):

```powershell
cd D:\PersionalProject\EduScrib
docker compose --env-file D:\HomeServer\eduscrib\.env -f deploy\docker-compose.yml pull web be
docker compose --env-file D:\HomeServer\eduscrib\.env -f deploy\docker-compose.yml up -d
```

## Kiểm tra

```powershell
docker compose --env-file D:\HomeServer\eduscrib\.env -f deploy\docker-compose.yml ps
docker compose --env-file D:\HomeServer\eduscrib\.env -f deploy\docker-compose.yml logs --tail 100 be

# Gọi trực tiếp container, bỏ qua Cloudflare: tách lỗi app khỏi lỗi tunnel
docker run --rm --network edge curlimages/curl -sI http://eduscrib-web:80
```

`be` cần tới ~90 giây cho lần khởi động đầu (Flyway migrate trước khi mở cổng 8080), nên
`healthcheck` có `start_period: 90s`. Trong lúc đó `web` chưa lên và Cloudflare trả 502.

## Sao lưu

```powershell
powershell -ExecutionPolicy Bypass -File D:\PersionalProject\EduScrib\deploy\backup.ps1
```

Ra `D:\HomeServer\eduscrib\backups` (dump Postgres + volume `storage`), giữ 14 ngày. Nhớ copy ra ổ
ngoài: máy nhà không có snapshot như cloud.

## Lưu ý còn nguyên giá trị từ bản GCP

- Admin **phải** bật 2FA ở lần đăng nhập đầu trong môi trường prod — chuẩn bị điện thoại.
- Đổi `JWT_SECRET` sau này làm khoá PayOS đã lưu của giáo viên và secret 2FA của admin không
  đọc được nữa.
- `Content-Security-Policy-Report-Only` trong [fe/Caddyfile](../fe/Caddyfile) vẫn đang ở chế
  độ report. Khi DevTools không còn báo vi phạm thì đổi tên header thành
  `Content-Security-Policy` để nó thật sự chặn.
