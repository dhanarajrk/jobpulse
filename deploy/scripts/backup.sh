#!/usr/bin/env bash
# Encrypted nightly backup (spec 22.4): pg_dump of every database, gzip +
# AES-256-CBC (pbkdf2) with the key file named by BACKUP_ENCRYPTION_KEY_FILE,
# optional rclone copy to BACKUP_REMOTE, keeps the newest 11 backups
# (7 daily + 4 weekly when run daily). Run from the repo root or deploy/.
#
# Direct mode (used by the restore test): set PGHOST/PGPORT/PGUSER/PGPASSWORD
# and no Docker is touched.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
DEPLOY_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
COMPOSE_FILE="$DEPLOY_DIR/docker-compose.yml"
KEY_FILE="${BACKUP_ENCRYPTION_KEY_FILE:?Set BACKUP_ENCRYPTION_KEY_FILE to the openssl passphrase file}"
BACKUP_DIR="${BACKUP_DIR:-$DEPLOY_DIR/backups}"
KEEP="${BACKUP_KEEP:-11}"
STAMP="$(date +%Y%m%d-%H%M%S)"
mkdir -p "$BACKUP_DIR"

dump_db() {
  local db="$1" out="$2"
  if [ -n "${PGHOST:-}" ]; then
    pg_dump --clean --if-exists -d "$db" | gzip | openssl enc -aes-256-cbc -pbkdf2 -salt \
      -pass "file:$KEY_FILE" -out "$out"
  else
    docker compose -f "$COMPOSE_FILE" exec -T postgres \
      pg_dump -U "${POSTGRES_USER:-postgres}" --clean --if-exists -d "$db" \
      | gzip | openssl enc -aes-256-cbc -pbkdf2 -salt -pass "file:$KEY_FILE" -out "$out"
  fi
}

for db in auth_db resume_db notify_db; do
  file="$BACKUP_DIR/${db}-${STAMP}.sql.gz.enc"
  echo "Dumping $db -> $file"
  dump_db "$db" "$file"
done

# RabbitMQ topology/users snapshot (best effort; needs the management plugin).
if [ -z "${PGHOST:-}" ]; then
  if docker compose -f "$COMPOSE_FILE" exec -T rabbitmq \
      rabbitmqctl export_definitions - 2>/dev/null | gzip > "$BACKUP_DIR/rabbitmq-definitions-${STAMP}.json.gz"; then
    : # streamed to stdout (-), gzipped above
  else
    echo "WARNING: rabbitmq definitions export skipped" >&2
  fi
fi

if [ -n "${BACKUP_REMOTE:-}" ]; then
  echo "Uploading to $BACKUP_REMOTE"
  rclone copy "$BACKUP_DIR" "$BACKUP_REMOTE" --include "*${STAMP}*"
fi

# Retention: keep the newest $KEEP dumps per database (7 daily + 4 weekly).
for db in auth_db resume_db notify_db; do
  ls -t "$BACKUP_DIR/${db}-"*.sql.gz.enc 2>/dev/null | tail -n +$((KEEP + 1)) \
    | while read -r f; do echo "Pruning $f"; rm -f "$f"; done
done
echo "Backup complete: $BACKUP_DIR (${STAMP})"
