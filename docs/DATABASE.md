# 데이터 모델

## PHASE 1 마이그레이션

```mermaid
erDiagram
    TB_USER ||--o{ TB_USER_ROLE : 보유
    TB_ROLE ||--o{ TB_USER_ROLE : 매핑
    TB_USER ||--o{ TB_AUTH_SESSION : 생성
    TB_AUTH_SESSION ||--o{ TB_REFRESH_TOKEN : 회전
    TB_USER ||--o{ TB_TERMS_AGREEMENT : 동의
    TB_USER ||--o{ TB_USER_APPROVAL_LOG : 상태변경
    TB_USER o|--o{ TB_LOGIN_LOG : 로그인
    TB_USER ||--o{ TB_AUDIT_LOG : 권한변경
```

- 회원 및 세션은 UUID를 기본키로 사용한다. 회원 아이디와 이메일은 소문자로 정규화하며 UNIQUE 제약으로 중복을 방지한다.
- `tb_role`은 ROLE_USER 및 ROLE_ADMIN을 보유한다. 관리자는 두 역할 모두를 가진다.
- `tb_refresh_token`은 SHA-256 해시와 사용 시각을 저장한다. 한 세션에 사용 가능한 토큰 한 개를 부분 UNIQUE 인덱스로 강제한다. 만료 이전의 사용된 해시는 재사용 탐지에 쓰인다.
- `tb_user_approval_log`는 처리자, 이전·이후 상태, 사유 및 시점을 저장한다. `tb_login_log`는 회원 번호와 결과를, `tb_audit_log`는 관리자 역할 부여·회수 이력을 저장한다.
- 상태·역할·비밀번호·갱신·로그아웃 쓰기는 트랜잭션에서 회원 행을 잠근다. 관리자 상태·역할 변경과 초기화는 DB 전역 advisory lock을 먼저 확보한다.
- 시각은 PostgreSQL timestamptz로 저장한다. 목록 조회의 가입일 및 화면 표시는 Asia/Seoul 기준이다.
- Hibernate는 스키마를 검증한다. 변경은 [Flyway V1](../backend/src/main/resources/db/migration/V1__accounts_and_sessions.sql)에 이어 별도의 마이그레이션으로 적용한다.

## 후속 관계 설계

```mermaid
erDiagram
    TB_USER ||--o{ TB_PROJECT : 소유
    TB_PROJECT ||--o{ TB_MEDIA : 원본
    TB_PROJECT ||--o{ TB_EDIT_PLAN : 편집계획
    TB_EDIT_PLAN ||--o{ TB_RENDER_JOB : 렌더링
    TB_RENDER_JOB ||--o{ TB_OUTPUT_VIDEO : 결과
    TB_USER ||--o| TB_USER_QUOTA : 개별정책
    TB_USAGE_POLICY ||--o{ TB_USER_QUOTA : 기본정책
    TB_USER ||--o{ TB_USAGE_HISTORY : 이용기록
    TB_USER ||--o{ TB_API_USAGE : 비용
    TB_USER ||--o{ TB_SHORT_SOURCE : 소유
    TB_SHORT_SOURCE ||--o{ TB_SHORT_PROJECT : 프로젝트
    TB_SHORT_SOURCE ||--o{ TB_SHORT_TRANSCRIPT : 음성인식버전
    TB_SHORT_TRANSCRIPT ||--o{ TB_SHORT_TRANSCRIPT_SEGMENT : 분절
    TB_SHORT_PROJECT ||--o{ TB_SHORT_JOB : 생성작업
    TB_SHORT_PROJECT ||--o{ TB_SHORT_CANDIDATE : 하이라이트
    TB_SHORT_CANDIDATE ||--o{ TB_SHORT_CLIP : 영상
    TB_SHORT_CLIP ||--o{ TB_SHORT_CAPTION : 자막
    TB_SHORT_CLIP ||--o{ TB_SHORT_OUTPUT : 결과
```

`tb_music`은 승인된 음악 메타데이터를, `tb_app_setting`은 서비스 공통 설정을 담당한다. 프로젝트 및 미디어는 소유자와 연결한다. 중복 요청을 막는 작업 키와 쿼터 차감은 생성 요청과 동일한 트랜잭션에서 적용할 계획이다.
