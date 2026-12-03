# 테스트

## 실행

- `./scripts/test.sh`는 Maven Wrapper 검증, PostgreSQL Testcontainers, 프런트엔드 lint·타입 검사·빌드를 수행한다.
- `./scripts/test-browser.sh`는 실행 중인 Nginx 또는 Vite를 대상으로 실제 브라우저 흐름을 수행한다. 기본 주소는 `http://127.0.0.1:3000`이며 `MOMENT_BROWSER_URL`로 변경할 수 있다.
- 브라우저 기본 실행기는 Playwright Chromium이다. 시스템 실행기는 `MOMENT_BROWSER_EXECUTABLE`로 지정한다.
- 초기 관리자 계정은 `.env.local`을 사용한다. 초기 비밀번호가 이미 바뀐 테스트 환경에서는 `MOMENT_BROWSER_ADMIN_LOGIN`, `MOMENT_BROWSER_ADMIN_PASSWORD`로 현재 테스트 값을 전달한다. 최초 변경에 쓰는 값은 `MOMENT_BROWSER_ADMIN_NEW_PASSWORD`로 지정하거나 실행 스크립트에서 임의 생성한다.
- Gitleaks 검사는 `docker run --rm --network none -v "$PWD:/repo:ro" ghcr.io/gitleaks/gitleaks:v8.30.0 git /repo --redact --log-opts=--all`을 사용한다.

## PHASE 1 결과

클라우드 개발 인스턴스에서 PostgreSQL HTTP 통합 테스트 11개와 Chromium 브라우저 테스트 2개가 통과했다. Maven 빌드, ESLint, TypeScript/Vite 빌드, Compose의 3개 서비스 상태 검사와 FFmpeg/FFprobe 실행도 확인했다. npm audit에서 취약점이 보고되지 않았고 Gitleaks에서 Secret을 발견하지 않았다.

## 시나리오

| 검증 | 시나리오 |
| --- | --- |
| PostgreSQL/Flyway 및 HTTP | 마이그레이션 적용, 가입 기본 상태·역할, 중복 아이디·이메일 확인, 약관 동의 이력, 관리자 권한 주입 거절 |
| 상태 관리 | 승인 후 로그인, 사유 필수 반려와 정지, 재개, 승인 변경 이력, 관리자 필터 및 마지막 활성 관리자 보호 |
| 인증 및 권한 | JWT 서명·만료·대상·발행자 확인, 관리자 경로·숏폼 경로 접근 차단, 재로그인 강제, CSRF 및 CORS |
| 세션 | 토큰 회전, 동시 갱신 직렬화, 이전 토큰 재사용 탐지, 로그아웃·비밀번호·역할·상태 변경 시 즉시 세션 폐기 |
| 최초 관리자 | 변경 전 관리자 접근 제한, 비밀번호 변경, 초기화 재실행 시 변경된 비밀번호 유지 |
| Chromium | 가입, 승인 대기, 초기 관리자 비밀번호 변경, 승인, 일반 회원 로그인, 새로고침 갱신, 정지, 로그아웃 |
| 390px 화면 | 비밀번호 표시와 테마 전환, 가입 화면 폭 |
| Compose | Nginx와 API 상태, PostgreSQL 연결, FFmpeg/FFprobe 바이너리 |

실기기 iPhone Safari, 영상 렌더링, 운영 HTTPS 및 GitHub Actions 호스팅 실행은 현재 검증 범위에 포함되지 않았다.

## PHASE 2 결과

클라우드 개발 인스턴스에서 백엔드 HTTP 통합 테스트 15개와 Chromium 테스트 3개가 통과했다. 일반 회원 50장 허용과 51번째 차단, 관리자 51장 등록, 동시 업로드 제한, 프로젝트 소유권, 길이·생성 횟수 및 세션 폐기를 확인했다. JPG·PNG 브라우저 업로드와 206 미리보기 응답, MP4 다운로드를 Compose에서 확인했다. FFprobe가 실제 결과물의 H.264, 720×1280, 100프레임, 4초를 확인했다.

관리자 화면에서 기본 사진 수를 수정하고 원래 값으로 복원하는 과정도 별도 테스트 Compose에서 확인했다.

## PHASE 3 결과

클라우드에서 PostgreSQL 통합 테스트 18개와 Compose 기반 Chromium 테스트 4개가 통과했다. HEIC·MP4·MOV 등록, 타인 원본 차단, 버전 충돌, 저장 후 편집 내용 복원, 렌더 접수 뒤의 수정 격리, 자막·음악 및 기존 사진 렌더를 검증했다. FFprobe가 혼합 결과물의 1080×1920 H.264 99프레임과 AAC, 약 3.3초 길이를 확인했다. 출력 프레임의 자막 픽셀과 원음이 없는 장면의 배경음도 확인했다. 60초 기본 한도의 일반 회원은 61초 요청을 접수할 수 없었고, 관리자는 61초 MP4를 생성했다.

## PHASE 4 첫 검증

PostgreSQL 통합 테스트 20개가 통과했다. 가입·변경에서 7자를 거절하고 8자를 허용하는지 확인했다. AI 제안 검증에서 유효한 편집 계획, 타인 원본, 영상 길이 초과, 필수 필드 누락과 허용되지 않은 필드를 검증했다. 검증 요청 뒤 편집본과 작업은 생성되지 않았다.

Compose의 API와 연결된 Vite 개발 서버에서 가입 화면의 React 소스 변경이 Chromium에 반영되는 것도 확인했다.

## PHASE 5 관리자 Shorts Studio

서버 통합 테스트에서 관리 권한과 프로젝트 소유권, 원본 길이 검증, 62초 원본으로 만든 세로 MP4 두 개의 해상도·길이, 개별 MP4 및 ZIP의 세션 권한을 확인한다. Chromium에서는 파일 업로드, 구간 제안과 수정, 미리보기, ZIP 다운로드 및 저장된 설정 불러오기를 확인한다.

## PHASE 6 관리자 운영

통합 테스트에서 작업 검색·취소·재시도 권한, 타인 영상 파일 접근 차단, 탈퇴 세션 폐기와 프로젝트 파일 정리 지정, 서비스 점검 및 신규 파일 보관 시간 변경을 확인한다. Chromium에서는 작업 목록 필터, 공지 저장·표시, 감사 기록 조회를 확인한다.

## PHASE 7 운영 구성 리허설

`./scripts/test-production.sh`는 내부 CA를 신뢰한 HTTPS로 관리자 로그인 및 Secure 쿠키, HTTP 리다이렉트와 Actuator 접근 차단을 검증한다. 합성 사진으로 MP4를 생성하고 컨테이너 교체 전후의 다운로드를 비교한다. DB와 원본·완성 파일을 백업한 뒤 새 Compose 프로젝트에 복구하고 로그인, 원본 목록 및 완성 파일의 바이트 일치를 확인한다. 운영 도메인과 iPhone Safari 테스트는 실제 배포 승인 이후 진행한다.
