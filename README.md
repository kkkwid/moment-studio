# Moment Studio

AI 영상 편집 및 숏폼 자동 생성 플랫폼

현재 **PHASE 3**에서는 JPG·PNG·HEIC·HEIF 사진과 MP4·MOV 동영상을 편집해 MP4를 제작할 수 있습니다. AI 편집과 숏폼 생성은 후속 개발 범위입니다. [개발 현황](docs/TASKS.md)

## 로컬 실행

Git, Docker Engine 또는 Docker Desktop, Docker Compose v2, OpenSSL이 필요합니다. 저장소 루트에서 다음 명령을 실행하세요.

```sh
./scripts/init-local.sh
./scripts/start.sh
```

개인 PC에서 [http://localhost:3000/login](http://localhost:3000/login)을 엽니다. `.env.local`의 `ADMIN_LOGIN_ID`와 `ADMIN_PASSWORD`를 사용해 첫 로그인 후 비밀번호를 변경합니다. 이후 `ADMIN_BOOTSTRAP_ENABLED=false`로 설정하고 초기 비밀번호를 제거할 수 있습니다. 기존 계정과 데이터는 PostgreSQL 볼륨에 남습니다.

일반 회원은 가입을 신청합니다. 관리자가 **관리자 → 회원 관리**에서 해당 계정을 승인하면 회원이 다시 로그인할 수 있습니다. 상태 변경에는 이력이 남고 정지된 계정의 세션은 즉시 폐기됩니다.

승인된 계정에서 **프로젝트 → 프로젝트 만들기**를 선택하고 원본을 올립니다. **장면 편집**에서 순서, 길이, 동영상 구간, 자막, 음악 및 화면 스타일을 정할 수 있습니다. 생성 후 미리보기와 MP4 다운로드를 이용합니다. 관리자는 **관리자 → 영상 이용 정책** 및 회원 관리 화면에서 한도를 설정합니다.

```sh
docker compose --env-file .env.local ps
docker compose --env-file .env.local logs -f backend
./scripts/stop.sh
```

## 개발 및 테스트

IDE 없이 Java 21 **JDK**와 Maven Wrapper, Node.js 24 LTS 및 npm을 사용합니다. Docker는 PostgreSQL 통합 테스트에 필요합니다. FFmpeg 및 FFprobe는 백엔드 이미지에 포함됩니다. 통합 테스트를 직접 실행할 경우에도 libx264 및 drawtext를 지원하는 FFmpeg, FFprobe, heif-convert와 Noto Sans CJK 글꼴이 필요합니다.

```sh
./scripts/test.sh
./scripts/start.sh
cd frontend
npx playwright install chromium
cd ..
./scripts/test-browser.sh
```

브라우저 테스트는 테스트 전용 데이터베이스와 계정으로 수행하세요. 초기 관리자 비밀번호 변경 후 재실행할 때는 현재 테스트 계정 값을 환경변수로 전달합니다. Vite 개발 서버를 따로 실행하는 경우 백엔드에 개발 Origin을 허용합니다. [테스트](docs/TEST.md) · [환경변수](docs/ENVIRONMENT.md)

## 문서

- [요구사항](docs/REQUIREMENTS.md) · [화면 스토리보드](docs/STORYBOARD.md) · [아키텍처](docs/ARCHITECTURE.md) · [ERD](docs/DATABASE.md)
- [REST API](docs/API.md) · [역할](docs/ROLE_MATRIX.md) · [이용 정책](docs/USAGE_POLICY.md) · [보안](docs/SECURITY.md) · [Secret](docs/SECRETS.md)
- [영상 엔진](docs/VIDEO_ENGINE.md) · [Shorts Studio](docs/SHORTS_STUDIO.md) · [비용 계획](docs/COST.md)
- [CI/CD](docs/CICD.md) · [배포](docs/DEPLOYMENT.md) · [복구](docs/RECOVERY.md) · [변경 이력](docs/CHANGELOG.md)

운영 배포는 PHASE 7에서 HTTPS, 복구 리허설, 실제 사용량과 비용을 검증한 뒤 사용자 승인 후 진행합니다.
