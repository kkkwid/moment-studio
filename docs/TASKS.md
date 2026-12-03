# 개발 현황

## PHASE 1 — 초기화 및 인증

- [x] GitHub main 및 기존 파일을 확인하고 전체 요구사항과 설계를 문서화했다.
- [x] Java 21/Spring Boot, Maven Wrapper, PostgreSQL/Flyway, React/Vite, Nginx/Compose를 구성했다.
- [x] 회원가입, 중복 확인, 약관 동의, 승인 상태별 로그인, 최초 관리자 생성 및 비밀번호 변경을 구현했다.
- [x] 관리자 회원 조회·검색, 승인·반려·정지·재개, 역할 변경 및 처리 이력을 구현했다.
- [x] JWT, 갱신 토큰 회전과 재사용 탐지, 세션 폐기, 역할 제어, CSRF, CORS 및 속도 제한을 적용했다.
- [x] PostgreSQL 통합 테스트와 Chromium 브라우저 테스트로 승인 및 세션 흐름을 확인했다.
- [x] Gitleaks와 CI 정의, 로컬 실행·중지·테스트 스크립트를 추가했다.

실행 및 확인은 [README](../README.md), 테스트 범위는 [테스트 문서](TEST.md)를 참조한다. 백엔드 및 프런트엔드 빌드, Docker 이미지 및 Compose, 인증과 승인을 클라우드 개발 인스턴스에서 검증했다. GitHub Actions에서 빌드와 브라우저 테스트까지 통과했다. 실제 iPhone Safari 확인은 대기 중이다.

## PHASE 2 — 이용 정책 및 기본 영상 생성

- [x] 프로젝트 소유권과 회원별·기본 이용 정책
- [x] 사진 업로드와 보관, 디스크 및 동시 요청 한도
- [x] 비동기 MP4 생성과 소유자 미리보기·다운로드
- [x] React 작업 흐름과 Compose 검증

사진 두 장으로 세로 H.264 MP4를 생성하고 FFprobe로 4초·100프레임을 확인했다. Chromium에서 업로드·미리보기·다운로드를 검증했다. HEIC와 동영상 원본, 여러 클립 편집, AI는 후속 단계다.

## 후속 단계

- [ ] PHASE 3 — 상세 편집과 재생성
- [ ] PHASE 4 — 일반 영상 AI 편집
- [ ] PHASE 5 — 관리자 AI Shorts Studio
- [ ] PHASE 6 — 회원 운영 기능, 서비스 설정, 감사 및 안정화
- [ ] PHASE 7 — 비용·성능 확인, 백업 및 보안 검증 후 운영 배포 승인
- [ ] PHASE 8 — 확장
