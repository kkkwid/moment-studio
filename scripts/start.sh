#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
exec docker compose --env-file .env.local up --build -d --wait "$@"
