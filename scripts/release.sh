#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."

command=${1:-}
env_file=${2:-}
if [ -z "$env_file" ] || [ ! -f "$env_file" ]; then
    echo "사용법: scripts/release.sh {build|deploy|status} /절대/경로/production.env" >&2
    exit 2
fi

exec 9>"$env_file.lock"
if ! flock -n 9; then
    echo "같은 환경에서 배포 또는 백업 작업이 이미 실행 중입니다." >&2
    exit 1
fi

compose() {
    docker compose --env-file "$env_file" -f docker-compose.yml -f docker-compose.prod.yml "$@"
}

case "$command" in
    build)
        release=$(compose config --images | sed -n 's/^moment-studio-backend://p')
        case "$release" in
            ''|*[!0-9a-f]*) echo "MOMENT_RELEASE에는 전체 Git 커밋 SHA를 지정하세요." >&2; exit 2 ;;
        esac
        test "$release" = "$(git rev-parse HEAD)" && test -z "$(git status --porcelain)" || {
            echo "릴리스 커밋을 체크아웃하고 작업 디렉터리를 정리하세요." >&2
            exit 2
        }
        compose build backend frontend
        ;;
    deploy)
        if [ -n "$(compose ps --status running -q postgres)" ]; then
            active=$(compose exec -T postgres sh -c 'psql -XAtq -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' <<'SQL'
select case when to_regclass('public.tb_video_job') is null then 'select 0'
            else $$select count(*) from tb_video_job where status in ('QUEUED','RENDERING')$$ end
\gexec
SQL
)
            if [ "$active" != 0 ]; then
                echo "대기 중이거나 생성 중인 영상 작업을 모두 끝낸 뒤 배포하세요." >&2
                exit 1
            fi
        fi
        compose up -d --no-build --wait
        ;;
    status) compose ps ;;
    *) echo "지원하는 명령은 build, deploy, status입니다." >&2; exit 2 ;;
esac
