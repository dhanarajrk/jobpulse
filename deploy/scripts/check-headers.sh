#!/usr/bin/env bash
# Verify security headers and the HTTP->HTTPS redirect (spec 22.1, B4 test).
# Usage: DOMAIN=example.com deploy/scripts/check-headers.sh
#        BASE_URL=http://localhost:18443 deploy/scripts/check-headers.sh (local dev stack)
set -euo pipefail

DOMAIN="${DOMAIN:?Set DOMAIN}"
BASE_URL="${BASE_URL:-https://${DOMAIN}}"
CURL_OPTS=(-sk)

fail() { echo "FAIL: $1" >&2; exit 1; }

headers="$(curl "${CURL_OPTS[@]}" -sI "$BASE_URL/")"
echo "$headers" | head -20
check() { echo "$headers" | grep -qi "^$1:.*$2" || fail "header $1 with $2 missing"; }
check "Strict-Transport-Security" "max-age="
check "X-Content-Type-Options" "nosniff"
check "X-Frame-Options" "DENY"
check "Referrer-Policy" "strict-origin-when-cross-origin"
check "Content-Security-Policy" "frame-ancestors 'none'"
check "Content-Security-Policy" "default-src 'self'"
check "Permissions-Policy" "geolocation=()"

# HTTP must redirect to HTTPS (308, or 301 if Caddy is old).
HTTP_URL="${HTTP_URL:-http://${DOMAIN}/}"
redirect="$(curl -sk -o /dev/null -w '%{http_code} %{redirect_url}' "$HTTP_URL")"
echo "Redirect: $redirect"
case "$redirect" in
  308\ https://*|301\ https://*) echo "Redirect OK" ;;
  *) fail "expected 301/308 to https, got: $redirect" ;;
esac
echo "Headers OK for $BASE_URL"
