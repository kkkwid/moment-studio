#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
umask 077

if [ -e .env.local ]; then
    printf '%s\n' '.env.local 파일이 이미 있습니다.'
    exit 0
fi

db_password=$(openssl rand -hex 24)
jwt_secret=$(openssl rand -base64 48)
admin_password=$(openssl rand -hex 20)

set -C
cat > .env.local <<CONFIG
SPRING_PROFILES_ACTIVE=local
DB_NAME=moment
DB_USERNAME=moment
DB_PASSWORD=$db_password
JWT_SECRET=$jwt_secret
ADMIN_BOOTSTRAP_ENABLED=true
ADMIN_LOGIN_ID=studio-admin
ADMIN_EMAIL=admin@example.test
ADMIN_PASSWORD=$admin_password
COOKIE_SECURE=false
CONFIG
printf '%s\n' '.env.local을 생성했습니다. 첫 로그인에는 파일의 ADMIN_LOGIN_ID와 ADMIN_PASSWORD를 사용하세요.'
