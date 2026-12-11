#!/usr/bin/env bash
# Runs a CLEAN TemanTumbuh server on this Mac (or Linux) laptop that an Android phone on the same Wi-Fi
# can use without a USB cable (human request 2026-12-09). Windows twin: app-server.ps1 (same ports, steps).
#
#   PostgreSQL  embedded PostgreSQL 16 (backend/cmd/devstack) on 127.0.0.1:5434, data in .tools/app-server/pg
#               database temantumbuh_dev_utf8 inside that new cluster (empty, then migrations + reference data)
#   Redis       in-process (devstack) on 127.0.0.1:6380
#   MongoDB     mongodb://127.0.0.1:27017, database temantumbuh_app (optional; without it learning sessions 503)
#   Storage     .tools/app-server/storage
#   API         0.0.0.0:8090 (reachable from the local network), APP_ENV=development, workers on
#
# Email: Brevo SMTP by default (--gmail for a Gmail App Password). The SMTP key is read with hidden input (or TT_APP_SMTP_PASSWORD),
# never printed and never written to a file. With --no-email parent sign-up answers 503 EMAIL_NOT_CONFIGURED.
# The JWT secret is generated once into .tools/app-server/jwt.secret (gitignored, never printed).
# Payments (Midtrans) are not configured here: checkout answers 503.
#
# Needs: Go (https://go.dev/dl/). First start downloads PostgreSQL 16 for macOS (internet needed once).
# Usage (from the repository root):
#   bash docs/setup/scripts/app-server.sh
#   bash docs/setup/scripts/app-server.sh --no-email
#   bash docs/setup/scripts/app-server.sh --midtrans-sandbox   # Midtrans SANDBOX keys only, typed hidden
set -euo pipefail

refuse() { printf '\033[31mREFUSED: %s\033[0m\n' "$1" >&2; exit 3; }

PG_PORT=5434; REDIS_ADDR=127.0.0.1:6380; API_PORT=8090
DB=temantumbuh_dev_utf8; MONGO_DB=temantumbuh_app
NO_EMAIL=0; MIDTRANS=0; PROVIDER=brevo
for arg in "$@"; do
  case "$arg" in
    --no-email) NO_EMAIL=1 ;;
    --gmail) PROVIDER=gmail ;;
    --resend) PROVIDER=resend ;;
    --midtrans-sandbox) MIDTRANS=1 ;;
    *) refuse "unknown option $arg (use --no-email, --resend, --gmail, --midtrans-sandbox)" ;;
  esac
done

ROOT="$(cd "$(dirname "$0")/../../.." && pwd)"
BACKEND="$ROOT/backend"
HOME_="$ROOT/.tools/app-server"
BIN="$HOME_/bin"; STORAGE="$HOME_/storage"; PGDATA_DIR="$HOME_/pg"; SECRET="$HOME_/jwt.secret"
[ -f "$BACKEND/go.mod" ] || refuse "backend/go.mod not found under $ROOT"
command -v go >/dev/null || refuse "Go is not installed (https://go.dev/dl/ or: brew install go)"

listening() { lsof -nP -iTCP:"$1" -sTCP:LISTEN >/dev/null 2>&1; }
for p in "$PG_PORT" 6380 "$API_PORT"; do
  listening "$p" && refuse "port $p is already in use; is the app server already running?"
done
mkdir -p "$BIN" "$STORAGE"

# ---- LAN address the phone will use ---------------------------------------------------------------------
IFACE="$(route -n get default 2>/dev/null | awk '/interface:/{print $2}')" || true
IP=""
if [ -n "$IFACE" ] && command -v ipconfig >/dev/null; then IP="$(ipconfig getifaddr "$IFACE" 2>/dev/null || true)"; fi
if [ -z "$IP" ] && command -v ipconfig >/dev/null; then IP="$(ipconfig getifaddr en0 2>/dev/null || ipconfig getifaddr en1 2>/dev/null || true)"; fi
if [ -z "$IP" ] && command -v hostname >/dev/null; then IP="$(hostname -I 2>/dev/null | awk '{print $1}' || true)"; fi
[ -n "$IP" ] || refuse "no network address found; connect this laptop to Wi-Fi (or to the phone hotspot) first"

# ---- Email: Brevo (default) or Gmail App Password (--gmail) ---------------------------------------------
EMAIL_STATE="not configured (parent sign-up answers 503)"
if [ "$NO_EMAIL" = 0 ]; then
  SMTP_USER="${TT_APP_SMTP_USERNAME:-}"; SMTP_SENDER="${TT_APP_SMTP_FROM:-}"
  if [ "$PROVIDER" = brevo ]; then
    echo "Email via Brevo: Brevo > SMTP & API > SMTP tab shows the SMTP login and lets you create an SMTP key."
    [ -n "$SMTP_USER" ] || read -rp "Brevo SMTP login (looks like xxxxxx@smtp-brevo.com): " SMTP_USER
    [ -n "$SMTP_SENDER" ] || read -rp "Sender email (a sender verified in Brevo, e.g. the email you signed up with): " SMTP_SENDER
    PROMPT="Brevo SMTP key (xsmtpsib-...; input hidden): "; SMTP_SERVER=smtp-relay.brevo.com
  elif [ "$PROVIDER" = resend ]; then
    # Without a verified domain Resend sends only from onboarding@resend.dev, and only TO the Resend account email.
    echo "Email via Resend: create an API key at resend.com > API Keys."
    echo "Without your own domain, Resend delivers ONLY to the email of your Resend account: sign up the parent with that email."
    SMTP_USER=resend; [ -n "$SMTP_SENDER" ] || SMTP_SENDER=onboarding@resend.dev
    PROMPT="Resend API key (re_...; input hidden): "; SMTP_SERVER=smtp.resend.com
  else
    [ -n "$SMTP_USER" ] || read -rp "Gmail address that sends the verification emails: " SMTP_USER
    SMTP_SENDER="$SMTP_USER"
    PROMPT="Gmail App Password (16 letters; input hidden): "; SMTP_SERVER=smtp.gmail.com
  fi
  SMTP_PW="${TT_APP_SMTP_PASSWORD:-}"
  if [ -z "$SMTP_PW" ]; then read -rsp "$PROMPT" SMTP_PW; echo; fi
  SMTP_USER="$(printf '%s' "$SMTP_USER" | tr -d '[:space:]')"
  SMTP_SENDER="$(printf '%s' "$SMTP_SENDER" | tr -d '[:space:]')"
  SMTP_PW="$(printf '%s' "$SMTP_PW" | tr -d '[:space:]')"
  [ -n "$SMTP_USER" ] && [ -n "$SMTP_PW" ] && [ -n "$SMTP_SENDER" ] || refuse "SMTP login, sender and password/key are required (or start with --no-email)"
  case "$SMTP_SENDER" in *@*.*) ;; *) refuse "sender '$SMTP_SENDER' is not an email address" ;; esac
  unset TT_APP_SMTP_USERNAME TT_APP_SMTP_PASSWORD TT_APP_SMTP_FROM
  export SMTP_HOST="$SMTP_SERVER" SMTP_PORT=587 SMTP_USERNAME="$SMTP_USER" SMTP_PASSWORD="$SMTP_PW" SMTP_FROM="TemanTumbuh <$SMTP_SENDER>"
  unset SMTP_PW
  EMAIL_STATE="$PROVIDER SMTP, sender $SMTP_SENDER (key set, not shown)"
fi

# ---- Midtrans SANDBOX (optional). Keys are never printed. -----------------------------------------------
PAYMENTS="not configured (checkout answers 503; start with --midtrans-sandbox)"
if [ "$MIDTRANS" = 1 ]; then
  MT_SERVER="${TT_APP_MIDTRANS_SERVER_KEY:-}"; MT_CLIENT="${TT_APP_MIDTRANS_CLIENT_KEY:-}"
  if [ -z "$MT_SERVER" ]; then read -rsp "Midtrans SANDBOX server key (SB-Mid-server-...; input hidden): " MT_SERVER; echo; fi
  [ -n "$MT_CLIENT" ] || read -rp "Midtrans SANDBOX client key (SB-Mid-client-...): " MT_CLIENT
  MT_SERVER="$(printf '%s' "$MT_SERVER" | tr -d '[:space:]')"; MT_CLIENT="$(printf '%s' "$MT_CLIENT" | tr -d '[:space:]')"
  case "$MT_SERVER" in SB-Mid-server-*) ;; *) refuse "not a Midtrans SANDBOX server key (must start with SB-Mid-server-)";; esac
  case "$MT_CLIENT" in SB-Mid-client-*) ;; *) refuse "not a Midtrans SANDBOX client key (must start with SB-Mid-client-)";; esac
  unset TT_APP_MIDTRANS_SERVER_KEY TT_APP_MIDTRANS_CLIENT_KEY
  export MIDTRANS_SERVER_KEY="$MT_SERVER" MIDTRANS_CLIENT_KEY="$MT_CLIENT" MIDTRANS_IS_PRODUCTION=false
  unset MT_SERVER MT_CLIENT
  PAYMENTS="Midtrans SANDBOX (keys set, not shown; MIDTRANS_IS_PRODUCTION=false)"
fi

# ---- Build ----------------------------------------------------------------------------------------------
echo "Building the server..."
( cd "$BACKEND" && go build -o "$BIN/tt-devstack" ./cmd/devstack && go build -o "$BIN/tt-seed" ./cmd/seed && go build -o "$BIN/tt-api" ./cmd/api ) \
  || refuse "build failed"

# ---- Database: separate embedded PostgreSQL + Redis -----------------------------------------------------
STACK_LOG="$HOME_/devstack.log"
"$BIN/tt-devstack" -pg-port "$PG_PORT" -redis-addr "$REDIS_ADDR" -data "$PGDATA_DIR" >"$STACK_LOG" 2>&1 &
STACK_PID=$!
cleanup() {
  if kill -0 "$STACK_PID" 2>/dev/null; then
    kill -INT "$STACK_PID" 2>/dev/null || true   # devstack stops PostgreSQL cleanly on SIGINT
    wait "$STACK_PID" 2>/dev/null || true
  fi
  unset SMTP_PASSWORD JWT_SECRET MIDTRANS_SERVER_KEY
  echo "App server and database stopped."
}
trap cleanup EXIT INT TERM

echo "Starting the database (the first start downloads PostgreSQL and takes a few minutes)..."
for _ in $(seq 1 480); do
  grep -q DATABASE_URL "$STACK_LOG" 2>/dev/null && break
  kill -0 "$STACK_PID" 2>/dev/null || { tail -n 5 "$STACK_LOG"; refuse "the database did not start (see .tools/app-server/devstack.log)"; }
  sleep 0.5
done
grep -q DATABASE_URL "$STACK_LOG" || refuse "the database did not start within 4 minutes"

export APP_ENV=development
export DATABASE_URL="postgres://postgres:postgres@127.0.0.1:$PG_PORT/$DB?sslmode=disable"
export REDIS_URL="redis://$REDIS_ADDR/0"
export MONGO_URI="mongodb://127.0.0.1:27017" MONGO_DB="$MONGO_DB"
export STORAGE_DIR="$STORAGE" HTTP_ADDR="0.0.0.0:$API_PORT" PUBLIC_BASE_URL="http://$IP:$API_PORT" WORKERS_ENABLED=true
unset MIDTRANS_NOTIFICATION_URL MIDTRANS_FINISH_URL FCM_CREDENTIALS_FILE FCM_PROJECT_ID SEED_PASSWORD BFF_SHARED_SECRET
[ "$MIDTRANS" = 1 ] || unset MIDTRANS_SERVER_KEY MIDTRANS_CLIENT_KEY MIDTRANS_IS_PRODUCTION

# Schema and reference data (categories, learning content, plans). Both are idempotent.
"$BIN/tt-seed" migrate -expect-db "$DB" -expect-port "$PG_PORT" -confirm-existing-data "$DB" || refuse "migrations failed"
"$BIN/tt-seed" reference -expect-db "$DB" -expect-port "$PG_PORT" || refuse "reference data failed"

if [ ! -f "$SECRET" ]; then
  ( umask 077; head -c 48 /dev/urandom | base64 | tr -d '\n' >"$SECRET" )
fi
export JWT_SECRET="$(cat "$SECRET")"

if listening 27017; then MONGO_STATE="on ($MONGO_DB)"; else
  MONGO_STATE="NOT running: learning progress is not saved (503). macOS: brew tap mongodb/brew && brew install mongodb-community && brew services start mongodb-community"
fi

echo
printf '\033[32m== TemanTumbuh app server ==\033[0m\n'
printf '%-12s %s\n' database "$DB on 127.0.0.1:$PG_PORT (separate, clean cluster)"
printf '%-12s %s\n' mongodb "$MONGO_STATE"
printf '%-12s %s\n' email "$EMAIL_STATE"
printf '%-12s %s\n' payments "$PAYMENTS"
echo
printf '\033[36m  On the phone: long-press the TemanTumbuh logo on the first screen and enter:\n      %s:%s\033[0m\n' "$IP" "$API_PORT"
echo "  Phone and laptop must be on the same Wi-Fi (or connect the laptop to the phone hotspot)."
echo "  macOS may ask to allow incoming connections for tt-api: choose Allow."
echo
printf '\033[32mServer running at http://%s:%s (Ctrl+C stops it and the database)\033[0m\n' "$IP" "$API_PORT"
"$BIN/tt-api"
