# Moment Studio

AI 영상 편집 및 숏폼 자동 생성 플랫폼

JPG·PNG·HEIC·HEIF 사진과 MP4·MOV 동영상을 편집해 MP4를 제작할 수 있습니다. PHASE 4에서는 AI 편집 제안 형식과 검증을 추가했고, PHASE 5에서는 관리자용 Shorts Studio의 파일 업로드와 클립 생성 기능을 구현했습니다. [개발 현황](docs/TASKS.md)

## 로컬 실행

Git, Docker Engine 또는 Docker Desktop, Docker Compose v2, OpenSSL이 필요합니다. 저장소 루트에서 다음 명령을 실행하세요.

```sh
./scripts/init-local.sh
./scripts/start.sh
```

개인 PC에서 [http://localhost:3000/login](http://localhost:3000/login)을 엽니다. `.env.local`의 `ADMIN_LOGIN_ID`와 `ADMIN_PASSWORD`를 사용해 첫 로그인 후 비밀번호를 변경합니다. 이후 `ADMIN_BOOTSTRAP_ENABLED=false`로 설정하고 초기 비밀번호를 제거할 수 있습니다. 기존 계정과 데이터는 PostgreSQL 볼륨에 남습니다.

일반 회원은 가입을 신청합니다. 관리자가 **관리자 → 회원 관리**에서 해당 계정을 승인하면 회원이 다시 로그인할 수 있습니다. 상태 변경에는 이력이 남고 정지된 계정의 세션은 즉시 폐기됩니다.

승인된 계정에서 **프로젝트 → 프로젝트 만들기**를 선택하고 원본을 올립니다. **장면 편집**에서 순서, 길이, 동영상 구간, 자막, 음악 및 화면 스타일을 정할 수 있습니다. 생성 후 미리보기와 MP4 다운로드를 이용합니다. 관리자는 **관리자 → 영상 이용 정책** 및 회원 관리 화면에서 한도를 설정합니다.

관리자 계정으로 **관리자 → Shorts Studio**에서 원본 동영상을 한 개 올리고 30~60초 클립 여러 개를 만들 수 있습니다. **균등 구간 제안**을 사용하거나 시작과 길이를 직접 지정하고, 자막과 화면 맞춤을 정한 뒤 MP4 또는 ZIP을 다운로드합니다.

```sh
docker compose --env-file .env.local ps
docker compose --env-file .env.local logs -f backend
./scripts/stop.sh
```

## IntelliJ에서 수정한 코드 확인

Windows에서는 IntelliJ 터미널 탭을 Git Bash로 열고 아래의 명령을 실행합니다.

**Docker 화면을 다시 빌드할 때** 저장소 루트에서 `bash ./scripts/start.sh`를 다시 실행하고 [http://127.0.0.1:3000/login](http://127.0.0.1:3000/login)을 새로고침하세요. Java, Spring 설정, React 배포 화면의 변경을 이 방법으로 확인할 수 있습니다. PostgreSQL 볼륨이 유지됩니다.

**React 화면을 수정할 때마다 바로 확인하려면** Node.js 24를 설치합니다. 저장소 루트의 `.env.local`에 `CORS_ALLOWED_ORIGINS=http://127.0.0.1:5173`을 설정하고 `bash ./scripts/start.sh`를 실행해 Docker의 API를 시작하세요. 새 IntelliJ Git Bash 터미널에서 다음을 실행합니다.

```bash
cd frontend
npm ci
API_PROXY_TARGET=http://127.0.0.1:3000 npm run dev -- --port 5173
```

[http://127.0.0.1:5173/login](http://127.0.0.1:5173/login)을 열고 `frontend/src/`의 파일을 저장하면 Vite가 수정된 화면을 반영합니다. Java 파일을 수정하면 저장소 루트에서 `bash ./scripts/start.sh`를 다시 실행하세요. 이후 브라우저는 계속 5173 주소를 사용합니다. Docker를 3001로 실행 중이면 위 명령의 `API_PROXY_TARGET`을 `http://127.0.0.1:3001`로 맞춥니다. Vite를 종료하려면 그 터미널에서 Ctrl+C를 누릅니다.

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
