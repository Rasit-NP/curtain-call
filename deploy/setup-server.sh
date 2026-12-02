#!/usr/bin/env bash
# 배포 서버 준비(Issue #74, 결정 0243·0244). 새 Lightsail Ubuntu 24.04 VM에서 사람이 sudo로 한 번 실행한다. 다시 실행해도 된다.
# 절차 전체는 docs/deploy.md에 있다.
#
# 사용법: sudo bash setup-server.sh <도메인> '<배포 공개 키 한 줄>' [production|staging]
#   예:   sudo bash setup-server.sh curtaincall.example.com 'ssh-ed25519 AAAA... curtain-call-deploy'
#         sudo bash setup-server.sh staging.curtaincall.example.com 'ssh-ed25519 AAAA... curtain-call-staging-deploy' staging
#   세 번째 값은 서버 종류다(없으면 production). staging이면 화면에 테스트 서버 안내를 띄우고 검색 엔진이 수집하지 않게 한다(Issue #143).
#
# 하는 일:
#   1. 스왑 2GB(2GB 메모리에 JVM·PostgreSQL·Caddy가 함께 돈다. 이미지를 받는 동안 메모리가 모자라 멈추지 않게)
#   2. Docker와 Compose 설치(Ubuntu 저장소의 docker.io, docker-compose-v2. 보안 갱신은 자동 업데이트가 받는다)
#   3. 배포 사용자 deploy: docker 그룹(= 사실상 관리자 권한), 비밀번호 로그인 없음, authorized_keys에는 이 배포 키 하나만
#      'restrict'(포트·에이전트 포워딩, 터미널 할당 금지)를 붙여 둔다. 다시 실행하면 키를 이 키로 바꾼다.
#   4. 배포 폴더 /opt/curtain-call(deploy 소유)와 .env: 도메인, 서버 종류, 이 서버에서 무작위로 만든 DB 비밀번호와 JWT 서명 키.
#      .env가 이미 있으면 비밀값은 그대로 두고(바꾸면 기존 DB에 접속하지 못한다) 도메인과 서버 종류만 바꾼다. 값은 화면에 출력하지 않는다.
#      그래서 스테이징 서버에서 실행하면 비밀값은 저절로 운영과 다르다.
#      토스페이먼츠 테스트 키(TOSS_CLIENT_KEY, TOSS_SECRET_KEY, Issue #147)는 이 스크립트가 만들 수 없어 사람이 .env 맨 아래에 더한다
#      (docs/deploy.md '토스페이먼츠 테스트 키'). 스크립트는 그 줄을 쓰지 않고, 다시 실행해도 그대로 둔다.
#   5. SSH 비밀번호 로그인과 root 로그인을 끈다(키 로그인만).
#   6. 서버 호스트 키 지문을 출력한다. GitHub Secret DEPLOY_SSH_KNOWN_HOSTS를 만들 때 대조한다.
#      .env에 토스 테스트 키가 없거나 비어 있으면 맨 끝에 그 이름을 알린다(값은 출력하지 않는다).
#
# systemd가 없는 곳(컨테이너에서 이 스크립트를 시험할 때)에서는 스왑, 서비스 시작, sshd 설정 다시 읽기를 건너뛴다.
set -euo pipefail

DEPLOY_USER=deploy
DEPLOY_DIR=/opt/curtain-call
SWAP_FILE=/swapfile
SWAP_SIZE=2G

log() { printf '[setup] %s\n' "$*"; }
die() {
  printf '[setup] 실패: %s\n' "$*" >&2
  exit 1
}

# >>> env-file 함수: .env를 만들고 고친다. scripts/harness.test.sh가 이 줄과 끝 표식 줄 사이를 꺼내 root·apt 없이 시험한다.
# 여기에는 함수만 둔다(log·die는 위에 있다). macOS와 Ubuntu에서 똑같이 돌게 GNU 전용 옵션(sed -i 등)을 쓰지 않는다.

# set_env_value <.env> <키> <값>: 그 키의 줄을 제자리에서 바꾸거나 없으면 맨 아래에 더한다. 이미 그 값이면 1을 돌려준다.
# 다른 줄(비밀값, 사람이 더한 토스 테스트 키, 주석)은 한 바이트도 바꾸지 않는다. 같은 폴더의 임시 파일(600)에 쓴 뒤 바꿔 넣는다.
set_env_value() {
  local file="$1" key="$2" value="$3" tmp
  if grep -qxF "${key}=${value}" "$file"; then
    return 1
  fi
  tmp="$(mktemp "${file}.XXXXXX")" || die "${file} 옆에 임시 파일을 만들지 못했다."
  if ! awk -v key="$key" -v value="$value" '
    index($0, key "=") == 1 { print key "=" value; found = 1; next }
    { print }
    END { if (!found) print key "=" value }
  ' "$file" > "$tmp" || ! mv "$tmp" "$file"; then
    rm -f "$tmp"
    die "${file}의 ${key}를 바꾸지 못했다. 원래 파일은 그대로다."
  fi
}

# prepare_env_file <.env> <도메인> <서버 종류>: 배포 폴더의 .env를 만들거나 고친다. 값은 출력하지 않는다.
# - 없으면 도메인, 서버 종류, 이 서버에서 무작위로 만든 DB 비밀번호와 JWT 서명 키로 만든다(600).
#   토스 테스트 키 줄은 쓰지 않는다. 스크립트가 만들 수 없고, 빈 줄을 미리 두면 사람이 맨 아래에 더할 때 같은 이름이 둘이 된다.
# - 있으면 도메인과 서버 종류 줄만 바꾸거나 더한다. 비밀값과 사람이 더한 토스 테스트 키는 그대로 둔다.
prepare_env_file() {
  local file="$1" domain="$2" environment="$3" changed=0
  if [ -f "$file" ]; then
    if set_env_value "$file" CURTAINCALL_DOMAIN "$domain"; then
      changed=1
      log "${file}의 도메인을 ${domain}로 바꿨다."
    fi
    if set_env_value "$file" CURTAINCALL_ENVIRONMENT "$environment"; then
      changed=1
      log "${file}의 서버 종류를 ${environment}로 바꿨다."
    fi
    if [ "$changed" = 1 ]; then
      log "비밀값과 토스 테스트 키는 그대로 둔다. 다음 배포부터 바뀐 값을 쓴다."
    else
      log "${file}가 이미 있다. 그대로 둔다."
    fi
  else
    log "${file}를 만든다(DB 비밀번호와 JWT 서명 키는 이 서버에서 무작위로 만들고 출력하지 않는다)."
    (
      umask 077
      {
        echo "# 운영 Compose가 읽는 값(이름은 저장소의 .env.example). deploy/setup-server.sh가 만들었다."
        echo "# DB_PASSWORD를 바꾸면 이미 만든 DB에 접속하지 못한다(DB 볼륨은 처음 비밀번호를 기억한다)."
        echo "# 토스페이먼츠 테스트 키 두 줄은 사람이 맨 아래에 더한다(docs/deploy.md '토스페이먼츠 테스트 키')."
        echo "CURTAINCALL_DOMAIN=$domain"
        echo "CURTAINCALL_ENVIRONMENT=$environment"
        echo "DB_PASSWORD=$(openssl rand -hex 24)"
        echo "JWT_SECRET=$(openssl rand -hex 32)"
      } > "$file"
    )
  fi
}

# remind_toss_keys <.env>: 토스 테스트 키가 없거나 비어 있으면 그 이름만 알린다(값은 출력하지 않는다).
# 없으면 토스 결제를 담은 백엔드를 배포할 때 Compose가 백엔드를 띄우지 않는다(deploy/compose.prod.yaml).
remind_toss_keys() {
  local file="$1" name missing=""
  for name in TOSS_CLIENT_KEY TOSS_SECRET_KEY; do
    grep -q "^${name}=." "$file" || missing="${missing} ${name}"
  done
  if [ -n "$missing" ]; then
    log "주의: ${file}에 토스 테스트 키가 없거나 비어 있다(${missing# }). docs/deploy.md '토스페이먼츠 테스트 키'대로 맨 아래에 더한다."
    log "주의: 더하지 않으면 토스 결제를 담은 백엔드의 배포가 실패한다. 키 값은 대화·저장소·PR에 붙여 넣지 않는다."
  fi
}
# <<< env-file 함수 끝

domain="${1:-}"
pubkey="${2:-}"
environment="${3:-production}"
if [ -z "$domain" ] || [ -z "$pubkey" ]; then
  echo "사용법: sudo bash $0 <도메인> '<배포 공개 키 한 줄>' [production|staging]" >&2
  exit 2
fi
case "$environment" in
  production | staging) ;;
  *) die "서버 종류는 production 또는 staging이다. 받은 값: $environment" ;;
esac
case "$domain" in
  *[!a-z0-9.-]* | .* | *. | "") die "도메인은 소문자·숫자·점·하이픈만 쓴다(https:// 없이). 받은 값: $domain" ;;
esac
case "$pubkey" in
  ssh-ed25519\ * | ecdsa-sha2-*\ * | ssh-rsa\ *) ;;
  *) die "공개 키는 'ssh-ed25519 AAAA...' 형식의 한 줄이다(개인 키가 아니다)." ;;
esac
[ "$(printf '%s' "$pubkey" | wc -l | tr -d ' ')" = 0 ] || die "공개 키는 한 줄이어야 한다."
[ "$(id -u)" = 0 ] || die "sudo로 실행한다."
# shellcheck disable=SC1091
. /etc/os-release
[ "${ID:-}" = ubuntu ] || die "Ubuntu에서 실행한다(지금: ${ID:-알 수 없음})."
[ "${VERSION_ID:-}" = 24.04 ] || log "주의: Ubuntu 24.04에서 확인한 스크립트다(지금: ${VERSION_ID:-알 수 없음})."

has_systemd=0
[ -d /run/systemd/system ] && has_systemd=1

# 1. 스왑
if [ "$has_systemd" = 1 ]; then
  if [ -n "$(swapon --show --noheadings 2>/dev/null)" ]; then
    log "스왑이 이미 있다: $(swapon --show --noheadings | awk '{print $1, $3}' | tr '\n' ' ')"
  else
    log "스왑 ${SWAP_SIZE}를 만든다: $SWAP_FILE"
    fallocate -l "$SWAP_SIZE" "$SWAP_FILE"
    chmod 600 "$SWAP_FILE"
    mkswap "$SWAP_FILE" >/dev/null
    swapon "$SWAP_FILE"
    grep -q "^$SWAP_FILE " /etc/fstab || echo "$SWAP_FILE none swap sw 0 0" >> /etc/fstab
  fi
  # 메모리가 남아 있으면 스왑을 덜 쓴다.
  echo 'vm.swappiness=10' > /etc/sysctl.d/60-curtain-call.conf
  sysctl --quiet --load /etc/sysctl.d/60-curtain-call.conf
else
  log "systemd가 없어 스왑을 건너뛴다(컨테이너에서 시험하는 경우)."
fi

# 2. Docker와 Compose
log "Docker와 Compose를 설치한다(docker.io, docker-compose-v2)."
export DEBIAN_FRONTEND=noninteractive
apt-get update -qq
apt-get install -y -qq docker.io docker-compose-v2 openssl unattended-upgrades >/dev/null
if [ "$has_systemd" = 1 ]; then
  systemctl enable --now docker >/dev/null 2>&1
fi

# 3. 배포 사용자와 키
if id "$DEPLOY_USER" >/dev/null 2>&1; then
  log "배포 사용자 ${DEPLOY_USER}가 이미 있다."
else
  log "배포 사용자 ${DEPLOY_USER}를 만든다(비밀번호 없음, 키 로그인만)."
  useradd --create-home --shell /bin/bash "$DEPLOY_USER"
fi
passwd --lock "$DEPLOY_USER" >/dev/null
usermod --append --groups docker "$DEPLOY_USER"
home="$(getent passwd "$DEPLOY_USER" | cut -d: -f6)"
install -d -m 700 -o "$DEPLOY_USER" -g "$DEPLOY_USER" "$home/.ssh"
printf 'restrict %s\n' "$pubkey" > "$home/.ssh/authorized_keys"
chown "$DEPLOY_USER:$DEPLOY_USER" "$home/.ssh/authorized_keys"
chmod 600 "$home/.ssh/authorized_keys"
log "배포 키를 등록했다: $home/.ssh/authorized_keys (restrict)"

# 4. 배포 폴더와 .env
install -d -m 750 -o "$DEPLOY_USER" -g "$DEPLOY_USER" "$DEPLOY_DIR"
env_file="$DEPLOY_DIR/.env"
prepare_env_file "$env_file" "$domain" "$environment"
chown "$DEPLOY_USER:$DEPLOY_USER" "$env_file"
chmod 600 "$env_file"

# 5. SSH: 키 로그인만. sshd는 같은 설정이 여러 번 나오면 먼저 읽은 값을 쓰므로 앞 번호로 둔다.
cat > /etc/ssh/sshd_config.d/10-curtain-call.conf <<'EOF'
# deploy/setup-server.sh가 만들었다(Issue #74, 결정 0243). 키 로그인만 받는다.
PasswordAuthentication no
KbdInteractiveAuthentication no
PermitRootLogin no
EOF
if [ "$has_systemd" = 1 ]; then
  sshd -t || die "sshd 설정 검사가 실패했다. /etc/ssh/sshd_config.d/10-curtain-call.conf를 확인한다."
  systemctl try-reload-or-restart ssh
fi

# 6. 결과
log "완료(서버 종류: ${environment})."
log "Docker: $(docker --version 2>/dev/null || echo '설치됨(데몬 확인 필요)'), $(docker compose version 2>/dev/null || echo 'compose 확인 필요')"
log "배포 폴더: $DEPLOY_DIR ($(stat -c '%U %a' "$DEPLOY_DIR")), .env: $(stat -c '%U %a' "$env_file"), 들어 있는 이름: $(sed -n 's/=.*//p' "$env_file" | grep -v '^#' | tr '\n' ' ')"
log "서버 호스트 키 지문(GitHub Secret DEPLOY_SSH_KNOWN_HOSTS를 만들 때 ssh-keyscan 결과와 대조한다):"
key=/etc/ssh/ssh_host_ed25519_key.pub
if [ -f "$key" ]; then ssh-keygen -lf "$key"; else log "주의: ${key}가 없다. 서버의 SSH 호스트 키를 확인한다."; fi
# 토스 테스트 키는 사람이 더한다. 잊지 않게 맨 끝에 알린다.
remind_toss_keys "$env_file"
