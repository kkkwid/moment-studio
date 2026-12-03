# REST API

기본 경로는 `/api/v1`이다. Bearer가 필요한 요청에는 `Authorization: Bearer <access-token>`을 보낸다. 인증 POST는 `GET /auth/csrf`로 받은 토큰을 `X-CSRF-TOKEN` 헤더에 넣고 동일 출처 쿠키를 함께 보낸다. 시각은 ISO 8601 UTC 형식이다.

## PHASE 1

| 메서드 | 경로 | 접근 | 요청과 성공 응답 |
| --- | --- | --- | --- |
| GET | /auth/csrf | 공개 | 200 `{csrfToken, termsVersion}` 및 HttpOnly CSRF 쿠키 |
| GET | /auth/availability | 공개 | `type=loginId\|email&value=…` → 200 `{available}` |
| POST | /auth/signup | 공개, CSRF | `{loginId,password,passwordConfirmation,name,email,termsAccepted,privacyAccepted,termsVersion}` → 201 `{status,message}` |
| POST | /auth/login | 공개, CSRF | `{loginId,password}` → 200 `{accessToken,user}` 및 HttpOnly 갱신 쿠키 |
| POST | /auth/refresh | 갱신 쿠키, CSRF | 200 `{accessToken,user}` 및 교체 갱신 쿠키 |
| POST | /auth/logout | CSRF | 세션 및 쿠키 폐기 → 204 |
| GET | /auth/me | Bearer | 200 회원 객체 |
| GET | /users/me | ROLE_USER | 200 회원 객체 |
| PATCH | /users/me/password | Bearer | `{currentPassword,newPassword,passwordConfirmation}` → 204 및 모든 기존 세션 폐기 |
| GET | /admin/dashboard | ROLE_ADMIN | 200 `{total,pending,approved,suspended}` |
| GET | /admin/users | ROLE_ADMIN | 선택 조건 `search,status,role,from,through,page,size` → 200 `{items,total,page,totalPages}` |
| GET | /admin/users/{id} | ROLE_ADMIN | 200 회원 객체 |
| PATCH | /admin/users/{id}/status | ROLE_ADMIN | `{status,reason?}` → 200 회원 객체. 반려와 정지에 사유 필수 |
| PUT | /admin/users/{id}/roles | ROLE_ADMIN | `{roles}` → 200 회원 객체. ROLE_USER 필수 |
| GET | /admin/users/{id}/approval-logs | ROLE_ADMIN | 200 최근 변경 내역 배열. 항목은 `id,adminId,previousStatus,newStatus,reason,createdAt` |

회원 객체 필드는 `id,loginId,name,email,status,roles,passwordChangeRequired,createdAt,approvedAt,lastLoginAt`이다. 페이지는 0부터 시작하며 기본 크기는 20, 최댓값은 100이다. 날짜 조건은 `YYYY-MM-DD`이며 종료 날짜를 포함한다.

실패는 일반적으로 `{code,message}`로 응답한다. 400은 유효성 오류, 401은 자격 증명 또는 세션 오류, 403은 승인 상태·역할·CSRF 오류, 404는 대상 없음, 409는 중복 또는 유효하지 않은 상태 변경, 429는 속도 제한이다. 실패한 갱신은 401과 갱신 쿠키 삭제를 반환한다. 계정 상태 안내는 올바른 비밀번호를 확인한 경우에만 제공한다.

`GET /actuator/health`는 서비스 내부 상태 확인에 쓰이며 Nginx는 `/healthz`로 요약 상태를 제공한다.

## 후속 API

프로젝트·미디어·편집 계획·렌더·결과·관리 작업·이용량·설정·감사 로그·숏폼의 전체 경로와 동작은 [요구사항 §27](REQUIREMENTS.md#27-rest-api)을 따른다. 동작이 확정된 경로부터 응답 스키마와 권한 검증을 이 문서에 추가한다.
