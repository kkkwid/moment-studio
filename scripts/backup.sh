#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."

command=${1:-}
env_file=${2:-}
directory=${3:-}
case "$directory" in
    /*) ;;
    *) echo "사용법: scripts/backup.sh {capture|restore-test} /절대/경로/production.env /절대/경로/백업" >&2; exit 2 ;;
esac
test -f "$env_file"

exec 9>"$env_file.lock"
if ! flock -n 9; then
    echo "같은 환경에서 배포 또는 백업 작업이 이미 실행 중입니다." >&2
    exit 1
fi

compose() {
    docker compose --env-file "$env_file" -f docker-compose.yml -f docker-compose.prod.yml "$@"
}

db() {
    compose exec -T postgres sh -c "$1"
}

require_idle() {
    active=$(db 'psql -XAtq -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' <<'SQL'
select count(*) from tb_video_job where status in ('QUEUED','RENDERING');
SQL
)
    if [ "$active" != 0 ]; then
        echo "대기 또는 생성 중인 영상 작업이 있습니다. 작업이 끝나면 백업을 다시 실행하세요." >&2
        exit 1
    fi
}

resume() {
    compose start backend gateway || return 1
    attempts=0
    until compose exec -T gateway wget -Y off -qO /dev/null http://127.0.0.1:2018/healthz; do
        attempts=$((attempts + 1))
        test "$attempts" -lt 30 || return 1
        sleep 2
    done
}

case "$command" in
    capture)
        if [ -e "$directory" ] || [ -L "$directory" ]; then
            echo "새 백업 디렉터리를 지정하세요." >&2
            exit 2
        fi
        for service in gateway backend postgres; do
            test -n "$(compose ps --status running -q "$service")"
        done
        require_idle
        umask 077
        staging=$(mktemp -d "$directory.partial.XXXXXX")
        restart() {
            result=$?
            trap - EXIT
            if ! resume >&2; then
                echo "백업 후 서비스 재기동을 확인해 주세요." >&2
                exit 1
            fi
            if [ "$result" -ne 0 ]; then
                echo "완료되지 않은 백업: $staging" >&2
            fi
            exit "$result"
        }
        trap restart EXIT
        trap 'exit 130' INT
        trap 'exit 143' TERM

        compose stop gateway
        require_idle
        compose stop backend
        require_idle
        db 'pg_dump --format=custom --no-owner --no-privileges -U "$POSTGRES_USER" -d "$POSTGRES_DB"' > "$staging/database.dump"
        compose run --rm --no-deps -T --entrypoint tar backend \
            --exclude=./staging --exclude=./renders -cf - -C /var/lib/moment . > "$staging/media.tar"
        {
            date -u '+captured_at=%Y-%m-%dT%H:%M:%SZ'
            for service in backend frontend; do
                docker inspect --format '{{.Config.Image}}' "$(compose ps --all -q "$service")"
            done
            db 'psql -XAtq -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "select version from flyway_schema_history where success order by installed_rank desc limit 1"'
        } > "$staging/release.txt"
        (cd "$staging" && sha256sum database.dump media.tar release.txt > checksums.sha256)
        mv -T -- "$staging" "$directory"
        ;;
    restore-test)
        export MOMENT_DOMAIN=localhost MOMENT_PUBLIC_BIND=127.0.0.1 MOMENT_TLS_ISSUER=internal
        case "${COMPOSE_PROJECT_NAME:-}" in
            moment-restore-?*) ;;
            *) echo "복구 테스트에 사용할 새 moment-restore- 접두사 Compose 프로젝트를 지정하세요." >&2; exit 2 ;;
        esac
        if [ -n "$(compose ps --all -q)" ] || \
           [ -n "$(docker volume ls -q --filter "label=com.docker.compose.project=$COMPOSE_PROJECT_NAME")" ]; then
            echo "기존 컨테이너나 볼륨이 있는 프로젝트에는 복구할 수 없습니다." >&2
            exit 2
        fi
        (cd "$directory" && sha256sum -c checksums.sha256)
        for image in $(grep -E '^moment-studio-(backend|frontend):[0-9a-f]{40}$' "$directory/release.txt"); do
            if ! compose config --images | grep -Fxq -- "$image"; then
                echo "복구 설정의 이미지 버전을 백업의 릴리스와 맞춰 주세요." >&2
                exit 2
            fi
        done
        compose up -d --no-build --wait postgres
        db 'pg_restore --exit-on-error --single-transaction --no-owner --no-privileges -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < "$directory/database.dump"
        compose run --rm --no-deps -T --entrypoint tar backend \
            --no-same-owner -xf - -C /var/lib/moment < "$directory/media.tar"
        compose up -d --no-build --wait
        ;;
    *) echo "지원하는 명령은 capture, restore-test입니다." >&2; exit 2 ;;
esac
