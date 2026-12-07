# Moment Studio

사진과 동영상을 편집해 MP4를 만들고, 관리자 Shorts Studio에서 30~60초짜리 숏폼을 생성할 수 있습니다. 내 PC에서 실행하면 운영 서버나 OpenAI API 키 없이 영상 제작과 다운로드를 사용할 수 있습니다. [개발 현황](docs/TASKS.md)

- [Windows 설치와 IntelliJ 터미널](#windows-설치와-intellij-터미널)
- [처음 실행과 접속 문제](#처음-실행과-접속-문제)
- [코드 수정 반영](#코드-수정-반영)
- [Cloudflare로 개발 화면 공유](#cloudflare로-개발-화면-공유)
- [영상 만들기와 해상도](#영상-만들기와-해상도)
- [운영 배포와 업데이트](#운영-배포와-업데이트)

## Windows 설치와 IntelliJ 터미널

1. Git Bash를 제공하는 [Git for Windows](https://gitforwindows.org/)와 [Docker Desktop](https://docs.docker.com/desktop/setup/install/windows-install/)을 설치합니다.
2. Docker Desktop 설치 화면에서 현재 계정으로만 사용할 경우 **Per-user installation**을 선택합니다. WSL로 실행할 경우 백엔드는 **WSL 2**를 선택합니다.
3. 설치 중 **Virtual Machine Platform**이 꺼져 있다는 메시지가 나오면 **관리자 권한 Windows PowerShell**에서 다음 명령을 실행하고 Windows를 재부팅합니다. 그 뒤 Docker Desktop 설치를 다시 실행합니다. 회사나 학교 PC에서 관리자 권한이 제한되어 있으면 PC 관리자에게 기능 활성화를 요청합니다. [Microsoft WSL 설치 안내](https://learn.microsoft.com/windows/wsl/install)

   ```powershell
   wsl --install
   ```

4. Docker Desktop을 열어 엔진이 실행될 때까지 기다립니다. 설치 시간은 PC와 네트워크에 따라 달라지고, 프로젝트 첫 실행에서는 이미지와 의존성 다운로드도 진행됩니다.
5. IntelliJ에서 프로젝트를 열고 **Settings → Tools → Terminal → Shell path**를 아래 예시처럼 설정한 다음 새 터미널 탭을 엽니다. Git을 다른 경로에 설치했다면 그 위치의 `bash.exe`를 사용합니다. IntelliJ 밖에서 프로젝트 폴더를 연 Git Bash도 사용할 수 있습니다.

   ```text
   "C:\Program Files\Git\bin\bash.exe" --login -i
   ```

IntelliJ의 **Terminal**은 Git Bash나 PowerShell을 열 수 있는 창입니다. 프롬프트가 `PS C:\...`로 시작하면 PowerShell을 사용 중입니다. 이 문서의 `bash` 명령은 Git Bash에, `powershell` 명령은 Windows PowerShell에 입력하세요.

macOS 또는 Linux에서는 Git과 OpenSSL, Docker Desktop 또는 Docker Engine 및 Compose v2를 준비한 뒤 아래 Git Bash 섹션의 명령을 터미널에서 그대로 사용합니다.

## 처음 실행과 접속 문제

### IntelliJ에서 버튼으로 시작하기

최초 한 번 Git Bash에서 `bash ./scripts/init-local.sh`를 실행합니다. Docker Desktop을 켠 뒤 IntelliJ 상단 실행 설정에서 **Moment Studio (Windows)**를 선택해 ▶를 누릅니다. Git이 다른 위치에 설치돼 있으면 **Run → Edit Configurations**의 인터프리터 경로를 실제 Git Bash 경로로 바꿉니다. 실행 설정이 표시되지 않으면 IntelliJ의 Shell Script 플러그인이 활성화되어 있는지 확인합니다. 서버가 준비되면 `http://localhost:3000`에서 접속합니다.

Services의 Docker 연결에서 `client version 1.24 is too old`가 나오면 IntelliJ와 Docker 플러그인을 최신 버전으로 업데이트한 뒤 연결을 다시 시도합니다. 위 실행 설정은 Docker CLI를 사용합니다. 아래 Git Bash와 기존 PowerShell 터널 실행도 사용할 수 있습니다.

### Git Bash에서 직접 시작하기

Docker Desktop이 실행 중인지 확인하고, **저장소 루트**에서 Git Bash를 엽니다. `README.md`와 `docker-compose.yml`이 있는 폴더입니다.

```bash
docker info
docker compose version
bash ./scripts/init-local.sh
bash ./scripts/start.sh
```

`init-local.sh`는 최초 한 번 `.env.local`을 생성합니다. `start.sh`는 프런트엔드·백엔드·PostgreSQL을 한 번에 기동하고 서비스가 준비될 때까지 기다립니다. 기동이 완료되면 [http://127.0.0.1:3000/login](http://127.0.0.1:3000/login)을 엽니다. Docker 앱은 백그라운드에서 실행되므로 명령이 끝난 뒤 Git Bash 탭을 닫아도 계속 접속할 수 있습니다.

**첫 로그인**에는 `.env.local`의 `ADMIN_LOGIN_ID`와 `ADMIN_PASSWORD`를 사용하고 화면 안내에 따라 비밀번호를 변경합니다. 다음 로그인부터는 변경한 비밀번호를 사용합니다. 가입과 비밀번호 변경에는 **8자 이상, UTF-8 기준 최대 72바이트**가 필요합니다. 첫 비밀번호 변경 후 `ADMIN_BOOTSTRAP_ENABLED=false`로 저장하고 초기 `ADMIN_PASSWORD` 값을 비워도 됩니다. `.env.local`의 비밀번호와 JWT 키는 공유하거나 커밋하지 마세요.

**화면이 열리지 않으면** Git Bash에서 서비스 상태와 백엔드 로그를 확인합니다.

```bash
docker compose --env-file .env.local ps
docker compose --env-file .env.local logs --tail=80 backend
curl -fsS http://127.0.0.1:3000/healthz
```

- `docker info`에 엔진 연결 오류가 나오면 Docker Desktop을 열고 엔진이 준비된 뒤 다시 시도하세요.
- `/healthz`가 `{"status":"UP"}`을 반환하면 브라우저에서 `/login`을 엽니다.
- 3000번 포트가 사용 중이면 `.env.local`에 `WEB_PORT=3001`을 설정하고 `bash ./scripts/start.sh`를 다시 실행한 다음 [http://127.0.0.1:3001/login](http://127.0.0.1:3001/login)을 엽니다. 이후 Vite 프록시와 Cloudflare 터널도 3001번을 가리키도록 설정합니다.

**앱 전체를 중지**하려면 `bash ./scripts/stop.sh`를 실행합니다. PostgreSQL과 영상 저장 볼륨은 유지되므로 다음에 `bash ./scripts/start.sh`로 다시 시작할 수 있습니다.

## 코드 수정 반영

### Docker로 실행한 화면

GitHub에서 변경사항을 받으려면 로컬 `main`에서 `git pull --ff-only`를 실행합니다. 소스나 `.env.local`을 수정한 뒤에는 저장소 루트에서 다음 명령을 실행하고 브라우저를 새로고침하세요.

```bash
bash ./scripts/start.sh
```

이 방법은 Java 코드, Spring 설정, React 배포 화면을 모두 반영합니다.

### React 변경을 저장할 때마다 확인

Node.js 24 LTS를 설치하고 위 방법으로 Docker 앱을 켭니다. `.env.local`에서 `CORS_ALLOWED_ORIGINS`에 `http://127.0.0.1:5173`을 등록하고 Docker 앱을 다시 실행합니다. 항목이 없으면 한 줄을 추가하고, 기존 값이 있으면 쉼표로 이어 붙입니다. 새 **Git Bash** 탭에서 다음을 실행하세요.

```bash
cd frontend
npm ci
API_PROXY_TARGET=http://127.0.0.1:3000 npm run dev -- --port 5173
```

[http://127.0.0.1:5173/login](http://127.0.0.1:5173/login)을 열고 `frontend/src/` 아래 파일을 저장하면 Vite가 화면을 갱신합니다. Docker 포트를 3001로 바꿨다면 `API_PROXY_TARGET`도 3001로 맞추세요. Java나 백엔드 설정 변경은 저장소 루트에서 Docker 앱을 다시 빌드해야 적용됩니다.

**5173 화면을 쓰는 동안 Vite 터미널을 열어두세요.** Ctrl+C 또는 터미널 종료 시 5173번 개발 서버가 중지됩니다. Docker 앱은 3000번에서 계속 실행됩니다.

## Cloudflare로 개발 화면 공유

Cloudflare Quick Tunnel은 내 PC의 개발 화면에 무료 임시 HTTPS 주소를 붙입니다. 개발 확인에는 별도 도메인 구매가 필요 없으며, 브라우저에서 접속할 수 있는 사람이 늘어나므로 테스트 계정과 테스트 파일을 사용하세요. [Quick Tunnel 안내](https://developers.cloudflare.com/cloudflare-one/networks/connectors/cloudflare-tunnel/do-more-with-tunnels/trycloudflare/)

1. Docker 앱이 [로컬 로그인 화면](http://127.0.0.1:3000/login)에서 열리는지 확인합니다.
2. **일반 Windows PowerShell**에서 설치합니다. IntelliJ 밖에서 실행해도 됩니다. 설치 중 Windows가 관리자 승인을 요청하면 안내를 따릅니다.

   ```powershell
   winget install --id Cloudflare.cloudflared --exact
   ```

3. 설치 후 새 PowerShell을 열고 다음 명령을 실행합니다. 터널 실행에는 관리자 권한이 필요하지 않습니다.

   ```powershell
   cloudflared tunnel --url http://127.0.0.1:3000
   ```

4. 출력의 `Your quick Tunnel has been created!` 아래에 나오는 실제 `https://…trycloudflare.com` 주소를 복사해 브라우저에서 엽니다. 공유하는 동안 Docker 앱과 터널 PowerShell을 실행 상태로 둡니다.

### CORS와 쿠키 설정

터널 주소에서 로그인, 새로고침 후 로그인 유지, 업로드까지 확인하세요. 모두 동작하면 현재 CORS 값으로 사용할 수 있습니다. 브라우저에서 CORS 오류가 표시되면 `CORS_ALLOWED_ORIGINS`에 실제 HTTPS 주소를 넣습니다. 항목이 없으면 한 줄을 추가하고, 기존 값이 있으면 **같은 줄에서 쉼표로** 이어 붙입니다. 값에는 프로토콜·호스트·필요한 포트만 넣고 `/login` 같은 경로나 마지막 슬래시는 빼세요.

```dotenv
CORS_ALLOWED_ORIGINS=http://127.0.0.1:5173,https://your-tunnel.trycloudflare.com
```

위 줄의 `your-tunnel.trycloudflare.com`은 PowerShell에 표시된 주소로 바꿉니다. 허용할 로컬 주소가 더 있다면 같은 줄에 두세요. 외부 HTTPS에서 로그인 테스트를 할 때는 기존 `COOKIE_SECURE` 값도 `true`로 바꿔 Secure 쿠키를 사용하세요. `.env.local`을 수정하면 **Git Bash에서 `bash ./scripts/start.sh`**로 반영합니다.

### 공유 종료

터널 PowerShell에서 **Ctrl+C**를 누르거나 창을 닫으면 외부 접속이 종료됩니다. Docker 앱은 로컬 주소에서 계속 사용할 수 있습니다. 이전 터널 주소가 CORS 목록에 남아 있어도 터널이 다시 열리지는 않습니다.

정리하려면 `.env.local`의 쉼표 목록에서 임시 주소만 지우고, 터널 테스트용으로 바꾼 `COOKIE_SECURE`를 로컬 기본값인 `false`로 돌립니다. 그런 다음 `bash ./scripts/start.sh`를 실행합니다. 터널을 다시 열면 새 주소가 발급될 수 있으므로 CORS를 사용 중이면 예전 주소를 새 주소로 교체하세요.

## 영상 만들기와 해상도

1. 일반 회원은 가입 신청 후 관리자의 승인을 받아 다시 로그인합니다. 관리자는 **관리자 → 회원 관리** 또는 대시보드의 **전체 회원·승인 대기·승인 완료·이용 정지** 카드에서 해당 목록으로 들어갑니다.
2. **프로젝트 → 프로젝트 만들기 → 원본 미디어**에서 파일을 선택하거나 복사한 사진·스크린샷을 **Ctrl+V**(Windows) 또는 **Cmd+V**(macOS)로 붙여넣습니다. 웹 사진은 브라우저에서 **이미지 복사**를 선택한 뒤 붙여넣으세요.
3. **장면 편집**에서 순서, 길이, 동영상 구간, 자막, 음악과 화면 스타일을 정하고 MP4를 생성합니다. 생성 후 미리보기 또는 다운로드를 선택합니다. **영상 생성**과 **자동 편집 제안**은 사진 장당 3초와 동영상 재생 시간을 기준으로 길이를 자동으로 정합니다. 이용 한도를 넘으면 장면을 줄여 맞춥니다. 제안을 확인하고 **타임라인에 적용**한 뒤 수정·저장할 수 있습니다. 적용 전 상태로 돌아가려면 **제안 적용 취소**를 누르세요. 기본 **MP4 만들기** 영역에서 생성 전에 예상 길이와 이용 한도 적용 여부를 확인할 수 있습니다.
4. OpenAI를 설정한 경우 **장면 편집 → OpenAI 제안 사용 → 사진과 동영상 대표 프레임 분석**을 선택할 수 있습니다. 별도로 동의하면 축소 이미지가 최대 8장 전송됩니다. 20초 이상 동영상은 여러 시점을 비교합니다. 관련 장면을 골라 제안받으려면 **일부 원본 선택**을 고르세요. **제안 장면 및 제외 원본**에서 적용 전에 동영상의 원본 구간과 제외 사유를 확인할 수 있습니다. [OpenAI 설정 방법](docs/ENVIRONMENT.md#개발-환경에서-openai-편집-제안-사용)

관리자가 원본 업로드 검사를 켜면 서비스는 업로드 전에 파일명과 축소 이미지의 검사 전송 동의를 받습니다. [콘텐츠 검사 설정](docs/ENVIRONMENT.md#원본-업로드-콘텐츠-검사)

| 방식 | 가로 16:9 | 세로 9:16 |
| --- | --- | --- |
| 기본 MP4, 새 장면 편집 및 새 Shorts 클립 (FHD 1080p) | 1920×1080 | 1080×1920 |
| 편집에서 HD 720p 선택 | 1280×720 | 720×1280 |

장면을 추가하기 전에도 **출력 및 스타일**을 변경하고 **편집 저장**으로 보관할 수 있습니다.

관리자는 **관리자 → Shorts Studio**에서 원본 영상 하나로 30~60초 클립을 여러 개 만들 수 있습니다. **균등 구간 제안**을 적용하거나 구간과 자막을 직접 지정한 다음, 개별 MP4나 ZIP으로 받습니다. AI 음성 인식과 영상 내용 기반 하이라이트는 후속 작업입니다.

관리자 **Shorts Studio**를 열면 **파일 업로드** 탭이 먼저 표시됩니다. 상단의 **영상 링크** 또는 **프롬프트 생성** 탭에서 작업을 바꿀 수 있습니다. 링크 화면에서 허용된 직접 영상 주소를 가져오면 30초 클립 후보를 추천합니다. YouTube·네이버 TV 페이지는 출처로 표시됩니다. [직접 링크와 로컬 호스트 설정](docs/ENVIRONMENT.md#shorts-studio-영상-링크-및-프롬프트)

## 운영 배포와 업데이트

PHASE 7에서 운영용 HTTPS와 백업·복구 구성을 준비했습니다. 실제 운영 전에는 VPS, 도메인, 외부 백업 비용을 확인하고 승인받습니다. 월 3만 원은 목표 예산입니다. [비용 계획](docs/COST.md)

운영 서버가 준비된 후에는 GitHub 검사를 통과한 커밋을 릴리스로 선택합니다. 영상 대기·생성 작업을 완료시키고 DB 변경이 있으면 백업을 확인한 뒤 새 이미지로 업데이트합니다.

```bash
./scripts/release.sh build /etc/moment-studio/production.env
./scripts/release.sh deploy /etc/moment-studio/production.env
./scripts/release.sh status /etc/moment-studio/production.env
```

운영 설정에 `MOMENT_RELEASE`로 빌드할 커밋의 전체 SHA를 지정합니다. 배포 후 공개 주소의 `/healthz`, 로그인, 영상 다운로드를 확인하세요. 관리자 화면에서 공지, 신규 가입 허용, 영상 점검 모드를 바꾸면 저장 즉시 적용됩니다. [운영 배포 절차](docs/DEPLOYMENT.md) · [백업·복구](docs/RECOVERY.md)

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
