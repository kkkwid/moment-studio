# 시스템 아키텍처

```mermaid
flowchart LR
  U[모바일 Safari 및 PC 브라우저] --> G[React 및 Nginx]
  G -->|동일 출처 /api/v1| B[Spring Boot 모듈형 단일 서비스]
  B --> P[(PostgreSQL 및 Flyway)]
  B -. PHASE 2 이후 .-> W[DB 기반 작업 큐 및 FFmpeg]
  W --> S[(영구 파일 저장소)]
  B -. PHASE 4 이후 .-> A[OpenAI]
```

## PHASE 1 작업 순서

1. Java 21, Spring Boot 3.5, Maven Wrapper, PostgreSQL 17, Flyway로 계정 스키마를 구성한다. JPA로 회원과 권한을 읽고 PostgreSQL 잠금으로 인증 상태 변경을 직렬화한다.
2. Spring Security에서 서명·발행자·대상·만료를 확인하고 DB에서 현재 역할, 승인 상태 및 세션을 확인한다. 갱신 토큰은 HttpOnly 쿠키 및 DB 해시로 관리한다.
3. React, Vite, Tailwind CSS, React Router, Axios, TanStack Query와 Lucide로 로그인, 가입, 승인 대기, 계정 관리, 관리자 회원 관리를 연결한다.
4. Compose로 Nginx, API, PostgreSQL을 구성한다. Testcontainers와 HTTP 통합 테스트에서 실제 승인과 세션 폐기를 검증한다.

## 후속 단계

PHASE 2에서는 프로젝트 소유권과 이용 정책, 저장소 및 기본 렌더링을 추가한다. PHASE 3은 상세 편집을, PHASE 4는 OpenAI 기반 편집 계획을 추가한다. PHASE 5는 관리자 숏폼을 별도 도메인으로 구축하되 파일·작업·렌더링 서비스를 공유한다. PHASE 6–7에서 운영 안정화, 비용 검증, 보안 검토 및 승인 후 배포를 진행한다.

초기 서비스는 단일 서버와 전체 동시 렌더 1개를 기준으로 성능을 계측한다. 영상 처리 워커는 외부 API 요청이나 대용량 콘텐츠 처리 중 DB 잠금을 유지하지 않는다.
