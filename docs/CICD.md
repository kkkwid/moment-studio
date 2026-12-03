# CI/CD

[PHASE 1 CI](../.github/workflows/ci.yml)는 PR, main push, 수동 실행에서 동작하도록 구성했다. Gitleaks Git 이력 검사, JVM 통합 테스트, React lint·빌드·의존성 감사, Docker 이미지 빌드, Compose 기동 및 브라우저 검증을 수행한다. GitHub Actions에는 저장소 읽기 권한만 부여한다.

CI는 매번 임시 계정과 테스트 DB를 사용한다. PHASE 2는 FFmpeg 통합 및 일반 회원 51번째 사진 차단과 관리자 등록을 검증한다. PHASE 5 이후 숏폼 검사, PHASE 6–7에서 백엔드 의존성과 컨테이너 취약점 스캔 및 운영 배포 절차를 추가한다.

운영 배포는 승인, 백업과 복구 검증, 마이그레이션 검토, 승인된 이미지 배포 및 상태 점검을 요구한다. PHASE 1에는 자동 운영 배포 경로가 없다.
