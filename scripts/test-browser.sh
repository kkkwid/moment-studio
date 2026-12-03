#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."

if [ -z "${MOMENT_BROWSER_ADMIN_LOGIN:-}" ] || [ -z "${MOMENT_BROWSER_ADMIN_PASSWORD:-}" ]; then
    . ./.env.local
    export MOMENT_BROWSER_ADMIN_LOGIN="${ADMIN_LOGIN_ID:?}"
    export MOMENT_BROWSER_ADMIN_PASSWORD="${ADMIN_PASSWORD:?}"
fi
: "${MOMENT_BROWSER_ADMIN_NEW_PASSWORD:=$(openssl rand -hex 20)}"
export MOMENT_BROWSER_ADMIN_NEW_PASSWORD
cd frontend
exec npm test "$@"
