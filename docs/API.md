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

## PHASE 2

| 메서드 | 경로 | 성공 응답 |
| --- | --- | --- |
| GET | /projects?page=0 | 200 `{items,hasMore}`, 20개 단위 |
| POST | /projects | `{title}` → 201 프로젝트 |
| GET / PATCH | /projects/{id} | 200 프로젝트. PATCH 요청은 `{title}` |
| DELETE | /projects/{id} | 204. 작업 중에는 409 |
| GET | /projects/{id}/media?page=0 | 200 `{items,hasMore,usage:{count,bytes,videoCount}}`, 50장 단위 |
| POST | /projects/{id}/media?name=photo.jpg | `application/octet-stream` 본문 한 장 → 201 사진 |
| DELETE | /projects/{id}/media/{photoId} | 204 |
| GET | /projects/{id}/render-estimate | 기본 영상의 예상 길이 `{durationMs, capped}`. 원본이 없으면 0을 반환한다. |
| POST | /projects/{id}/render | `{aspect}` → 202 작업 객체. 원본을 기준으로 길이를 자동 산정한다. |
| GET | /projects/{id}/jobs | 200 최근 30개 작업 |
| GET | /jobs/{id} | 200 작업 객체 |
| POST | /jobs/{id}/cancel | 204 대기 취소 |
| POST | /jobs/{id}/retry | 202 실패·취소 작업의 설정으로 재요청 |
| POST | /videos/{id}/ticket | 204 및 경로 제한 HttpOnly 쿠키 |
| GET | /videos/{id}/preview | 200 또는 206 MP4, HTTP Range 지원 |
| GET | /videos/{id}/download | MP4 본문과 attachment 헤더 |
| DELETE | /videos/{id} | 204 |
| GET | /users/me/media-moderation | 200 `{enabled}`. 원본 업로드의 검사 전송 동의 요구 여부. |
| GET | /users/me/policy | 200 `{administratorExemption,limits}` |
| GET | /users/me/usage | 200 `{storageBytes,dailyRenders,monthlyRenders}` |
| GET / PUT | /admin/policies/video | 200 기본 한도 객체, ROLE_ADMIN |
| GET / PUT | /admin/users/{id}/quota | 200 회원별 한도 객체, ROLE_ADMIN |

프로젝트 필드는 `id,title,createdAt,updatedAt`이다. 사진은 `id,label,bytes,format,expiresAt`이며, 작업은 `id,projectId,status,seconds,aspect,createdAt,startedAt,finishedAt,errorCode,processedPhotos,totalPhotos,expiresAt`이다. 완료 MP4와 작업은 같은 ID를 사용한다. 비율은 `LANDSCAPE`, `PORTRAIT`, `SQUARE`를 지원한다.

한도 필드는 `maxFiles,maxUploadBytes,maxDurationSeconds,dailyRenders,monthlyRenders,maxStorageBytes`이다. 회원별 설정의 `null`은 기본 정책 상속을 뜻한다. 관리자 본인의 정책 조회에서는 `administratorExemption=true`와 `limits=null`을 반환한다. 미리보기와 다운로드는 소유자 Bearer 토큰 또는 해당 파일용 쿠키를 사용한다. 다른 회원의 프로젝트·작업·영상은 404를 반환한다. 업로드도 Bearer 필수다. 한도 초과는 422, 파일 크기는 413, 파일 형식은 415, 업로드/렌더 슬롯 포화는 429, 저장 공간 확보 실패는 507이다.

검사 기능이 켜져 있으면 일반 미디어와 Shorts 원본 업로드는 쿼리에 `moderationConsent=true`를 전송해야 한다. 미동의 또는 콘텐츠 차단은 422, 검사 키 누락·프레임 추출 실패·검사 API 장애는 503이다. 두 경우 모두 업로드는 프로젝트에 등록되지 않는다.

## PHASE 3 편집

- `GET /projects/{id}/edit-plan`은 편집본 `{revision,plan,sources,template}`을 조회한다. 편집본이 없으면 revision은 0이며 plan은 null이다.
- `PUT /projects/{id}/edit-plan`은 `{revision,plan,template?}`을 받는다. 출력과 스타일만 저장할 때 `plan.scenes`는 빈 배열이어도 된다. 저장 시 번호를 올린다. 다른 수정이 먼저 저장됐으면 409를 반환한다.
- `POST /projects/{id}/render-edit`는 저장된 `{revision}`을 받아 202 작업을 반환한다. 작업에 편집본을 복사해 이후 수정으로부터 분리한다. 실패 후 재요청에는 접수 당시의 설정을 적용한다.
- 편집본에는 `aspect,quality,fit,music,musicVolume,originalVolume,scenes`가 있다. 장면은 `sourceId,start,length,caption,tone,motion,transition`이며 start와 length의 단위는 0.1초다.
- 원본 목록은 `id,label,format,durationMs,audio`를 제공한다. 업로드 및 묶음 한도는 기존 사진과 동영상을 함께 집계한다. 작업 응답의 `durationMs`는 정밀한 출력 길이를, 기존 `seconds`는 올림한 초를 표시한다.

## PHASE 4 편집 제안 검증

`POST /projects/{id}/edit-plan/validate-suggestion`은 소유자가 보낸 AI 응답 JSON을 [편집 제안 스키마](../backend/src/main/resources/ai/edit-suggestion.schema.json)에 맞는 DTO와 현재 프로젝트 정책으로 검증한다. 응답은 200과 검증된 제안이며 DB 저장, 렌더 접수, 외부 API 요청 없이 동작한다. 원본 소유권, 장면 길이의 합, 회원별 최대 길이, 선택·제외 원본 및 그룹의 순서를 확인한다. 그룹의 장면 번호는 1부터 시작한다. 스키마 오류는 400, 본문이 896 KiB를 넘으면 413, 편집 내용이 프로젝트 조건과 일치하지 않으면 422를 반환한다.

제안의 `plan`은 기존 편집본과 같은 형식이다. 모든 원본을 포함하는 `INCLUDE_ALL`은 제외 배열이 비어 있어야 한다. `CURATED`에서는 사용하지 않은 원본의 ID와 각각의 이유를 포함한다.

- `POST /projects/{id}/edit-plan/suggest-ai`는 `{style,selection,aspect,quality,instruction,consent}`를 받는다. `consent: true`가 필요하다. 선택 필드 `includeFrames: true`를 보내면 `frameConsent: true`도 필요하다. 전송에는 원본 20개 이하의 식별 정보와 최대 8장의 축소 JPEG가 포함된다. 동영상 기본 프레임은 중간 시점이다. 20초 이상인 원본은 처리 시간 내에 여러 시점을 비교하고, 전체 8장 한도에서 원본당 최대 3장을 시간과 함께 전송한다.
- 응답은 `{origin,reason,suggestion,analyzedFrames}`다. AI 설정·예산·전송·검증 상태에 따라 템플릿으로 대체할 수 있다. 프레임 분석의 `CURATED` 모드는 자동 산정한 길이 안에서 원본을 선별해 더 짧은 제안을 반환할 수 있다. 제안은 장면 편집에서 확인한 뒤 적용하고 저장한다.

## PHASE 5 관리자 Shorts Studio

기본 경로는 `/api/v1/admin/shorts/projects`다. 로그인한 관리자 본인의 프로젝트와 클립에 접근할 수 있다.

| 메서드 및 하위 경로 | 동작 |
| --- | --- |
| GET / POST | 프로젝트 목록 또는 생성. 생성에는 `title`, `rightsConfirmed: true`가 필요하다. |
| GET / DELETE `/{id}` | 프로젝트·원본·클립 조회 또는 프로젝트 삭제 |
| POST `/{id}/source?name=...` | 5초~30분 MP4·MOV·MKV·WEBM 업로드. 본문은 `application/octet-stream`, 최대 256 MiB. |
| POST `/{id}/suggest` | 균등 구간 제안. `seconds`는 선택 항목이며 5~120초다. `count`를 생략하면 원본 길이에 따라 최대 5개를 제안한다. |
| POST `/{id}/highlights` | `{seconds?,count?}` → `{mode,cuts}`. 화면 차이를 이용한 `VISUAL` 또는 균등한 `EVEN` 제안. |
| POST `/{id}/clips` | `settings`의 `aspect`, `quality`, `fit`과 `cuts` 배열로 일괄 렌더링 요청. 각 구간의 `start`, `length`는 0.1초 단위 정수이며 빈 문자열을 포함한 `caption`이 필요하다. |
| GET `/{id}/clips/{clip}/edit` | 해당 클립의 컷 및 설정 조회 |
| POST `/{id}/clips/{clip}/retry` | 실패 또는 취소된 클립을 같은 설정으로 다시 요청 |
| POST `/{id}/archive-ticket` | 완료된 클립 ID의 `clips` 목록을 확인한 뒤 ZIP 다운로드용 세션 쿠키 발급 |
| GET `/{id}/archive/{first}?clips=...&clips=...` | 목록 첫 ID와 경로가 일치해야 한다. 티켓으로 세션과 소유권을 검사하고 ZIP 스트리밍. |

개별 클립은 기존 `/api/v1/videos/{id}/ticket`, `/preview`, `/download` 경로를 사용한다.

## PHASE 6 운영 기능

| 메서드 및 경로 | 동작 |
| --- | --- |
| GET `/admin/video-jobs` | 일반 영상과 숏폼 작업 조회. `status`, `kind`, `owner`, `page`로 검색한다. |
| POST `/admin/video-jobs/{id}/cancel` | 대기 중 또는 생성 중인 작업을 취소한다. |
| POST `/admin/video-jobs/{id}/retry` | 실패 또는 취소 작업을 소유자의 현재 정책으로 다시 요청한다. |
| GET `/admin/video-overview` | 완료·실패·대기·진행 작업과 원본·출력·정리 대상의 저장 공간을 조회한다. |
| GET `/admin/audit` | 회원 상태, 권한, 영상 작업과 서비스 설정의 기록을 조회한다. `page`, `user`로 검색한다. |
| GET / PUT `/admin/service-settings` | 가입 허용, 영상 요청 점검 모드, 새 파일 보관 시간, 월 AI 예산 설정값 및 공개 공지를 조회하거나 변경한다. 보관 시간을 비우면 환경 기본값을 사용한다. |
| GET `/service-status` | 가입 허용, 영상 요청 점검 상태와 공개 공지를 반환한다. |
| POST `/users/me/withdraw` | `currentPassword` 확인 후 모든 세션을 폐기하고, 프로젝트 파일을 자동 정리 대상으로 지정한다. 활성 관리자가 한 명이면 해당 계정은 탈퇴할 수 없다. |

영상 작업 관리 API는 작업 상태와 소유자 식별자를 반환한다. 영상 파일은 기존 소유권과 세션 규칙을 적용한다.

## PHASE 4 템플릿 편집 제안

`POST /api/v1/projects/{id}/edit-plan/suggest-template`에 `style`(TRAVEL, HIGHLIGHTS 또는 MONO), `selection`(INCLUDE_ALL 또는 CURATED), `aspect`, `quality`를 보낸다. 응답은 편집 제안 검증 API와 같은 DTO를 사용한다. 현재 계정의 길이 한도와 원본 재생 범위를 적용하며 저장 및 렌더링은 기존 편집 API를 사용한다.

`POST /api/v1/projects/{id}/edit-plan/suggest-ai`는 위 요청에 `instruction`(최대 500자) 및 `consent: true`를 추가한다. 응답은 `origin`, `reason`, `suggestion`을 포함한다. 응답의 `origin`은 OPENAI 또는 TEMPLATE이다.

`GET /admin/media-reviews?page=0`은 관리자에게 차단 기록을 반환한다. `POST /admin/media-reviews/{id}/decision`은 `{approve,reason}`으로 재검토를 마친다. 재등록 승인은 회원·프로젝트·파일 해시가 일치하는 요청에 7일 내 한 번 적용되며, 차단 원본은 보관하지 않는다.

관리자 Shorts Studio의 프로젝트 생성은 선택 필드 `workflow`에 `UPLOAD` 또는 `LINK`를 받는다. 목록은 같은 값으로 필터링할 수 있고 상세에 작업 유형을 반환한다.

관리자 Shorts Studio의 `POST /admin/shorts/projects/{id}/link`는 `{url,rightsConfirmed,moderationConsent}`로 출처 링크 또는 허용된 직접 원본을 등록한다. `GET /admin/shorts/prompt-videos`는 설정 상태와 본인 작업을, `POST`는 `{prompt,aspect,consent,seconds?}`를 받아 202를 반환한다. `seconds`는 8·30·45·60 중 하나이며 기본값은 8이다. 작업에는 `seconds,totalScenes,completedScenes`가 포함되고 장면을 연결할 때 상태는 `ASSEMBLING`이다. 완료한 본인 작업은 `GET /admin/shorts/prompt-videos/{id}/download`로 내려받는다.

운영자가 YouTube 원본 저장소를 연결하면 링크 응답에 출처와 원본을 함께 반환한다. 프롬프트 영상 여러 개는 `POST /admin/shorts/prompt-videos/batch`에 `{video,count}`를 보내 최대 3개를 한 트랜잭션에서 예약한다. `video`는 기존 단일 영상 요청과 같은 구조다. 완료한 본인 영상은 `GET /admin/shorts/prompt-videos/archive?clips=…&clips=…`로 최대 3개를 ZIP으로 받는다.

Veo 생성 및 장면 재생성은 관리자 전용이다. 30초 저비용 생성은 `{seconds:30,mode:"LOW_COST",caption}`을 함께 보낸다. 자막은 최대 100자이며 자체 렌더러에서 사용한다. Veo 호출과 월 예산 예약은 각각 한 장면분이다.

`POST /admin/shorts/prompt-videos/{id}/scenes/{scene}/regenerate`에 `{prompt,consent,caption?}`을 보내면 한 장면을 교체하는 새 작업이 접수된다. 장면 번호는 1부터 시작한다. 완료 응답의 `replacementScene`과 `canRegenerate`는 재생성된 장면 번호와 재생성 가능 여부다. 저비용 영상의 새 자막은 다시 입력한다.
