<#
Sao lưu DB + file upload của EduScrib trên máy Windows (giữ 14 ngày).
backup.sh là bản cho VM Linux; trên máy nhà dùng file này.

Stack `eduscrib` phải đang chạy (script nối vào network eduscrib_default).

Chạy tay:
  powershell -ExecutionPolicy Bypass -File D:\PersionalProject\EduScrib\deploy\backup.ps1

Chạy tự động 3h sáng mỗi ngày (PowerShell quyền Administrator, một lần):
  $a = New-ScheduledTaskAction -Execute 'powershell.exe' `
        -Argument '-ExecutionPolicy Bypass -File D:\PersionalProject\EduScrib\deploy\backup.ps1'
  $t = New-ScheduledTaskTrigger -Daily -At 3am
  Register-ScheduledTask -TaskName 'EduScrib backup' -Action $a -Trigger $t `
        -Description 'Sao luu DB va file upload EduScrib'

Bản sao lưu chứa dữ liệu cá nhân: copy ra ổ ngoài hoặc cloud riêng, đừng để trong thư mục chia sẻ.
#>
[CmdletBinding()]
param(
  [string]$OutDir  = 'D:\HomeServer\eduscrib\backups',
  [string]$EnvFile = 'D:\HomeServer\eduscrib\.env',
  [int]$KeepDays   = 14
)

$ErrorActionPreference = 'Stop'
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

# pg_dump chạy trong một container tạm nối vào mạng của stack, và tự ghi file ra /out.
# Chuyển hướng `>` nằm TRONG container nên PowerShell không chạm vào byte nào của dump
# (tránh hẳn chuyện encoding, và không phụ thuộc PowerShell 5.1 hay 7).
# Mật khẩu đọc từ .env bên trong container, không truyền qua dòng lệnh để không lọt vào log.
$dbName = "db-$stamp.sql"
# Khong boc nhay kep quanh $DB_PASSWORD trong chuoi sh: PowerShell boc mat dau nhay khi
# goi chuong trinh ngoai, va phep gan bien trong sh khong bi tach tu nen khong can.
docker run --rm --env-file $EnvFile --network eduscrib_default -v "${OutDir}:/out" postgres:16-alpine `
  sh -c ('PGPASSWORD=$DB_PASSWORD exec pg_dump -h db -U eduscrib eduscrib > /out/' + $dbName)
if ($LASTEXITCODE -ne 0) { throw "pg_dump that bai (ma loi $LASTEXITCODE)" }

$dbFile = Join-Path $OutDir $dbName
Compress-Archive -LiteralPath $dbFile -DestinationPath "$dbFile.zip" -Force
Remove-Item -LiteralPath $dbFile

# File upload: nén volume từ trong container, vì volume nằm trong WSL2 chứ không phải
# trên ổ D: nên không copy trực tiếp được.
docker run --rm -v eduscrib_storage:/data:ro -v "${OutDir}:/out" alpine `
  tar czf "/out/storage-$stamp.tar.gz" -C /data .
if ($LASTEXITCODE -ne 0) { throw "Nen storage that bai (ma loi $LASTEXITCODE)" }

# Dọn bản cũ
Get-ChildItem -LiteralPath $OutDir -File |
  Where-Object { $_.Name -match '^(db-.*\.sql\.zip|storage-.*\.tar\.gz)$' -and
                 $_.LastWriteTime -lt (Get-Date).AddDays(-$KeepDays) } |
  Remove-Item -Force

Write-Output "$(Get-Date -Format o) backup $stamp xong -> $OutDir"
