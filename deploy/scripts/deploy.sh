#!/usr/bin/env bash
# Deploy GHCR images by tag with smoke-test rollback (spec 22.5, B6).
# Usage: deploy/scripts/deploy.sh <image-tag>    (usually the commit SHA)
# Runs on the VM from the repo checkout. Expects deploy/.env (or repo-root
# .env, see below) with DOMAIN etc. and, for private GHCR packages, a one-time
# `docker login ghcr.io` on the VM. Used by .github/workflows/deploy.yml;
# also runnable by hand.
set -euo pipefail

TAG="${1:?Usage: deploy.sh <image-tag>}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR/.."

# .env lives either in deploy/ (.env.example convention for prod) or repo root
# (dev compose convention). Prefer the one docker compose will actually read:
# deploy/.env if present (compose is run from deploy/), else ../.env.
if [ -f .env ]; then ENV_FILE=.env; elif [ -f ../.env ]; then ENV_FILE=../.env; else
  echo "FAIL: no .env found (expected deploy/.env or repo-root .env)" >&2; exit 1
fi

get_tag() { grep -E '^IMAGE_TAG=' "$ENV_FILE" 2>/dev/null | tail -1 | cut -d= -f2- || true; }
set_tag() {
  if grep -qE '^IMAGE_TAG=' "$ENV_FILE"; then
    sed -i "s|^IMAGE_TAG=.*|IMAGE_TAG=$1|" "$ENV_FILE"
  else
    echo "IMAGE_TAG=$1" >> "$ENV_FILE"
  fi
}

PREV_TAG="$(get_tag)"; PREV_TAG="${PREV_TAG:-latest}"
echo "Deploying IMAGE_TAG=$TAG (previous: $PREV_TAG) using $ENV_FILE"

# Frontend is served from web/dist by Caddy (not an image): build it on the VM
# when missing or when sources are newer. Node runs in a container so the VM
# needs no host Node.
if [ "${FORCE_WEB_BUILD:-0}" = "1" ] || [ ! -f ../web/dist/index.html ] || \
   [ -n "$(find ../web/src ../web/index.html -newer ../web/dist/index.html 2>/dev/null | head -1)" ]; then
  echo "Building web frontend (node:22-alpine) ..."
  docker run --rm -v "$PWD/../web:/work" -w /work -e "VITE_FEATURE_TAILOR=${VITE_FEATURE_TAILOR:-true}" node:22-alpine sh -c 'npm ci && npm run build'
else
  echo "web/dist is up to date, skipping frontend build"
fi

export COMPOSE_PARALLEL_LIMIT=1
set_tag "$TAG"

rollback() {
  echo "Rolling back to IMAGE_TAG=$PREV_TAG ..."
  set_tag "$PREV_TAG"
  docker compose pull || true
  docker compose up -d || true
}

if ! docker compose pull; then
  echo "FAIL: docker compose pull failed for tag $TAG" >&2
  rollback; exit 1
fi
docker compose up -d
docker compose ps

# Load DOMAIN etc. for the smoke test. .env values are simple KEY=value lines.
set -a; # shellcheck disable=SC1090
. "$ENV_FILE"; set +a

if ! BASE_URL="https://${DOMAIN:?DOMAIN missing in $ENV_FILE}" SMOKE_HEADERS=1 \
       bash "$SCRIPT_DIR/smoke-test.sh"; then
  echo "FAIL: smoke test failed for tag $TAG" >&2
  rollback
  BASE_URL="https://${DOMAIN}" bash "$SCRIPT_DIR/smoke-test.sh" || true
  exit 1
fi

echo "Deploy OK: IMAGE_TAG=$TAG (previous: $PREV_TAG)"
