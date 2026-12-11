#!/usr/bin/env bash
# Restore one or more encrypted dumps produced by backup.sh (spec 22.4).
# Usage: CONFIRM_RESTORE=yes deploy/scripts/restore.sh <db-YYYYMMDD-HHMMSS.sql.gz.enc>...
# The database name is taken from the file name prefix (auth_db-..., etc.).
# Direct mode (restore test): set PGHOST/PGPORT/PGUSER/PGPASSWORD.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
DEPLOY_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
COMPOSE_FILE="$DEPLOY_DIR/docker-compose.yml"
KEY_FILE="${BACKUP_ENCRYPTION_KEY_FILE:?Set BACKUP_ENCRYPTION_KEY_FILE to the openssl passphrase file}"

[ "${CONFIRM_RESTORE:-}" = "yes" ] || { echo "Refusing to restore without CONFIRM_RESTORE=yes" >&2; exit 1; }
[ $# -ge 1 ] || { echo "Usage: $0 <backup-file>..." >&2; exit 1; }

restore_one() {
  local file="$1"
  local base db
  base="$(basename "$file")"
  db="${base%%-*}"
  case "$db" in
    auth_db|resume_db|notify_db) ;;
    *) echo "Skipping $base: not a database dump" >&2; return 0 ;;
  esac
  echo "Restoring $db from $file"
  if [ -n "${PGHOST:-}" ]; then
    openssl enc -d -aes-256-cbc -pbkdf2 -pass "file:$KEY_FILE" -in "$file" \
      | gunzip | psql -v ON_ERROR_STOP=1 -d "$db" >/dev/null
  else
    openssl enc -d -aes-256-cbc -pbkdf2 -pass "file:$KEY_FILE" -in "$file" \
      | gunzip | docker compose -f "$COMPOSE_FILE" exec -T postgres \
        psql -v ON_ERROR_STOP=1 -U "${POSTGRES_USER:-postgres}" -d "$db" >/dev/null
  fi
}

for f in "$@"; do restore_one "$f"; done
echo "Restore complete."
