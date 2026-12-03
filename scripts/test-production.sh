#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
unset MOMENT_RELEASE MOMENT_DOMAIN MOMENT_TLS_ISSUER MOMENT_PUBLIC_BIND MOMENT_HTTP_PORT MOMENT_HTTPS_PORT
unset DB_NAME DB_USERNAME DB_PASSWORD JWT_SECRET ADMIN_BOOTSTRAP_ENABLED ADMIN_LOGIN_ID ADMIN_EMAIL ADMIN_PASSWORD

umask 077
test_dir=$(mktemp -d)
suffix=${test_dir##*.}
suffix=${suffix,,}
source_project="moment-rehearsal-$suffix"
restore_project="moment-restore-$suffix"
source_config="$test_dir/source.env"
restore_config="$test_dir/restore.env"

compose() {
    local name=$1 config=$2
    shift 2
    docker compose -p "$name" --env-file "$config" -f docker-compose.yml -f docker-compose.prod.yml "$@"
}

cleanup() {
    local result=$?
    for stack in "$source_project" "$restore_project"; do
        local config=$source_config
        [[ $stack == "$restore_project" ]] && config=$restore_config
        if [[ -f $config ]]; then
            if (( result != 0 )); then
                compose "$stack" "$config" ps --all >&2 || true
            fi
            compose "$stack" "$config" down --volumes >&2 || true
        fi
    done
    rm -rf -- "$test_dir"
}
trap cleanup EXIT

release=$(git rev-parse HEAD)
initial_password=$(openssl rand -hex 20)
password=$(openssl rand -hex 20)
cat > "$source_config" <<SETTINGS
MOMENT_RELEASE=$release
MOMENT_DOMAIN=localhost
MOMENT_TLS_ISSUER=internal
MOMENT_PUBLIC_BIND=127.0.0.1
MOMENT_HTTP_PORT=${MOMENT_TEST_HTTP_PORT:-8087}
MOMENT_HTTPS_PORT=${MOMENT_TEST_HTTPS_PORT:-8447}
DB_PASSWORD=$(openssl rand -hex 24)
JWT_SECRET=$(openssl rand -base64 32)
ADMIN_BOOTSTRAP_ENABLED=true
ADMIN_LOGIN_ID=rehearsal-admin
ADMIN_EMAIL=rehearsal-admin@example.test
ADMIN_PASSWORD=$initial_password
SETTINGS
sed -e "s/^MOMENT_HTTP_PORT=.*/MOMENT_HTTP_PORT=${MOMENT_TEST_RESTORE_HTTP_PORT:-8088}/" \
    -e "s/^MOMENT_HTTPS_PORT=.*/MOMENT_HTTPS_PORT=${MOMENT_TEST_RESTORE_HTTPS_PORT:-8448}/" \
    -e 's/^ADMIN_BOOTSTRAP_ENABLED=.*/ADMIN_BOOTSTRAP_ENABLED=false/' "$source_config" > "$restore_config"

COMPOSE_PROJECT_NAME=$source_project ./scripts/release.sh build "$source_config"
COMPOSE_PROJECT_NAME=$source_project ./scripts/release.sh deploy "$source_config"
compose "$source_project" "$source_config" cp gateway:/data/caddy/pki/authorities/local/root.crt "$test_dir/source.crt"
origin="https://localhost:${MOMENT_TEST_HTTPS_PORT:-8447}"
certificate="$test_dir/source.crt"
cookies="$test_dir/cookies.txt"

request() {
    curl --noproxy localhost --cacert "$certificate" --max-time 30 -fsS "$@"
}
login() {
    local csrf
    csrf=$(request -c "$cookies" "$origin/api/v1/auth/csrf" | jq -er .csrfToken)
    jq -cn --arg password "$1" '{loginId:"rehearsal-admin",password:$password}' |
        request -b "$cookies" -c "$cookies" -H "Origin: $origin" -H "X-CSRF-TOKEN: $csrf" \
            -H 'Content-Type: application/json' --data-binary @- "$origin/api/v1/auth/login" | jq -er .accessToken
}

request -I "$origin/login" | grep -qi '^strict-transport-security:'
request "$origin/healthz" | jq -e '.status == "UP"' >/dev/null
test "$(curl --noproxy localhost -sS -o /dev/null -w '%{http_code}' "http://localhost:${MOMENT_TEST_HTTP_PORT:-8087}/login")" = 308
test "$(curl --noproxy localhost --cacert "$certificate" -sS -o /dev/null -w '%{http_code}' "$origin/actuator/health")" = 404

token=$(login "$initial_password")
jq -cn --arg previous "$initial_password" --arg next "$password" \
    '{currentPassword:$previous,newPassword:$next,passwordConfirmation:$next}' |
    request -X PATCH -H "Authorization: Bearer $token" -H "Origin: $origin" \
        -H 'Content-Type: application/json' --data-binary @- "$origin/api/v1/users/me/password"
token=$(login "$password")
awk '$6 == "moment_refresh" && $4 == "TRUE" { found=1 } END { exit !found }' "$cookies"
authorization="Authorization: Bearer $token"

project=$(request -H "$authorization" -H "Origin: $origin" -H 'Content-Type: application/json' \
    --data '{"title":"HTTPS 복구 검증"}' "$origin/api/v1/projects" | jq -er .id)
ffmpeg -nostdin -loglevel error -f lavfi -i testsrc2=size=320x240 -frames:v 1 -threads 1 \
    -compression_level 0 "$test_dir/source.png"
test "$(wc -c < "$test_dir/source.png")" -gt 65536
file=$(request -H "$authorization" -H "Origin: $origin" -H 'Content-Type: application/octet-stream' \
    --data-binary "@$test_dir/source.png" "$origin/api/v1/projects/$project/media?name=source.png" | jq -er .id)
job=$(request -H "$authorization" -H "Origin: $origin" -H 'Content-Type: application/json' \
    --data '{"seconds":2,"aspect":"PORTRAIT"}' "$origin/api/v1/projects/$project/render" | jq -er .id)

for ((attempt=0; attempt<45; attempt++)); do
    state=$(request -H "$authorization" "$origin/api/v1/jobs/$job" | jq -er .status)
    [[ $state != FAILED && $state != CANCELLED ]]
    [[ $state == COMPLETED ]] && break
    sleep 1
done
[[ $state == COMPLETED ]]
request -H "$authorization" "$origin/api/v1/videos/$job/download" > "$test_dir/before.mp4"
ffprobe -v error -select_streams v:0 -show_entries stream=codec_name \
    -of default=nokey=1:noprint_wrappers=1 "$test_dir/before.mp4" | grep -qx h264

compose "$source_project" "$source_config" up -d --no-build --force-recreate --no-deps --wait backend frontend
request -H "$authorization" "$origin/api/v1/videos/$job/download" > "$test_dir/redeployed.mp4"
cmp "$test_dir/before.mp4" "$test_dir/redeployed.mp4"
COMPOSE_PROJECT_NAME=$source_project ./scripts/backup.sh capture "$source_config" "$test_dir/backup"
tar -xOf "$test_dir/backup/media.tar" "./photos/$file" | cmp "$test_dir/source.png"

COMPOSE_PROJECT_NAME=$restore_project ./scripts/backup.sh restore-test "$restore_config" "$test_dir/backup"
compose "$restore_project" "$restore_config" cp gateway:/data/caddy/pki/authorities/local/root.crt "$test_dir/restore.crt"
origin="https://localhost:${MOMENT_TEST_RESTORE_HTTPS_PORT:-8448}"
certificate="$test_dir/restore.crt"
token=$(login "$password")
authorization="Authorization: Bearer $token"
request -H "$authorization" "$origin/api/v1/projects/$project/media" |
    jq -e --arg id "$file" '.items[] | select(.id == $id and .label == "source.png")' >/dev/null
request -H "$authorization" "$origin/api/v1/videos/$job/download" > "$test_dir/after.mp4"
cmp "$test_dir/before.mp4" "$test_dir/after.mp4"
echo "HTTPS, container replacement, and database and media restore verified."
