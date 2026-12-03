# 변경 이력

## 0.1.0 — 2026-12-03

- Java 21, Spring Boot, PostgreSQL/Flyway, React/Vite 및 Nginx 기반의 초기 개발 환경을 구성했다.
- 회원가입, 중복 확인, 승인 상태별 로그인, 최초 관리자 비밀번호 변경, 상태·역할 변경 및 승인 이력을 추가했다.
- JWT, 해시 기반 갱신 토큰, 회전·재사용 탐지, CSRF, CORS 및 속도 제한을 적용했다.
- Compose 실행 도구, PostgreSQL Testcontainers, Playwright, Gitleaks CI와 단계별 문서를 추가했다.

## PHASE 2 — 프로젝트와 이용 한도

- 프로젝트 생성·조회·이름 변경·삭제와 소유권 검사, 일반 회원 기본 한도, 회원별 설정 및 관리자 정책 면제를 추가했다.
- JPG·PNG 스트리밍 업로드, 중복 탐지, 동시 요청의 누적 한도 검사, 삭제·만료 파일 정리를 추가했다.
- PostgreSQL 대기열과 FFmpeg 렌더, MP4 미리보기·다운로드, 생성 횟수와 파일 저장 한도를 추가했다.
