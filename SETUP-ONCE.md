# SETUP-ONCE — cài máy mới (dùng đúng 1 lần, xong phải xoá)

> **Dành cho Claude Code trên máy mới.** User đã chuyển project sang máy này. Làm lần lượt các bước bên dưới bằng PowerShell hoặc Git Bash, báo user bằng tiếng Việt sau mỗi phần. **Bước 6 (xoá) là bắt buộc, làm ngay khi bước 1–5 xong**, kể cả khi có bước lỗi (khi đó chép các file ra chỗ an toàn trước rồi mới xoá). Không in nội dung khoá SSH, mật khẩu hay API key ra chat.

Mọi file bí mật nằm trên **branch tạm `transfer-once`** (orphan branch, không chung lịch sử với `main`):

```
transfer-once/
├── project/            # chép đè vào gốc repo (các file bị .gitignore)
│   ├── be/config/application.yml   # mật khẩu DB dev + cấu hình local
│   ├── be/data/                    # file đã upload ở môi trường dev
│   ├── design-refs/                # thiết kế Stitch (so UI)
│   ├── Idea.docx
│   └── .claude/{PLAN.md,analysis/}
├── home/
│   ├── .ssh/{eduscrib_deploy,eduscrib_deploy.pub,known_hosts}   # SSH vào VM GCP (user deploy)
│   └── claude-memory/              # memory Claude Code của project
└── env/STITCH_API_KEY.txt          # API key cho MCP Stitch (.mcp.json)
```

## 0. Kiểm tra
- Đang đứng ở gốc repo vừa clone (có `CLAUDE.md`, `be/`, `fe/`). Ghi lại đường dẫn tuyệt đối, gọi là `<REPO>`.
- `git status` sạch, đang ở `main`.

## 1. Lấy branch tạm ra thư mục riêng
```bash
git fetch origin transfer-once
git worktree add ../eduscrib-transfer origin/transfer-once
```
(`../eduscrib-transfer` nằm **ngoài** repo, không bị commit nhầm.)

## 2. Chép file project
Chép toàn bộ `../eduscrib-transfer/project/` đè vào `<REPO>/` (giữ nguyên cấu trúc thư mục). Sau đó `git status` vẫn phải sạch, vì các file này đều bị `.gitignore`. Nếu thấy file mới xuất hiện trong `git status` thì dừng lại và báo user.

## 3. Khoá SSH vào server
1. Chép `eduscrib_deploy` và `eduscrib_deploy.pub` vào `~/.ssh/` (Windows: `$HOME\.ssh\`). Nếu `~/.ssh/eduscrib_deploy` đã tồn tại thì hỏi user trước khi ghi đè.
2. `known_hosts`: **nối thêm** vào `~/.ssh/known_hosts` (không ghi đè nếu đã có file).
3. Windows: OpenSSH từ chối khoá có quyền rộng. Siết quyền bằng PowerShell:
   ```powershell
   $k = "$HOME\.ssh\eduscrib_deploy"
   icacls $k /inheritance:r
   icacls $k /grant:r "$($env:USERNAME):(R)"
   ```
4. Tìm IP VM: hỏi user, hoặc xem dòng host trong `known_hosts` vừa chép. Thử kết nối: `ssh -i ~/.ssh/eduscrib_deploy -o BatchMode=yes deploy@<IP> "docker compose -f /opt/eduscrib/docker-compose.yml ps"`. Lỗi thì báo user, không sửa gì trên server.

## 4. Memory Claude + API key Stitch
1. Thư mục memory: `~/.claude/projects/<tên>/memory/`, trong đó `<tên>` là đường dẫn `<REPO>` sau khi thay `:` `\` `/` bằng `-` (ví dụ `d:\PersionalProject\EduScrib` → `d--PersionalProject-EduScrib`). Nếu đã có thư mục `~/.claude/projects/` cho repo này thì dùng đúng tên đó. Chép `home/claude-memory/*` vào đó (không ghi đè file trùng tên khi chưa hỏi user).
2. Đặt biến môi trường người dùng `STITCH_API_KEY` (không in giá trị):
   ```powershell
   [Environment]::SetEnvironmentVariable('STITCH_API_KEY', (Get-Content -Raw "..\eduscrib-transfer\env\STITCH_API_KEY.txt").Trim(), 'User')
   ```
   Báo user mở lại VS Code / terminal để biến có hiệu lực.

## 5. Môi trường dev
- Cần Java 21, Maven wrapper (`be/mvnw`), Node, PostgreSQL. Thiếu gì thì báo user (không tự cài khi user chưa đồng ý).
- Tạo 2 DB `eduscrib` và `eduscrib_test`, dùng mật khẩu PostgreSQL khớp `be/config/application.yml` (hoặc sửa file này theo mật khẩu Postgres của máy mới).
- `cd fe && npm install`.
- Chạy thử: `start-dev.bat`, mở http://localhost:5173, đăng nhập `gv.ha@eduscrib.local` / `Teacher@123`.

## 6. XOÁ — bắt buộc
```bash
git worktree remove --force ../eduscrib-transfer
git branch -D transfer-once 2>/dev/null
git push origin --delete transfer-once
git rm SETUP-ONCE.md
git commit -m "chore: remove one-time setup guide"
git push origin main
git fetch --prune
```
Kiểm tra: `git ls-remote origin transfer-once` không ra gì; `SETUP-ONCE.md` không còn trên `main`; thư mục `../eduscrib-transfer` đã mất.

Cuối cùng nhắc user:
- Commit cũ trên GitHub có thể vẫn mở được bằng SHA một thời gian sau khi xoá branch. Muốn chắc chắn thì **đổi khoá**: tạo khoá SSH mới, thêm vào GCP Metadata, gỡ khoá cũ; tạo lại API key Stitch; đổi mật khẩu PostgreSQL local.
- Quyền GitHub (đăng nhập hoặc mời collaborator) và quyền Google Cloud (IAM) không nằm trong file này. User tự cấp.
