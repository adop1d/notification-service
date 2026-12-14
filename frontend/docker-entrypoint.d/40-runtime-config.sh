#!/bin/sh
set -eu

json_escape() {
  printf '%s' "$1" | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g'
}

fail() {
  echo "frontend runtime config: $*" >&2
  exit 1
}

require() {
  eval "value=\${$1:-}"
  [ -n "$value" ] || fail "missing required $1"
}

PORT="${PORT:-8080}"
API_BASE_URL="${API_BASE_URL:-}"
WS_BASE_URL="${WS_BASE_URL:-}"
AUTH_MODE="${AUTH_MODE:-disabled}"
FCM_PROJECT_ID="${FCM_PROJECT_ID:-}"
FCM_VAPID_PUBLIC_KEY="${FCM_VAPID_PUBLIC_KEY:-}"

require API_BASE_URL
require WS_BASE_URL

case "$API_BASE_URL" in
  http://*|https://*) ;;
  *) fail "API_BASE_URL must be an absolute http(s) URL" ;;
esac

case "$WS_BASE_URL" in
  ws://*|wss://*) ;;
  *) fail "WS_BASE_URL must be an absolute ws(s) URL" ;;
esac

case "$API_BASE_URL" in
  https://*)
    case "$WS_BASE_URL" in
      wss://*) ;;
      *) fail "WS_BASE_URL must use wss when API_BASE_URL uses https" ;;
    esac
    ;;
esac

case "$AUTH_MODE" in
  disabled)
    case "$API_BASE_URL" in
      https://*) fail "AUTH_MODE=disabled is only allowed for a local http frontend" ;;
    esac
    auth_json="null"
    ;;
  identity-platform)
    require AUTH_API_KEY
    require AUTH_AUTH_DOMAIN
    require AUTH_PROJECT_ID
    require AUTH_APP_ID
    AUTH_PROVIDERS="${AUTH_PROVIDERS:-google.com,password}"
    auth_json=$(printf '{"apiKey":"%s","authDomain":"%s","projectId":"%s","appId":"%s","providers":["%s"]}' \
      "$(json_escape "$AUTH_API_KEY")" \
      "$(json_escape "$AUTH_AUTH_DOMAIN")" \
      "$(json_escape "$AUTH_PROJECT_ID")" \
      "$(json_escape "$AUTH_APP_ID")" \
      "$(printf '%s' "$AUTH_PROVIDERS" | sed 's/,/","/g')")
    ;;
  *)
    fail "AUTH_MODE must be disabled or identity-platform"
    ;;
esac

if [ -n "$FCM_PROJECT_ID$FCM_VAPID_PUBLIC_KEY" ]; then
  [ -n "$FCM_PROJECT_ID" ] || fail "missing required FCM_PROJECT_ID"
  [ -n "$FCM_VAPID_PUBLIC_KEY" ] || fail "missing required FCM_VAPID_PUBLIC_KEY"
  fcm_json=$(printf '{"projectId":"%s","vapidPublicKey":"%s","messagingSenderId":"%s"}' \
    "$(json_escape "$FCM_PROJECT_ID")" \
    "$(json_escape "$FCM_VAPID_PUBLIC_KEY")" \
    "$(json_escape "${FCM_MESSAGING_SENDER_ID:-$FCM_PROJECT_ID}")")
else
  fcm_json="null"
fi

mkdir -p /tmp
cat > /tmp/config.js <<EOF
window.__APP_CONFIG__ = {
  apiBaseUrl: "$(json_escape "$API_BASE_URL")",
  wsBaseUrl: "$(json_escape "$WS_BASE_URL")",
  auth: $auth_json,
  fcm: $fcm_json
};
EOF
chmod 644 /tmp/config.js
