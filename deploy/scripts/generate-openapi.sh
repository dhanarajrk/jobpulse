#!/usr/bin/env bash
# Regenerate docs/openapi/<service>.json from the running stack (B6).
# Requires the dev stack up: docker compose -f deploy/docker-compose.yml
# -f deploy/docker-compose.dev.yml up -d (from deploy/). springdoc is
# internal-only: Caddy and the gateway never route /v3/api-docs publicly.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR/.."
mkdir -p ../docs/openapi

for entry in "resume-service 8081" "job-aggregator-service 8082" \
             "matching-service 8083" "notification-service 8084" "auth-service 8085"; do
  set -- $entry
  echo "== $1 =="
  docker compose exec -T "$1" wget -qO- "http://localhost:$2/v3/api-docs" > "../docs/openapi/$1.json"
  echo "saved docs/openapi/$1.json"
done
