#!/usr/bin/env bash
# Daily backup of the EduScrib database and uploaded files into /opt/eduscrib/backups (14 days kept).
# Install on the server:  crontab -e  ->  0 3 * * * /opt/eduscrib/backup.sh >> /opt/eduscrib/backups/backup.log 2>&1
# Copy backups off the VM too (Cloud Storage bucket or a GCP scheduled disk snapshot).
set -euo pipefail
# Backups contain personal data: owner-only permissions on every file and directory created below
umask 077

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
