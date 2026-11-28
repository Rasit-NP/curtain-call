#!/usr/bin/env bash
# 서버 배포 스크립트(Issue #74, 결정 0244). 배포 서버의 배포 폴더(/opt/curtain-call)에서 Compose를 올리고 되돌린다.
#
# 사용법(배포 사용자 deploy로):
#   server-deploy.sh deploy <커밋> <백엔드 태그> <웹 태그>   배포 스크립트(deploy/deploy.sh)가 ssh로 부른다
#   server-deploy.sh rollback                                사람이 서버에서 직전 배포로 되돌린다(다시 부르면 되돌리기 전으로)
#   server-deploy.sh status                                  지금 배포 기록과 컨테이너 상태
#
# 배포 폴더(DEPLOY_DIR, 기본 /opt/curtain-call)의 파일:
#   .env                  비밀값과 도메인. 서버 준비 스크립트(deploy/setup-server.sh)가 만든다. 이 스크립트는 읽지도 고치지도 않는다.
#   compose.yaml          운영 Compose(deploy/compose.prod.yaml). 배포 때 incoming/에서 옮긴다.
#   server-deploy.sh      이 스크립트. 배포 때 incoming/에서 옮긴다.
#   release               지금 배포: COMMIT, BACKEND(태그), WEB(태그), DEPLOYED_AT
#   release.previous      직전 배포(되돌리기에 쓴다), compose.previous.yaml은 그때의 Compose
#
# - 이미지는 curtain-call-backend:<태그>, curtain-call-web:<태그>로 이미 서버에 있어야 한다(배포 스크립트가 보낸다).
#   지금 배포할 이미지에 :live 태그를 붙이고 compose를 올린다. 이미지가 바뀐 서비스만 다시 만들어진다.
# - compose가 상태 확인(DB pg_isready, 백엔드 HEALTHCHECK)을 기다리다 실패하면 직전 배포로 되돌리고 실패로 끝난다.
# - 지금·직전 배포가 쓰는 이미지만 남기고 나머지 태그는 지운다.
# - macOS 기본 bash(3.2)에서도 돌도록 쓴다(하네스 테스트가 가짜 docker로 실행한다).
set -uo pipefail

DIR="${DEPLOY_DIR:-/opt/curtain-call}"
BACKEND_REPO=curtain-call-backend
WEB_REPO=curtain-call-web
WAIT_TIMEOUT="${COMPOSE_WAIT_TIMEOUT:-300}"

log() { printf '[server] %s\n' "$*"; }
die() {
  printf '[server] 실패: %s\n' "$*" >&2
  exit 1
}

# value <파일> <키>
value() { sed -n "s/^$2=//p" "$1" 2>/dev/null; }

# use_images <백엔드 태그> <웹 태그>: 두 이미지에 :live를 붙인다.
use_images() {
  docker tag "$BACKEND_REPO:$1" "$BACKEND_REPO:live" && docker tag "$WEB_REPO:$2" "$WEB_REPO:live"
}

compose_up() {
  # --wait: 모든 서비스가 running(상태 확인이 있으면 healthy)이 될 때까지 기다리고, 안 되면 실패한다.
  docker compose up --detach --wait --wait-timeout "$WAIT_TIMEOUT" --remove-orphans --quiet-pull
}

show_failure() {
  log "컨테이너 상태:"
  docker compose ps --all || true
  log "백엔드·웹 로그(끝 80줄):"
  docker compose logs --no-color --tail 80 backend web || true
}

# write_release <파일> <커밋> <백엔드 태그> <웹 태그>
write_release() {
  printf 'COMMIT=%s\nBACKEND=%s\nWEB=%s\nDEPLOYED_AT=%s\n' "$2" "$3" "$4" "$(date -u +%Y-%m-%dT%H:%M:%SZ)" > "$1.tmp" &&
    mv "$1.tmp" "$1"
}

# prune: 지금·직전 배포의 태그와 :live만 남기고 두 저장소의 다른 태그를 지운다. 이름 없는 층은 Docker가 정리한다.
prune() {
  local repo key keep tag
  for repo in "$BACKEND_REPO" "$WEB_REPO"; do
    if [ "$repo" = "$BACKEND_REPO" ]; then key=BACKEND; else key=WEB; fi
    keep=" live $(value release "$key") $(value release.previous "$key") "
    for tag in $(docker image ls --format '{{.Tag}}' "$repo" 2>/dev/null | sed 's/.*://'); do
      case "$keep" in
        *" $tag "*) ;;
        *) docker image rm "$repo:$tag" >/dev/null 2>&1 || true ;;
      esac
    done
  done
  docker image prune --force >/dev/null 2>&1 || true
}

cmd_deploy() {
  local commit="${1:-}" backend="${2:-}" web="${3:-}" had_release=0
  [ -n "$commit" ] && [ -n "$backend" ] && [ -n "$web" ] || die "사용법: $0 deploy <커밋> <백엔드 태그> <웹 태그>"
  [ -f .env ] || die "$DIR/.env가 없다. 서버 준비(docs/deploy.md의 deploy/setup-server.sh)가 끝나지 않았다."
  [ -f incoming/compose.yaml ] || die "$DIR/incoming/compose.yaml이 없다(배포 스크립트가 올린다)."
  docker image inspect "$BACKEND_REPO:$backend" >/dev/null 2>&1 || die "이미지가 없다: $BACKEND_REPO:$backend"
  docker image inspect "$WEB_REPO:$web" >/dev/null 2>&1 || die "이미지가 없다: $WEB_REPO:$web"

  [ -f release ] && had_release=1
  if [ -f compose.yaml ]; then cp compose.yaml compose.before.yaml; else rm -f compose.before.yaml; fi
  mv incoming/compose.yaml compose.yaml
  if [ -f incoming/server-deploy.sh ]; then
    mv incoming/server-deploy.sh server-deploy.sh && chmod 755 server-deploy.sh
  fi

  log "배포: 커밋 $commit, $BACKEND_REPO:$backend, $WEB_REPO:$web"
  use_images "$backend" "$web" || die "이미지에 :live 태그를 붙이지 못했다."
  if compose_up; then
    # 이미지나 Compose가 바뀐 배포만 지금 배포를 직전 배포로 넘긴다. 그대로인 배포(문서만 바뀐 병합, 같은 커밋 다시 실행)가
    # 직전 배포를 덮으면 되돌리기가 지금과 같은 판으로 '되돌려' 아무것도 바꾸지 못한다.
    if [ "$had_release" = 1 ] && { [ "$(value release BACKEND)" != "$backend" ] || [ "$(value release WEB)" != "$web" ] ||
      ! cmp -s compose.before.yaml compose.yaml; }; then
      cp release release.previous
      if [ -f compose.before.yaml ]; then mv compose.before.yaml compose.previous.yaml; fi
    fi
    rm -f compose.before.yaml
    write_release release "$commit" "$backend" "$web" || die "배포 기록을 쓰지 못했다."
    prune
    docker compose ps || true
    log "완료: 모든 컨테이너가 상태 확인을 통과했다."
    return 0
  fi

  show_failure
  if [ "$had_release" != 1 ]; then
    die "첫 배포가 상태 확인을 통과하지 못했다. 되돌릴 직전 배포가 없다."
  fi
  log "상태 확인 실패: 직전 배포(커밋 $(value release COMMIT))로 되돌린다."
  if [ -f compose.before.yaml ]; then mv compose.before.yaml compose.yaml; fi
  if use_images "$(value release BACKEND)" "$(value release WEB)" && compose_up; then
    docker compose ps || true
    die "새 배포가 상태 확인을 통과하지 못해 직전 배포로 되돌렸다."
  fi
  show_failure
  die "새 배포가 상태 확인을 통과하지 못했고, 직전 배포로 되돌리지도 못했다. 서버에서 확인해야 한다."
}

cmd_rollback() {
  [ -f release.previous ] || die "직전 배포 기록(release.previous)이 없다."
  [ -f .env ] || die "$DIR/.env가 없다."
  local backend web
  backend="$(value release.previous BACKEND)"
  web="$(value release.previous WEB)"
  log "직전 배포(커밋 $(value release.previous COMMIT))로 되돌린다."
  docker image inspect "$BACKEND_REPO:$backend" >/dev/null 2>&1 || die "이미지가 없다: $BACKEND_REPO:$backend"
  docker image inspect "$WEB_REPO:$web" >/dev/null 2>&1 || die "이미지가 없다: $WEB_REPO:$web"

  cp compose.yaml compose.before.yaml
  if [ -f compose.previous.yaml ]; then cp compose.previous.yaml compose.yaml; fi
  if use_images "$backend" "$web" && compose_up; then
    # 지금과 직전을 바꿔 둔다. 다시 부르면 되돌리기 전으로 간다.
    mv release release.tmp && mv release.previous release && mv release.tmp release.previous
    mv compose.before.yaml compose.previous.yaml
    docker compose ps || true
    log "완료: 커밋 $(value release COMMIT)로 되돌렸다."
    return 0
  fi
  show_failure
  mv compose.before.yaml compose.yaml
  if use_images "$(value release BACKEND)" "$(value release WEB)" && compose_up; then
    die "직전 배포가 상태 확인을 통과하지 못해 지금 배포로 다시 올렸다."
  fi
  show_failure
  die "직전 배포가 상태 확인을 통과하지 못했고, 지금 배포로 다시 올리지도 못했다. 서버에서 확인해야 한다."
}

cmd_status() {
  if [ -f release ]; then cat release; else log "배포 기록이 없다."; fi
  docker compose ps
}

cd "$DIR" || die "배포 폴더가 없다: $DIR"
case "${1:-}" in
  deploy) shift; cmd_deploy "$@" ;;
  rollback) cmd_rollback ;;
  status) cmd_status ;;
  *) die "사용법: $0 deploy <커밋> <백엔드 태그> <웹 태그> | rollback | status" ;;
esac
