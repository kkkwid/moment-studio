# 운영 배포

PHASE 7은 단일 Linux 서버에서 Docker Compose로 운영하는 구성을 준비한다. Nginx가 React 정적 파일을 제공하고 Caddy가 HTTPS 인증서 발급·갱신과 API 연결을 담당한다. 공개 포트는 TCP 80·443이며 PostgreSQL과 백엔드는 Compose 네트워크에서만 연결한다.

## 최초 배포 준비

1. Docker Engine, Compose v2.24.4 이상, Git, OpenSSL 및 flock이 있는 서버를 준비한다. DNS에서 서비스 도메인을 서버에 연결하고 TCP 80·443을 허용한다.
2. [운영 설정 예제](../deploy/production.env.example)를 저장소 밖의 권한이 제한된 디렉터리에 `production.env`로 복사한다. 도메인과 DB 비밀번호, Base64 32바이트 이상의 JWT 키를 설정한다. 최초 실행은 관리자 초기화를 켜고, 첫 비밀번호 변경 이후 초기화를 끄고 초기 비밀번호를 제거한 설정으로 다시 배포한다.
3. 검사가 통과한 커밋으로 체크아웃하고 `MOMENT_RELEASE`에 해당 커밋의 전체 SHA를 기록한다. 아래 명령은 저장소 루트에서 실행한다.

```sh
./scripts/release.sh build /etc/moment-studio/production.env
./scripts/release.sh deploy /etc/moment-studio/production.env
./scripts/release.sh status /etc/moment-studio/production.env
```

운영 구성은 전용 Compose 프로젝트 `moment-studio-production`을 사용한다. 같은 서버에 설치된 개발 구성과 별도의 볼륨을 사용한다. 지정된 릴리스의 이미지가 미리 빌드되어 있어야 배포할 수 있다.

## 코드 수정 후 배포

- 머지된 커밋을 체크아웃하고 해당 SHA로 앱 이미지를 먼저 빌드한다. [백업·복구 절차](RECOVERY.md)에 따라 DB 변경을 검토하고 필요하면 현재 버전을 백업한다.
- 관리자에서 영상 점검 모드를 켜고 대기·생성 중인 작업이 끝나면 `deploy`를 실행한다. 새 컨테이너가 시작되는 동안 서비스가 잠시 중단될 수 있다.
- 서비스 주소의 `/healthz`, 로그인, 영상 다운로드를 확인한 다음 점검 모드를 해제한다. Compose 내부 상태 점검은 인증서 발급을 기다리지 않으므로 도메인의 HTTPS도 직접 확인한다.
- 되돌릴 때는 이전 릴리스 커밋과 이미지 태그를 사용한다. Flyway가 적용한 변경과 이전 코드의 호환성을 먼저 확인한다. 인증서 저장소와 DB 및 영상 볼륨은 기존 것을 사용한다.

## 서버 선택과 실제 전환

처음에는 2–4 vCPU, RAM 4 GB 이상, SSD, 동시 렌더 1개를 후보로 비교한다. 서버, 도메인, 외부 백업, 송신 트래픽과 세금을 월 30,000원 목표에 함께 반영한다. 실제 요금과 운영 도메인이 정해지면 승인을 받은 뒤 개통하고 공인 인증서, iPhone Safari, PC 브라우저에서 확인한다. [비용 계획](COST.md)
