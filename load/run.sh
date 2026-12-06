#!/usr/bin/env bash
# k6 부하 테스트 실행기: 이 체크아웃의 백엔드를 띄우고 k6 시나리오를 돌린 뒤 백엔드를 내린다.
#
# 사용법: bash load/run.sh check|full|queue   (보통은 ./scripts/verify.sh load, load-full, load-queue)
#   check  동시성 정확성 검사(R1, R5, R8, R9, R10, R12, R13, R15). 1분 안쪽(한국 23:49~23:59에 시작하면 가장 오래 10분 남짓 더, 결정 0711). 전체 검증과 PR CI에서 돈다
#   full   전체 측정(수동, 5분 남짓). 결과는 load/results/full-report.md, full-summary.json
#   queue  대기열 효과 측정(수동, 몇 분, Issue #159). 결과는 load/results/queue-report.md, queue-summary.json
#
# - 백엔드는 E2E와 같은 방법으로 띄운다(결정 0161·0162): ./gradlew bootE2eRun(e2e 프로필, 실행마다 새 PostgreSQL 컨테이너)을
#   127.0.0.1의 빈 포트에 연다. 사람이 띄운 8080 백엔드와 개발 DB(5432)는 쓰지도 끄지도 않는다. 운영 서버에는 부하를 걸지 않는다.
# - k6는 고정한 판을 GitHub 릴리스에서 받아 SHA-256을 확인한 뒤 캐시에 둔다(아래 K6_VERSION). 다른 k6를 쓰려면 K6=<경로>를 준다.
# - 백엔드 로그(Gradle 출력 포함)는 load/results/<check|full|queue>-backend.log에 남는다. 끝나면(실패·중단 포함) 백엔드를 내린다.
# - k6의 종료 코드를 그대로 돌려준다(임계값 실패는 99). 백엔드가 뜨지 않거나 k6를 준비하지 못하면 1이다.
# - macOS 기본 bash(3.2)에서도 돌아가도록 쓴다.
#
# 환경변수(모두 선택): K6(쓸 k6 경로), K6_CACHE_DIR(k6 캐시 폴더), LOAD_BACKEND_PORT(백엔드 포트, 없으면 빈 포트를 고름),
#   LOAD_BACKEND_TIMEOUT(백엔드 준비를 기다리는 초, 기본 180),
#   LOAD_TARGET(측정 대상): local(기본, 위처럼 이 체크아웃의 백엔드와 임시 DB) 또는 staging(full·queue만. 스테이징 서버, Issue #143·#159)
#
# 스테이징 대상: 백엔드를 띄우지 않고 STAGING_URL로 full.js·queue.js를 돌린다. 주소는 여기 적은 스테이징 하나뿐이고 직접 받지 않는다.
# 운영 서버(curtain-call.cloud)에는 부하를 걸지 않는다(결정 0554). 스테이징에는 다른 사람의 데이터가 있어 full.js는 TARGET=staging이면
# 끝난 뒤 확인을 이 측정이 만든 예매로 좁힌다. 측정이 남긴 가상 사용자와 매진된 공연은 지우지 않는다(결정 0561, 초기화는 docs/deploy.md).

set -u -o pipefail

LOAD_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$LOAD_DIR/.." && pwd)"
RESULTS="$LOAD_DIR/results"
MODE="${1:-}"
TARGET="${LOAD_TARGET:-local}"
STAGING_URL="https://staging.curtain-call.cloud"

# k6 판과 플랫폼별 릴리스 파일의 SHA-256(https://github.com/grafana/k6/releases 의 k6-<판>-checksums.txt). 판을 올릴 때 함께 바꾼다.
K6_VERSION="v2.4.0"

case "$MODE" in
  check) SCRIPT="check.js" ;;
  full) SCRIPT="full.js" ;;
  queue) SCRIPT="queue.js" ;;
  *)
    echo "사용법: $0 check|full|queue" >&2
    exit 2
    ;;
esac

# 대상은 둘뿐이다. 운영 주소나 직접 적은 주소는 받지 않는다. PR마다 도는 정확성 검사(check)는 늘 임시 환경이다.
case "$MODE-$TARGET" in
  check-local | full-local | full-staging | queue-local | queue-staging) ;;
  *)
    echo "[load] LOAD_TARGET은 local(기본) 또는 staging(full·queue만)이다. 받은 값: ${TARGET}(모드 ${MODE}). 운영에는 부하를 걸지 않는다." >&2
    exit 2
    ;;
esac

log() {
  echo "[load] $*"
}

# k6_asset: 이 기계의 릴리스 파일 이름과 SHA-256을 ASSET, ASSET_SHA256에 둔다.
k6_asset() {
  case "$(uname -s)-$(uname -m)" in
    Linux-x86_64)
      ASSET="k6-${K6_VERSION}-linux-amd64.tar.gz"
      ASSET_SHA256="5a5ecf23529ccf93135bc7e5b0c1cd5126ecf5f2672e22eed1556a0ab74abb87" ;;
    Linux-aarch64 | Linux-arm64)
      ASSET="k6-${K6_VERSION}-linux-arm64.tar.gz"
      ASSET_SHA256="7bb415f59d81ad649a86f6da6b3e1bd2e4e64e84909deef13e9bca70608abccb" ;;
    Darwin-arm64)
      ASSET="k6-${K6_VERSION}-macos-arm64.zip"
      ASSET_SHA256="5715745adf4e5ebc92965b26b7785e54e685a370466448cb587b383330a24f20" ;;
    Darwin-x86_64)
      ASSET="k6-${K6_VERSION}-macos-amd64.zip"
      ASSET_SHA256="e4ab42bf4546fb13d54008dee1d018a37ff74f74536da27496c12cc1dfedfd59" ;;
    *)
      log "이 플랫폼($(uname -s)-$(uname -m))의 k6 릴리스를 정하지 않았다. K6=<k6 경로>로 직접 준다."
      return 1 ;;
  esac
}

sha256_of() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$1" | awk '{print $1}'
  else
    shasum -a 256 "$1" | awk '{print $1}'
  fi
}

# ensure_k6: 쓸 k6 경로를 K6_BIN에 둔다. K6가 있으면 그것, 없으면 캐시, 캐시에도 없으면 받아서 체크섬을 확인한 뒤 캐시에 넣는다.
ensure_k6() {
  local cache tmp url actual extracted
  if [ -n "${K6:-}" ]; then
    K6_BIN="$K6"
    log "k6: ${K6_BIN}(K6 환경변수)"
    return 0
  fi
  k6_asset || return 1
  cache="${K6_CACHE_DIR:-${XDG_CACHE_HOME:-$HOME/.cache}/curtain-call/k6}/$K6_VERSION"
  K6_BIN="$cache/k6"
  if [ -x "$K6_BIN" ]; then
    log "k6: ${K6_BIN}(캐시)"
    return 0
  fi

  url="https://github.com/grafana/k6/releases/download/$K6_VERSION/$ASSET"
  log "k6 ${K6_VERSION}을 받는다: $url"
  tmp="$(mktemp -d "${TMPDIR:-/tmp}/curtain-call-k6.XXXXXX")" || return 1
  if ! curl -fsSL --retry 3 -o "$tmp/$ASSET" "$url"; then
    log "k6를 받지 못했다: $url"
    rm -rf "$tmp"
    return 1
  fi
  actual="$(sha256_of "$tmp/$ASSET")"
  if [ "$actual" != "$ASSET_SHA256" ]; then
    log "k6 파일의 체크섬이 맞지 않아 쓰지 않는다: 기대 ${ASSET_SHA256}, 실제 ${actual}"
    rm -rf "$tmp"
    return 1
  fi
  case "$ASSET" in
    *.tar.gz) tar -xzf "$tmp/$ASSET" -C "$tmp" ;;
    *.zip) unzip -q "$tmp/$ASSET" -d "$tmp" ;;
  esac
  extracted="$tmp/${ASSET%.tar.gz}"
  extracted="${extracted%.zip}/k6"
  if [ ! -f "$extracted" ]; then
    log "받은 파일에 k6가 없다: $ASSET"
    rm -rf "$tmp"
    return 1
  fi
  # 같은 캐시를 쓰는 다른 실행이 반쯤 복사된 파일을 쓰지 않게, 옆에 복사한 뒤 이름을 바꾼다.
  mkdir -p "$cache" && cp "$extracted" "$cache/k6.$$" && chmod +x "$cache/k6.$$" && mv -f "$cache/k6.$$" "$K6_BIN"
  local copied=$?
  rm -rf "$tmp"
  [ "$copied" -eq 0 ] || { log "k6를 캐시(${cache})에 넣지 못했다"; return 1; }
  log "k6: ${K6_BIN}(받아서 체크섬 확인)"
}

# pick_port: 127.0.0.1에서 아무도 듣지 않는 포트를 고른다. 운영체제의 임시 포트 범위(macOS 49152~, Linux 32768~)를 피한다.
# 고른 뒤 백엔드가 열기 전에 다른 프로세스가 가져가면 그 실행은 실패한다(E2E와 같다, 결정 0162). 다시 돌리면 새 포트를 고른다.
pick_port() {
  local port tries=0
  while [ "$tries" -lt 50 ]; do
    port=$((20000 + RANDOM % 12000))
    if ! (exec 3<>"/dev/tcp/127.0.0.1/$port") 2>/dev/null; then
      echo "$port"
      return 0
    fi
    tries=$((tries + 1))
  done
  return 1
}

BACKEND_PID=""

# stop_backend: Gradle 클라이언트를 끝내면 데몬이 bootE2eRun을 취소해 앱 JVM이 SIGTERM으로 내려가고, 임시 DB 컨테이너도 지워진다(결정 0162).
# 앱이 포트를 닫을 때까지 30초 기다린다.
stop_backend() {
  local waited=0
  [ -n "$BACKEND_PID" ] || return 0
  if kill -0 "$BACKEND_PID" 2>/dev/null; then
    log "백엔드를 내린다"
    kill -TERM "$BACKEND_PID" 2>/dev/null
    while kill -0 "$BACKEND_PID" 2>/dev/null && [ "$waited" -lt 30 ]; do
      sleep 1
      waited=$((waited + 1))
    done
    kill -0 "$BACKEND_PID" 2>/dev/null && kill -KILL "$BACKEND_PID" 2>/dev/null
  fi
  wait "$BACKEND_PID" 2>/dev/null
  waited=0
  while curl -fsS -o /dev/null --max-time 1 "$BASE_URL/actuator/health" 2>/dev/null && [ "$waited" -lt 30 ]; do
    sleep 1
    waited=$((waited + 1))
  done
  BACKEND_PID=""
}

# wait_healthy: 백엔드가 /actuator/health에 답할 때까지 기다린다. 그 전에 프로세스가 끝나거나 시간이 지나면 로그 끝을 보여 주고 실패한다.
wait_healthy() {
  local deadline
  deadline=$(($(date +%s) + ${LOAD_BACKEND_TIMEOUT:-180}))
  while :; do
    if curl -fsS -o /dev/null --max-time 2 "$BASE_URL/actuator/health" 2>/dev/null; then
      return 0
    fi
    if ! kill -0 "$BACKEND_PID" 2>/dev/null; then
      log "백엔드가 준비되기 전에 끝났다. 로그(${BACKEND_LOG#"$ROOT"/}) 끝부분:"
      tail -n 40 "$BACKEND_LOG"
      return 1
    fi
    if [ "$(date +%s)" -ge "$deadline" ]; then
      log "백엔드가 ${LOAD_BACKEND_TIMEOUT:-180}초 안에 준비되지 않았다. 로그(${BACKEND_LOG#"$ROOT"/}) 끝부분:"
      tail -n 40 "$BACKEND_LOG"
      return 1
    fi
    sleep 1
  done
}

mkdir -p "$RESULTS"
BACKEND_LOG="$RESULTS/$MODE-backend.log"
rm -f "$RESULTS/$MODE"-*

ensure_k6 || exit 1

if [ "$TARGET" = staging ]; then
  BASE_URL="$STAGING_URL"
  log "대상: 스테이징(${BASE_URL}). 백엔드를 띄우지 않는다."
  if ! curl -fsS -o /dev/null --max-time 15 "$BASE_URL/api/performances"; then
    log "스테이징이 응답하지 않는다: $BASE_URL/api/performances (docs/deploy.md '스테이징 서버')"
    exit 1
  fi
else
  PORT="${LOAD_BACKEND_PORT:-}"
  if [ -z "$PORT" ]; then
    PORT="$(pick_port)" || { log "빈 포트를 찾지 못했다"; exit 1; }
  fi
  BASE_URL="http://127.0.0.1:$PORT"

  trap stop_backend EXIT
  trap 'exit 130' INT
  trap 'exit 143' TERM

  log "백엔드를 띄운다: ${BASE_URL}(e2e 프로필, 임시 DB). 로그: ${BACKEND_LOG#"$ROOT"/}"
  (cd "$ROOT/backend" && exec ./gradlew --console=plain bootE2eRun \
    --args="--server.address=127.0.0.1 --server.port=$PORT") >"$BACKEND_LOG" 2>&1 &
  BACKEND_PID=$!

  wait_healthy || exit 1
  log "백엔드 준비됨. k6 run ${SCRIPT}"
fi

# 결과 보고서에 적을 실행 환경. 측정한 기계와 k6 판이 다르면 지연 시간을 그대로 비교하지 않는다.
RUN_ENV="$(uname -sm), CPU $(getconf _NPROCESSORS_ONLN 2>/dev/null || echo '?')개"
[ "${GITHUB_ACTIONS:-}" = true ] && RUN_ENV="${RUN_ENV}, GitHub Actions ${ImageOS:-} 러너"
K6_LABEL="$("$K6_BIN" version 2>/dev/null | head -n 1)"

# --quiet: 진행 막대를 로그에 남기지 않는다(끝의 요약은 남는다). --no-usage-report: k6가 Grafana로 보내는 익명 사용 통계를 끈다.
"$K6_BIN" run --quiet --no-usage-report \
  -e BASE_URL="$BASE_URL" -e RESULTS_DIR="$RESULTS" \
  -e TARGET="$TARGET" -e RUN_ENV="$RUN_ENV" -e K6_LABEL="$K6_LABEL" -e RUN_STARTED="$(date -u +%Y-%m-%dT%H:%M:%SZ)" \
  "$LOAD_DIR/$SCRIPT"
code=$?
log "k6 종료 코드: $code"
exit "$code"
