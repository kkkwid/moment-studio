# 개발 환경과 설정

`scripts/init-local.sh`는 OpenSSL로 로컬 DB 비밀번호와 JWT 키, 초기 관리자 비밀번호를 생성한다. Compose는 `--env-file .env.local`을 사용한다. Spring Boot를 직접 실행할 때는 환경변수를 명시적으로 주입한다.

| 환경변수 | 기본값 및 사용 |
| --- | --- |
| SPRING_PROFILES_ACTIVE | Compose `local`. 테스트 `test`, 운영 `prod` |
| WEB_BIND_ADDRESS, WEB_PORT | `127.0.0.1`, `3000`. Nginx 게시 주소 |
| SERVER_ADDRESS, PORT | `0.0.0.0`, `8080`. 백엔드 직접 개발 시 루프백 바인딩 가능 |
| FORWARD_HEADERS_STRATEGY | 직접 실행 `none`. Compose는 헤더를 정규화하는 Nginx 뒤에서 `framework` |
| DB_NAME, DB_USERNAME | Compose `moment`. 데이터베이스 이름 및 접속 계정 |
| DB_URL, DB_PASSWORD | DB 접속 문자열과 필수 비밀번호. Compose는 DB_URL을 구성한다 |
| JWT_SECRET | 필수. Base64 인코딩한 32바이트 이상의 암호학적 난수 |
| JWT_ISSUER, JWT_AUDIENCE | `moment-studio`, `moment-studio-web` |
| JWT_ACCESS_EXPIRATION, JWT_REFRESH_EXPIRATION | `30m`, `7d`. 갱신 만료는 첫 로그인 시 확정 |
| ADMIN_BOOTSTRAP_ENABLED | 서버 기본 `false`. 로컬 초기화 스크립트는 최초 실행을 위해 활성화 |
| ADMIN_LOGIN_ID, ADMIN_EMAIL, ADMIN_PASSWORD | 관리자 최초 생성 시 필수. 운영 초기화 후 초기 비밀번호 제거 |
| COOKIE_SECURE, COOKIE_SAME_SITE | `Secure=true` 기본, HTTP 로컬 프로필은 `false`. 운영은 항상 `true`. SameSite 기본 `Strict` |
| CORS_ALLOWED_ORIGINS | 빈 값 기본. 개발에서 필요하면 정확한 Origin을 쉼표로 구분 |
| LOGIN_RATE_LIMIT, SIGNUP_RATE_LIMIT | IP당 분당 기본 20, 10. 단일 인스턴스에서 1–1000 설정 |
| API_PROXY_TARGET | Vite 개발 서버의 내부 API 주소. 기본 `http://127.0.0.1:8080` |

AI, 사용량 제한, 저장소, FFmpeg 제어용 환경변수는 사용 기능을 구현할 때 활성화한다. 브라우저에 전달되는 설정은 공개 정보로 취급한다. [전체 설정 계획](REQUIREMENTS.md#31-환경변수-및-secret-관리)

별도 Vite 개발을 할 때는 테스트용 PostgreSQL과 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`을 준비한다. 백엔드에 `SPRING_PROFILES_ACTIVE=local`, `SERVER_ADDRESS=127.0.0.1`, `CORS_ALLOWED_ORIGINS=http://localhost:3000,http://127.0.0.1:3000`을 주입하고 `cd backend && ./mvnw spring-boot:run`으로 실행한다. 프런트엔드는 `cd frontend && npm ci && npm run dev`로 실행한다.

## PHASE 2 영상 환경변수

| 환경변수 | 기본값 및 사용 |
| --- | --- |
| STORAGE_PATH | 백엔드 직접 실행 시 `storage`. Compose는 영구 볼륨 `/var/lib/moment` 사용 |
| STORAGE_RETENTION_HOURS | `24`. 사진과 완성 MP4의 보관 시간 |
| MIN_FREE_DISK_SPACE_MB | `512`. MiB 단위로 남겨야 할 디스크 여유 공간 |
| FFMPEG_PATH | 직접 실행 시 `ffmpeg`. Compose는 이미지의 FFmpeg 사용 |
| RENDER_TIMEOUT | `15m`. 사진 정규화와 인코딩 전체 시간 제한 |

직접 통합 테스트를 실행할 컴퓨터에는 libx264를 포함한 FFmpeg와 FFprobe가 필요하다. 일반 회원 기본 한도와 회원별 예외는 관리자 화면에서 수정하며 DB에 보관한다.

## PHASE 3 편집 환경변수

Docker 이미지는 `libheif-examples`, HEVC 디코더 플러그인 및 `fonts-noto-cjk`를 설치한다. 로컬 통합 테스트에도 `heif-convert`, FFmpeg/FFprobe(libx264 및 drawtext 지원), Noto Sans CJK가 필요하다. 직접 실행할 때는 `HEIF_CONVERT_PATH`, `FFPROBE_PATH`, `CAPTION_FONT_PATH`로 기본 경로를 재정의할 수 있다. 글꼴 기본값은 `/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc`이다.

## PHASE 7 운영 환경

`deploy/production.env.example`을 저장소 밖에 복사한 뒤 `scripts/release.sh`에 파일의 절대 경로를 전달한다. 운영 Compose는 `prod` 프로필, Secure 쿠키 및 동일 출처 API로 기동한다. `MOMENT_DOMAIN`은 인증서를 발급할 호스트명, `MOMENT_RELEASE`는 빌드한 커밋의 전체 SHA다. `MOMENT_TLS_ISSUER=internal` 및 루프백 포트는 격리된 테스트에서만 사용한다. [배포 안내](DEPLOYMENT.md)

## 개발 환경에서 OpenAI 편집 제안 사용

`OPENAI_API_KEY`는 백엔드에만 설정한다. `OPENAI_REQUEST_RESERVE_KRW`에 요청당 최악의 경우를 고려한 예약액을 양의 원 단위로 입력하고, 관리자 서비스 설정에서 월 AI 예산을 입력한다. 키, 예약액 또는 월 예산이 없으면 자동 편집 화면은 템플릿 결과를 제공한다.

텍스트 편집 요청과 파일의 종류·시간·식별 정보로 제안을 만든다. **사진과 동영상 대표 프레임 분석**을 선택하고 별도 전송에 동의하면 사진 또는 동영상 대표 프레임을 긴 변 384픽셀 이하의 JPEG로 전송한다. 최대 8개 원본을 목록에서 고르게 고른다. 20초 이상 영상에서는 여러 시점을 비교해 유사 장면과 완전히 어둡거나 밝은 화면을 줄이고, 원본당 최대 3장과 전체 8장 한도에서 전송한다. 프레임을 포함한 경우의 토큰 사용량도 고려해 예약액을 설정한다. 월 예산은 요청당 예약액을 누적해 적용하며, 실패한 요청도 비용이 발생할 수 있어 예약을 유지한다. 토큰 사용량은 공급자가 응답한 경우에 기록한다. 예약액과 토큰 수는 공급자의 실제 청구 금액과 다를 수 있다. [개발 현황](TASKS.md)


## 원본 업로드 콘텐츠 검사

`.env.local` 또는 운영 환경 파일에 `MEDIA_MODERATION_ENABLED=true`와 백엔드 전용 `OPENAI_MODERATION_API_KEY`를 설정한 뒤 Compose를 다시 실행한다. 개발 환경의 기본값은 `false`다. 키가 비어 있거나 검사 서비스에 연결할 수 없으면 활성화된 환경에서는 일반 프로젝트와 Shorts Studio의 새 원본 업로드가 중단된다.

동의를 받은 파일명과 축소 이미지(사진 1장, 동영상 최대 5장)를 OpenAI의 `omni-moderation-latest`로 검사한다. 성적 콘텐츠, 미성년자 성적 콘텐츠, 불법 행위 관련 또는 잔혹한 폭력으로 판정되면 원본을 등록하지 않는다. 화면 표본은 영상의 일부만 확인하며, 음성·자막 트랙·기존 파일은 검사 대상에서 빠진다. 판정 범위는 공급자가 각 입력 형태에 지원하는 분류를 따른다. [Moderation 안내](https://platform.openai.com/docs/guides/moderation)


## Shorts Studio 영상 링크 및 프롬프트

- YouTube 링크로 하이라이트를 만들려면 편집 권한이 있는 원본을 운영자가 관리하는 HTTPS 저장소에 둔다. 예를 들어 YouTube 영상 ID가 `abcd1234XYZ`라면 원본 파일을 `/originals/abcd1234XYZ.mp4` 경로로 제공한다. `.env.local` 또는 운영 환경 파일에 아래 설정을 적용하고 Compose를 다시 실행한다. 이후 관리자는 Shorts Studio의 **영상 링크** 탭에 YouTube 주소를 입력하면 된다.

  ```dotenv
  SHORTS_IMPORT_HOSTS=media.example.com
  SHORTS_YOUTUBE_ORIGINAL_TEMPLATE=https://media.example.com/originals/{videoId}.mp4
  ```

  실제 원본 저장소 호스트를 지정하고 기존 허용 호스트가 있다면 같은 줄에 쉼표로 추가한다. 원본 경로에는 `{videoId}`가 한 번 필요하다. 서버에 연결된 원본이 있어야 하며, 템플릿이 비어 있으면 YouTube 링크를 출처로 등록한다. 네이버 TV 링크도 출처로 등록한다.
- 로컬 Compose의 직접 영상 가져오기 기본 호스트는 `videos.pexels.com,cdn.pixabay.com,upload.wikimedia.org`다. `SHORTS_IMPORT_HOSTS`에 허용할 공개 HTTPS 원본 호스트를 쉼표로 구분해서 지정할 수 있다. 기존 `.env.local`의 값이 있으면 그대로 적용되며, 빈 값은 기능을 끈다. 운영 Compose는 관리자가 명시적으로 허용한 호스트를 사용한다. 와일드카드·리디렉션·사설 주소는 지원하지 않는다. 일반 Shorts 업로드와 같은 길이·용량·콘텐츠 검사 정책을 적용한다.
- 관리자 프롬프트 영상 생성에 `GEMINI_VIDEO_API_KEY`, `PROMPT_VIDEO_ENCRYPTION_KEY`, 양수의 `PROMPT_VIDEO_RESERVE_KRW`가 필요하다. 관리자 서비스 설정의 월 AI 예산을 사용하고, 사용 가능한 Google Veo 모델은 `GEMINI_VIDEO_MODEL`로 바꿀 수 있다. 기본은 8초 MP4 한 개다. 30·45·60초 요청은 각각 Veo 장면 4·6·8개를 만들고, 각 장면을 최대 7.5초로 잘라 FFmpeg로 연결한다. `PROMPT_VIDEO_RESERVE_KRW`는 장면당 예약액이며 시작할 때 모든 장면의 합계를 예약한다. 예약액은 Google 청구액과 별도로 서비스에서 차감한다. 30초 저비용 모드는 Veo 장면 한 개만 생성하고, 남은 시간은 해당 영상에서 뽑은 스틸 이미지와 사용자가 입력한 자막으로 구성한다. 자막은 Google에 보내지 않는다. 생성된 영상에 **장면 다시 생성**이 표시되면, 보관 기간 동안 지정한 장면 한 개를 새 프롬프트로 교체할 수 있다. 기존 완성본은 다운로드할 수 있으며, 새 영상은 나머지 원본 장면을 재사용한다. 이전 버전에서 원본 장면이 삭제된 영상은 재생성 버튼이 표시되지 않는다. 유료 제출 결과가 불확실한 장면은 자동으로 재제출하지 않는다.

## DB 텍스트 암호화

`public.moment_encrypt_text(평문, 키)`는 `bytea` 암호문을 반환하고 `public.moment_decrypt_text(암호문, 키)`는 같은 키로 복호화한다. 함수는 PostgreSQL `pgcrypto`의 AES-256 OpenPGP 대칭 암호화를 사용한다. 실행 권한은 기본적으로 마이그레이션을 적용한 DB 역할에만 있다. 별도 역할에는 업무상 필요한 함수 실행 권한만 부여한다.

서버에서 `openssl rand -hex 32` 등으로 키를 생성해 안전한 환경 변수 또는 비밀 저장소에 보관한다. SQL에는 실제 키를 직접 적지 말고 바인딩 파라미터로 전달한다. 프롬프트는 키가 설정된 경우에만 접수해 DB에 암호문으로 저장하며, 마지막 장면의 공급자 요청이 접수되거나 작업이 실패한 뒤에는 암호문을 제거한다. 진행 중 요청이 있다면 키를 교체하기 전에 작업을 마친다. 함수는 기존 테이블이나 원본 영상 파일을 일괄 암호화하지 않는다.
