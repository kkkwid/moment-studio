# 백업과 복구

PostgreSQL은 `postgres-data`, 영상은 `media-storage` 볼륨을 사용한다. 운영용 HTTPS 인증서와 설정은 별도의 게이트웨이 볼륨에 저장한다.

## DB와 영상 백업

```sh
./scripts/backup.sh capture /etc/moment-studio/production.env /mnt/encrypted-backups/moment-2026-12-03
```

서비스가 실행 중이고 영상 작업이 없는 상태에서 새 백업 디렉터리를 지정한다. 스크립트는 게이트웨이와 백엔드를 잠시 내린 상태에서 PostgreSQL 덤프, 원본·완성 영상, 릴리스 버전 및 SHA-256 체크섬을 함께 기록한다. 렌더 임시 파일과 업로드 중간 파일은 제외한다. 백업을 마치면 기존 컨테이너를 다시 시작하고 상태를 확인한다.

백업 경로에는 DB와 이용자 영상이 포함된다. 암호화된 디스크에 저장하고, 서버 장애에 대비해 별도의 암호화된 보관 장소에도 복사한다. 운영 설정은 백업에 포함되지 않으므로 JWT 키를 포함한 복구용 설정을 별도 Secret 저장소에 보관한다. 운영에서는 백업 주기 및 보존 기간을 목표 복구 시점에 맞춰 정하고 복구 리허설을 예약한다.

## 격리된 복구 리허설

백업 시점의 릴리스 이미지를 준비한다. 관리자 초기화를 끄고 운영과 다른 HTTP·HTTPS 포트를 지정한 복구 설정을 만든다. 복구 리허설은 루프백 주소에만 바인딩하며 localhost용 내부 인증서를 사용한다.

```sh
COMPOSE_PROJECT_NAME=moment-restore-drill ./scripts/backup.sh restore-test \
  /etc/moment-studio/restore.env /mnt/encrypted-backups/moment-2026-12-03
```

복구는 체크섬을 검증한 뒤 빈 프로젝트에만 적용한다. 로그인, 프로젝트 조회 및 MP4 다운로드를 확인하고 백업 전 파일 해시와 비교한다. 실제 운영 복구에서는 이전 코드의 DB 호환성, 복구 시점 및 데이터 손실 범위를 먼저 확인하고 승인을 받는다.
