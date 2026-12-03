#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
(cd backend && ./mvnw -B -ntp verify)
(cd frontend && npm ci && npm run lint && npm run build)
