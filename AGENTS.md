# Moment Studio 작업 지침

- 작업 전 [개발 현황](docs/TASKS.md), [요구사항](docs/REQUIREMENTS.md), [아키텍처](docs/ARCHITECTURE.md)를 읽는다.
- Java 21, Spring Boot 3, Maven Wrapper, PostgreSQL/Flyway 및 React/TypeScript/Vite를 사용한다. 단일 서비스에서 기능별 패키지를 사용한다.
- 컨트롤러는 DTO를 사용한다. 상태·권한·소유권 검사는 백엔드에서 강제한다. DB 변경은 Flyway 마이그레이션으로 관리한다.
- 회원가입은 ROLE_USER 및 PENDING으로 고정한다. 승인·역할·세션을 확인하고 관리자와 회원의 권한 및 이용 정책을 분리한다.
- 관리자 이용 정책 면제에도 물리적 한도, 개별 파일 보안, 서비스 예산과 타인 자료 접근 제한을 적용한다.
- 실제 개인정보, 사용자 자료, API 키, 토큰과 인증 정보를 Git 이력·로그·이미지·채팅 및 GitHub 이슈·PR·리뷰·첨부에 넣지 않는다. 푸시 전에 변경분을 검사하고 커밋에는 공개용 noreply 주소를 사용한다. 운영에는 HTTPS를 사용한다.
- 변경된 흐름을 실제 빌드·테스트하고 결과 및 진행 상태를 docs/TASKS.md와 docs/CHANGELOG.md에 남긴다.
- 독립적으로 검증할 수 있는 기능 단위가 끝날 때마다 한국어 메시지로 커밋하고 작업 브랜치로 푸시한다. 여러 기능의 변경을 작업 마지막까지 모아두지 않는다.
- 작업에 해당하는 GitHub 이슈를 찾아 연결하거나 완료 조건을 담은 이슈를 만든다. PR을 연 뒤 변경 내용을 검토하고 발견 사항, 검증 결과와 남은 제한을 GitHub 리뷰로 남긴다.
- main force push, 승인 없는 운영 배포·유료 리소스 생성·운영 데이터 삭제를 금지한다.
