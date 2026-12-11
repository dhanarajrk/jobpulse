#!/usr/bin/env bash
# Smoke test after a deploy (spec 22.5, B6): the gateway must reject
# unauthenticated calls to protected endpoints with 401. That proves DNS/TLS
# (when BASE_URL is https), Caddy routing and the gateway auth filter are up.
# Usage:
#   DOMAIN=example.com deploy/scripts/smoke-test.sh            # via Caddy (prod)
#   BASE_URL=http://localhost:8080 deploy/scripts/smoke-test.sh  # dev stack, gateway direct
# Optional: SMOKE_LIVENESS=1 also polls /actuator/health/liveness (gateway-direct
# only; through Caddy /actuator is not proxied). SMOKE_HEADERS=1 also runs
# check-headers.sh (needs DOMAIN).
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BASE_URL="${BASE_URL:-https://${DOMAIN:?Set DOMAIN or BASE_URL}}"
TIMEOUT="${SMOKE_TIMEOUT:-180}"
INTERVAL=5

code() { local out; out="$(curl -sk --max-time 10 -o /dev/null -w '%{http_code}' "$1" 2>/dev/null || true)"; echo "${out:-000}"; }

echo "Waiting up to ${TIMEOUT}s for $BASE_URL/api/me to return 401 ..."
elapsed=0
while true; do
  got="$(code "$BASE_URL/api/me")"
  if [ "$got" = "401" ]; then echo "Gateway up: GET /api/me unauthenticated -> 401"; break; fi
  if [ "$elapsed" -ge "$TIMEOUT" ]; then
    echo "FAIL: expected 401 from $BASE_URL/api/me, last got $got after ${TIMEOUT}s" >&2
    exit 1
  fi
  echo "  ...got $got, retrying"
  sleep "$INTERVAL"; elapsed=$((elapsed + INTERVAL))
done

# A second protected route (different service) guards against one route being down.
got="$(code "$BASE_URL/api/profiles/00000000-0000-0000-0000-000000000000")"
[ "$got" = "401" ] || { echo "FAIL: expected 401 from /api/profiles/{id}, got $got" >&2; exit 1; }
echo "Protected route OK: GET /api/profiles/{id} unauthenticated -> 401"

if [ "${SMOKE_LIVENESS:-0}" = "1" ]; then
  got="$(code "$BASE_URL/actuator/health/liveness")"
  [ "$got" = "200" ] || { echo "FAIL: liveness got $got, expected 200" >&2; exit 1; }
  echo "Liveness OK: GET /actuator/health/liveness -> 200"
fi

if [ "${SMOKE_HEADERS:-0}" = "1" ]; then
  BASE_URL="$BASE_URL" bash "$SCRIPT_DIR/check-headers.sh"
fi

echo "Smoke test PASS for $BASE_URL"
