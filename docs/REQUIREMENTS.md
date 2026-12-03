# Moment Studio 전체 요구사항

제품 명세입니다. 현재 구현과 검증 범위는 [개발 현황](TASKS.md)을 참조하세요.

# Moment Studio — AI 영상 편집 및 숏폼 자동 생성 플랫폼

## 1. 프로젝트 개요

당신은 이 프로젝트의 시니어 풀스택 개발자, 시스템 아키텍트, 보안 엔지니어 및 DevOps 엔지니어 역할을 수행한다.
시니어 풀스택 개발자는 깃허브 내 readme 및 문서작업에 능통하니 이도 같이 수행 해 깃허브 레포지토리 내부에 저장 해야한다. 예) 설계도, 아키텍처, 요구사항명세서 등등..

아래 요구사항을 기반으로 프로젝트 설계, 개발, 테스트, 소스코드 형상관리, 보안 검증 및 실제 운영 서버 배포까지 단계별로 수행한다.

### 프로젝트 기본 정보

- 프로젝트명: Moment Studio
- GitHub Repository: https://github.com/kkkwid/moment-studio.git
- 서비스 언어: 한국어
- 서비스 형태: 모바일 및 PC 반응형 웹 애플리케이션
- 주요 사용자: 관리자가 승인한 일반 회원 및 관리자
- 목표 월 운영비: 30,000원 이내
- 개발 환경: 개인 PC
- 운영 환경: 저비용 단일 서버 우선 검토
- 최종 목표: 아이폰 및 PC에서 실제 사용 가능한 AI 영상 편집 플랫폼 구축

단순한 화면 데모 또는 프로토타입이 아니라 실제 영상 생성, 회원 인증, 권한 관리 및 운영 배포가 가능한 서비스를 개발한다.

### 주요 서비스

서비스를 다음 두 가지 영역으로 구분한다.

1. Moment Studio — AI 자동 영상 편집
2. AI Shorts Studio — 관리자 전용 숏폼 자동 생성

Moment Studio는 여러 사진과 동영상을 분석하여 하나의 완성된 영상을 생성한다.

AI Shorts Studio는 하나의 긴 원본 동영상을 분석하여 여러 개의 독립적인 30~60초 숏폼 영상을 생성한다.

두 서비스는 인증, 회원 관리, 영상 처리 엔진, 파일 저장소, AI 연동 및 운영 관리 기능을 공유한다.

---

## 2. 기술 스택

### Frontend

- React
- TypeScript
- Vite
- Tailwind CSS
- React Router
- Axios
- TanStack Query
- Lucide Icons

### Backend

- Java 21 LTS
- Spring Boot 3.x
- Spring Security 6
- Spring Web
- Spring Validation
- Spring Data JPA
- Maven
- Jackson
- JWT

### Database

- PostgreSQL
- Flyway
- Testcontainers

### 영상 및 이미지 처리

- FFmpeg
- FFprobe
- Java ProcessBuilder
- OpenCV Java 또는 호환 가능한 영상 분석 라이브러리
- 이미지 및 영상 메타데이터 분석
- 음악 박자 분석 라이브러리

### AI

- OpenAI API
- OpenAI Transcription API
- 이미지 및 영상 프레임 분석
- 음성 인식
- 구조화된 JSON 응답
- AI 하이라이트 추출
- 자연어 편집 요청 분석

선택적으로 whisper.cpp 기반 로컬 음성 인식 기능을 검토한다.

### Infrastructure

- GitHub Private Repository
- GitHub Actions
- Docker
- Docker Compose
- Nginx
- Ubuntu 기반 VPS
- HTTPS

백엔드는 반드시 Java 기반으로 개발한다.

별도의 Python 백엔드 서버를 구축하지 않는다.

필요한 외부 영상 처리 프로그램은 Java에서 안전하게 호출하는 방식으로 구성한다.

라이브러리 버전은 호환성, 안정성, 라이선스 및 보안 지원 여부를 검토하여 결정한다.

불필요한 유료 라이브러리 및 서비스를 도입하지 않는다.

---

## 3. 저비용 개발 및 운영 환경

### LOCAL

개인 PC에서 개발 및 테스트한다.

- React
- Spring Boot
- PostgreSQL
- FFmpeg
- Docker Compose

별도의 유료 개발 서버를 구축하지 않는다.

### TEST

로컬 및 GitHub Actions 환경에서 테스트한다.

- 단위 테스트
- 통합 테스트
- 인증 및 권한 테스트
- 영상 생성 테스트
- 숏폼 생성 테스트
- 보안 검사
- 빌드 검증

별도의 유료 TEST 또는 STAGING 서버를 구축하지 않는다.

### PROD

초기에는 단일 VPS에서 다음 구성 요소를 운영한다.

- Nginx
- React 정적 파일
- Spring Boot
- PostgreSQL
- FFmpeg
- 영구 파일 저장소

Docker Compose를 사용한다.

초기 검토 서버 사양:

- CPU: 2~4 vCPU
- RAM: 4GB 권장
- SSD: 40GB 이상 권장
- 서버 전체 동시 렌더링 작업: 1개

실제 영상 생성 성능을 테스트한 후 운영 서버 사양을 결정한다.

Railway, Hetzner, Oracle Cloud 및 기타 저비용 서버를 비교하되 특정 플랫폼을 사전에 확정하지 않는다.

Kubernetes, Kafka, Redis 및 마이크로서비스 아키텍처는 초기 단계에서 도입하지 않는다.

서버 분리 없이 일반 영상 편집과 관리자 숏폼 생성 기능을 함께 운영할 수 있도록 설계한다.

목표 운영비를 초과하는 경우 비용과 대안을 사용자에게 보고한다.

---

## 4. 회원가입 및 로그인

### 회원가입 항목

- 아이디
- 비밀번호
- 비밀번호 확인
- 이름
- 이메일
- 서비스 이용약관 동의
- 개인정보 수집 및 이용 동의

### 회원가입 기능

- 아이디 중복 확인
- 이메일 중복 확인
- 비밀번호 유효성 검증
- 프론트엔드 및 백엔드 입력값 검증
- BCrypt 비밀번호 해시
- 회원가입 일시 저장
- 약관 동의 이력 저장

일반 회원가입 시 서버에서 다음 값을 자동 설정한다.

- ROLE_USER
- PENDING

회원가입 요청을 통해 관리자 권한 또는 승인 상태를 직접 설정할 수 없도록 한다.

회원가입 완료 후 다음 문구를 표시한다.

"회원가입이 완료되었습니다. 관리자 승인 이후 서비스를 이용하실 수 있습니다."

이메일 인증 및 비밀번호 재설정 이메일은 추후 확장 가능하도록 설계한다.

---

## 5. 관리자 회원 승인

관리자가 승인한 회원만 서비스를 이용할 수 있도록 한다.

### 회원 상태 코드

- PENDING: 승인 대기
- APPROVED: 승인 완료
- REJECTED: 가입 반려
- SUSPENDED: 이용 정지
- WITHDRAWN: 회원 탈퇴

### 처리 프로세스

1. 일반 사용자가 회원가입한다.
2. PENDING 상태로 등록된다.
3. 관리자가 회원가입 요청을 확인한다.
4. 관리자가 승인 또는 반려한다.
5. APPROVED 회원만 로그인 및 서비스 이용이 가능하다.
6. 관리자는 기존 회원의 이용 정지 및 이용 재개를 처리할 수 있다.

### 처리 이력

- 대상 회원
- 처리 관리자
- 변경 전 상태
- 변경 후 상태
- 처리 일시
- 처리 사유

반려 및 이용 정지 시 처리 사유 입력을 필수로 한다.

올바른 로그인 자격 증명이 검증된 경우에만 회원 상태에 따른 상세 안내를 제공한다.

승인 상태 변경 및 이용 정지는 기존 로그인 세션에도 즉시 반영한다.

---

## 6. ROLE 및 접근 권한 관리

ROLE과 회원 상태를 별도로 관리한다.

### ROLE_USER

- 본인 회원정보 조회 및 수정
- 본인 비밀번호 변경
- 영상 프로젝트 생성
- 사진 및 동영상 업로드
- AI 자동 영상 편집
- 본인 프로젝트 관리
- 본인 영상 재생 및 다운로드
- 본인 영상 삭제
- 본인 이용량 조회
- 회원 탈퇴

일반 회원은 관리자가 설정한 업로드, 생성 횟수, 영상 길이 및 저장 공간 제한을 적용받는다.

### ROLE_ADMIN

- ROLE_USER의 일반 서비스 이용 권한
- 일반 영상 편집 정책 제한 면제
- 대량 사진 및 동영상 업로드
- 장시간 영상 자동 편집
- 관리자 전용 AI Shorts Studio 이용
- 외부 동영상 URL 등록
- 전체 회원 조회
- 회원 승인 및 반려
- 회원 이용 정지 및 재개
- 회원 ROLE 변경
- 회원별 이용 한도 관리
- 서비스 기본 이용 한도 관리
- 전체 영상 작업 조회 및 관리
- 회원별 AI 사용량 조회
- 전체 비용 관리
- 저장 공간 관리
- 서비스 환경설정
- 감사 로그 조회
- 신규 회원가입 허용 여부 설정

Spring Security SecurityFilterChain 및 @PreAuthorize 등을 이용하여 서버에서 권한을 검증한다.

ROLE 테이블 및 회원 ROLE 매핑 테이블을 사용하여 향후 권한 확장이 가능하도록 한다.

일반 회원이 관리자 API를 직접 호출하는 경우 반드시 차단한다.

프론트엔드의 버튼 및 메뉴 숨김만으로 권한 처리를 완료하지 않는다.

모든 사용자 프로젝트, 파일, 작업 및 생성 영상에 대한 소유권을 검증한다.

관리자 권한만으로 일반 회원의 개인 사진과 영상에 무조건 접근할 수 있도록 구현하지 않는다.

마지막 활성 관리자 계정의 정지, 삭제 및 권한 제거를 방지한다.

---

## 7. 일반 회원 및 관리자 이용 정책

본 항목은 프로젝트의 핵심 요구사항이다.

일반 회원과 관리자의 업로드 및 영상 생성 정책을 반드시 분리한다.

### 7-1. 일반 회원 기본 이용 정책

초기 기본값:

- 프로젝트당 사진 및 동영상 합산 최대 개수: 50개
- 프로젝트 전체 업로드 용량: 300MB
- 최종 영상 최대 길이: 60초
- 일일 영상 생성 횟수: 5회
- 월간 영상 생성 횟수: 30회
- 회원별 저장 공간: 1GB
- 파일 기본 보관기간: 24시간

위 설정값은 관리자가 변경할 수 있도록 한다.

사진과 동영상의 개수는 합산하여 계산한다.

예를 들어 사진 40개와 동영상 10개를 업로드하면 총 50개로 처리한다.

여러 번에 나누어 업로드하더라도 동일 프로젝트의 전체 파일 개수가 제한을 초과하지 않도록 한다.

일반 회원의 AI 자동 영상 길이는 관리자에게 허용된 최대 영상 길이 범위 내에서 결정한다.

프론트엔드와 백엔드에서 제한을 검증하되 최종 판단은 반드시 서버에서 수행한다.

### 7-2. 관리자 일반 영상 편집 정책

ROLE_ADMIN 회원은 일반 회원의 다음 이용 정책 제한을 적용받지 않는다.

- 업로드 파일 개수 제한
- 일반 회원 프로젝트 용량 제한
- 일반 회원 영상 길이 제한
- 일일 영상 생성 횟수 제한
- 월간 영상 생성 횟수 제한
- 일반 회원 저장 공간 할당량 제한

관리자는 사진 수백 장 및 여러 동영상을 하나의 프로젝트에 등록할 수 있어야 한다.

관리자의 최종 영상 길이를 60초 또는 1분으로 제한하지 않는다.

AI가 업로드된 콘텐츠의 수량, 장면 구성, 원본 동영상 길이, 사용자의 편집 요청 및 콘텐츠 품질을 분석하여 적절한 최종 영상 길이를 자동 결정한다.

관리자 영상 생성 길이 선택:

- 15초
- 30초
- 60초
- 3분
- 5분
- 10분
- 직접 입력
- AI 자동 결정

위 고정 선택지는 편의 기능이며 최대 허용 영상 길이를 의미하지 않는다.

관리자가 직접 영상 길이를 입력하거나 AI가 콘텐츠에 적합한 길이를 결정할 수 있도록 한다.

예시:

- 사진 30장: AI가 30~60초 영상 생성
- 사진 100장 및 동영상 10개: AI가 수분 분량의 영상 생성
- 사진 300장 및 동영상 30개: AI가 콘텐츠에 맞는 장시간 영상 생성
- 여행 전체 기록: AI가 오프닝, 주요 장면, 장소별 구성 및 엔딩을 포함한 영상 생성

위 시간은 예시이며 실제 영상 길이는 콘텐츠 분석 결과에 따라 결정한다.

관리자의 AI 자동 결정 모드에서는 일반 회원의 60초 제한을 적용하지 않는다.

관리자가 AI 추천 영상 길이를 확인하고 직접 변경할 수 있도록 한다.

### 7-3. 대량 업로드

관리자는 대량의 사진과 동영상을 안정적으로 업로드할 수 있어야 한다.

- 파일 분할 업로드
- 여러 파일 순차 업로드
- 업로드 Queue
- 파일별 진행률
- 전체 업로드 진행률
- 일부 실패 파일 재시도
- 중복 파일 검사
- 업로드 취소
- 프로젝트 단위 누적 파일 관리
- 대량 파일 목록 가상 스크롤 또는 페이지 처리
- 이미지 썸네일 지연 로딩

대량 업로드 파일 전체를 Java Heap 메모리에 한 번에 적재하지 않는다.

파일 스트리밍 및 디스크 기반 처리를 우선 사용한다.

초기 MVP에서는 안정적인 파일 단위 순차 업로드를 구현하고 대용량 단일 파일의 이어 올리기는 추후 확장할 수 있도록 설계한다.

### 7-4. 관리자 무제한 정책의 안전장치

관리자의 무제한 정책은 일반 회원 대상 서비스 정책을 면제한다는 의미이다.

물리적인 서버 용량과 보안 제한을 제거한다는 의미가 아니다.

관리자에게도 다음 시스템 안전장치를 적용한다.

- 실제 서버 잔여 디스크 용량 확인
- 파일별 안전한 업로드 처리
- CPU 및 RAM 사용량 제한
- 서버 전체 동시 렌더링 제한
- 영상 인코딩 시간 제한
- 비정상 파일 차단
- 영상 처리 중 임시 파일 용량 확인
- 전체 AI 예산 제한
- 작업 중단 및 재시도
- 대량 작업 사전 예상 용량 및 비용 계산

일반 회원 정책과 서버 물리적 안전 한도를 별도로 관리한다.

관리자 영상 길이를 일반 회원의 정책값으로 제한하지 않는다.

장시간 영상 처리 시 필요한 리소스를 계산하고 처리 가능한 방식으로 작업을 분할한다.

서버 자원이 부족한 경우 명확한 안내를 제공한다.

### 7-5. 이용 정책 설계

정책 검증 로직을 공통 Service로 관리한다.

- QuotaService
- UsagePolicyService
- ResourceGuardService

등의 컴포넌트를 활용한다.

일반 회원과 관리자 정책의 차이를 여러 Controller 및 Service에 중복 하드코딩하지 않는다.

정책은 다음 우선순위를 적용한다.

1. 시스템 물리적 안전 한도
2. 서비스 전체 예산 및 운영 제한
3. 관리자 정책 면제 여부
4. 회원별 개별 설정
5. 일반 회원 기본 정책

관리자 화면에서 일반 회원 기본 정책과 회원별 개별 정책을 설정할 수 있도록 한다.

회원별 정책에는 다음 설정을 포함한다.

- 최대 파일 개수
- 최대 프로젝트 업로드 용량
- 최대 영상 길이
- 일일 영상 생성 횟수
- 월간 영상 생성 횟수
- 저장 공간
- AI 이용 가능 여부
- AI 이용 한도

무제한 설정은 명확한 정책 타입 또는 nullable 값 등을 이용해 표현하고 임의의 매우 큰 숫자로 처리하지 않는다.

모든 제한 설정은 동시 요청으로 우회할 수 없도록 한다.

---

## 8. Spring Security 및 JWT 인증

### 인증 방식

- Spring Security
- JWT Access Token
- Refresh Token
- Access Token 초기 만료시간: 30분
- Refresh Token 초기 만료시간: 7일

만료시간은 외부 환경변수에서 관리한다.

### Access Token

- 사용자 식별자
- ROLE
- 발급 시간
- 만료 시간
- JWT ID
- Session ID
- Issuer
- Audience

Authorization: Bearer 방식으로 전달한다.

프론트엔드 메모리에 보관한다.

localStorage 또는 sessionStorage에 인증 토큰을 저장하지 않는다.

### Refresh Token

- 암호학적으로 안전한 임의 토큰 또는 별도 JWT
- HttpOnly Cookie
- Secure Cookie
- SameSite 정책
- DB에는 토큰 원본 대신 해시값 저장
- Refresh Token Rotation
- 만료 및 폐기 관리
- 재사용 탐지
- 세션 무효화

### 인증 요구사항

- 로그인 시 회원 승인 상태 검증
- JWT 서명 및 만료시간 검증
- 허용 알고리즘 검증
- Issuer 및 Audience 검증
- 현재 ROLE 검증
- 현재 회원 상태 검증
- 세션 유효성 검증
- Access Token 자동 재발급
- 동시 Refresh 요청 제어
- 로그아웃 시 기존 세션 폐기
- 비밀번호 변경 시 기존 세션 무효화
- 회원 이용 정지 시 기존 세션 무효화
- ROLE 변경 시 기존 세션 무효화

유효한 JWT가 남아 있더라도 회원이 이용 정지되면 즉시 API 접근을 차단한다.

Cookie를 사용하는 인증 API에 CSRF 보호를 적용한다.

운영 환경에서는 HTTPS를 사용한다.

CORS 정책을 제한적으로 적용한다.

로그인 및 회원가입 API에 Rate Limit을 적용한다.

비밀번호와 인증 토큰은 로그에 기록하지 않는다.

---

## 9. 최초 관리자 계정

다음 외부 환경변수를 이용하여 최초 관리자 계정을 생성한다.

- ADMIN_BOOTSTRAP_ENABLED
- ADMIN_LOGIN_ID
- ADMIN_PASSWORD
- ADMIN_EMAIL

초기 관리자 계정은 다음 상태로 생성한다.

- ROLE_ADMIN
- APPROVED

관리자 아이디와 비밀번호를 소스코드에 하드코딩하지 않는다.

최초 관리자 생성 이후 서버 재시작 시 기존 관리자 비밀번호가 초기화되지 않도록 한다.

최초 로그인 시 초기 비밀번호 변경을 요구한다.

관리자 계정 생성 이후 초기화 기능을 비활성화할 수 있도록 한다.

더 이상 필요하지 않은 관리자 초기 비밀번호 환경변수는 운영 서버에서 제거한다.

---

## 10. UI/UX 디자인

### 디자인 방향

- 감성적이고 현대적인 영상 편집 서비스
- 모바일 우선 반응형 디자인
- 아이폰 Safari 지원
- PC 브라우저 지원
- 캡컷 및 인스타그램과 유사한 직관적인 사용성
- 블랙, 화이트, 차콜 계열 중심
- 라이트모드 및 다크모드
- 일관된 디자인 시스템
- 공통 UI 컴포넌트 사용
- 한국어 안내 및 오류 메시지

사용자 화면과 관리자 화면의 레이아웃을 분리한다.

관리자 화면은 PC 환경에서 효율적인 대시보드 및 테이블 기반으로 제공한다.

향후 PWA로 확장할 수 있도록 설계한다.

### 공통 컴포넌트

- Header
- Navigation
- Sidebar
- Button
- Input
- Select
- Modal
- Toast
- Loading
- Progress Bar
- Confirm Dialog
- Pagination
- Data Table
- Empty State
- Error State
- File Uploader
- Media Preview
- Video Player

관리자와 일반 회원의 차이는 ROLE 및 서버에서 반환하는 이용 정책에 따라 화면에 반영한다.

관리자의 무제한 정책은 UI에서 무제한으로 표시하되 서버 잔여 용량 등 실제 자원 현황도 함께 표시할 수 있도록 한다.

---

## 11. 일반 서비스 화면 구성

### SCR-001. 로그인

- 아이디
- 비밀번호
- 로그인
- 회원가입 이동
- 비밀번호 표시 및 숨김
- 회원 승인 상태 안내
- 오류 메시지
- 중복 요청 방지

### SCR-002. 회원가입

- 회원정보 입력
- 아이디 중복 확인
- 이메일 중복 확인
- 비밀번호 확인
- 약관 동의
- 회원가입 요청
- 승인 대기 안내

### SCR-003. 메인 화면

- 서비스 로고
- AI 영상 만들기
- 최근 프로젝트
- 최근 생성 영상
- 프로젝트 상태
- 본인 이용량
- 마이페이지
- 관리자 메뉴
- 로그아웃

관리자에게는 AI Shorts Studio 진입 버튼을 추가로 제공한다.

### SCR-004. 미디어 업로드

- 사진 및 동영상 다중 업로드
- 아이폰 사진첩 선택
- PC Drag & Drop
- 업로드 진행률
- 파일별 썸네일
- 파일 추가 및 삭제
- 순서 변경
- 중복 사진 선별 옵션
- 촬영 시간순 정렬
- 파일 형식 및 용량 검증
- 업로드 실패 재시도

지원 형식:

- JPG
- JPEG
- PNG
- WEBP
- HEIC
- HEIF
- MP4
- MOV
- WEBM

HEIC 및 HEIF 변환은 실제 서버 환경에서 검증한다.

일반 회원 화면에는 현재 파일 개수와 최대 파일 개수를 표시한다.

예시: 32 / 50개

관리자 화면에는 최대 개수 제한 없이 현재 선택 개수 및 총 파일 용량을 표시한다.

예시: 330개 선택 · 총 4.2GB

관리자의 대량 업로드는 실제 서버 저장 공간 및 안전 한도를 검증한다.

### SCR-005. 영상 편집 스타일 설정

영상 테마:

- 감성 여행
- 일상 브이로그
- 커플 기록
- 트렌디 릴스
- 시네마틱
- 기념일
- 추억 영상
- AI 자동 추천

일반 회원 영상 길이:

- 15초
- 30초
- 60초
- AI 자동

관리자가 설정한 회원별 최대 영상 길이를 초과하는 선택지는 제공하지 않는다.

관리자 영상 길이:

- 15초
- 30초
- 60초
- 3분
- 5분
- 10분
- 직접 입력
- AI 자동 결정

관리자의 영상 길이에 일반 회원 제한을 적용하지 않는다.

영상 비율:

- 9:16
- 16:9
- 1:1
- 4:5

영상 품질:

- HD 720p
- FHD 1080p

추후 필요에 따라 4K를 검토한다.

배경음악:

- AI 자동 추천
- 기본 제공 음악 선택
- 사용자 음악 업로드
- 배경음악 사용 안 함
- 음악 볼륨 조절
- 원본 동영상 소리 유지 여부
- 긴 영상의 음악 자동 반복 또는 여러 음악 연결

자동 편집 옵션:

- AI 사진 자동 선별
- 자동 자막
- 자동 색감 보정
- 음악 박자 기반 편집
- 사진 확대 및 축소
- 자연스러운 화면 전환
- 촬영 시간순 정렬
- 오프닝 및 엔딩 생성
- 장면별 자동 구성
- 중복 사진 제거
- 저품질 사진 제외

미디어 사용 방식:

- 모든 사진 및 동영상 포함
- AI가 주요 미디어만 선택
- 지정된 미디어 필수 포함

사용자가 선택한 영상 길이와 모든 미디어 포함 조건이 충돌하면 이를 안내하고 가능한 대안을 제공한다.

자연어 편집 요청 입력란을 제공한다.

예시:

- 제주 여행 느낌으로 잔잔하게 만들어줘.
- 음악 박자에 맞춰 빠르게 편집해줘.
- 음식 사진은 짧게 보여주고 풍경 사진은 길게 보여줘.
- 마지막에는 노을 사진을 넣어줘.
- 사진을 모두 사용해서 긴 여행 영상으로 만들어줘.
- 전체 콘텐츠를 분석해서 적당한 길이로 만들어줘.
- 영상 길이에 제한을 두지 말고 자연스럽게 구성해줘.

### SCR-006. AI 편집 계획 및 영상 생성

관리자 장시간 영상 편집 시 AI 추천 영상 길이와 장면 구성을 확인할 수 있도록 한다.

표시 정보:

- 예상 영상 길이
- 전체 등록 미디어 개수
- AI 선택 미디어 개수
- 제외 미디어 개수
- 예상 장면 수
- 예상 결과 파일 용량
- 예상 AI 비용
- 영상 구성 요약

관리자는 자동 추천 결과를 확인하고 그대로 생성하거나 길이 및 설정을 변경할 수 있다.

영상 처리 단계:

1. 파일 검증 및 변환
2. 사진 및 동영상 분석
3. 중복 및 저품질 사진 선별
4. AI 편집 계획 생성
5. 장면 구성 및 음악 설정
6. 구간별 영상 렌더링
7. 전체 영상 합성
8. 최종 인코딩
9. 생성 완료

실제 진행률과 작업 상태를 표시한다.

- 작업 취소
- 오류 안내
- 실패 작업 재시도
- 화면 이동 이후 작업 상태 확인
- 페이지 새로고침 이후 작업 상태 복구

가짜 진행률을 사용하지 않는다.

### SCR-007. 영상 결과

- 영상 미리보기
- 재생 및 일시정지
- 재생 위치 이동
- 전체화면
- 최종 영상 길이
- 해상도
- 파일 용량
- 사용한 사진 및 동영상 개수
- MP4 다운로드
- 모바일 공유
- 다시 편집
- 영상 삭제

아이폰 Safari에서 실제 재생 및 다운로드를 검증한다.

Web Share API 지원 환경에서는 공유 기능을 제공한다.

미지원 환경에서는 다운로드로 대체한다.

### SCR-008. 상세 영상 편집

단계적으로 다음 기능을 추가한다.

- 장면별 타임라인
- 사진 순서 변경
- 장면 삭제 및 교체
- 장면별 재생시간 변경
- 자막 수정
- 음악 변경
- 화면 전환 변경
- 색감 필터 변경
- 영상 길이 변경
- 수정된 설정으로 영상 재생성

### SCR-009. 프로젝트 관리

- 본인 프로젝트 목록
- 프로젝트 검색
- 프로젝트 이름 변경
- 작업 상태 조회
- 생성 및 수정일
- 영상 미리보기
- 영상 다운로드
- 프로젝트 복제
- 프로젝트 삭제
- 저장 공간 사용량
- 파일 보관기간 안내

### SCR-010. 마이페이지

- 회원정보 조회 및 수정
- 비밀번호 변경
- 일별 및 월별 영상 생성 횟수
- 잔여 이용량
- 저장 공간 사용량
- 본인 이용 정책
- 로그인 세션 관리
- 기본 영상 설정
- 다크모드 설정
- 회원 탈퇴

---

## 12. 관리자 전용 화면

### SCR-011. 관리자 대시보드

- 전체 회원 수
- 승인 대기 회원 수
- 승인 완료 회원 수
- 이용 정지 회원 수
- 일별 및 월별 영상 생성 횟수
- 일반 영상 생성 횟수
- 숏폼 생성 횟수
- 대기 및 처리 중인 작업
- 실패 작업
- AI API 사용량
- 월별 예상 운영 비용
- 서버 저장 공간 사용량
- CPU 및 메모리 상태
- 최근 회원가입 요청
- 최근 관리자 작업 이력

### SCR-012. 회원 관리

조회 조건:

- 아이디
- 이름
- 이메일
- ROLE
- 회원 상태
- 가입일

목록 및 상세 정보:

- 회원번호
- 아이디
- 이름
- 이메일
- ROLE
- 회원 상태
- 가입일
- 승인일
- 최근 로그인
- 영상 생성 횟수
- AI 사용량
- 저장 공간

관리 기능:

- 회원 승인
- 회원 반려
- 이용 정지
- 이용 재개
- ROLE 변경
- 회원별 최대 업로드 개수 변경
- 회원별 최대 업로드 용량 변경
- 회원별 최대 영상 길이 변경
- 회원별 생성 횟수 변경
- 회원별 저장 공간 변경
- 회원별 AI 이용 제한
- 회원 승인 및 변경 이력 조회

### SCR-013. 전체 영상 작업 관리

- 일반 영상 및 숏폼 작업 통합 조회
- 작업 종류
- 회원별 조회
- 상태별 조회
- 시작 및 종료 시간
- 처리 소요시간
- 실제 진행률
- 오류 메시지
- 비정상 작업 취소
- 실패 작업 재시도
- 만료 파일 정리

### SCR-014. 이용량 및 비용 관리

- 회원별 영상 생성 횟수
- 회원별 AI API 사용량
- 회원별 저장 공간
- 일반 영상 편집 비용
- 숏폼 음성 인식 비용
- 숏폼 AI 분석 비용
- 일별 및 월별 비용
- 예상 운영 비용
- 전체 AI 예산 설정
- 회원별 이용 한도 설정
- AI 기능 활성화 및 비활성화

### SCR-015. 서비스 환경설정

- 일반 회원 기본 업로드 개수
- 일반 회원 프로젝트 최대 용량
- 일반 회원 최대 영상 길이
- 일일 영상 생성 한도
- 월간 영상 생성 한도
- 일반 회원 저장 공간 한도
- 기본 파일 보관기간
- 서버 전체 동시 작업 수
- AI 예산
- 신규 회원가입 허용 여부
- 서비스 점검 모드
- 공지사항

관리자의 일반 회원 정책 면제 여부는 ROLE 기반으로 처리한다.

운영 서버의 절대 안전 한도를 관리자 UI에서 임의로 무제한으로 변경하지 못하도록 한다.

JWT Secret, DB 비밀번호, OpenAI API Key 등의 Secret은 관리자 화면에서 조회하거나 변경하지 않는다.

---

## 13. 일반 영상 편집 엔진

Java ProcessBuilder를 사용하여 FFmpeg 및 FFprobe를 실행한다.

### 기능

- EXIF 방향 보정
- 이미지 해상도 분석
- 동영상 해상도 분석
- HEIC 및 HEIF 변환
- 이미지 비율 보정
- 사진을 영상으로 변환
- 사진 및 동영상 합성
- 동영상 구간 자르기
- Fade In / Fade Out
- Crossfade
- Zoom In / Zoom Out
- Pan
- Ken Burns
- 색감 보정
- 밝기 및 채도 보정
- 배경음악 삽입
- 음악 볼륨 조절
- 원본 영상 음량 조절
- 음악 박자 기반 장면 전환
- 한글 자막 삽입
- 오프닝 및 엔딩
- 썸네일 생성
- 최종 인코딩

### 출력 규격

- MP4
- H.264
- AAC
- yuv420p
- Fast Start
- 기본 30fps
- 720p 또는 1080p

이미지가 강제로 늘어나거나 왜곡되지 않도록 한다.

다음 비율 처리 방식을 지원한다.

- Crop
- Fit
- Blur Background

화면 전환 효과의 중첩 시간을 고려하여 정확한 최종 영상 길이를 계산한다.

### 관리자 장시간 영상 처리

수백 개의 미디어를 하나의 FFmpeg 명령에 무조건 포함하지 않는다.

장시간 영상은 적절한 단위로 분할하여 처리한다.

- 미디어 정규화
- 개별 장면 생성
- 장면 그룹 생성
- 구간별 렌더링
- 중간 결과 저장
- 장면 그룹 연결
- 전체 영상 합성
- 음악 및 자막 적용
- 최종 인코딩

필요에 따라 FFmpeg concat demuxer 또는 호환 가능한 합성 방식을 사용한다.

장면별 출력 규격을 정규화하여 최종 합성 시 코덱 및 해상도 충돌을 방지한다.

대량 파일 및 긴 영상 처리 시 메모리 사용량을 최소화한다.

처리 중 일부 구간이 실패하면 가능한 경우 해당 구간부터 재시도할 수 있도록 한다.

### FFmpeg 보안

- Shell 문자열 직접 실행 금지
- ProcessBuilder 개별 인자 사용
- 허용된 옵션만 사용
- 임의 파일 경로 사용 금지
- 임의 네트워크 URL 입력 금지
- 실행 시간 제한
- CPU 및 메모리 제한
- 프로세스 종료 및 자식 프로세스 정리
- 안전한 오류 로그 관리
- 작업 완료 및 실패 후 임시 파일 정리

한글 자막에 필요한 폰트와 라이선스를 검토한다.

---

## 14. 일반 영상 AI 자동 편집

OpenAI API는 이미지 및 콘텐츠 분석과 편집 계획 생성에 사용한다.

실제 영상 인코딩은 FFmpeg에서 처리한다.

### AI 분석 기능

- 사진 장면 분석
- 동영상 대표 프레임 분석
- 인물, 풍경, 음식, 카페 등 장면 분류
- 중복 사진 선별
- 저품질 사진 선별 보조
- 중요한 장면 추천
- 촬영 시간 및 장소별 구성
- 장면 순서 결정
- 장면별 재생시간 결정
- 색감 추천
- 감성 자막 생성
- 음악 분위기 추천
- 오프닝 및 엔딩 구성
- 자연어 요청 반영
- 적절한 영상 길이 자동 결정

### 관리자 대량 콘텐츠 분석

관리자가 수백 장의 사진과 다수의 동영상을 업로드하는 경우 전체 원본 파일을 한 번의 AI 요청에 전송하지 않는다.

다음 방식을 사용한다.

1. 파일 메타데이터 분석
2. 촬영 시간 및 콘텐츠 기준 그룹 분류
3. 이미지 리사이징
4. 대표 프레임 추출
5. 그룹별 AI 분석
6. 중요 장면 선정
7. 그룹별 요약 생성
8. 전체 콘텐츠 구성 분석
9. 최종 영상 길이 추천
10. 전체 편집 계획 생성

AI 모델 입력 한도와 비용을 고려한 배치 분석 방식을 사용한다.

관리자 자동 영상 길이는 일반 회원 최대 영상 길이에 종속되지 않는다.

선택한 모든 사진을 포함해야 하는 경우 해당 조건을 편집 계획에 반영한다.

영상 길이 결정 시 전체 미디어 수량, 장면별 권장 재생시간, 동영상 사용 구간 및 이야기 구성을 고려한다.

### 편집 계획 JSON

다음 정보를 포함한다.

- 프로젝트 제목
- 영상 테마
- 영상 비율
- 전체 추천 영상 길이
- 영상 길이 선정 이유
- 영상 품질
- 미디어 사용 방식
- 사용 미디어 목록
- 제외 미디어 목록
- 제외 이유
- 장면 그룹
- 장면 순서
- 미디어 식별자
- 원본 시작 및 종료 시간
- 장면별 재생시간
- 화면 전환 효과
- 확대 및 축소 효과
- 자막
- 색감 필터
- 배경음악 설정

Java DTO 및 JSON Schema로 검증한다.

AI가 반환한 명령어 또는 임의의 파일 경로를 실행하지 않는다.

AI 응답은 편집 데이터로만 취급한다.

사용자 자연어 입력 또는 사진 속 텍스트가 시스템 보안 정책을 변경할 수 없도록 한다.

일반 회원은 허용된 영상 길이 범위 내에서 편집 계획을 생성한다.

관리자는 콘텐츠에 맞게 장시간 편집 계획을 생성할 수 있도록 한다.

### AI 장애 대응

다음 상황에서도 기본 영상 편집이 가능해야 한다.

- API Key 미설정
- AI API 오류
- AI API 타임아웃
- 잘못된 AI 응답
- AI 이용 한도 초과
- AI 기능 비활성화

템플릿 기반 기본 영상 편집을 제공한다.

외부 AI 서비스에 사진 및 동영상 대표 프레임이 전달될 수 있음을 안내하고 동의를 받는다.

---

## 15. 관리자 전용 AI Shorts Studio

### 기능 목적

관리자가 하나의 긴 원본 동영상을 등록하면 AI가 내용을 분석하여 여러 개의 독립적인 숏폼을 자동 생성하도록 한다.

OpusClip과 유사한 자동 하이라이트 추출 및 숏폼 생성 기능을 목표로 한다.

### 권한

- ROLE_ADMIN 전용
- 일반 회원 접근 금지
- 관리자 전용 메뉴
- 관리자 전용 REST API
- Spring Security 서버 권한 검증
- 관리자 작업 이력 저장

### 원본 영상 등록 방식

- YouTube 영상 링크
- 다운로드 및 편집이 허용된 직접 동영상 URL
- 관리자 PC 영상 파일 업로드
- 모바일 영상 파일 업로드
- 기존 등록 원본 영상 재사용

YouTube 링크 등록 시 공식적으로 허용된 방식으로 영상 제목, 썸네일, 출처 및 메타데이터를 조회한다.

YouTube 영상 파일의 자동 확보는 해당 플랫폼이 허용하는 방식으로 가능한 경우에만 지원한다.

허용된 방식으로 원본 파일을 확보할 수 없는 경우 직접 원본 파일 업로드 또는 다운로드가 허용된 URL 입력을 요구한다.

DRM, 로그인 제한, 접근 제한 및 플랫폼 다운로드 제한을 우회하지 않는다.

지원 형식:

- MP4
- MOV
- WEBM
- MKV

원본 영상 길이 및 파일 개수에 일반 회원의 업로드 정책을 적용하지 않는다.

초기 운영 서버에서 안정적으로 처리 가능한 원본 크기와 길이를 성능 테스트하여 시스템 안전 한도를 설정한다.

장시간 원본은 분할 분석할 수 있도록 설계한다.

---

## 16. AI Shorts Studio 생성 옵션

### 생성 개수

- 1개
- 3개
- 5개
- 10개
- 직접 입력
- AI 자동 결정

관리자에게 일반 회원 생성 횟수 제한을 적용하지 않는다.

숏폼 생성 개수는 원본 콘텐츠의 분량, 유효한 하이라이트 수, 서버 자원 및 예상 비용을 고려한다.

10개를 고정 최대값으로 설정하지 않는다.

AI 자동 결정 시 의미 있는 후보 구간의 개수를 판단한다.

적절한 구간이 부족하면 지정된 개수를 무리하게 채우지 않는다.

### 숏폼 영상 길이

- 30초
- 45초
- 60초
- AI 자동 결정

AI 자동 결정 시 각 숏폼의 자연스러운 시작과 종료를 고려하여 30~60초 범위에서 생성한다.

관리자의 일반 영상 편집 길이 무제한 정책과 숏폼의 기본 길이 정책을 별도로 관리한다.

### 영상 비율

- 9:16 기본
- 1:1
- 4:5
- 16:9

### 영상 품질

- HD 720p
- FHD 1080p

### 콘텐츠 분석 유형

- AI 자동 판단
- 인터뷰
- 강의 및 교육
- 팟캐스트
- 예능
- 여행 및 브이로그
- 게임 하이라이트
- 정보 전달
- 상품 소개
- 스포츠 하이라이트

### 자동 편집 옵션

- 자동 자막 포함 여부
- 제목 자동 생성 여부
- 오프닝 문구 삽입 여부
- 핵심 단어 강조 여부
- 인물 중심 자동 크롭
- 화자 추적
- 침묵 구간 제거
- 반복 구간 제거
- 음량 자동 보정
- 배경음악 삽입
- 엔딩 효과
- 추천 해시태그 생성

자막 포함 여부는 반드시 관리자가 선택할 수 있도록 한다.

### 자연어 편집 요청

예시:

- 재미있는 장면만 추출해줘.
- 영상에서 핵심 정보 위주로 숏폼을 만들어줘.
- 각각 독립적으로 이해할 수 있는 영상으로 만들어줘.
- 핵심 단어만 노란색 자막으로 강조해줘.
- 중복되는 내용은 제외해줘.
- 가능한 하이라이트를 모두 찾아줘.
- 자막 없이 원본 음성만 유지해줘.

---

## 17. AI Shorts Studio 원본 분석

FFprobe를 사용하여 다음 정보를 확인한다.

- 원본 영상 길이
- 영상 해상도
- 화면 비율
- 코덱
- FPS
- 음성 트랙 존재 여부
- 파일 용량
- 회전 정보
- 색상 정보

FFmpeg를 이용하여 다음 데이터를 추출한다.

- 음성 트랙
- 대표 영상 프레임
- 장면 변경 정보
- 음성 및 침묵 구간

전체 원본 동영상을 AI API에 직접 전송하지 않는다.

장시간 영상은 AI API 입력 한도에 맞게 분할한다.

분할된 음성의 타임스탬프를 원본 영상 시간으로 정확하게 환산한다.

원본 영상 분석 결과를 저장하여 이후 숏폼 재생성 시 재사용한다.

---

## 18. AI 음성 인식 및 자동 자막 분석

OpenAI Transcription API를 사용하여 음성을 텍스트로 변환한다.

선택적으로 whisper.cpp 기반 로컬 음성 인식을 검토한다.

음성 인식 엔진은 Java 백엔드에서 호출한다.

음성 인식 결과:

- 전체 대화 내용
- 문장별 시작 시간
- 문장별 종료 시간
- 단어별 시간 정보
- 화자 정보
- 언어 정보
- 신뢰도 정보

실제 음성 인식 모델이 지원하지 않는 정보를 임의로 생성하거나 정상적으로 제공된 것으로 보고하지 않는다.

필요한 경우 타임스탬프 지원 모델 또는 별도 음성 정렬 방식을 사용한다.

음성 인식은 원본 영상 기준으로 한 번 수행하고 여러 숏폼 생성에서 재사용한다.

자막 삽입이 비활성화되어 있더라도 대화 내용 기반 하이라이트 추출이 필요한 경우 음성 인식을 수행할 수 있다.

음성이 없는 영상은 시각적 장면 변화 및 대표 프레임을 기반으로 분석한다.

---

## 19. AI 숏폼 하이라이트 자동 추출

AI가 원본의 내용을 이해하고 독립적인 숏폼으로 활용할 수 있는 구간을 선정한다.

단순히 원본 영상을 일정 시간 간격으로 나누는 방식으로 구현하지 않는다.

### 하이라이트 평가 기준

- 시작 부분의 관심 유도 요소
- 핵심 정보 전달
- 재미
- 감동
- 반전 요소
- 이야기 완성도
- 원본 영상 없이 이해 가능한지 여부
- 자연스러운 시작
- 자연스러운 종료
- 음성과 화면 품질
- 다른 숏폼과 중복 여부

문장 중간에서 부자연스럽게 잘리지 않도록 한다.

원본 발언의 의미와 맥락이 왜곡되지 않도록 한다.

후보 구간을 생성하고 평가한 후 최종 숏폼을 선정한다.

장시간 원본 영상은 구간별 분석 결과를 통합하여 전체 하이라이트를 선정한다.

### 숏폼 편집 계획 JSON

- 숏폼 식별자
- 제목
- 설명
- 원본 시작 시간
- 원본 종료 시간
- 원본 구간 목록
- 예상 재생시간
- 하이라이트 선정 이유
- AI 추천 점수
- 주요 키워드
- 추천 해시태그
- 오프닝 문구
- 자막 목록
- 자막 시작 및 종료 시간
- 강조 단어
- 화면 크롭 방식
- 배경음악 설정

AI 추천 점수는 내부 콘텐츠 평가 결과로만 표시한다.

실제 조회수, 바이럴 성과 또는 인기도를 보장하지 않는다.

AI 편집 계획은 Java DTO 및 JSON Schema로 검증한다.

원본 영상 범위를 벗어난 구간과 비정상적인 재생시간은 허용하지 않는다.

---

## 20. 숏폼 자동 자막

관리자가 자막 포함 여부를 선택할 수 있도록 한다.

### 자막 유형

- 자막 없음
- 기본 자막
- 강조형 자막
- 단어별 강조
- 트렌디형 자막
- 사용자 지정 자막

### 자막 설정

- 폰트
- 글자 크기
- 글자 색상
- 강조 색상
- 테두리 색상
- 테두리 굵기
- 배경색
- 배경 투명도
- 자막 위치
- 최대 줄 수
- 단어별 강조
- 자막 애니메이션

한글 자막 렌더링을 지원한다.

영상 비율별 자막 안전 영역을 적용한다.

유튜브 쇼츠, 인스타그램 릴스 및 틱톡에서 플랫폼 UI에 과도하게 가려지지 않도록 설정한다.

SRT 및 ASS 자막 파일을 생성할 수 있도록 한다.

FFmpeg를 이용하여 자막을 영상에 삽입한다.

자막 포함 버전과 자막 미포함 버전을 선택적으로 생성할 수 있도록 한다.

생성된 자막을 관리자가 수정하고 재생성할 수 있도록 한다.

음성 인식 결과를 재사용하여 자막 변경 시 불필요한 AI API 호출을 방지한다.

---

## 21. 숏폼 세로 영상 자동 변환

가로형 원본 영상을 세로형 숏폼으로 자동 변환한다.

### 기본 출력 규격

- 9:16
- 1080 × 1920 또는 720 × 1280
- 30fps
- MP4
- H.264
- AAC
- yuv420p
- Fast Start

### 화면 변환 모드

- 중앙 Crop
- Fit
- Blur Background
- 인물 중심 Auto Crop
- 화자 추적
- 복수 인물 분할 화면

초기 MVP에서는 중앙 Crop과 Blur Background 방식을 우선 구현한다.

고급 기능으로 OpenCV Java 등을 활용한 인물 추적을 검토한다.

화자 추적은 실제 화자와 영상 속 인물의 대응을 확인할 수 있는 경우에만 적용한다.

추적에 실패하면 중앙 Crop 또는 Blur Background 방식으로 대체한다.

인물을 식별하기 위한 생체정보 데이터베이스를 구축하지 않는다.

---

## 22. AI Shorts Studio 화면 구성

### SCR-016. 숏폼 메인

- 신규 숏폼 만들기
- 등록 원본 영상 목록
- 분석 작업 목록
- 생성 숏폼 목록
- 생성 개수
- 작업 상태
- AI 사용량
- 저장 공간 사용량

### SCR-017. 원본 영상 등록

- YouTube 링크 입력
- 허용된 영상 URL 입력
- 직접 파일 업로드
- 기존 원본 선택
- 원본 영상 메타데이터
- 원본 영상 미리보기
- 영상 길이 및 용량
- 사용 및 편집 권한 확인

### SCR-018. 숏폼 생성 설정

- 생성 개수
- 영상 길이
- 콘텐츠 유형
- 화면 비율
- 영상 품질
- 자막 포함 여부
- 자막 스타일
- 제목 생성 여부
- 인물 추적 여부
- 침묵 제거 여부
- 자연어 편집 요청
- 예상 AI 비용
- 생성 요청

### SCR-019. 분석 및 생성 진행

- 원본 영상 검증
- 음성 추출
- AI 음성 인식
- 콘텐츠 분석
- 하이라이트 후보 생성
- 최종 구간 선정
- 자막 생성
- 숏폼별 렌더링
- 완료 및 실패 현황

전체 프로젝트 진행률과 개별 숏폼 진행률을 구분한다.

### SCR-020. 숏폼 생성 결과

- 숏폼별 썸네일
- 숏폼별 제목
- 숏폼 재생시간
- 원본 시작 및 종료 시간
- AI 추천 점수
- 선정 이유
- 추천 해시태그
- 자막 포함 여부
- 영상 미리보기
- 개별 다운로드
- 선택 다운로드
- 전체 ZIP 다운로드
- 개별 삭제
- 개별 재생성

### SCR-021. 숏폼 상세 편집

- 원본 영상 미리보기
- 숏폼 미리보기
- 시작 및 종료 시간 수정
- 제목 수정
- 자막 수정
- 자막 스타일 변경
- 화면 비율 변경
- 크롭 위치 변경
- 배경음악 변경
- 수정된 설정으로 재생성

---

## 23. 외부 동영상 URL 보안

외부 영상 URL 처리 기능은 관리자 전용이더라도 SSRF 공격 방어를 적용한다.

- HTTP 및 HTTPS 이외의 프로토콜 차단
- 가능한 경우 HTTPS 우선 적용
- localhost 차단
- 루프백 주소 차단
- 내부 네트워크 IP 차단
- 클라우드 메타데이터 주소 차단
- IPv4 및 IPv6 검증
- DNS Rebinding 대응
- Redirect 대상 재검증
- 허용된 외부 도메인 정책
- 연결 시간 제한
- 다운로드 시간 제한
- 다운로드 최대 용량 제한
- 실제 파일 형식 검증
- 무제한 스트리밍 다운로드 방지
- 외부 인증 정보 전달 금지
- 사용자 Cookie 전달 금지

사용자 입력 URL을 FFmpeg에 직접 전달하지 않는다.

외부 파일을 검증된 방식으로 다운로드한 후 안전한 로컬 파일만 FFmpeg에 전달한다.

외부 URL 기능은 초기에는 명시적으로 허용된 직접 동영상 URL을 중심으로 구현한다.

네트워크 접근 제한 및 URL 검증에 대한 통합 테스트를 작성한다.

---

## 24. 저작권 및 개인정보 보호

관리자가 원본 영상의 사용, 편집 및 배포 권한을 확인하도록 한다.

YouTube 및 외부 플랫폼의 이용약관과 API 정책을 준수한다.

DRM 및 접근 제한을 우회하지 않는다.

저작권이 확보된 음악만 기본 제공한다.

외부 AI 서비스에 사진, 영상 대표 프레임 및 음성이 전달될 수 있음을 안내하고 동의를 받는다.

원본 출처 URL, 원본 제목 및 권한 확인 이력을 저장한다.

원본 콘텐츠의 의미를 왜곡하지 않도록 한다.

자동 유튜브 업로드 및 자동 공개 기능은 초기 개발 범위에서 제외한다.

관리자가 생성된 숏폼을 검토하고 직접 다운로드할 수 있도록 한다.

---

## 25. 데이터베이스 설계

PostgreSQL을 사용한다.

Flyway를 이용하여 DB 형상관리를 수행한다.

### 회원 및 인증

- TB_USER
- TB_ROLE
- TB_USER_ROLE
- TB_REFRESH_TOKEN
- TB_USER_APPROVAL_LOG
- TB_LOGIN_LOG
- TB_AUDIT_LOG
- TB_TERMS_AGREEMENT

### 이용 정책 및 비용

- TB_USAGE_POLICY
- TB_USER_QUOTA
- TB_USAGE_HISTORY
- TB_API_USAGE
- TB_APP_SETTING

### 일반 영상 편집

- TB_PROJECT
- TB_MEDIA
- TB_EDIT_PLAN
- TB_RENDER_JOB
- TB_OUTPUT_VIDEO
- TB_MUSIC

### AI Shorts Studio

- TB_SHORT_SOURCE
- TB_SHORT_PROJECT
- TB_SHORT_JOB
- TB_SHORT_TRANSCRIPT
- TB_SHORT_TRANSCRIPT_SEGMENT
- TB_SHORT_CANDIDATE
- TB_SHORT_CLIP
- TB_SHORT_CAPTION
- TB_SHORT_OUTPUT

### 회원 테이블 주요 정보

- USER_ID
- LOGIN_ID
- PASSWORD_HASH
- USER_NM
- EMAIL
- USER_STATUS
- APPROVED_BY
- APPROVED_AT
- LAST_LOGIN_AT
- CREATED_AT
- UPDATED_AT
- WITHDRAWN_AT

### 이용 정책 주요 정보

- 적용 ROLE
- 적용 회원
- 최대 업로드 개수
- 최대 프로젝트 용량
- 최대 영상 길이
- 일일 생성 한도
- 월간 생성 한도
- 저장 공간 한도
- AI 사용 가능 여부
- AI 이용 한도
- 무제한 적용 여부
- 설정 변경 일시
- 설정 변경 관리자

일반 회원 정책과 시스템 물리적 안전 한도를 별도로 관리한다.

무제한 정책은 명확하게 표현하고 임의의 큰 숫자를 사용하지 않는다.

원본 영상 1건에 여러 숏폼이 연결되는 1:N 관계를 적용한다.

모든 프로젝트와 파일 및 결과물에 소유자 식별자를 연결한다.

### 공통 DB 규칙

- PK
- FK
- UNIQUE
- CHECK
- 적절한 INDEX
- 트랜잭션
- 동시성 제어
- 데이터 정합성
- 사용자별 소유권
- 감사 이력

실제 PostgreSQL 테이블 및 컬럼은 일관된 소문자 snake_case 규칙을 우선 적용한다.

DB 시간은 UTC 기준으로 저장한다.

화면 및 이용량 집계 기준은 Asia/Seoul로 적용한다.

운영 환경에서 Hibernate ddl-auto=create 또는 update를 사용하지 않는다.

운영 DB 변경은 Flyway Migration을 통해 관리한다.

---

## 26. 백엔드 아키텍처

기능별 패키지 구조를 사용한다.

### 주요 도메인

- auth
- user
- admin
- project
- media
- video
- render
- ai
- shorts
- transcription
- caption
- music
- quota
- policy
- storage
- setting
- audit
- common
- config
- security

### 주요 Service

- AuthService
- UserService
- AdminService
- RefreshTokenService
- QuotaService
- UsagePolicyService
- ResourceGuardService
- ProjectService
- MediaService
- VideoService
- RenderJobService
- FFmpegService
- AIService
- MusicService
- StorageService
- ShortsService
- SourceVideoService
- ExternalMediaService
- TranscriptionService
- HighlightExtractionService
- CaptionService
- ReframeService
- CostService
- AuditLogService
- CleanupScheduler

Controller, Service, Repository, Entity, DTO 등의 역할을 분리한다.

Controller에는 비즈니스 로직을 직접 작성하지 않는다.

Entity를 API 응답으로 직접 노출하지 않는다.

공통 응답 및 오류 구조를 정의한다.

불필요한 추상화와 복잡한 디자인 패턴을 지양한다.

기존 일반 영상 편집과 숏폼 편집에서 공통으로 사용할 수 있는 FFmpeg, 파일 저장 및 작업 처리 컴포넌트를 재사용한다.

---

## 27. REST API

기본 경로는 /api/v1로 구성한다.

### 인증

- POST /auth/signup
- POST /auth/login
- POST /auth/refresh
- POST /auth/logout
- GET /auth/me

### 회원

- GET /users/me
- PATCH /users/me
- PATCH /users/me/password
- GET /users/me/usage
- GET /users/me/policy
- GET /users/me/sessions
- DELETE /users/me

### 관리자

- GET /admin/dashboard
- GET /admin/users
- GET /admin/users/{userId}
- PATCH /admin/users/{userId}/status
- PUT /admin/users/{userId}/roles
- PUT /admin/users/{userId}/quota
- GET /admin/users/{userId}/approval-logs
- GET /admin/policies
- PUT /admin/policies/{policyId}
- GET /admin/jobs
- POST /admin/jobs/{jobId}/cancel
- POST /admin/jobs/{jobId}/retry
- GET /admin/usage
- GET /admin/settings
- PATCH /admin/settings
- GET /admin/audit-logs

### 일반 영상 프로젝트

- POST /projects
- GET /projects
- GET /projects/{projectId}
- PATCH /projects/{projectId}
- DELETE /projects/{projectId}
- POST /projects/{projectId}/duplicate
- POST /projects/{projectId}/media
- DELETE /projects/{projectId}/media/{mediaId}
- POST /projects/{projectId}/analyze
- GET /projects/{projectId}/edit-plan
- PUT /projects/{projectId}/edit-plan
- POST /projects/{projectId}/render
- GET /jobs/{jobId}
- POST /jobs/{jobId}/cancel
- POST /jobs/{jobId}/retry
- GET /videos/{videoId}/preview
- GET /videos/{videoId}/download
- DELETE /videos/{videoId}

### 관리자 AI Shorts Studio

기본 경로: /api/v1/admin/shorts

- POST /sources
- GET /sources
- GET /sources/{sourceId}
- DELETE /sources/{sourceId}
- POST /projects
- GET /projects
- GET /projects/{projectId}
- PATCH /projects/{projectId}
- DELETE /projects/{projectId}
- POST /projects/{projectId}/analyze
- POST /projects/{projectId}/generate
- GET /projects/{projectId}/clips
- GET /jobs/{jobId}
- POST /jobs/{jobId}/cancel
- POST /jobs/{jobId}/retry
- GET /clips/{clipId}
- PATCH /clips/{clipId}
- PUT /clips/{clipId}/captions
- POST /clips/{clipId}/regenerate
- GET /clips/{clipId}/preview
- GET /clips/{clipId}/download
- DELETE /clips/{clipId}
- POST /projects/{projectId}/download-zip

API 경로는 구현 과정에서 합리적으로 조정할 수 있으며 변경사항을 문서화한다.

명시적으로 공개된 API를 제외한 모든 API에서 인증을 검증한다.

관리자 API는 ROLE_ADMIN을 검증한다.

일반 회원 정책은 서버에서 검증한다.

관리자의 일반 영상 편집 정책 면제를 서버에서 처리한다.

모든 프로젝트 및 파일에 대한 소유권을 검증한다.

---

## 28. 비동기 작업 관리

일반 영상 생성 및 AI Shorts Studio 작업을 비동기 방식으로 처리한다.

초기에는 DB 기반 작업 Queue를 사용한다.

별도의 Redis, Kafka 및 메시지 브로커를 구축하지 않는다.

### 작업 종류

- NORMAL_ANALYSIS
- NORMAL_RENDER
- SHORT_SOURCE_ANALYSIS
- SHORT_TRANSCRIPTION
- SHORT_HIGHLIGHT_ANALYSIS
- SHORT_RENDER
- ZIP_EXPORT

### 작업 상태

- CREATED
- UPLOADING
- READY
- QUEUED
- ANALYZING
- RENDERING
- COMPLETED
- PARTIALLY_COMPLETED
- FAILED
- CANCELLED

### 공통 기능

- 실제 작업 진행률
- 작업 처리 단계
- 시작 및 종료 일시
- 처리 시간
- 오류 코드
- 오류 메시지
- 작업 취소
- 실패 작업 재시도
- 중복 실행 방지
- 중복 요청 방지
- 서버 재시작 후 작업 복구
- 작업 타임아웃
- 프로세스 종료
- 임시 파일 정리

초기 서버 전체 동시 렌더링 작업 수는 1개로 제한한다.

관리자 무제한 생성 정책이 동시 실행 작업 수 무제한을 의미하지 않도록 한다.

일반 영상과 숏폼의 작업 Queue를 공정하게 처리한다.

장시간 관리자 작업으로 인해 다른 작업이 영구적으로 처리되지 않는 문제를 방지한다.

숏폼 여러 개 생성 시 각 숏폼을 순차적으로 처리한다.

일부 숏폼 생성에 실패해도 성공한 결과는 다운로드할 수 있도록 한다.

실패한 숏폼만 재시도할 수 있도록 한다.

관리자 장시간 영상은 구간별 처리 결과를 활용하여 가능한 범위에서 재시도 비용을 줄인다.

초기에는 Polling 방식으로 진행률을 조회한다.

향후 필요 시 SSE를 검토한다.

---

## 29. 파일 저장 및 자동 삭제

사용자 및 프로젝트 단위로 저장 공간을 분리한다.

예시:

- storage/{userId}/{projectId}/originals/
- storage/{userId}/{projectId}/normalized/
- storage/{userId}/{projectId}/temp/
- storage/{userId}/{projectId}/outputs/
- storage/shorts/{sourceId}/original/
- storage/shorts/{sourceId}/audio/
- storage/shorts/{sourceId}/analysis/
- storage/shorts/{projectId}/clips/

서버 파일명은 UUID 등의 안전한 식별자를 사용한다.

원본 파일명은 필요한 경우 DB에 별도로 저장한다.

사용자 파일을 외부 공개 디렉터리에 저장하지 않는다.

### 파일 접근 제어

- 인증 검증
- 회원 승인 상태 검증
- 프로젝트 소유권 검증
- 관리자 전용 데이터 접근 검증
- 인증된 스트리밍
- HTTP Range Request 지원
- 필요한 경우 제한된 만료시간의 다운로드 토큰 사용

### 파일 검증

- 확장자 검사
- 실제 파일 형식 검사
- 파일 용량 검사
- 프로젝트 누적 용량 검사
- 이미지 및 동영상 해상도 검사
- 미디어 재생시간 검사
- 안전한 경로 검사
- Path Traversal 방지
- 비정상 파일 차단

일반 회원은 이용 정책을 적용한다.

관리자는 일반 회원 정책 제한 없이 업로드하되 실제 서버 디스크 용량 및 시스템 안전 한도를 확인한다.

### 파일 보관

기본 보관기간은 24시간으로 설정한다.

관리자가 파일 보관기간을 설정할 수 있도록 한다.

관리자 프로젝트는 필요에 따라 별도 보관 정책을 적용할 수 있도록 한다.

- 사용자 직접 삭제
- 만료 파일 자동 삭제
- 프로젝트 삭제 시 파일 정리
- 실패 작업 임시 파일 정리
- 삭제 결과 DB 반영
- 삭제 실패 시 재시도

실행 중인 작업에서 사용하는 파일은 자동 삭제 대상에서 제외한다.

파일이 만료된 경우 프로젝트 목록에 해당 상태를 표시한다.

---

## 30. AI 및 운영 비용 관리

목표 월 운영비는 30,000원 이내이다.

관리자는 일반 회원 생성 횟수 및 저장 공간 정책을 적용받지 않지만 서비스 전체 AI 예산과 실제 서버 자원은 관리해야 한다.

### 비용 절감 방식

- 이미지 리사이징
- 대표 프레임 분석
- 중복 이미지 분석 결과 캐싱
- 원본 음성 인식 결과 재사용
- 그룹별 AI 분석
- 필요한 데이터만 AI API 전송
- 영상 순차 렌더링
- 임시 파일 자동 정리
- 미리보기 저해상도 생성
- 불필요한 AI 재호출 방지

### 비용 기록

- 사용자 식별자
- 프로젝트 식별자
- 작업 유형
- AI 모델
- AI 요청 횟수
- 입력 및 출력 토큰
- 음성 분석 시간
- 예상 비용
- 요청 일시
- 처리 결과

일반 영상 분석 비용과 숏폼 음성 인식 및 분석 비용을 구분한다.

### 관리자 대량 작업

대량 사진 및 장시간 영상 처리 이전에 다음 정보를 가능한 범위에서 계산한다.

- 예상 AI 요청 횟수
- 예상 음성 분석 시간
- 예상 영상 길이
- 예상 파일 용량
- 예상 임시 저장 공간
- 예상 AI 비용

전체 AI 예산을 초과할 가능성이 있으면 관리자에게 안내한다.

설정된 전체 예산을 초과하는 요청은 차단하거나 관리자가 명시적으로 예산 설정을 변경한 후 실행하도록 한다.

AI 비용 제한은 동시 요청으로 우회하지 못하도록 사전 예약 및 사후 정산 등을 검토한다.

실제 청구 비용과 애플리케이션의 예상 비용이 다를 수 있음을 안내한다.

관리자의 무제한 기능을 실제 무제한 과금 허용으로 구현하지 않는다.

---

## 31. 환경변수 및 Secret 관리

실제 환경변수 및 인증 정보는 GitHub에 절대 업로드하지 않는다.

Private Repository에서도 동일한 정책을 적용한다.

### LOCAL

- .env.local
- IDE 실행 환경변수
- Docker Compose env_file

### TEST

- 테스트 전용 환경변수
- 임시 DB
- 테스트 전용 인증 정보
- 운영 Secret 사용 금지

### PROD

- 운영 서버 외부 환경변수 파일
- 배포 플랫폼 Variables 또는 Secrets
- 최소 접근 권한 적용

GitHub에는 .env.example 및 설정 템플릿만 저장한다.

### 주요 환경변수

Application:

- SPRING_PROFILES_ACTIVE
- PORT
- APP_BASE_URL
- APP_TIMEZONE
- CORS_ALLOWED_ORIGINS

Database:

- DB_URL
- DB_USERNAME
- DB_PASSWORD

JWT:

- JWT_SECRET
- JWT_ISSUER
- JWT_AUDIENCE
- JWT_ACCESS_EXPIRATION
- JWT_REFRESH_EXPIRATION

관리자:

- ADMIN_BOOTSTRAP_ENABLED
- ADMIN_LOGIN_ID
- ADMIN_PASSWORD
- ADMIN_EMAIL

AI:

- AI_ENABLED
- OPENAI_API_KEY
- OPENAI_MODEL
- OPENAI_TRANSCRIPTION_MODEL
- AI_MONTHLY_BUDGET_KRW

영상 처리:

- FFMPEG_PATH
- FFPROBE_PATH
- MAX_RENDER_CONCURRENCY
- RENDER_TIMEOUT_SECONDS
- MIN_FREE_DISK_SPACE_MB

일반 회원 기본 정책:

- DEFAULT_USER_MAX_MEDIA_COUNT
- DEFAULT_USER_MAX_UPLOAD_SIZE_MB
- DEFAULT_USER_MAX_VIDEO_DURATION_SECONDS
- DEFAULT_USER_DAILY_RENDER_LIMIT
- DEFAULT_USER_MONTHLY_RENDER_LIMIT
- DEFAULT_USER_STORAGE_LIMIT_MB

숏폼:

- SHORTS_ENABLED
- SHORTS_TRANSCRIPTION_PROVIDER
- SHORTS_AI_MODEL
- SHORTS_MIN_CLIP_DURATION_SECONDS
- SHORTS_MAX_CLIP_DURATION_SECONDS
- SHORTS_ALLOWED_SOURCE_HOSTS
- SHORTS_DOWNLOAD_TIMEOUT_SECONDS
- SHORTS_MONTHLY_BUDGET_KRW

저장소:

- STORAGE_TYPE
- STORAGE_PATH
- STORAGE_RETENTION_HOURS
- STORAGE_BUCKET
- STORAGE_ACCESS_KEY
- STORAGE_SECRET_KEY

보안:

- COOKIE_SECURE
- COOKIE_SAME_SITE
- LOGIN_RATE_LIMIT
- LOG_LEVEL

실제 필요한 변수만 적용한다.

변수의 필수 여부, 기본값, 사용 목적, 관리 위치 및 단위를 문서화한다.

일반 회원 정책 초기값은 환경변수 또는 초기 데이터로 설정하고 이후 관리자 UI의 정책 설정과 일관되게 동작하도록 한다.

관리자의 무제한 권한을 임의의 매우 큰 환경변수값으로 구현하지 않는다.

### Spring Boot 설정 파일

- application.yml
- application-local.yml
- application-test.yml
- application-prod.yml

실제 민감정보 대신 환경변수를 참조한다.

@ConfigurationProperties 및 Validation을 적용한다.

필수 Secret에 취약한 기본값을 설정하지 않는다.

운영 환경에서 필수 Secret이 누락되면 안전하게 서버 시작을 중단한다.

Spring Boot가 .env 파일을 자동으로 읽는다고 가정하지 않는다.

실행 시 명시적으로 환경변수를 주입한다.

### 프론트엔드

VITE_ 접두사 환경변수는 브라우저 공개 정보로 간주한다.

허용 예시:

- VITE_API_BASE_URL
- VITE_APP_NAME
- VITE_APP_VERSION

DB 비밀번호, JWT Secret, OpenAI API Key 및 관리자 비밀번호를 프론트엔드에 포함하지 않는다.

AI API 호출은 Java 백엔드를 통해서만 수행한다.

### 민감정보 유출 방지

다음 위치에 Secret을 기록하지 않는다.

- 소스코드
- Git Commit
- GitHub Issue
- README
- 개발 문서
- 채팅
- Docker 이미지
- CI/CD 로그
- 애플리케이션 로그

Secret 유출 시 해당 인증 정보를 즉시 폐기 또는 재발급한다.

Git 이력 정리가 필요한 경우 사용자 승인 이후 수행한다.

---

## 32. GitHub 및 형상관리

단일 GitHub Private Repository를 사용한다.

### 브랜치

- main
- feature/*
- fix/*
- hotfix/*

필요한 경우 develop을 추가한다.

소규모 프로젝트에 불필요하게 복잡한 브랜치 전략을 강제하지 않는다.

main 브랜치 Force Push를 금지한다.

기존 Git 이력을 임의로 삭제하지 않는다.

기능 단위로 Commit을 작성한다.

Commit Message는 한국어로 작성한다.

### Git 제외 대상

.gitignore에 다음 내용을 포함한다.

- .env
- .env.*
- .env.example은 예외적으로 허용
- secrets/
- 인증서 및 개인키
- application-secret.yml
- application-secret.yaml
- DB 백업 파일
- storage/
- uploads/
- outputs/
- temp/
- logs/
- *.log
- target/
- dist/
- node_modules/
- .idea/
- *.iml

사용자 사진 및 영상은 GitHub에 등록하지 않는다.

Gitleaks 등의 Secret Scanner를 적용한다.

Git Commit 및 Push 이전에 민감정보를 검사한다.

---

## 33. 프로젝트 디렉터리

다음 구조를 기본으로 사용한다.

- moment-studio/
  - frontend/
  - backend/
  - docs/
  - scripts/
  - docker/
  - nginx/
  - storage/
  - .github/workflows/
  - .gitignore
  - .dockerignore
  - .env.example
  - docker-compose.yml
  - docker-compose.prod.yml
  - README.md
  - AGENTS.md

storage 디렉터리는 Git 관리 대상에서 제외한다.

프론트엔드 및 백엔드 Dockerfile을 적절한 위치에 구성한다.

공통 실행 및 테스트 스크립트를 제공한다.

---

## 34. Docker 구성

Docker Compose를 이용하여 로컬 및 운영 환경을 구성한다.

초기 구성:

- frontend 또는 nginx
- backend
- postgres

FFmpeg 및 필요한 영상 처리 프로그램은 백엔드 컨테이너에 설치한다.

별도의 유료 영상 처리 서버를 구축하지 않는다.

### Docker 보안

- 멀티스테이지 빌드
- 필요한 패키지만 설치
- 가능한 경우 non-root 사용자 실행
- Secret을 Dockerfile ENV 또는 ARG에 하드코딩하지 않는다.
- 실제 환경변수 파일을 이미지에 복사하지 않는다.
- 실행 시점에 환경변수를 주입한다.
- .dockerignore에 민감정보 파일을 등록한다.
- CPU 및 메모리 제한
- Health Check
- 영상 처리 프로세스 관리
- PostgreSQL 외부 포트 공개 금지

PostgreSQL 및 사용자 파일은 Docker Volume 또는 영구 저장소로 관리한다.

재시작 및 재배포로 운영 데이터가 삭제되지 않도록 한다.

운영 환경변수 파일은 Repository 외부에서 관리한다.

Docker 이미지 및 이미지 레이어에 Secret이 포함되지 않았는지 검증한다.

---

## 35. GitHub Actions CI/CD

무료 제공량을 고려하여 불필요한 Workflow 실행을 최소화한다.

### CI

1. Checkout
2. Secret Scanner
3. 프론트엔드 의존성 설치
4. 프론트엔드 Lint 및 테스트
5. 프론트엔드 Build
6. 백엔드 Build
7. 백엔드 단위 테스트
8. 인증 및 권한 테스트
9. PostgreSQL 통합 테스트
10. 일반 영상 생성 테스트
11. 관리자 대량 업로드 정책 테스트
12. 숏폼 생성 테스트
13. 의존성 취약점 검사
14. Docker 이미지 Build
15. Docker 이미지 보안 검사

### CD

1. CI 성공 여부 확인
2. 배포 대상 버전 확인
3. 운영 배포 승인
4. 운영 DB 백업
5. Migration 검토
6. Docker 이미지 배포
7. 운영 환경변수 주입
8. Health Check
9. 주요 API 동작 확인
10. 배포 실패 시 복구

초기 운영 배포는 사용자 승인 또는 수동 실행 방식으로 구성한다.

GitHub Actions Secrets에는 CI/CD에 필요한 인증 정보만 저장한다.

운영 DB 비밀번호, JWT Secret 및 OpenAI API Key는 가능하면 운영 서버에서만 관리한다.

불필요하게 운영 Secret을 CI 환경에 복제하지 않는다.

Actions 권한에 최소 권한 원칙을 적용한다.

테스트 실패 및 Secret 유출 발견 시 운영 배포를 중단한다.

---

## 36. 애플리케이션 보안

다음 보안 기능을 필수 적용한다.

- Spring Security
- JWT 인증
- RBAC
- 관리자 승인 상태 검증
- 소유권 검증
- BCrypt 비밀번호 해시
- Refresh Token Rotation
- 세션 무효화
- HTTPS
- CSRF
- CORS
- Rate Limit
- 입력값 검증
- SQL Injection 방지
- XSS 방지
- Path Traversal 방지
- FFmpeg Command Injection 방지
- SSRF 방지
- 악성 파일 업로드 대응
- 영상 처리 리소스 제한
- Secret 외부 관리
- 민감정보 로그 출력 금지
- 관리자 감사 로그
- 의존성 취약점 검사
- 보안 HTTP Header
- 운영 Actuator 접근 제한

관리자 무제한 정책을 보안 제한 및 시스템 안전 한도 면제로 처리하지 않는다.

보안 테스트를 통과하지 못한 상태에서 운영 배포하지 않는다.

---

## 37. 운영 배포

초기 단일 VPS 구성을 우선 검토한다.

배포 업체 선정 전 다음 내용을 비교한다.

- 월 서버 비용
- CPU
- RAM
- SSD
- 네트워크 전송량
- PostgreSQL 비용
- 파일 저장소 비용
- 백업 비용
- 영상 처리 성능
- 국내 접속 환경
- 초과 과금 정책
- 운영 편의성

관리자의 대량 업로드 및 장시간 영상 생성 성능을 로컬에서 검증한 후 실제 운영 사양을 결정한다.

작은 VPS에서 모든 장시간 영상을 빠르게 처리할 수 있다고 가정하지 않는다.

필요한 경우 순차 처리, 장면별 렌더링 및 인코딩 품질 설정을 조정한다.

### 운영 구성

- Ubuntu
- Docker
- Docker Compose
- Nginx Reverse Proxy
- React 정적 파일
- Spring Boot
- PostgreSQL
- FFmpeg
- HTTPS
- 영구 파일 저장소

도메인 구매는 필수가 아니며 실제 배포 플랫폼의 HTTPS 지원 여부를 고려하여 결정한다.

운영 DB는 외부 인터넷에 공개하지 않는다.

운영 서버 방화벽과 SSH 접근 정책을 구성한다.

### 백업 및 복구

- PostgreSQL 정기 백업
- 암호화된 백업
- 서버 외부 백업
- 복구 테스트
- 애플리케이션 Rollback
- DB Migration 호환성 검토
- 사용자 파일 보관 정책

단일 서버 운영의 장애 위험 및 복구 한계를 문서화한다.

초기 개발 단계에서는 유료 클라우드 서버를 생성하지 않는다.

실제 유료 서비스 가입, 과금 활성화 및 운영 배포는 사용자 승인 이후 수행한다.

---

## 38. 로그 및 운영 모니터링

- 로그인 성공 및 실패
- 회원 상태 변경
- 관리자 ROLE 변경
- 일반 회원 이용 정책 변경
- 관리자 작업 이력
- 일반 영상 생성 작업
- 숏폼 생성 작업
- FFmpeg 오류
- 외부 URL 처리 결과
- AI API 요청 결과
- AI API 사용량
- 파일 자동 정리
- 서버 오류

비밀번호, 토큰, API Key 및 개인 콘텐츠 원문을 로그에 무조건 기록하지 않는다.

로그 보관기간 및 최대 용량을 설정한다.

초기에는 별도의 유료 모니터링 서비스를 구축하지 않는다.

Spring Boot Actuator의 제한된 Health Check 및 서버 기본 모니터링을 활용한다.

---

## 39. 개발 문서

docs 디렉터리에 다음 문서를 작성한다.

- REQUIREMENTS.md: 전체 요구사항
- STORYBOARD.md: 화면별 스토리보드
- ARCHITECTURE.md: 시스템 아키텍처
- DATABASE.md: DB 설계 및 ERD
- API.md: REST API 명세
- SECURITY.md: 보안 정책
- ROLE_MATRIX.md: ROLE 권한 매트릭스
- USAGE_POLICY.md: 일반 회원 및 관리자 이용 정책
- VIDEO_ENGINE.md: 일반 영상 편집 엔진
- SHORTS_STUDIO.md: 관리자 전용 숏폼 기능
- ENVIRONMENT.md: 환경변수 정의
- SECRETS.md: Secret 관리 및 유출 대응
- CICD.md: CI/CD 구성
- TASKS.md: 개발 진행 체크리스트
- TEST.md: 테스트 시나리오 및 결과
- DEPLOYMENT.md: 운영 배포 가이드
- RECOVERY.md: 백업 및 복구 가이드
- COST.md: 운영 비용 및 비용 제한 정책
- CHANGELOG.md: 변경 이력

필요한 경우 Mermaid를 이용하여 ERD, 시스템 아키텍처 및 처리 흐름도를 작성한다.

README.md에는 프로젝트 설치, 실행, 테스트, 관리자 초기화, 환경변수 관리 및 배포 방법을 작성한다.

AGENTS.md에는 프로젝트 기술 스택, 요구사항, 코딩 규칙, 보안 규칙, ROLE 정책, 비용 정책 및 Git 작업 규칙을 작성한다.

TASKS.md에는 개발 단계별 상태를 지속적으로 기록한다.

새로운 Codex 작업에서도 AGENTS.md 및 TASKS.md를 먼저 확인하고 이전 진행 상황에 이어서 개발할 수 있도록 한다.

실제 Secret은 문서에 기록하지 않는다.

---

## 40. 개발 로드맵

### PHASE 1 — 프로젝트 초기화 및 인증

- GitHub Repository 분석
- React 프로젝트 초기화
- Spring Boot 프로젝트 초기화
- PostgreSQL 및 Flyway
- Docker Compose
- 환경변수 분리
- .gitignore 및 .dockerignore
- Secret Scanner
- 공통 UI
- 회원가입
- 로그인
- Spring Security
- JWT
- Refresh Token Rotation
- 관리자 초기 계정
- ROLE 권한 관리
- 회원 승인
- 이용 정지 및 재개
- 인증 및 권한 테스트

완료 기준:

관리자 승인 이후 회원 로그인이 가능하고 ROLE에 따른 접근 제어가 정상 동작해야 한다.

### PHASE 2 — 이용 정책 및 기본 영상 생성

- 일반 회원 기본 이용 정책
- 관리자 일반 정책 면제
- 회원별 이용 한도 설정
- 공통 QuotaService
- 시스템 ResourceGuard
- 프로젝트 생성
- 사진 업로드
- 프로젝트 누적 파일 개수 검증
- 일반 회원 업로드 제한
- 관리자 대량 업로드
- FFmpeg 연동
- 여러 사진의 MP4 변환
- 비동기 영상 생성
- 영상 미리보기
- 영상 다운로드

완료 기준:

일반 회원은 제한 범위 내에서 영상 생성이 가능하고 관리자는 일반 회원 업로드 개수 제한 없이 프로젝트를 생성할 수 있어야 한다.

AI API 없이 기본 영상 생성이 가능해야 한다.

### PHASE 3 — 일반 영상 고급 편집

- 영상 스타일 템플릿
- 배경음악
- 화면 전환
- 확대 및 축소
- 색감 보정
- 영상 길이 설정
- 영상 비율 설정
- 한글 자막
- HEIC 및 HEIF 변환
- 동영상 업로드 및 합성
- 관리자 장시간 영상 생성
- 구간별 렌더링
- 대량 미디어 처리

완료 기준:

관리자가 일반 회원 최대 영상 길이보다 긴 영상을 생성할 수 있어야 한다.

### PHASE 4 — 일반 영상 AI 자동 편집

- OpenAI API 연동
- 사진 분석
- 동영상 대표 프레임 분석
- AI 사진 선별
- 자연어 편집 요청
- 편집 계획 JSON
- AI 자동 영상 길이 결정
- 관리자 대량 콘텐츠 그룹 분석
- 장면별 재생시간 자동 설정
- 자동 자막
- 음악 박자 기반 편집
- AI 비용 제한
- AI 장애 시 템플릿 대체

완료 기준:

일반 회원은 정책 범위 내에서 AI 자동 편집이 가능해야 한다.

관리자는 콘텐츠 분량에 맞게 AI가 장시간 영상을 자동 구성할 수 있어야 한다.

### PHASE 5 — 관리자 전용 AI Shorts Studio

- 관리자 전용 메뉴
- 원본 영상 등록
- 직접 영상 업로드
- 허용된 외부 영상 URL 처리
- YouTube 메타데이터 조회
- SSRF 보안
- 음성 추출
- AI 음성 인식
- 타임스탬프 저장
- 하이라이트 추출
- 숏폼 자동 생성
- 숏폼 개수 직접 입력 및 AI 자동 결정
- 자막 포함 및 미포함
- 세로 영상 변환
- 결과 미리보기
- 개별 다운로드
- ZIP 일괄 다운로드
- 개별 수정 및 재생성
- 실패 숏폼 재시도

완료 기준:

관리자가 하나의 긴 영상으로부터 여러 개의 독립적인 30~60초 숏폼을 실제 생성하고 다운로드할 수 있어야 한다.

### PHASE 6 — 관리자 운영 기능 및 안정화

- 관리자 대시보드
- 일반 회원 기본 정책 관리
- 회원별 정책 변경
- 영상 작업 통합 관리
- 전체 AI 예산 설정
- AI 사용량 통계
- 저장 공간 관리
- 관리자 감사 로그
- 작업 취소 및 재시도
- 파일 자동 삭제
- 회원 탈퇴
- 성능 테스트
- 대량 업로드 테스트
- 장시간 영상 테스트
- 숏폼 통합 테스트
- 보안 테스트

### PHASE 7 — 운영 배포

- 운영 Docker 이미지
- Docker Compose
- Nginx
- GitHub Actions
- 운영 환경변수 분리
- 서버 비용 비교
- 운영 서버 사양 결정
- PostgreSQL 영구 저장
- 사용자 파일 영구 저장
- HTTPS
- 백업 정책
- 보안 검증
- 사용자 승인
- 실제 운영 배포
- 아이폰 Safari 테스트
- PC 테스트
- 일반 영상 생성 검증
- 관리자 장시간 영상 생성 검증
- 숏폼 생성 검증
- 다운로드 및 공유 검증
- 재배포 데이터 유지 검증
- 운영 가이드 작성

완료 기준:

실제 서비스 주소에서 일반 회원과 관리자가 권한에 맞는 서비스를 정상적으로 이용할 수 있어야 한다.

### PHASE 8 — 추후 확장

- PWA
- 상세 타임라인 편집
- 고급 화자 추적
- 고급 인물 자동 크롭
- 대용량 파일 이어 올리기
- 이메일 승인 알림
- 비밀번호 재설정 이메일
- 추가 영상 템플릿
- 외부 Object Storage
- 영상 처리 서버 분리

초기 운영이 안정화된 이후 진행한다.

---

## 41. 필수 테스트

### 인증 및 권한

- 일반 회원가입 시 ROLE_USER 및 PENDING 설정
- 미승인 회원 로그인 차단
- 관리자 승인 후 로그인 성공
- 회원 반려
- 회원 이용 정지
- 기존 JWT 보유 회원의 이용 정지 즉시 반영
- 위조 JWT 차단
- 만료 JWT 차단
- Refresh Token Rotation
- 폐기 토큰 재사용 차단
- 로그아웃 이후 세션 무효화
- ROLE 변경 이후 세션 무효화
- 일반 회원 관리자 API 접근 차단
- 일반 회원 숏폼 API 접근 차단
- 회원가입을 통한 관리자 권한 획득 방지
- 다른 회원 파일 접근 차단
- 마지막 활성 관리자 보호

### 이용 정책

- 일반 회원 사진 및 동영상 합산 50개 업로드
- 일반 회원 51개 업로드 차단
- 여러 번 나누어 업로드하는 제한 우회 차단
- 동시에 업로드하는 제한 우회 차단
- 일반 회원 프로젝트 용량 제한
- 일반 회원 영상 길이 제한
- 일반 회원 AI 자동 길이 제한
- 회원별 개별 정책 우선 적용
- 관리자 기본 업로드 개수 제한 면제
- 관리자 일반 회원 용량 정책 면제
- 관리자 영상 길이 제한 면제
- 관리자 생성 횟수 제한 면제
- 관리자 대량 업로드
- 관리자 장시간 영상 자동 생성
- ROLE 변경 후 이용 정책 반영
- 서버 물리적 안전 한도 검증
- 전체 AI 예산 제한 검증

### 일반 영상 편집

- JPG 및 PNG 업로드
- HEIC 및 HEIF 변환
- MOV 및 MP4 처리
- 다중 사진 영상 합성
- 영상 길이 검증
- 영상 비율 검증
- 배경음악
- 화면 전환
- 한글 자막
- 영상 미리보기
- 다운로드
- 관리자 대량 미디어 처리
- 장시간 영상 구간별 렌더링
- FFmpeg 오류
- 타임아웃
- 작업 취소
- 작업 재시도

### AI

- 정상 AI 응답
- 잘못된 JSON 응답
- API 오류
- API 타임아웃
- API Key 미설정
- AI 이용 한도 초과
- 허용되지 않은 편집 옵션
- 자연어 편집 요청 반영
- AI 자동 영상 길이 판단
- 대량 콘텐츠 그룹 분석
- 일반 회원 정책 범위 검증
- 관리자 장시간 편집 계획 생성
- 템플릿 기반 대체 편집

### AI Shorts Studio

- 관리자 전용 접근
- 원본 영상 업로드
- 허용된 외부 URL 처리
- 잘못된 URL 차단
- 내부 네트워크 접근 차단
- 장시간 원본 분석
- 음성 인식
- 원본 타임스탬프 환산
- AI 하이라이트 추출
- 숏폼 여러 개 생성
- 30~60초 숏폼 길이
- AI 생성 개수 자동 판단
- 개별 숏폼 중복 구간 검증
- 자막 포함 영상
- 자막 미포함 영상
- 한글 자막
- 9:16 세로 영상
- 개별 다운로드
- ZIP 다운로드
- 개별 수정 및 재생성
- 일부 실패 작업 재시도
- 원본 분석 결과 재사용

### 운영 및 보안

- 필수 환경변수 누락 시 안전한 실패
- Git 민감정보 검사
- Docker 이미지 Secret 검사
- 프론트엔드 번들 Secret 검사
- CI/CD 로그 Secret 검사
- CSRF
- CORS
- HTTPS
- Rate Limit
- Path Traversal
- Command Injection
- SSRF
- 서버 디스크 부족 처리
- CPU 및 메모리 제한
- 전체 동시 작업 제한
- 서버 재시작 후 작업 복구
- 운영 데이터 유지
- DB 백업 및 복구
- 파일 자동 삭제
- 아이폰 영상 재생 및 다운로드
- PC 정상 동작

실제 영상 파일을 이용하여 검증한다.

테스트용 파일은 사용 권한이 확보된 파일 또는 직접 생성한 샘플을 사용한다.

테스트하지 못한 항목은 완료 처리하지 않는다.

---

## 42. 개발 작업 규칙

1. 기존 GitHub Repository 및 파일을 먼저 확인한다.
2. 기존 파일을 임의로 삭제하지 않는다.
3. 개발 환경을 확인한다.
4. 요구사항 및 구현 계획을 먼저 문서화한다.
5. 실제 실행 가능한 코드를 작성한다.
6. PHASE 단위로 개발한다.
7. 기능별 빌드 및 테스트를 수행한다.
8. 오류 발생 시 원인을 분석하고 수정한다.
9. 테스트하지 않은 기능을 완료 처리하지 않는다.
10. 가짜 데이터와 실제 동작 기능을 구분한다.
11. 가짜 진행률 및 가짜 성공 응답을 구현하지 않는다.
12. 기능 단위로 Git Commit을 작성한다.
13. Commit Message는 한국어로 작성한다.
14. main 브랜치 Force Push를 금지한다.
15. 환경변수 및 Secret을 Git에 등록하지 않는다.
16. 불필요한 유료 라이브러리를 사용하지 않는다.
17. 개발 중 유료 클라우드 서버를 생성하지 않는다.
18. 중요 설계 변경 및 비용 발생 작업은 사용자 승인을 받는다.
19. 관련 개발 문서를 함께 업데이트한다.
20. TASKS.md에 현재 진행 상태를 기록한다.
21. 후속 작업 시 AGENTS.md 및 TASKS.md를 확인한다.
22. 일반 회원 및 관리자 이용 정책을 서버에서 검증한다.
23. 관리자 정책 면제와 물리적 서버 제한을 구분한다.
24. 기존 기능을 훼손하지 않도록 회귀 테스트를 수행한다.
25. 보안 문제가 있는 상태에서 운영 배포하지 않는다.
26. Secret 값 자체를 채팅에 요청하지 않는다.
27. 운영 데이터 삭제 및 DB 초기화를 사용자 승인 없이 실행하지 않는다.
28. 실제 수행하지 않은 배포 및 외부 서비스 작업을 완료했다고 보고하지 않는다.
29. 불필요한 아키텍처 복잡도를 최소화한다.
30. 사용자도 직접 유지보수할 수 있도록 핵심 구현을 문서화한다.

---

## 43. 단계별 작업 보고

각 PHASE 종료 시 다음 내용을 한국어로 보고한다.

- 현재 PHASE
- 완료 기능
- 진행 중인 기능
- 미구현 기능
- 변경 파일
- DB 변경사항
- API 변경사항
- ROLE 및 이용 정책 변경사항
- 보안 적용사항
- 빌드 결과
- 테스트 결과
- 미검증 항목
- 발생 오류 및 해결 방법
- 추가 환경변수
- Git Commit 정보
- 예상 운영 비용 변화
- 실행 방법
- 다음 작업

TASKS.md 및 CHANGELOG.md에도 진행 내용을 반영한다.

---

## 44. 최초 작업 요청

위 요구사항을 프로젝트의 최종 개발 명세로 사용한다.

최초 작업 범위:

1. GitHub Repository 확인
2. 기존 파일 및 구조 분석
3. Java, Maven, Node.js, Docker 및 FFmpeg 설치 여부 확인
4. 기술 스택 및 라이브러리 검토
5. 전체 요구사항 문서 작성
6. 시스템 아키텍처 설계
7. 화면별 스토리보드 작성
8. 데이터베이스 ERD 설계
9. ROLE 권한 매트릭스 작성
10. 일반 회원 및 관리자 이용 정책 정의
11. REST API 명세 작성
12. 환경변수 및 Secret 관리 정책 작성
13. AGENTS.md 작성
14. TASKS.md 작성
15. React 프로젝트 초기화
16. Spring Boot 프로젝트 초기화
17. PostgreSQL 및 Flyway 구성
18. Docker Compose 구성
19. .gitignore 및 .dockerignore 설정
20. Spring Security 및 JWT 인증 구현
21. 회원가입 및 로그인 구현
22. 관리자 초기 계정 구현
23. 관리자 회원 승인 기능 구현
24. ROLE 기반 접근 제어 구현
25. 실제 빌드 및 테스트
26. 변경사항 및 작업 결과 보고

우선 PHASE 1을 실제로 구현하고 검증한다.

전체 PHASE를 한 번에 무리하게 구현하지 않는다.

코드 예시나 설명만 제공하지 말고 실제 프로젝트 파일을 생성하여 실행 가능한 상태로 구현한다.

초기 개발 과정에서는 유료 서버를 생성하거나 과금을 활성화하지 않는다.

최종적으로 다음 세 가지 핵심 기능이 실제 서비스에서 정상 동작하도록 개발한다.

첫째, 관리자가 승인한 일반 회원이 정해진 업로드 및 이용 한도 내에서 사진과 동영상을 자동 편집하고 MP4 영상을 다운로드한다.

둘째, 관리자가 일반 회원의 파일 개수 및 영상 길이 제한 없이 대량의 사진과 동영상을 등록하고 AI가 콘텐츠에 맞는 영상 길이를 판단하여 장시간 영상을 자동 생성한다.

셋째, 관리자가 하나의 긴 원본 동영상을 등록하면 AI가 의미 있는 하이라이트를 분석하여 여러 개의 30~60초 숏폼을 생성하며, 자막 포함 여부를 선택하고 생성 결과를 개별 또는 일괄 다운로드할 수 있다.

환경변수 및 민감정보는 GitHub와 분리하고, 저비용 단일 운영 서버에서 보안 검증 및 사용자 승인 이후 실제 배포를 완료한다.

현재 지정된 로컬 폴더를 프로젝트 루트 디렉터리로 사용한다.

IntelliJ, Eclipse 등의 IDE에 의존하지 않고 터미널 및 Docker Compose 기반으로 프로젝트를 개발한다.

개발 시작 전 다음 프로그램의 설치 여부와 버전을 확인한다.

- Git
- Java 21
- Node.js
- npm
- Maven
- Docker
- Docker Compose
- FFmpeg

설치되지 않은 프로그램이 있다면 Docker 및 Maven Wrapper 등을 통해 대체 가능한지 먼저 확인한다.

추가 설치가 필요한 경우 설치 방법과 필요성을 안내하고 시스템 변경이 필요한 작업은 사용자 승인 이후 수행한다.

모든 프로젝트 파일은 현재 지정된 폴더 내부에 생성한다.

프로젝트 외부의 기존 파일 및 시스템 설정을 임의로 수정하지 않는다.

GitHub Repository 연결 상태를 확인하고 기존 파일 및 Git 이력을 보존한다.

로컬 실행, 서버 종료, 빌드, 테스트 및 Docker 실행에 필요한 명령어와 스크립트를 제공한다.

IDE 없이도 프로젝트 전체를 실행하고 테스트할 수 있도록 구성한다.

각 개발 단계 완료 후 브라우저에서 실제 구현 화면을 확인할 수 있도록 로컬 실행 주소를 안내한다.

운영 배포 및 비용 발생 작업은 사용자 승인 이후 진행한다.
