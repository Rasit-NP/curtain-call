#!/usr/bin/env bash
# 배포 스크립트(Issue #74, 결정 0244·0261). CD 워크플로(.github/workflows/cd.yml)가 같은 워크플로의 verify를 통과한 커밋에서 부른다.
# 운영 서버는 deploy 잡이 main 커밋으로(DEPLOY_TARGET=production), 스테이징 서버는 deploy-staging 잡이 develop 커밋으로(DEPLOY_TARGET=staging) 부른다(Issue #143).
# 두 대상의 과정은 같다. 다른 것은 서버·도메인(GitHub 환경의 값)과 아래 0·2·5번의 대상 확인이다.
#
# 하는 일(러너에서):
#   0. 대상과 도메인이 맞는지 본다: 스테이징 도메인은 staging.으로 시작하고, 운영 도메인은 그렇지 않다(환경의 접속 정보가 엇갈리지 않게).
#   1. 이미지 태그를 정한다: backend/·frontend/ 폴더의 git 트리 해시 12자리. 폴더 내용이 같으면 태그도 같다.
#   2. 서버의 배포 기록(release)을 읽어, 더 새 커밋이 이미 배포돼 있으면 건너뛴다(늦게 끝난 이전 커밋의 배포가 서버를 옛 판으로 돌리지 않게).
#      서버 종류(.env의 CURTAINCALL_ENVIRONMENT=staging 여부)가 대상과 다르면 서버를 바꾸지 않고 멈춘다.
#   3. 서버에 없는 이미지만 만든다. 백엔드 이미지는 backend/scripts/check-image.sh로 확인한 뒤(결정 0215) 보낸다.
#      이미지는 보관소 없이 docker save | gzip | ssh 'gunzip | docker load'로 보낸다(결정 0242).
#   4. 운영 Compose와 서버 배포 스크립트를 서버에 올리고 server-deploy.sh deploy를 부른다.
#      서버는 compose를 올려 상태 확인(DB pg_isready, 백엔드 HEALTHCHECK)을 기다리고, 실패하면 직전 배포로 되돌린 뒤 실패로 끝난다.
#   5. 공개 주소로 화면(https://<도메인>/)과 API(https://<도메인>/api/performances)를 확인한다. 실패하면 이 스크립트가 실패한다.
#      스테이징 화면은 검색 노출 막기 헤더(X-Robots-Tag: noindex)와 테스트 서버 표시(<meta name="curtaincall-environment" content="staging">)가 있어야 하고,
#      운영 화면에는 둘 다 없어야 한다(운영이 검색에서 빠지지 않게).
#
# 환경변수:
#   DEPLOY_TARGET             대상: production(운영) 또는 staging(스테이징). 필수
#   DEPLOY_HOST               서버 주소(고정 IP). 필수
#   DEPLOY_DOMAIN             공개 도메인(예: curtaincall.example.com, 스테이징은 staging.curtaincall.example.com). 필수
#   DEPLOY_SSH_KEY_FILE       배포 전용 SSH 개인 키 파일. 필수
#   DEPLOY_KNOWN_HOSTS_FILE   서버 호스트 키를 적은 known_hosts 파일. 필수. 여기 없는 호스트 키는 받아들이지 않는다(결정 0243)
#   DEPLOY_USER               서버의 배포 사용자(기본 deploy, deploy/setup-server.sh가 만든다)
#   DEPLOY_DIR                서버의 배포 폴더(기본 /opt/curtain-call)
#   PUBLIC_CHECK_TIMEOUT      공개 주소 확인을 기다리는 시간(초, 기본 180). 첫 배포는 인증서 발급을 기다린다
#   PUBLIC_CHECK_INTERVAL     공개 주소 확인 간격(초, 기본 5)
#   DEPLOY_PLATFORM           이미지의 CPU 종류(기본 linux/amd64, Lightsail VM). 다른 CPU의 기계에서 서버를 흉내 내 시험할 때만 바꾼다
#
# 비밀값을 출력하지 않는다. 서버의 .env에서는 서버 종류 한 줄이 있는지만 보고, DB 비밀번호와 JWT 서명 키는 읽지 않는다.
# macOS 기본 bash(3.2)에서도 돌도록 쓴다(하네스 테스트가 가짜 docker·ssh·curl로 실행한다).
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT" || exit 1

DEPLOY_USER="${DEPLOY_USER:-deploy}"
DEPLOY_DIR="${DEPLOY_DIR:-/opt/curtain-call}"
PUBLIC_CHECK_TIMEOUT="${PUBLIC_CHECK_TIMEOUT:-180}"
PUBLIC_CHECK_INTERVAL="${PUBLIC_CHECK_INTERVAL:-5}"
DEPLOY_PLATFORM="${DEPLOY_PLATFORM:-linux/amd64}"
BACKEND_REPO=curtain-call-backend
WEB_REPO=curtain-call-web

log() { printf '[deploy] %s\n' "$*"; }

case "${DEPLOY_TARGET:-}" in
  production) TARGET_LABEL="운영(production)" ;;
  staging) TARGET_LABEL="스테이징(staging)" ;;
  *) TARGET_LABEL="알 수 없음(DEPLOY_TARGET=${DEPLOY_TARGET:-없음})" ;;
esac

# summary <결과> <설명>: 워크플로가 실행 화면 요약으로 옮기는 부분('===== 배포 요약'부터 끝까지)
summary() {
  echo
  echo "===== 배포 요약 ====="
  echo "대상: $TARGET_LABEL"
  echo "커밋: ${COMMIT:-?}"
  echo "백엔드 이미지: ${BACKEND_IMAGE:-?} (${BACKEND_ACTION:--})"
  echo "웹 이미지: ${WEB_IMAGE:-?} (${WEB_ACTION:--})"
  echo "공개 주소: https://${DEPLOY_DOMAIN:-?}/"
  echo "결과: $1"
  [ -z "${2:-}" ] || echo "$2"
}

fail() {
  printf '[deploy] 실패: %s\n' "$*" >&2
  summary "실패" "$*"
  exit 1
}

missing=""
for name in DEPLOY_TARGET DEPLOY_HOST DEPLOY_DOMAIN DEPLOY_SSH_KEY_FILE DEPLOY_KNOWN_HOSTS_FILE; do
  eval "v=\${$name:-}"
  # shellcheck disable=SC2154  # v는 위 eval이 정한다
  [ -n "$v" ] || missing="$missing $name"
done
[ -z "$missing" ] || fail "필요한 환경변수가 없다:$missing (docs/deploy.md의 GitHub 설정)"

# 0. 대상과 도메인. 운영과 스테이징은 같은 이름의 값을 각자의 GitHub 환경에 둔다. 엇갈려 들어가면 서버에 접속하기 전에 멈춘다.
case "$DEPLOY_TARGET" in
  production | staging) ;;
  *) fail "DEPLOY_TARGET은 production 또는 staging이다. 받은 값: $DEPLOY_TARGET" ;;
esac
case "$DEPLOY_TARGET-$DEPLOY_DOMAIN" in
  staging-staging.*) ;;
  staging-*) fail "도메인 ${DEPLOY_DOMAIN}는 스테이징 주소가 아니다(staging.으로 시작한다). staging 환경의 변수 DEPLOY_DOMAIN을 확인한다." ;;
  production-staging.*) fail "도메인 ${DEPLOY_DOMAIN}는 운영 주소가 아니다(스테이징 주소다). production 환경의 변수 DEPLOY_DOMAIN을 확인한다." ;;
esac

remote() {
  ssh -i "$DEPLOY_SSH_KEY_FILE" -o IdentitiesOnly=yes -o BatchMode=yes \
    -o StrictHostKeyChecking=yes -o UserKnownHostsFile="$DEPLOY_KNOWN_HOSTS_FILE" \
    -o ConnectTimeout=20 -o ServerAliveInterval=15 -o ServerAliveCountMax=4 \
    "$DEPLOY_USER@$DEPLOY_HOST" "$@"
}

COMMIT="$(git rev-parse HEAD)" || fail "커밋을 알 수 없다."
BACKEND_TAG="$(git rev-parse --short=12 HEAD:backend)" || fail "backend/ 폴더가 없다."
WEB_TAG="$(git rev-parse --short=12 HEAD:frontend)" || fail "frontend/ 폴더가 없다."
BACKEND_IMAGE="$BACKEND_REPO:$BACKEND_TAG"
WEB_IMAGE="$WEB_REPO:$WEB_TAG"
log "대상 ${TARGET_LABEL}, 커밋 $COMMIT: $BACKEND_IMAGE, $WEB_IMAGE"

# 2. 서버 상태: 서버 준비 여부, 서버 종류, 배포한 커밋, 서버에 없는 이미지
state="$(remote "cd '$DEPLOY_DIR' 2>/dev/null || { echo NO_DIR; exit 0; }
  [ -f .env ] || echo NO_ENV
  grep -qx 'CURTAINCALL_ENVIRONMENT=staging' .env 2>/dev/null && echo SERVER_STAGING
  sed -n 's/^COMMIT=/DEPLOYED /p' release 2>/dev/null
  for i in '$BACKEND_IMAGE' '$WEB_IMAGE'; do docker image inspect \"\$i\" >/dev/null 2>&1 || echo \"MISSING \$i\"; done")" ||
  fail "서버에 접속하지 못했다(DEPLOY_HOST, SSH 키, known_hosts, 서버 방화벽 22번을 확인한다)."
case "$state" in
  *NO_DIR*) fail "서버에 ${DEPLOY_DIR}가 없다. 서버 준비(docs/deploy.md의 deploy/setup-server.sh)가 끝나지 않았다." ;;
  *NO_ENV*) fail "서버에 $DEPLOY_DIR/.env가 없다. 서버 준비(docs/deploy.md의 deploy/setup-server.sh)가 끝나지 않았다." ;;
esac
# 서버 종류가 대상과 다르면(운영 서버의 접속 정보가 staging 환경에 들어간 경우 등) 이미지를 보내거나 서버를 바꾸지 않는다.
server_kind=production
case "$state" in *SERVER_STAGING*) server_kind=staging ;; esac
if [ "$server_kind" != "$DEPLOY_TARGET" ]; then
  if [ "$DEPLOY_TARGET" = staging ]; then
    fail "서버가 스테이징으로 준비되지 않았다(서버 .env에 CURTAINCALL_ENVIRONMENT=staging이 없다). staging 환경의 DEPLOY_HOST가 스테이징 서버인지 확인하고, 맞으면 서버 준비 스크립트를 마지막 값 staging으로 다시 실행한다(docs/deploy.md '스테이징 서버')."
  fi
  fail "운영 대상인데 스테이징으로 준비된 서버다(서버 .env의 CURTAINCALL_ENVIRONMENT=staging). production 환경의 DEPLOY_HOST를 확인한다."
fi

deployed="$(printf '%s\n' "$state" | sed -n 's/^DEPLOYED //p')"
if [ -n "$deployed" ] && [ "$deployed" != "$COMMIT" ]; then
  if git merge-base --is-ancestor "$COMMIT" "$deployed" 2>/dev/null; then
    log "서버에 더 새 커밋 ${deployed}가 배포돼 있다. 이 커밋은 배포하지 않는다."
    BACKEND_ACTION="건너뜀"; WEB_ACTION="건너뜀"
    summary "건너뜀" "서버에 이 커밋보다 새 커밋($deployed)이 이미 배포돼 있다."
    exit 0
  fi
  git cat-file -e "$deployed^{commit}" 2>/dev/null ||
    log "경고: 서버에 배포된 커밋 ${deployed}를 이 저장소 이력에서 찾지 못했다. 그대로 배포한다."
fi

# 3. 서버에 없는 이미지만 만들어 보낸다.
to_send=""
BACKEND_ACTION="서버에 있음"
WEB_ACTION="서버에 있음"
if printf '%s\n' "$state" | grep -qxF "MISSING $BACKEND_IMAGE"; then
  log "백엔드 이미지를 만든다: $BACKEND_IMAGE"
  docker build --platform "$DEPLOY_PLATFORM" --label "org.opencontainers.image.revision=$COMMIT" --tag "$BACKEND_IMAGE" backend ||
    fail "백엔드 이미지를 만들지 못했다."
  log "백엔드 이미지를 확인한다(backend/scripts/check-image.sh)."
  SKIP_BUILD=1 CHECK_IMAGE="$BACKEND_IMAGE" backend/scripts/check-image.sh || fail "백엔드 이미지 확인이 실패했다. 서버에 올리지 않는다."
  to_send="$to_send $BACKEND_IMAGE"
  BACKEND_ACTION="새로 만듦"
fi
if printf '%s\n' "$state" | grep -qxF "MISSING $WEB_IMAGE"; then
  log "웹 이미지를 만든다: $WEB_IMAGE"
  docker build --platform "$DEPLOY_PLATFORM" --label "org.opencontainers.image.revision=$COMMIT" --tag "$WEB_IMAGE" frontend ||
    fail "웹 이미지를 만들지 못했다."
  to_send="$to_send $WEB_IMAGE"
  WEB_ACTION="새로 만듦"
fi
if [ -n "$to_send" ]; then
  log "서버로 보낸다:$to_send"
  # shellcheck disable=SC2086  # 이미지 이름은 공백 없는 이름:태그 목록이다
  docker save $to_send | gzip -1 | remote "gunzip | docker load" || fail "이미지를 서버로 보내지 못했다."
else
  log "서버에 두 이미지가 모두 있다. 보낼 이미지가 없다."
fi

# 4. 운영 Compose와 서버 배포 스크립트를 올리고 서버에서 배포한다.
remote "mkdir -p '$DEPLOY_DIR/incoming' && cat > '$DEPLOY_DIR/incoming/compose.yaml'" < deploy/compose.prod.yaml ||
  fail "운영 Compose를 올리지 못했다."
remote "cat > '$DEPLOY_DIR/incoming/server-deploy.sh'" < deploy/server-deploy.sh ||
  fail "서버 배포 스크립트를 올리지 못했다."
remote "DEPLOY_DIR='$DEPLOY_DIR' bash '$DEPLOY_DIR/incoming/server-deploy.sh' deploy '$COMMIT' '$BACKEND_TAG' '$WEB_TAG'" ||
  fail "서버에서 배포하지 못했다(위 [server] 줄에 컨테이너 상태와 로그가 있다). 직전 배포가 있었으면 되돌렸다."

# 5. 공개 주소 확인. 첫 배포는 Caddy가 인증서를 받는 동안 실패할 수 있어 기다리며 다시 본다.
# check_site_kind <헤더와 본문>: 화면이 대상에 맞는 종류인지 본다. 맞지 않으면 SITE_PROBLEM에 이유를 두고 1을 돌려준다.
check_site_kind() {
  local robots=없음 marker=없음
  printf '%s\n' "$1" | tr -d '\r' | grep -qiE '^x-robots-tag:.*noindex' && robots=있음
  case "$1" in *'name="curtaincall-environment" content="staging"'*) marker=있음 ;; esac
  if [ "$DEPLOY_TARGET" = staging ] && [ "${robots}${marker}" != 있음있음 ]; then
    SITE_PROBLEM="스테이징 화면에 검색 노출 막기 헤더(X-Robots-Tag: noindex, ${robots})와 테스트 서버 표시(curtaincall-environment=staging, ${marker})가 함께 있어야 한다. 서버 .env의 CURTAINCALL_ENVIRONMENT와 웹 이미지(frontend/Caddyfile)를 확인한다. 서버의 컨테이너는 상태 확인을 통과했다."
    return 1
  fi
  if [ "$DEPLOY_TARGET" = production ] && [ "${robots}${marker}" != 없음없음 ]; then
    SITE_PROBLEM="운영 화면에 검색 노출 막기 헤더(X-Robots-Tag: noindex, ${robots})나 스테이징 표시(curtaincall-environment=staging, ${marker})가 있다. 운영이 검색에서 빠진다. 서버 .env의 CURTAINCALL_ENVIRONMENT와 웹 이미지(frontend/Caddyfile)를 확인한다."
    return 1
  fi
}
# check_public: 0 통과, 1 아직 응답하지 않음(다시 본다), 2 응답했지만 화면 종류가 대상과 다름(다시 보지 않는다)
check_public() {
  local page type
  page="$(curl -fsS --max-time 10 -D - "https://$DEPLOY_DOMAIN/")" || return 1
  case "$page" in *'<div id="root">'*) ;; *) echo "화면 응답에 <div id=\"root\">가 없다" >&2; return 1 ;; esac
  type="$(curl -fsS --max-time 10 -o /dev/null -w '%{content_type}' "https://$DEPLOY_DOMAIN/api/performances")" || return 1
  case "$type" in application/json*) ;; *) echo "API 응답의 Content-Type이 JSON이 아니다: $type" >&2; return 1 ;; esac
  check_site_kind "$page" || return 2
}
log "공개 주소를 확인한다: https://$DEPLOY_DOMAIN/ , https://$DEPLOY_DOMAIN/api/performances"
start="$(date +%s)"
SITE_PROBLEM=""
while :; do
  check_public
  case $? in
    0) break ;;
    2) fail "공개 주소 확인 실패: $SITE_PROBLEM" ;;
  esac
  if [ $(($(date +%s) - start)) -ge "$PUBLIC_CHECK_TIMEOUT" ]; then
    fail "공개 주소 확인 실패: ${PUBLIC_CHECK_TIMEOUT}초 안에 화면과 API가 응답하지 않았다(DNS, 인증서, 서버 방화벽 80·443을 확인한다). 서버의 컨테이너는 상태 확인을 통과했다."
  fi
  sleep "$PUBLIC_CHECK_INTERVAL"
done
log "공개 주소가 화면과 API로 응답한다(화면 종류: ${TARGET_LABEL})."
summary "배포함"
