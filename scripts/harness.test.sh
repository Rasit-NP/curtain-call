#!/usr/bin/env bash
# 하네스 테스트: scripts/verify.sh, Stop 훅(.claude/hooks/stop-verify.sh),
# 메인 체크아웃 수정 차단 훅(.claude/hooks/guard-main-checkout.sh), .gitignore, 문서 목차(scripts/check-docs-index.sh),
# CI·CD 워크플로(ci.yml, cd.yml), 운영 Compose(deploy/compose.prod.yaml), 서버 준비 스크립트의 .env 부분(deploy/setup-server.sh),
# 배포 스크립트(deploy/deploy.sh, deploy/server-deploy.sh, 운영·스테이징)가
# 문서대로 동작하는지 확인한다. 저장소의 모든 셸 스크립트(*.sh)가 macOS bash 3.2에서 깨지는 변수 표기를 쓰지 않는지도 본다.
#
# 사용법: bash scripts/harness.test.sh   (./scripts/verify.sh harness 와 전체 검증에서도 실행된다)
#
# - 실제 빌드 도구 대신 가짜 gradlew, npm, npx, docker(배포는 ssh, curl도)를 둔 임시 저장소에서 실행한다.
# - 임시 저장소는 테스트마다 새로 만들고, 끝나면 모두 지운다.
# - macOS 기본 bash(3.2)에서도 돌아가도록 쓴다.

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/harness-test.XXXXXX")" || exit 1
trap 'rm -rf "$WORK"' EXIT

PASSED=0
FAILED=0

# ---------- 도우미 ----------

fail() {
  echo "$*"
  return 1
}

# assert_exit <실제 종료 코드> <기대 종료 코드> <출력>
assert_exit() {
  [ "$1" -eq "$2" ] && return 0
  echo "종료 코드: 기대 $2, 실제 $1"
  echo "--- 출력 ---"
  printf '%s\n' "$3"
  return 1
}

# assert_contains <출력> <기대 문자열>
assert_contains() {
  case "$1" in
    *"$2"*) return 0 ;;
  esac
  echo "출력에 '$2'가 없음"
  echo "--- 출력 ---"
  printf '%s\n' "$1"
  return 1
}

# new_repo <이름>: verify.sh와 가짜 도구를 둔 임시 저장소를 만든다. 영역 폴더에는 CLAUDE.md만 둔다.
new_repo() {
  local dir="$WORK/$1" area tool
  mkdir -p "$dir/scripts" "$dir/bin"
  cp "$REPO/scripts/verify.sh" "$dir/scripts/verify.sh"
  for area in backend frontend e2e; do
    mkdir -p "$dir/$area"
    echo "# $area" > "$dir/$area/CLAUDE.md"
  done
  # npm: ci는 node_modules를 만들고, run은 FAKE_NPM_EXIT(기본 0)로 끝난다.
  cat > "$dir/bin/npm" <<'EOF'
#!/usr/bin/env bash
case "$1" in
  ci) mkdir -p node_modules ;;
  run) echo "fake npm run $2"; exit "${FAKE_NPM_EXIT:-0}" ;;
esac
EOF
  # npx, docker: 이 테스트들에서는 불리면 안 된다.
  for tool in npx docker; do
    printf '#!/usr/bin/env bash\necho "unexpected call: %s $*" >&2\nexit 99\n' "$tool" > "$dir/bin/$tool"
  done
  chmod +x "$dir/bin/"*
  echo "$dir"
}

# run_verify <저장소> <모드> [환경변수=값 ...]: 가짜 도구를 PATH 앞에 두고 verify.sh를 실행한다.
run_verify() {
  local dir="$1" mode="$2"
  shift 2
  (cd "$dir" && env PATH="$dir/bin:$PATH" "$@" bash scripts/verify.sh "$mode" 2>&1)
}

# new_hook_repo <이름> <가짜 verify.sh의 종료 코드>
new_hook_repo() {
  local dir="$WORK/$1"
  mkdir -p "$dir/scripts"
  cat > "$dir/scripts/verify.sh" <<EOF
#!/usr/bin/env bash
echo "가짜 verify.sh \$1"
echo "결과: 종료 코드 $2"
exit $2
EOF
  chmod +x "$dir/scripts/verify.sh"
  echo "$dir"
}

# run_hook <저장소> <훅 입력 JSON>: Claude Code가 하듯 입력 JSON을 stdin으로 넘겨 Stop 훅을 실행한다.
run_hook() {
  printf '%s' "$2" | CLAUDE_PROJECT_DIR="$1" bash "$REPO/.claude/hooks/stop-verify.sh"
}

# run_test <설명> <함수>
run_test() {
  local out
  if out="$("$2" 2>&1)"; then
    PASSED=$((PASSED + 1))
    echo "PASS  $1"
  else
    FAILED=$((FAILED + 1))
    echo "FAIL  $1"
    printf '%s\n' "$out" | sed 's/^/      /'
  fi
}

# ---------- verify.sh ----------

test_verify_is_executable() {
  [ -x "$REPO/scripts/verify.sh" ] || fail "scripts/verify.sh에 실행 권한이 없음"
}

test_skip_areas_without_marker() {
  local dir out code
  dir="$(new_repo skip)"
  out="$(run_verify "$dir" all)"; code=$?
  assert_exit "$code" 0 "$out" &&
    assert_contains "$out" "SKIP  backend" &&
    assert_contains "$out" "SKIP  frontend" &&
    assert_contains "$out" "SKIP  e2e"
}

test_run_areas_with_marker() {
  local dir out code
  dir="$(new_repo run)"
  cat > "$dir/backend/gradlew" <<'EOF'
#!/usr/bin/env bash
echo "fake gradle $*"
exit 1
EOF
  chmod +x "$dir/backend/gradlew"
  echo '{}' > "$dir/frontend/package.json"
  out="$(run_verify "$dir" quick)"; code=$?
  assert_exit "$code" 1 "$out" &&
    assert_contains "$out" "FAIL  backend-unit" &&
    assert_contains "$out" "PASS  frontend-test"
}

test_failure_shows_first_error_line() {
  local dir out code
  dir="$(new_repo first-error)"
  # 원인이 첫 줄에 있고 뒤에 긴 출력이 붙는 로그 (npm ci 실패 로그와 같은 모양)
  cat > "$dir/backend/gradlew" <<'EOF'
#!/usr/bin/env bash
echo "HoldService.java:10: error: cannot find symbol"
i=1
while [ "$i" -le 60 ]; do echo "detail line $i"; i=$((i + 1)); done
exit 1
EOF
  chmod +x "$dir/backend/gradlew"
  out="$(run_verify "$dir" quick)"; code=$?
  assert_exit "$code" 1 "$out" &&
    assert_contains "$out" "1:HoldService.java:10: error: cannot find symbol"
}

test_e2e_runs_playwright_without_dev_db() {
  local dir out code
  dir="$(new_repo e2e)"
  echo '{}' > "$dir/e2e/package.json"
  # compose.yaml이 있어도 E2E는 개발 DB를 띄우지 않는다(결정 0161). docker는 info만 받고, 그 밖의 호출(compose 등)은 실패한다.
  echo 'services: {}' > "$dir/compose.yaml"
  cat > "$dir/bin/docker" <<'EOF'
#!/usr/bin/env bash
[ "$1" = info ] && { echo "fake docker info"; exit 0; }
echo "unexpected call: docker $*" >&2
exit 99
EOF
  # npx: 브라우저 설치는 통과하고, playwright test는 FAKE_NPX_EXIT(기본 0)로 끝난다.
  cat > "$dir/bin/npx" <<'EOF'
#!/usr/bin/env bash
echo "fake npx $*"
case "$*" in
  "playwright install chromium") exit 0 ;;
  "playwright test") exit "${FAKE_NPX_EXIT:-0}" ;;
esac
echo "unexpected call: npx $*" >&2
exit 99
EOF
  chmod +x "$dir/bin/docker" "$dir/bin/npx"
  out="$(run_verify "$dir" e2e)"; code=$?
  assert_exit "$code" 0 "$out" &&
    assert_contains "$out" "PASS  e2e-docker" &&
    assert_contains "$out" "PASS  e2e-frontend-install" &&
    assert_contains "$out" "PASS  e2e-typecheck" &&
    assert_contains "$out" "PASS  e2e-test" || return 1
  [ -d "$dir/frontend/node_modules" ] || fail "E2E 전에 프론트엔드 의존성을 설치하지 않음" || return 1

  out="$(cd "$dir" && FAKE_NPX_EXIT=1 PATH="$dir/bin:$PATH" bash scripts/verify.sh e2e 2>&1)"; code=$?
  assert_exit "$code" 1 "$out" &&
    assert_contains "$out" "FAIL  e2e-test" &&
    assert_contains "$out" "리포트: e2e/playwright-report/index.html"
}

test_steps_run_without_color() {
  local dir out code
  dir="$(new_repo no-color)"
  echo '{}' > "$dir/frontend/package.json"
  # 색을 켜는 환경(FORCE_COLOR, CI)에서도 단계 명령은 NO_COLOR=1을 받고 FORCE_COLOR는 받지 않아야 한다.
  cat > "$dir/bin/npm" <<'EOF'
#!/usr/bin/env bash
case "$1" in
  ci) mkdir -p node_modules ;;
  run) echo "fake npm run $2 NO_COLOR=${NO_COLOR-없음} FORCE_COLOR=${FORCE_COLOR-없음}" ;;
esac
EOF
  out="$(cd "$dir" && FORCE_COLOR=1 CI=true PATH="$dir/bin:$PATH" bash scripts/verify.sh quick 2>&1)"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  assert_contains "$(cat "$dir/.verify-logs/frontend-test.log")" "NO_COLOR=1 FORCE_COLOR=없음"
}

test_mutation_runs_pit_only() {
  local dir out code
  dir="$(new_repo mutation)"
  # gradlew: 받은 인자를 기록하고 FAKE_GRADLE_EXIT(기본 0)로 끝난다.
  cat > "$dir/backend/gradlew" <<'EOF'
#!/usr/bin/env bash
echo "$*" >> "$(dirname "$0")/gradlew.calls"
echo "fake gradle $*"
exit "${FAKE_GRADLE_EXIT:-0}"
EOF
  # docker: PIT가 통합 테스트를 쓰므로 Docker를 먼저 확인한다. info 말고는 불리면 안 된다.
  cat > "$dir/bin/docker" <<'EOF'
#!/usr/bin/env bash
[ "$1" = info ] && { echo "fake docker info"; exit 0; }
echo "unexpected call: docker $*" >&2
exit 99
EOF
  chmod +x "$dir/backend/gradlew" "$dir/bin/docker"
  echo '{}' > "$dir/frontend/package.json"
  out="$(run_verify "$dir" mutation)"; code=$?
  assert_exit "$code" 0 "$out" &&
    assert_contains "$out" "PASS  mutation-docker" &&
    assert_contains "$out" "PASS  backend-mutation" || return 1
  [ "$(cat "$dir/backend/gradlew.calls")" = "pitest" ] ||
    fail "mutation 모드의 gradlew 호출이 pitest 하나가 아님: $(cat "$dir/backend/gradlew.calls")" || return 1
  case "$out" in
    *frontend*) fail "mutation 모드가 프론트엔드를 실행함: $out"; return 1 ;;
  esac

  out="$(cd "$dir" && FAKE_GRADLE_EXIT=1 PATH="$dir/bin:$PATH" bash scripts/verify.sh mutation 2>&1)"; code=$?
  assert_exit "$code" 1 "$out" &&
    assert_contains "$out" "FAIL  backend-mutation" &&
    assert_contains "$out" "리포트: backend/build/reports/pitest/index.html" || return 1

  # 전체(all)와 quick에는 PIT를 넣지 않는다(결정 0202).
  rm -f "$dir/backend/gradlew.calls"
  run_verify "$dir" all >/dev/null
  run_verify "$dir" quick >/dev/null
  if grep -q pitest "$dir/backend/gradlew.calls" 2>/dev/null; then
    fail "all 또는 quick이 pitest를 부름: $(cat "$dir/backend/gradlew.calls")"
    return 1
  fi
}

# new_load_verify_repo <이름>: verify.sh와 가짜 load/run.sh·backend/gradlew·docker를 둔 임시 저장소를 만든다.
# 가짜 run.sh는 받은 모드를 load/run.calls에, 받은 측정 대상(LOAD_TARGET, 없으면 -)을 load/run.targets에 적고 FAKE_LOAD_EXIT(기본 0)로 끝난다.
# 가짜 gradlew는 늘 통과한다. 가짜 docker는 부른 것을 작업 폴더(verify.sh는 저장소 루트에서 부른다)의 docker.calls에 적는다.
new_load_verify_repo() {
  local dir
  dir="$(new_repo "$1")"
  mkdir -p "$dir/load"
  cat > "$dir/load/run.sh" <<'EOF'
#!/usr/bin/env bash
echo "$1" >> "$(dirname "$0")/run.calls"
echo "${LOAD_TARGET:--}" >> "$(dirname "$0")/run.targets"
echo "fake load $1"
exit "${FAKE_LOAD_EXIT:-0}"
EOF
  printf '#!/usr/bin/env bash\necho "fake gradle $*"\n' > "$dir/backend/gradlew"
  cat > "$dir/bin/docker" <<'EOF'
#!/usr/bin/env bash
echo "$*" >> "$(pwd)/docker.calls"
[ "$1" = info ] && { echo "fake docker info"; exit 0; }
echo "unexpected call: docker $*" >&2
exit 99
EOF
  chmod +x "$dir/load/run.sh" "$dir/backend/gradlew" "$dir/bin/docker"
  echo "$dir"
}

test_load_runs_k6_after_docker() {
  local dir out code
  dir="$(new_load_verify_repo load)"
  # load: Docker 확인 뒤 정확성 검사(run.sh check). 실패하면 백엔드 로그 경로를 보여 준다(결정 0311).
  out="$(run_verify "$dir" load)"; code=$?
  assert_exit "$code" 0 "$out" &&
    assert_contains "$out" "PASS  load-docker" &&
    assert_contains "$out" "PASS  load-check" || return 1
  [ "$(cat "$dir/load/run.calls")" = "check" ] || fail "load 모드의 run.sh 호출이 check 하나가 아님: $(cat "$dir/load/run.calls")" || return 1
  out="$(cd "$dir" && FAKE_LOAD_EXIT=99 PATH="$dir/bin:$PATH" bash scripts/verify.sh load 2>&1)"; code=$?
  assert_exit "$code" 1 "$out" &&
    assert_contains "$out" "FAIL  load-check" &&
    assert_contains "$out" "리포트: load/results/check-backend.log" || return 1

  # load-full: 전체 측정(run.sh full). 결과 보고서 경로를 보여 준다(결정 0312).
  rm -f "$dir/load/run.calls"
  out="$(cd "$dir" && FAKE_LOAD_EXIT=99 PATH="$dir/bin:$PATH" bash scripts/verify.sh load-full 2>&1)"; code=$?
  assert_exit "$code" 1 "$out" &&
    assert_contains "$out" "FAIL  load-full" &&
    assert_contains "$out" "리포트: load/results/full-report.md" || return 1
  [ "$(cat "$dir/load/run.calls")" = "full" ] || fail "load-full 모드의 run.sh 호출이 full 하나가 아님: $(cat "$dir/load/run.calls")" || return 1

  # load-queue: 대기열 효과 측정(run.sh queue, 수동, Issue #159). 결과 보고서 경로를 보여 준다.
  rm -f "$dir/load/run.calls"
  out="$(cd "$dir" && FAKE_LOAD_EXIT=99 PATH="$dir/bin:$PATH" bash scripts/verify.sh load-queue 2>&1)"; code=$?
  assert_exit "$code" 1 "$out" &&
    assert_contains "$out" "FAIL  load-queue" &&
    assert_contains "$out" "리포트: load/results/queue-report.md" || return 1
  [ "$(cat "$dir/load/run.calls")" = "queue" ] || fail "load-queue 모드의 run.sh 호출이 queue 하나가 아님: $(cat "$dir/load/run.calls")" || return 1

  # all: E2E 뒤에 정확성 검사(check)만 돌린다. 전체 측정(full)은 넣지 않는다. quick에는 둘 다 없다.
  rm -f "$dir/load/run.calls"
  out="$(run_verify "$dir" all)"; code=$?
  assert_exit "$code" 0 "$out" && assert_contains "$out" "PASS  load-check" || return 1
  [ "$(cat "$dir/load/run.calls")" = "check" ] || fail "all의 run.sh 호출이 check 하나가 아님: $(cat "$dir/load/run.calls")" || return 1
  case "$out" in
    *"SKIP  e2e"*"load-check"*) ;;
    *) fail "all에서 부하 검사가 E2E 뒤에 오지 않음: $out"; return 1 ;;
  esac
  rm -f "$dir/load/run.calls"
  run_verify "$dir" quick >/dev/null
  [ ! -f "$dir/load/run.calls" ] || fail "quick이 run.sh를 부름: $(cat "$dir/load/run.calls")" || return 1

  # 앞 단계가 실패하면 all은 부하 검사를 건너뛴다.
  printf '#!/usr/bin/env bash\nexit 1\n' > "$dir/backend/gradlew"
  out="$(run_verify "$dir" all)"; code=$?
  assert_exit "$code" 1 "$out" && assert_contains "$out" "SKIP  load (앞 단계 실패)" || return 1
  [ ! -f "$dir/load/run.calls" ] || fail "앞 단계가 실패했는데 run.sh를 부름" || return 1

  # 백엔드가 없으면(표식 파일 없음) 부하 검사는 SKIP이다.
  rm -f "$dir/backend/gradlew"
  out="$(run_verify "$dir" load)"; code=$?
  assert_exit "$code" 0 "$out" && assert_contains "$out" "SKIP  load (backend/gradlew 없음)"
}

test_load_full_staging_target() {
  local dir out code
  dir="$(new_load_verify_repo load-staging)"
  # load-full의 대상을 스테이징으로 고르면(LOAD_TARGET=staging, 워크플로 Load) 백엔드·임시 DB를 띄우지 않으므로 Docker를 확인하지 않고
  # run.sh full에 대상을 그대로 넘긴다(Issue #143). 운영 주소를 받지 않는 것은 run.sh가 판단한다(부하 실행기 테스트).
  out="$(run_verify "$dir" load-full LOAD_TARGET=staging)"; code=$?
  assert_exit "$code" 0 "$out" && assert_contains "$out" "PASS  load-full" || return 1
  [ ! -f "$dir/docker.calls" ] || fail "스테이징 측정인데 Docker를 확인함: $(cat "$dir/docker.calls")" || return 1
  [ "$(cat "$dir/load/run.calls")" = full ] && [ "$(cat "$dir/load/run.targets")" = staging ] ||
    fail "run.sh 호출이 full·staging이 아님: $(cat "$dir/load/run.calls") / $(cat "$dir/load/run.targets")" || return 1

  # 대기열 효과 측정(load-queue)도 같다: 스테이징이면 Docker를 확인하지 않고 run.sh queue에 대상을 넘긴다(Issue #159).
  rm -f "$dir/load/run.calls" "$dir/load/run.targets"
  out="$(run_verify "$dir" load-queue LOAD_TARGET=staging)"; code=$?
  assert_exit "$code" 0 "$out" && assert_contains "$out" "PASS  load-queue" || return 1
  [ ! -f "$dir/docker.calls" ] || fail "스테이징 대기열 측정인데 Docker를 확인함: $(cat "$dir/docker.calls")" || return 1
  [ "$(cat "$dir/load/run.calls")" = queue ] && [ "$(cat "$dir/load/run.targets")" = staging ] ||
    fail "run.sh 호출이 queue·staging이 아님: $(cat "$dir/load/run.calls") / $(cat "$dir/load/run.targets")" || return 1

  # PR마다 도는 정확성 검사(load, all)는 LOAD_TARGET이 있어도 늘 이 체크아웃의 임시 환경에서 돈다. 공유 서버에 걸지 않는다.
  rm -f "$dir/load/run.calls" "$dir/load/run.targets"
  out="$(run_verify "$dir" load LOAD_TARGET=staging)"; code=$?
  assert_exit "$code" 0 "$out" && assert_contains "$out" "PASS  load-docker" || return 1
  [ "$(cat "$dir/load/run.calls")" = check ] && [ "$(cat "$dir/load/run.targets")" = - ] ||
    fail "정확성 검사에 측정 대상이 넘어감: $(cat "$dir/load/run.calls") / $(cat "$dir/load/run.targets")" || return 1
  rm -f "$dir/load/run.calls" "$dir/load/run.targets"
  out="$(run_verify "$dir" all LOAD_TARGET=staging)"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  [ "$(cat "$dir/load/run.targets")" = - ] || fail "전체 검증의 정확성 검사에 측정 대상이 넘어감: $(cat "$dir/load/run.targets")" || return 1

  # 임시 환경(local)을 고르면 지금처럼 Docker를 확인한 뒤 run.sh full을 부른다.
  rm -f "$dir/load/run.calls" "$dir/load/run.targets" "$dir/docker.calls"
  out="$(run_verify "$dir" load-full LOAD_TARGET=local)"; code=$?
  assert_exit "$code" 0 "$out" && assert_contains "$out" "PASS  load-docker" && assert_contains "$out" "PASS  load-full"
}

test_all_runs_harness_tests() {
  local dir out code
  dir="$(new_repo harness)"
  printf '#!/usr/bin/env bash\necho "fake harness"\nexit 1\n' > "$dir/scripts/harness.test.sh"
  out="$(run_verify "$dir" all)"; code=$?
  assert_exit "$code" 1 "$out" &&
    assert_contains "$out" "FAIL  harness"
}

# ---------- k6 부하 테스트 실행기(load/run.sh) ----------

# new_load_repo <이름>: load/run.sh와 가짜 backend/gradlew·curl·k6를 둔 임시 저장소를 만든다.
# - gradlew: 받은 인자를 backend/gradlew.args에 적고 backend/up을 만든 뒤 SIGTERM을 받을 때까지 '서버'로 떠 있다(받으면 up을 지운다).
#   FAKE_GRADLE_FAIL=1이면 뜨지 못하고 곧바로 실패한다.
# - curl: 받은 주소를 curl.log에 적는다. /actuator/health는 backend/up이 있을 때만 성공한다. k6 릴리스 주소는 체크섬이 맞지 않는 파일을 받는다.
#   스테이징 API(https://staging.curtain-call.cloud/api/performances)는 FAKE_STAGING_DOWN=1이 아니면 성공한다.
# - k6(K6로 넘긴다): 받은 인자를 k6.args에 적고 FAKE_K6_EXIT(기본 0)로 끝난다.
new_load_repo() {
  local dir="$WORK/$1"
  mkdir -p "$dir/load" "$dir/backend" "$dir/bin"
  cp "$REPO/load/run.sh" "$dir/load/run.sh"
  cat > "$dir/backend/gradlew" <<'EOF'
#!/usr/bin/env bash
here="$(cd "$(dirname "$0")" && pwd)"
echo "$*" > "$here/gradlew.args"
if [ "${FAKE_GRADLE_FAIL:-}" = 1 ]; then echo "BUILD FAILED: fake"; exit 1; fi
trap 'rm -f "$here/up"; exit 0' TERM
echo $$ > "$here/gradlew.pid"
touch "$here/up"
echo "fake backend up"
while :; do sleep 1 & wait $!; done
EOF
  cat > "$dir/bin/curl" <<EOF
#!/usr/bin/env bash
out=""
url=""
while [ \$# -gt 0 ]; do
  case "\$1" in
    -o) out="\$2"; shift 2 ;;
    --retry|--max-time) shift 2 ;;
    -*) shift ;;
    *) url="\$1"; shift ;;
  esac
done
echo "\$url" >> "$dir/curl.log"
case "\$url" in
  */actuator/health) [ -f "$dir/backend/up" ] && exit 0; exit 7 ;;
  https://staging.curtain-call.cloud/api/performances) [ "\${FAKE_STAGING_DOWN:-0}" = 1 ] && exit 22; exit 0 ;;
  https://github.com/grafana/k6/releases/*) echo "not a k6 release" > "\$out"; exit 0 ;;
esac
echo "unexpected curl: \$url" >&2
exit 99
EOF
  cat > "$dir/bin/k6" <<'EOF'
#!/usr/bin/env bash
echo "$*" > "$(dirname "$0")/../k6.args"
[ "$1" = version ] && { echo "k6 fake"; exit 0; }
echo "fake k6 $*"
exit "${FAKE_K6_EXIT:-0}"
EOF
  chmod +x "$dir/backend/gradlew" "$dir/bin/curl" "$dir/bin/k6"
  echo "$dir"
}

# run_load <저장소> <모드> [환경변수...]: 가짜 도구를 PATH 앞에 두고 load/run.sh를 실행한다. 백엔드 준비는 10초까지만 기다린다.
run_load() {
  local dir="$1" mode="$2"
  shift 2
  (cd "$dir" && env PATH="$dir/bin:$PATH" K6_CACHE_DIR="$dir/k6-cache" LOAD_BACKEND_TIMEOUT=10 "$@" bash load/run.sh "$mode" 2>&1)
}

# backend_stopped <저장소>: 가짜 백엔드가 떠 있지 않다(up 파일 없음). 떠 있으면 실패로 알리고, 테스트가 프로세스를 남기지 않게 끝낸다.
backend_stopped() {
  [ -f "$1/backend/up" ] || return 0
  kill "$(cat "$1/backend/gradlew.pid" 2>/dev/null)" 2>/dev/null
  fail "끝난 뒤에도 백엔드가 떠 있음"
}

test_load_runner_starts_backend_and_runs_k6() {
  local dir out code port
  dir="$(new_load_repo load-run)"
  out="$(run_load "$dir" check K6="$dir/bin/k6")"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  # 백엔드는 E2E처럼 bootE2eRun(e2e 프로필, 임시 DB)으로, 127.0.0.1의 빈 포트에만 연다(결정 0161·0162). 8080을 쓰지 않는다.
  port="$(sed -n 's/.*--server.address=127.0.0.1 --server.port=\([0-9][0-9]*\).*/\1/p' "$dir/backend/gradlew.args")"
  assert_contains "$(cat "$dir/backend/gradlew.args")" "bootE2eRun" || return 1
  [ -n "$port" ] && [ "$port" -ge 20000 ] && [ "$port" -lt 32000 ] ||
    fail "백엔드 포트가 127.0.0.1의 20000~31999가 아님: $(cat "$dir/backend/gradlew.args")" || return 1
  # k6는 그 백엔드 주소로 정확성 검사 스크립트를 돌리고, 사용 통계를 보내지 않는다.
  assert_contains "$(cat "$dir/k6.args")" "BASE_URL=http://127.0.0.1:$port" &&
    assert_contains "$(cat "$dir/k6.args")" "--no-usage-report" &&
    assert_contains "$(cat "$dir/k6.args")" "load/check.js" || return 1
  backend_stopped "$dir" || return 1

  # 전체 측정은 full.js, 포트를 주면 그 포트를 쓴다.
  out="$(run_load "$dir" full K6="$dir/bin/k6" LOAD_BACKEND_PORT=23456)"; code=$?
  assert_exit "$code" 0 "$out" &&
    assert_contains "$(cat "$dir/backend/gradlew.args")" "--server.port=23456" &&
    assert_contains "$(cat "$dir/k6.args")" "load/full.js" || return 1
  backend_stopped "$dir" || return 1

  out="$(run_load "$dir" nope K6="$dir/bin/k6")"; code=$?
  assert_exit "$code" 2 "$out"
}

test_load_runner_returns_k6_exit_and_stops_backend() {
  local dir out code
  dir="$(new_load_repo load-k6-fail)"
  # k6 임계값 실패(99)를 그대로 돌려주고, 그래도 백엔드는 내린다.
  out="$(run_load "$dir" check K6="$dir/bin/k6" FAKE_K6_EXIT=99)"; code=$?
  assert_exit "$code" 99 "$out" && assert_contains "$out" "k6 종료 코드: 99" || return 1
  backend_stopped "$dir"
}

test_load_runner_fails_fast_when_backend_does_not_start() {
  local dir out code
  dir="$(new_load_repo load-no-backend)"
  # 백엔드가 뜨지 못하면 k6를 돌리지 않고 실패하며, 백엔드 로그 끝을 보여 준다.
  out="$(run_load "$dir" check K6="$dir/bin/k6" FAKE_GRADLE_FAIL=1)"; code=$?
  assert_exit "$code" 1 "$out" &&
    assert_contains "$out" "백엔드가 준비되기 전에 끝났다" &&
    assert_contains "$out" "BUILD FAILED: fake" || return 1
  [ ! -f "$dir/k6.args" ] || fail "백엔드가 뜨지 않았는데 k6를 돌림: $(cat "$dir/k6.args")"
}

test_load_runner_rejects_k6_with_bad_checksum() {
  local dir out code
  dir="$(new_load_repo load-checksum)"
  # K6를 주지 않으면 고정한 판을 받는다. 받은 파일의 SHA-256이 다르면 쓰지 않고, 캐시에 넣지 않으며, 백엔드도 띄우지 않는다.
  out="$(run_load "$dir" check)"; code=$?
  assert_exit "$code" 1 "$out" &&
    assert_contains "$out" "github.com/grafana/k6/releases/download/v" &&
    assert_contains "$out" "체크섬이 맞지 않아 쓰지 않는다" || return 1
  [ -z "$(find "$dir/k6-cache" -type f 2>/dev/null)" ] || fail "체크섬이 다른 k6가 캐시에 남음: $(find "$dir/k6-cache" -type f)" || return 1
  [ ! -f "$dir/backend/gradlew.args" ] || fail "k6를 준비하지 못했는데 백엔드를 띄움"
}

test_load_runner_staging_target() {
  local dir out code
  dir="$(new_load_repo load-staging-run)"
  # 전체 측정의 대상을 스테이징으로 고르면 백엔드를 띄우지 않고, 스테이징 API가 응답하는지 본 뒤 스테이징 주소로 full.js를 돌린다(Issue #143).
  # k6에는 대상(TARGET=staging)을 넘겨 보고서에 적고, 다른 사람의 데이터가 있는 서버로 보고 끝난 뒤 확인을 이 측정이 만든 것으로 좁힌다.
  out="$(run_load "$dir" full K6="$dir/bin/k6" LOAD_TARGET=staging)"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  [ ! -f "$dir/backend/gradlew.args" ] || fail "스테이징 측정인데 백엔드를 띄움: $(cat "$dir/backend/gradlew.args")" || return 1
  grep -qx 'https://staging.curtain-call.cloud/api/performances' "$dir/curl.log" || fail "측정 전에 스테이징 API를 확인하지 않음" || return 1
  assert_contains "$(cat "$dir/k6.args")" "BASE_URL=https://staging.curtain-call.cloud" &&
    assert_contains "$(cat "$dir/k6.args")" "TARGET=staging" &&
    assert_contains "$(cat "$dir/k6.args")" "load/full.js" || return 1

  # 대기열 효과 측정(queue)도 스테이징이면 백엔드를 띄우지 않고 그 주소로 queue.js를 돌린다(Issue #159).
  rm -f "$dir/k6.args"
  out="$(run_load "$dir" queue K6="$dir/bin/k6" LOAD_TARGET=staging)"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  [ ! -f "$dir/backend/gradlew.args" ] || fail "스테이징 대기열 측정인데 백엔드를 띄움: $(cat "$dir/backend/gradlew.args")" || return 1
  assert_contains "$(cat "$dir/k6.args")" "BASE_URL=https://staging.curtain-call.cloud" &&
    assert_contains "$(cat "$dir/k6.args")" "TARGET=staging" &&
    assert_contains "$(cat "$dir/k6.args")" "load/queue.js" || return 1

  # 스테이징이 응답하지 않으면 k6를 돌리지 않고 실패한다.
  rm -f "$dir/k6.args"
  out="$(run_load "$dir" full K6="$dir/bin/k6" LOAD_TARGET=staging FAKE_STAGING_DOWN=1)"; code=$?
  assert_exit "$code" 1 "$out" && assert_contains "$out" "staging.curtain-call.cloud" || return 1
  [ ! -f "$dir/k6.args" ] || fail "스테이징이 응답하지 않는데 k6를 돌림" || return 1

  # 임시 환경(local)은 지금처럼 백엔드를 띄우고 대상을 local로 넘긴다.
  out="$(run_load "$dir" full K6="$dir/bin/k6" LOAD_TARGET=local)"; code=$?
  assert_exit "$code" 0 "$out" &&
    assert_contains "$(cat "$dir/backend/gradlew.args")" "bootE2eRun" &&
    assert_contains "$(cat "$dir/k6.args")" "TARGET=local" || return 1
  backend_stopped "$dir"
}

test_load_runner_rejects_other_targets() {
  local dir out code target
  dir="$(new_load_repo load-targets)"
  # 대상은 임시 환경(local)과 스테이징 둘뿐이다. 운영 주소나 그 밖의 값, 주소 직접 입력은 받지 않는다(운영에는 부하를 걸지 않는다, 결정 0554).
  for mode in full queue; do
    for target in production prod curtain-call.cloud https://curtain-call.cloud https://staging.curtain-call.cloud http://127.0.0.1:8080 STAGING; do
      rm -f "$dir/k6.args" "$dir/curl.log"
      out="$(run_load "$dir" "$mode" K6="$dir/bin/k6" LOAD_TARGET="$target")"; code=$?
      assert_exit "$code" 2 "$out" && assert_contains "$out" "LOAD_TARGET" || return 1
      [ ! -f "$dir/k6.args" ] && [ ! -f "$dir/backend/gradlew.args" ] && [ ! -s "$dir/curl.log" ] ||
        fail "받지 않는 대상(${mode}, ${target})인데 백엔드·k6·curl을 부름" || return 1
    done
  done
  # PR마다 도는 정확성 검사(check)는 스테이징에 걸지 않는다.
  out="$(run_load "$dir" check K6="$dir/bin/k6" LOAD_TARGET=staging)"; code=$?
  assert_exit "$code" 2 "$out" || return 1
  [ ! -f "$dir/k6.args" ] || fail "정확성 검사를 스테이징에 돌림" || return 1
  # 실행기에는 운영 주소가 없다. 주소는 스테이징·k6 릴리스·127.0.0.1만 적는다.
  out="$(grep -oE 'https?://[A-Za-z0-9.:-]+' "$REPO/load/run.sh" | grep -vxE 'https://staging\.curtain-call\.cloud|https://github\.com|http://127\.0\.0\.1(:.*)?' || true)"
  [ -z "$out" ] || fail "load/run.sh에 스테이징·k6 릴리스·127.0.0.1 밖의 주소가 있음: $out"
}

# ---------- Stop 훅 ----------

test_hook_registered() {
  local settings="$REPO/.claude/settings.json" cmd
  [ -f "$settings" ] || fail ".claude/settings.json이 없음" || return 1
  [ -x "$REPO/.claude/hooks/stop-verify.sh" ] || fail ".claude/hooks/stop-verify.sh가 없거나 실행 권한이 없음" || return 1
  if command -v jq >/dev/null 2>&1; then
    cmd="$(jq -er '.hooks.Stop[].hooks[] | select(.type == "command") | .command' "$settings")" ||
      fail "settings.json에서 Stop 명령 훅을 찾지 못함(JSON 오류 포함)" || return 1
  else
    cmd="$(cat "$settings")"
  fi
  assert_contains "$cmd" ".claude/hooks/stop-verify.sh"
}

test_hook_passes_silently() {
  local dir out code
  dir="$(new_hook_repo hook-pass 0)"
  out="$(run_hook "$dir" '{"hook_event_name":"Stop","stop_hook_active":false}' 2>&1)"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  [ -z "$out" ] || fail "통과했는데 출력이 있음: $out"
}

test_hook_blocks_on_failure() {
  local dir err code
  dir="$(new_hook_repo hook-fail 1)"
  err="$(run_hook "$dir" '{"hook_event_name":"Stop","stop_hook_active":false}' 2>&1 >/dev/null)"; code=$?
  assert_exit "$code" 2 "$err" &&
    assert_contains "$err" "가짜 verify.sh quick" &&
    assert_contains "$err" "결과: 종료 코드 1"
}

test_hook_does_not_block_twice() {
  local dir out code
  dir="$(new_hook_repo hook-active 1)"
  out="$(run_hook "$dir" '{"hook_event_name": "Stop", "stop_hook_active": true}' 2>/dev/null)"; code=$?
  assert_exit "$code" 0 "$out" &&
    assert_contains "$out" '"systemMessage"' || return 1
  if command -v jq >/dev/null 2>&1; then
    printf '%s' "$out" | jq -e '.systemMessage' >/dev/null || fail "올바른 JSON이 아님: $out"
  fi
}

# ---------- 메인 체크아웃 수정 차단 훅 ----------

GUARD="$REPO/.claude/hooks/guard-main-checkout.sh"

# new_git_repo <이름>: 커밋 하나가 있는 git 저장소(메인 워크트리)를 만들고, 그 안의 .claude/worktrees/wt에
# 링크된 워크트리를 만든다. 실제 저장소처럼 링크된 워크트리가 경로상 메인 체크아웃 폴더 안에 있다.
new_git_repo() {
  local dir="$WORK/$1"
  mkdir -p "$dir"
  {
    git -C "$dir" init -q &&
      echo "# main" > "$dir/README.md" &&
      git -C "$dir" add README.md &&
      git -C "$dir" -c user.name=harness -c user.email=harness@example.invalid -c commit.gpgsign=false \
        commit -q --no-verify -m init &&
      git -C "$dir" worktree add -q -b wt "$dir/.claude/worktrees/wt"
  } >/dev/null 2>&1 || { echo "임시 git 저장소를 만들지 못함: $dir" >&2; return 1; }
  echo "$dir"
}

# guard_input <도구 이름> <대상 경로> [<cwd>]: Claude Code가 PreToolUse 훅에 넘기는 입력 JSON을 만든다.
guard_input() {
  local key=file_path
  [ "$1" = NotebookEdit ] && key=notebook_path
  printf '{"session_id":"harness","hook_event_name":"PreToolUse","cwd":"%s","tool_name":"%s","tool_input":{"%s":"%s"}}' \
    "${3:-$WORK}" "$1" "$key" "$2"
}

# run_guard <프로젝트 폴더> <입력 JSON>: 입력 JSON을 stdin으로 넘겨 메인 체크아웃 수정 차단 훅을 실행한다.
run_guard() {
  printf '%s' "$2" | CLAUDE_PROJECT_DIR="$1" bash "$GUARD"
}

# expect_guard <기대 종료 코드> <프로젝트 폴더> <도구 이름> <대상 경로> [<cwd>]
# 막을 때(2)는 stderr에 이유와 할 일이 있는지도 확인한다.
expect_guard() {
  local expected="$1" project="$2" err code
  shift 2
  err="$(run_guard "$project" "$(guard_input "$@")" 2>&1 >/dev/null)"; code=$?
  assert_exit "$code" "$expected" "$err" || { echo "대상: $1 $2 (프로젝트: $project)"; return 1; }
  if [ "$expected" -eq 2 ]; then
    assert_contains "$err" "메인 체크아웃" && assert_contains "$err" "워크트리" ||
      { echo "대상: $1 $2"; return 1; }
  fi
}

test_guard_registered() {
  local settings="$REPO/.claude/settings.json" matcher tool
  [ -x "$GUARD" ] || fail ".claude/hooks/guard-main-checkout.sh가 없거나 실행 권한이 없음" || return 1
  if ! command -v jq >/dev/null 2>&1; then
    assert_contains "$(cat "$settings")" ".claude/hooks/guard-main-checkout.sh"
    return
  fi
  matcher="$(jq -er '[.hooks.PreToolUse[]
      | select(any(.hooks[]; .type == "command" and (.command | contains(".claude/hooks/guard-main-checkout.sh"))))]
      | first | .matcher' "$settings")" ||
    fail "settings.json에서 이 훅을 부르는 PreToolUse 항목과 matcher를 찾지 못함(JSON 오류 포함)" || return 1
  # matcher는 도구 이름 전체와 맞춰 보는 정규식이다.
  for tool in Edit Write NotebookEdit; do
    printf '%s' "$tool" | grep -Eq "^(${matcher})\$" || fail "matcher '$matcher'가 ${tool}을 잡지 않음" || return 1
  done
  for tool in Read Bash Glob; do
    if printf '%s' "$tool" | grep -Eq "^(${matcher})\$"; then
      fail "matcher '$matcher'가 파일을 고치지 않는 도구 ${tool}까지 잡음"
      return 1
    fi
  done
}

test_guard_blocks_main_checkout() {
  local dir
  dir="$(new_git_repo guard-block)" || return 1
  mkdir -p "$dir/docs with space"
  expect_guard 2 "$dir" Edit "$dir/README.md" &&
    expect_guard 2 "$dir" Write "$dir/new/nested/file.md" &&
    expect_guard 2 "$dir" Write "$dir/docs with space/a.md" &&
    expect_guard 2 "$dir" NotebookEdit "$dir/notebook.ipynb" &&
    expect_guard 2 "$dir" Write "$dir/.claude/worktrees/not-a-worktree/file.md"
}

test_guard_blocks_main_checkout_from_worktree_session() {
  local dir wt
  dir="$(new_git_repo guard-from-wt)" || return 1
  wt="$dir/.claude/worktrees/wt"
  # 워크트리 세션(CLAUDE_PROJECT_DIR가 링크된 워크트리)이 절대 경로로 메인 체크아웃 파일을 고치려는 경우
  expect_guard 2 "$wt" Edit "$dir/README.md" &&
    # 상대 경로는 입력의 cwd를 기준으로 판단한다.
    expect_guard 2 "$dir" Edit "README.md" "$dir" &&
    expect_guard 0 "$dir" Edit "README.md" "$wt"
}

test_guard_allows_worktree_and_outside() {
  local dir wt other project
  dir="$(new_git_repo guard-allow)" || return 1
  wt="$dir/.claude/worktrees/wt"
  other="$(new_git_repo guard-other-repo)" || return 1
  mkdir -p "$WORK/outside dir"
  for project in "$dir" "$wt"; do
    expect_guard 0 "$project" Edit "$wt/README.md" &&
      expect_guard 0 "$project" Write "$wt/new/nested/file.md" &&
      expect_guard 0 "$project" NotebookEdit "$wt/notebook.ipynb" &&
      expect_guard 0 "$project" Write "$WORK/outside dir/memory.md" &&
      expect_guard 0 "$project" Write "$WORK/not-yet/created/file.md" &&
      # 다른 저장소의 메인 워크트리는 이 저장소가 아니므로 막지 않는다.
      expect_guard 0 "$project" Edit "$other/README.md" || return 1
  done
}

test_guard_ignores_invalid_input() {
  local dir input out code
  dir="$(new_git_repo guard-invalid)" || return 1
  for input in "" "not json" "[]" '{"tool_name":"Edit"}' '{"tool_name":"Edit","tool_input":{}}' \
    '{"tool_name":"Edit","tool_input":{"file_path":""}}' '{"tool_name":"Edit","tool_input":{"file_path":42}}' \
    '{"cwd":"relative-cwd","tool_name":"Write","tool_input":{"file_path":"not/yet.md"}}'; do
    out="$(run_guard "$dir" "$input" 2>&1)"; code=$?
    assert_exit "$code" 0 "$out" || { echo "입력: $input"; return 1; }
  done
}

test_guard_works_without_jq() {
  local dir bin out code tool
  dir="$(new_git_repo guard-no-jq)" || return 1
  bin="$WORK/guard-no-jq-bin"
  mkdir -p "$bin"
  for tool in git sed; do
    ln -s "$(command -v "$tool")" "$bin/$tool" || return 1
  done
  out="$(guard_input Edit "$dir/README.md" | PATH="$bin" CLAUDE_PROJECT_DIR="$dir" "$BASH" "$GUARD" 2>&1)"; code=$?
  assert_exit "$code" 2 "$out" || return 1
  out="$(guard_input Edit "$dir/.claude/worktrees/wt/README.md" |
    PATH="$bin" CLAUDE_PROJECT_DIR="$dir" "$BASH" "$GUARD" 2>&1)"; code=$?
  assert_exit "$code" 0 "$out"
}

# ---------- .gitignore ----------

test_gitignore_rules() {
  local path
  for path in .idea/misc.xml .verify-logs/quick.log .env .env.local .claude/settings.local.json \
    backend/build/x backend/.gradle/x frontend/node_modules/x frontend/dist/x frontend/coverage/x \
    e2e/node_modules/x e2e/playwright-report/x e2e/test-results/x; do
    git -C "$REPO" check-ignore -q "$path" || fail "제외돼야 하는데 제외되지 않음: $path" || return 1
  done
  for path in .env.example .claude/settings.json .claude/hooks/stop-verify.sh .claude/hooks/guard-main-checkout.sh \
    scripts/verify.sh backend/gradle/wrapper/gradle-wrapper.jar; do
    if git -C "$REPO" check-ignore -q "$path"; then
      fail "남아야 하는데 제외됨: $path"
      return 1
    fi
  done
}

# check_index <폴더>: 목차 검사 스크립트를 실행하고 출력과 종료 코드를 돌려준다.
check_index() {
  bash "$REPO/scripts/check-docs-index.sh" "$1" 2>&1
}

# new_docs_dir <이름>: 목차와 항목 파일 둘을 둔 임시 문서 폴더를 만든다.
new_docs_dir() {
  local dir="$WORK/$1"
  mkdir -p "$dir"
  printf '# 1\n' > "$dir/0001-first.md"
  printf '# 2\n' > "$dir/0002-second.md"
  printf '| [0001](0001-first.md) | 첫째 |\n| [0002](0002-second.md) | 둘째 |\n' > "$dir/README.md"
  echo "$dir"
}

test_docs_index_matches_repo() {
  local dir out code
  for dir in docs/decisions docs/history; do
    [ -f "$REPO/$dir/README.md" ] || { fail "$dir/README.md 없음"; return 1; }
    out="$(check_index "$REPO/$dir")"; code=$?
    assert_exit "$code" 0 "$out" || return 1
  done
}

test_docs_index_detects_mismatch() {
  local dir out code
  dir="$(new_docs_dir docs-ok)"
  out="$(check_index "$dir")"; code=$?
  assert_exit "$code" 0 "$out" || return 1

  dir="$(new_docs_dir docs-missing)"
  printf '# 3\n' > "$dir/0003-third.md"
  out="$(check_index "$dir")"; code=$?
  assert_exit "$code" 1 "$out" || return 1
  assert_contains "$out" "0003-third.md" || return 1

  dir="$(new_docs_dir docs-stale)"
  rm "$dir/0002-second.md"
  out="$(check_index "$dir")"; code=$?
  assert_exit "$code" 1 "$out" || return 1
  assert_contains "$out" "0002-second.md" || return 1
}

# ---------- 셸 스크립트 ----------

# bare_var_before_nonascii <파일...>: '$이름' 바로 뒤에 ASCII 밖 문자(한글, ·, — 등)가 붙은 줄을 '파일:줄 번호:내용'으로 출력한다.
# macOS 기본 bash(3.2)는 UTF-8 로캘에서 그 문자의 첫 바이트를 변수 이름의 일부로 읽는다. set -u면 'unbound variable'로 멈추고,
# 아니면 빈 값이 된다(#74, #79). Ubuntu bash 5.2와 C 로캘에서는 드러나지 않는다. '${이름}'으로 감싸면 된다.
# - 위치·특수 매개변수('$1', '$?', '$#')는 한 글자로 끝나 괜찮으므로 이름이 글자나 _로 시작하는 것만 본다.
# - 바이트로 보려고 C 로캘에서 찾는다. C 로캘의 [^[:cntrl:][:print:]]는 0x80~0xFF 바이트다.
# - 줄 전체가 주석인 줄은 실행하지 않으므로 뺀다(결함을 설명하는 주석).
bare_var_before_nonascii() {
  LC_ALL=C grep -nHE '\$[A-Za-z_][A-Za-z0-9_]*[^[:cntrl:][:print:]]' "$@" | LC_ALL=C grep -vE '^[^:]*:[0-9]+:[[:space:]]*#'
}

# shell_files <저장소>: 저장소의 셸 스크립트(*.sh)를 저장소 기준 경로로 출력한다.
# 아직 git에 더하지 않은 새 파일도 본다(.gitignore에 있는 것은 빼고, 지운 파일은 뺀다).
shell_files() {
  git -C "$1" ls-files -z --cached --others --exclude-standard -- '*.sh' |
    while IFS= read -r -d '' f; do
      if [ -f "$1/$f" ]; then printf '%s\n' "$f"; fi
    done
}

test_shell_vars_before_nonascii_wrapped() {
  local files f bad
  files="$(shell_files "$REPO")"
  # 파일 목록을 못 얻어 아무것도 보지 않고 통과하는 것을 막는다.
  for f in scripts/verify.sh deploy/deploy.sh frontend/scripts/check-image.sh; do
    printf '%s\n' "$files" | grep -qxF "$f" || fail "검사할 셸 스크립트 목록에 ${f}가 없음" || return 1
  done
  bad="$(cd "$REPO" && printf '%s\n' "$files" | while IFS= read -r f; do bare_var_before_nonascii "$f"; done)"
  [ -z "$bad" ] ||
    fail "한글 등 ASCII 밖 문자 바로 앞의 변수를 \${...}로 감싸지 않음(macOS bash 3.2가 그 문자를 변수 이름으로 읽는다):
$bad"
}

test_shell_vars_check_detects_bare_vars() {
  local file="$WORK/shell-vars.sh" got
  # 결함이 있는 줄은 '$' 대신 '@'로 적고 바꿔 쓴다. 그대로 적으면 이 파일이 위 검사에 걸린다.
  sed 's/@/$/g' > "$file" <<'EOF'
echo "실패 @failures건"
log "주의: @key가 없다"
echo "@left·$right"
echo "끝 @name— 다음"
cat > out.sh <<END
echo "\@generated가"
END
echo "실패 ${failures}건"
echo "$1가 $?가 $#개 $$의"
echo "$name 가" "$name"가 "$name:가" '${name}가'
# 주석: $name가는 실행하지 않는다
  # 들여 쓴 주석: $name가
EOF
  # 앞의 여섯 줄 중 결함이 있는 다섯 줄(1~4, 6번째 줄)만 잡아야 한다.
  # 사람의 터미널처럼 UTF-8 로캘에서 불러도 검사가 바이트로 봐야 한다(UTF-8 로캘의 grep은 한글을 출력 가능한 문자로 본다).
  got="$(export LC_ALL=C.UTF-8; bare_var_before_nonascii "$file" | cut -d: -f2 | tr '\n' ' ')"
  [ "$got" = "1 2 3 4 6 " ] || fail "잡은 줄이 1 2 3 4 6이 아님: '$got'
$(bare_var_before_nonascii "$file")"
}

test_shell_files_lists_tracked_and_new_scripts() {
  local dir got
  dir="$(new_scope_repo shell-files)" || return 1
  mkdir -p "$dir/scripts/sub" "$dir/ignored"
  touch "$dir/scripts/tracked.sh" "$dir/scripts/deleted.sh" "$dir/scripts/not-shell.txt"
  echo 'ignored/' > "$dir/.gitignore"
  scope_commit "$dir" scripts >/dev/null 2>&1 || return 1
  rm "$dir/scripts/deleted.sh"
  touch "$dir/scripts/sub/new.sh" "$dir/scripts/한글 이름.sh" "$dir/ignored/skip.sh"
  # 추적 중인 것과 아직 더하지 않은 새 파일(하위 폴더, 한글·공백 이름 포함)은 보고, 무시 목록·지운 파일·다른 확장자는 보지 않는다.
  got="$(shell_files "$dir" | LC_ALL=C sort | tr '\n' '|')"
  [ "$got" = "scripts/sub/new.sh|scripts/tracked.sh|scripts/한글 이름.sh|" ] || fail "셸 스크립트 목록이 다름: '$got'"
}

# ---------- CI·CD 워크플로 ----------

# CI(ci.yml)는 PR 검증, CD(cd.yml)는 main push의 전체 검증과 배포, develop push의 검증이다(Issue #81·#141, 결정 0260·0553).
CI_WORKFLOW="$REPO/.github/workflows/ci.yml"
CD_WORKFLOW="$REPO/.github/workflows/cd.yml"

# code_lines <파일>: 주석 줄과 빈 줄을 뺀 줄
code_lines() {
  grep -vE '^[[:space:]]*(#|$)' "$1"
}

# top_keys <파일> <맨 위 키>: 그 맨 위 키(예: on, jobs) 바로 아래 키(2칸 들여쓰기)의 이름을 한 줄에 하나씩 출력한다.
# 한 줄 형식(on: push, on: [push, pull_request])이면 그 줄을 그대로 출력해, 기대한 이름 목록과 다르게 만든다.
top_keys() {
  awk -v key="$2" '
    started && /^[^[:space:]#]/ { exit }
    started && /^  [^[:space:]#]/ { s = $0; sub(/^  /, "", s); sub(/:.*/, "", s); print s; next }
    !started && index($0, key ":") == 1 {
      rest = substr($0, length(key) + 2)
      if (rest ~ /^[[:space:]]*(#.*)?$/) started = 1
      else { print; exit }
    }
  ' "$1"
}

# without_trailing_comments: 끝에 붙은 주석·빈 줄을 뺀다. yaml_block은 다음 블록 앞에 단 주석까지 앞 블록에 붙여 내기 때문이다.
without_trailing_comments() {
  awk '{ line[NR] = $0; if ($0 !~ /^[[:space:]]*(#|$)/) last = NR } END { for (i = 1; i <= last; i++) print line[i] }'
}

# step_script <파일> <잡> <단계 이름>: 그 잡에서 '- name: <단계 이름>'인 단계의 'run: |' 블록을 들여쓰기를 뺀 셸 스크립트로 출력한다.
step_script() {
  yaml_block "$1" 2 "$2" | awk -v name="$3" '
    function indent(s) { match(s, /^ */); return RLENGTH }
    !found { if ($0 ~ /^[[:space:]]*-[[:space:]]+name:/ && index($0, "name: " name) && $0 ~ (name "[[:space:]]*$")) found = 1; next }
    !inrun {
      if ($0 ~ /^[[:space:]]*-[[:space:]]+name:/) exit
      if ($0 ~ /^[[:space:]]*run:[[:space:]]*\|[[:space:]]*$/) { inrun = 1; ind = indent($0) }
      next
    }
    { if ($0 ~ /[^[:space:]]/ && indent($0) <= ind) exit; print substr($0, ind + 3) }
  '
}

# workflow_files: .github/workflows의 워크플로 파일. 하나도 없으면 1을 돌려준다.
workflow_files() {
  local f found=1
  for f in "$REPO"/.github/workflows/*.yml "$REPO"/.github/workflows/*.yaml; do
    [ -f "$f" ] || continue
    echo "$f"
    found=0
  done
  return "$found"
}

test_ci_workflow_calls_verify_only() {
  local f direct
  for f in "$CI_WORKFLOW" "$CD_WORKFLOW"; do
    [ -f "$f" ] || fail "${f#"$REPO"/}이 없음" || return 1
    code_lines "$f" | grep -q '\./scripts/verify\.sh' || fail "${f#"$REPO"/}: ./scripts/verify.sh를 부르지 않음" || return 1
    # 검증 명령을 워크플로에 따로 늘어놓지 않는다(결정 0001). 도구 설치·캐시는 액션으로 한다.
    # 'cache: gradle', 'cache: npm'처럼 도구 이름만 쓴 설정은 명령이 아니다.
    direct="$(code_lines "$f" | grep -E '\./gradlew|(^|[^[:alnum:]_./-])gradle[[:space:]]+[[:alnum:]-]|(^|[^[:alnum:]_-])(npx|vitest)([[:space:]]|$)|npm[[:space:]]+(ci|i|install|run|test|exec)([[:space:]]|$)|playwright[[:space:]]+(test|install)|(^|[^[:alnum:]_-])k6[[:space:]]+run|load/run\.sh')"
    [ -z "$direct" ] || fail "${f#"$REPO"/}: verify.sh를 거치지 않고 검증 명령을 부름: $direct" || return 1
  done
}

test_ci_runs_on_pull_request_only() {
  local triggers jobs
  [ -f "$CI_WORKFLOW" ] || fail ".github/workflows/ci.yml이 없음" || return 1
  grep -qE '^name:[[:space:]]*CI[[:space:]]*$' "$CI_WORKFLOW" || fail "ci.yml의 워크플로 이름이 CI가 아님" || return 1
  # PR에서만 돈다. main push의 검증과 배포는 CD(cd.yml)가 맡는다(결정 0260).
  triggers="$(top_keys "$CI_WORKFLOW" on | tr '\n' ' ')"
  [ "$triggers" = "pull_request " ] || fail "ci.yml의 트리거가 pull_request 하나가 아님: '$triggers'" || return 1
  # 대상 브랜치·바꾼 파일로 거르지 않는다. 걸러져 돌지 않은 PR은 검사가 '대기'로 남는다(결정 0190: 문서만 바꾼 PR도 잡은 돌고 하네스만 실행).
  if yaml_block "$CI_WORKFLOW" 2 pull_request | grep -vE '^[[:space:]]*#' | grep -qE '^[[:space:]]+(branches|branches-ignore|paths|paths-ignore):'; then
    fail "ci.yml의 pull_request 트리거에 브랜치·경로 필터가 있음"
    return 1
  fi
  # 잡은 verify 하나다. 배포 잡이 없으므로 PR의 checks에 건너뛴 deploy가 보이지 않는다.
  jobs="$(top_keys "$CI_WORKFLOW" jobs | tr '\n' ' ')"
  [ "$jobs" = "verify " ] || fail "ci.yml의 잡이 verify 하나가 아님: '$jobs'"
}

test_cd_runs_on_main_and_develop_push() {
  local triggers push jobs
  [ -f "$CD_WORKFLOW" ] || fail ".github/workflows/cd.yml이 없음" || return 1
  grep -qE '^name:[[:space:]]*CD[[:space:]]*$' "$CD_WORKFLOW" || fail "cd.yml의 워크플로 이름이 CD가 아님" || return 1
  # main·develop push에서만 돈다. PR(같은 저장소의 브랜치 PR 포함)과 다른 브랜치 push에서는 돌지 않는다(결정 0260, 0553).
  triggers="$(top_keys "$CD_WORKFLOW" on | tr '\n' ' ')"
  [ "$triggers" = "push " ] || fail "cd.yml의 트리거가 push 하나가 아님: '$triggers'" || return 1
  # 브랜치는 main과 develop 둘이고 경로로 거르지 않는다: 두 브랜치의 모든 커밋에서 검증이 돈다.
  # main은 늘 전체 검증 뒤 배포(결정 0190, 0240), develop은 배포 없이 검증만(결정 0553). 범위는 '검증 범위' 단계가 정한다.
  push="$(yaml_block "$CD_WORKFLOW" 2 push | grep -vE '^[[:space:]]*(#|$)' | sed 's/[[:space:]]#.*//' | tr -d ' \t\n')"
  case "$push" in
    'push:branches:[main,develop]' | 'push:branches:[develop,main]' | 'push:branches:-main-develop' | 'push:branches:-develop-main') ;;
    *) fail "cd.yml의 push 트리거가 main·develop 두 브랜치(필터 없음)가 아님: '$push'"; return 1 ;;
  esac
  # 잡은 전체 검증(verify), 운영 배포(deploy), 스테이징 배포(deploy-staging) 셋이다(Issue #143).
  # 배포가 verify를 기다리고 운영은 main, 스테이징은 develop에서만 도는지는 배포 잡 테스트가 본다.
  jobs="$(top_keys "$CD_WORKFLOW" jobs | LC_ALL=C sort | tr '\n' ' ')"
  [ "$jobs" = "deploy deploy-staging verify " ] || fail "cd.yml의 잡이 verify, deploy, deploy-staging이 아님: '$jobs'"
}

test_ci_cd_verify_jobs_identical() {
  local ci_job cd_job f
  [ -f "$CI_WORKFLOW" ] || fail ".github/workflows/ci.yml이 없음" || return 1
  [ -f "$CD_WORKFLOW" ] || fail ".github/workflows/cd.yml이 없음" || return 1
  ci_job="$(yaml_block "$CI_WORKFLOW" 2 verify | without_trailing_comments)"
  cd_job="$(yaml_block "$CD_WORKFLOW" 2 verify | without_trailing_comments)"
  [ -n "$ci_job" ] || fail "ci.yml에 verify 잡이 없음" || return 1
  # 두 verify 잡은 주석까지 글자 하나 다르지 않다(결정 0262). PR에서 통과한 검증과 main에서 배포 전에 도는 검증이 같아야 한다.
  # 이벤트에 따라 다른 것(검증 범위)은 잡 안에서 github.event_name으로 가른다.
  if [ "$ci_job" != "$cd_job" ]; then
    echo "ci.yml과 cd.yml의 verify 잡이 다름(< ci.yml, > cd.yml):"
    diff <(printf '%s\n' "$ci_job") <(printf '%s\n' "$cd_job") | head -n 20
    return 1
  fi
  # 잡 밖에서 verify에 영향을 주는 설정도 같아야 한다: 셸을 bash로 적어야 -eo pipefail로 돌아 tee 앞 verify.sh의 실패가 단계 실패가 된다.
  for f in "$CI_WORKFLOW" "$CD_WORKFLOW"; do
    [ "$(yaml_block "$f" 0 defaults | grep -vE '^[[:space:]]*(#|$)' | tr -d ' \t\n')" = 'defaults:run:shell:bash' ] ||
      fail "${f#"$REPO"/}: 맨 위 defaults가 run.shell: bash 하나가 아님" || return 1
  done
}

# expect_event_scope <저장소> <워크플로> <이벤트> <기대 범위> [<ref> [<before>]]: 워크플로 verify 잡의 '검증 범위' 단계를
# 그 이벤트(push면 브랜치 ref와 push 전 커밋 before도)로 저장소에서 돌려, 단계 출력(GITHUB_OUTPUT)의 mode가 기대 범위인지 확인한다.
# 단계에 주는 값은 GitHub의 github.event_name, github.ref, github.event.before를 흉내 낸다. PR에는 before가 없다.
expect_event_scope() {
  local script mode name="${2#"$REPO"/}" desc="$3${5:+ $5}"
  [ -f "$2" ] || fail "${name}이 없음" || return 1
  script="$(step_script "$2" verify '검증 범위')"
  [ -n "$script" ] || fail "${name}: verify 잡에 '검증 범위' 단계의 run 블록이 없음" || return 1
  : > "$1.output"
  (cd "$1" && EVENT_NAME="$3" REF="${5:-}" BEFORE="${6:-}" GITHUB_OUTPUT="$1.output" bash -eo pipefail -c "$script") >/dev/null 2>&1 ||
    fail "${name}: ${desc} 이벤트에서 '검증 범위' 단계가 실패함" || return 1
  mode="$(sed -n 's/^mode=//p' "$1.output")"
  [ "$mode" = "$4" ] || fail "${name}: ${desc} 이벤트의 검증 범위가 '${4}'가 아니라 '${mode}'"
}

test_verify_scope_by_event() {
  local dir base
  dir="$(new_scope_repo scope-event)" || return 1
  mkdir -p "$dir/scripts" && cp "$REPO/scripts/ci-scope.sh" "$dir/scripts/" && scope_commit "$dir" scripts >/dev/null 2>&1 || return 1
  base="$(git -C "$dir" rev-parse HEAD)"
  echo b > "$dir/docs/b.md"
  scope_commit "$dir" docs >/dev/null 2>&1 || return 1
  # 같은 커밋(문서만 바뀜)에서 '검증 범위' 단계를 각 워크플로의 이벤트로 돌린다.
  # PR(CI)과 develop push(CD)는 ci-scope.sh로 정해 하네스만, main push(CD)는 바뀐 파일과 관계없이 전체다(결정 0190, 0553).
  expect_event_scope "$dir" "$CI_WORKFLOW" pull_request harness || return 1
  expect_event_scope "$dir" "$CD_WORKFLOW" push all refs/heads/main "$base" || return 1
  expect_event_scope "$dir" "$CD_WORKFLOW" push harness refs/heads/develop "$base" || return 1
  # develop push는 push 전 커밋(before)부터 비교한다. 한 번에 올린 커밋 중 마지막 커밋만 문서여도 앞 커밋이 코드를 바꿨으면 전체다.
  echo A2 > "$dir/backend/A.java"
  scope_commit "$dir" code >/dev/null 2>&1 || return 1
  echo c > "$dir/docs/c.md"
  scope_commit "$dir" docs-after-code >/dev/null 2>&1 || return 1
  expect_event_scope "$dir" "$CD_WORKFLOW" push all refs/heads/develop "$base" || return 1
  # push 전 커밋을 알 수 없으면(브랜치를 새로 만든 push는 0이 40개) 범위를 줄일 근거가 없어 전체다.
  expect_event_scope "$dir" "$CD_WORKFLOW" push all refs/heads/develop 0000000000000000000000000000000000000000 || return 1
  expect_event_scope "$dir" "$CD_WORKFLOW" push all refs/heads/develop ''
}

test_ci_workflows_pin_official_actions() {
  local files f bad
  files="$(workflow_files)" || fail ".github/workflows에 워크플로가 없음" || return 1
  while IFS= read -r f; do
    # GitHub 공식 actions/*만, 40자 커밋 SHA로 고정하고 버전을 주석에 적는다(결정 0191).
    bad="$(grep -E '^[[:space:]]*(-[[:space:]]+)?uses:' "$f" |
      grep -vE '^[[:space:]]*(-[[:space:]]+)?uses:[[:space:]]*actions/[A-Za-z0-9._-]+@[0-9a-f]{40}[[:space:]]+#[[:space:]]*v[0-9]')"
    [ -z "$bad" ] || fail "${f#"$REPO"/}: 공식 actions/*를 커밋 SHA와 버전 주석으로 고정하지 않음: $bad" || return 1
  done <<EOF
$files
EOF
}

test_ci_workflows_least_privilege() {
  local files f checkouts kept
  files="$(workflow_files)" || fail ".github/workflows에 워크플로가 없음" || return 1
  while IFS= read -r f; do
    # 워크플로 맨 위에서 토큰 권한을 저장소 읽기로 둔다(결정 0191).
    grep -A1 -E '^permissions:[[:space:]]*$' "$f" | grep -qE '^[[:space:]]+contents:[[:space:]]*read[[:space:]]*$' ||
      fail "${f#"$REPO"/}: 맨 위 permissions 바로 아래가 contents: read가 아님" || return 1
    if code_lines "$f" | grep -qE 'write-all|:[[:space:]]*write[[:space:]]*(#|$)'; then
      fail "${f#"$REPO"/}: 쓰기 권한이 있음"
      return 1
    fi
    # 외부 PR의 코드가 쓰기 토큰·비밀값과 함께 돌 수 있는 트리거는 쓰지 않는다(저장소를 공개로 바꾼 뒤에도 안전하게).
    if code_lines "$f" | grep -qE '(^|[^[:alnum:]_])(pull_request_target|workflow_run)([^[:alnum:]_]|$)'; then
      fail "${f#"$REPO"/}: pull_request_target 또는 workflow_run 트리거가 있음"
      return 1
    fi
    # checkout은 토큰을 디스크(git 설정)에 남기지 않는다. 검증 중 도는 의존성 설치 스크립트가 읽지 못하게 한다.
    checkouts="$(grep -cE 'uses:[[:space:]]*actions/checkout@' "$f")"
    kept="$(grep -cE '^[[:space:]]+persist-credentials:[[:space:]]*false[[:space:]]*$' "$f")"
    [ "$checkouts" -eq "$kept" ] ||
      fail "${f#"$REPO"/}: checkout ${checkouts}개 중 persist-credentials: false가 ${kept}개" || return 1
  done <<EOF
$files
EOF
}

test_ci_workflow_summary_marker() {
  local f
  # 워크플로는 verify.sh 출력의 이 줄부터 끝까지를 실행 화면(Job Summary)에 옮긴다.
  for f in "$CI_WORKFLOW" "$CD_WORKFLOW"; do
    [ -f "$f" ] || fail "${f#"$REPO"/}이 없음" || return 1
    grep -q '===== 검증 요약' "$f" || fail "${f#"$REPO"/}: '===== 검증 요약' 줄로 요약을 찾지 않음" || return 1
  done
  grep -q 'echo "===== 검증 요약' "$REPO/scripts/verify.sh" || fail "verify.sh가 '===== 검증 요약' 줄을 출력하지 않음"
}

MUTATION_WORKFLOW="$REPO/.github/workflows/mutation.yml"

test_mutation_workflow_manual_only() {
  local direct
  [ -f "$MUTATION_WORKFLOW" ] || fail ".github/workflows/mutation.yml이 없음" || return 1
  # 뮤테이션 테스트는 수동 실행(workflow_dispatch)으로만 돌린다. PR·push마다 돌리지 않는다(결정 0202).
  code_lines "$MUTATION_WORKFLOW" | grep -qE '^[[:space:]]*workflow_dispatch:' || fail "workflow_dispatch 트리거가 없음" || return 1
  # 블록 형식(  push:)과 한 줄 형식(on: [workflow_dispatch, push]) 모두 본다.
  if code_lines "$MUTATION_WORKFLOW" | grep -qE '^[[:space:]]*(pull_request|push|schedule|merge_group|workflow_call):|^on:.*(pull_request|push|schedule|merge_group|workflow_call)'; then
    fail "workflow_dispatch 말고 다른 트리거가 있음"
    return 1
  fi
  # 검증 명령은 verify.sh에만 둔다(결정 0001).
  code_lines "$MUTATION_WORKFLOW" | grep -q '\./scripts/verify\.sh mutation' || fail "./scripts/verify.sh mutation을 부르지 않음" || return 1
  direct="$(code_lines "$MUTATION_WORKFLOW" | grep -E '\./gradlew|(^|[^[:alnum:]_./-])gradle[[:space:]]+[[:alnum:]-]')"
  [ -z "$direct" ] || fail "워크플로가 verify.sh를 거치지 않고 Gradle을 부름: $direct" || return 1
  # 측정 결과(PIT 리포트)는 성공해도 산출물로 남긴다.
  code_lines "$MUTATION_WORKFLOW" | grep -q 'backend/build/reports/pitest' || fail "PIT 리포트를 산출물로 올리지 않음"
}

LOAD_WORKFLOW="$REPO/.github/workflows/load.yml"

test_load_workflow_manual_only() {
  local direct
  [ -f "$LOAD_WORKFLOW" ] || fail ".github/workflows/load.yml이 없음" || return 1
  grep -qE '^name:[[:space:]]*Load[[:space:]]*$' "$LOAD_WORKFLOW" || fail "load.yml의 워크플로 이름이 Load가 아님" || return 1
  # 전체 측정은 수동 실행(workflow_dispatch)으로만 돌린다. PR·push마다 도는 것은 verify.sh 전체 안의 짧은 정확성 검사다(결정 0312).
  [ "$(top_keys "$LOAD_WORKFLOW" on | tr '\n' ' ')" = "workflow_dispatch " ] || fail "load.yml의 트리거가 workflow_dispatch 하나가 아님" || return 1
  # 검증 명령은 verify.sh에만 둔다(결정 0001): k6·Gradle·실행기를 직접 부르지 않는다.
  code_lines "$LOAD_WORKFLOW" | grep -q '\./scripts/verify\.sh load-full' || fail "./scripts/verify.sh load-full을 부르지 않음" || return 1
  direct="$(code_lines "$LOAD_WORKFLOW" | grep -E '\./gradlew|(^|[^[:alnum:]_./-])gradle[[:space:]]+[[:alnum:]-]|(^|[^[:alnum:]_-])k6[[:space:]]+run|load/run\.sh')"
  [ -z "$direct" ] || fail "워크플로가 verify.sh를 거치지 않고 측정 명령을 부름: $direct" || return 1
  # 측정 결과(보고서, 요약 JSON, 백엔드 로그)는 성공해도 산출물로 남긴다.
  code_lines "$LOAD_WORKFLOW" | grep -qE '^[[:space:]]+load/results/?[[:space:]]*$' || fail "측정 결과(load/results/)를 산출물로 올리지 않음"
}

test_load_workflow_target_choice() {
  local inputs options prod
  [ -f "$LOAD_WORKFLOW" ] || fail ".github/workflows/load.yml이 없음" || return 1
  # 대상은 고르기(choice)로만 받는다: 임시 환경(local, 기본)과 스테이징(staging) 둘. 주소를 직접 적는 칸은 없다(Issue #143).
  inputs="$(yaml_block "$LOAD_WORKFLOW" 2 workflow_dispatch | grep -vE '^[[:space:]]*(#|$)' | sed 's/[[:space:]]#.*//')"
  [ "$(printf '%s\n' "$inputs" | grep -cE '^      [A-Za-z_-]+:')" -eq 1 ] && printf '%s\n' "$inputs" | grep -qE '^      target:' ||
    fail "load.yml의 입력이 target 하나가 아님: $inputs" || return 1
  printf '%s\n' "$inputs" | grep -qE '^        type:[[:space:]]*choice[[:space:]]*$' || fail "target이 고르기(choice)가 아님" || return 1
  printf '%s\n' "$inputs" | grep -qE '^        default:[[:space:]]*local[[:space:]]*$' || fail "target의 기본값이 local이 아님" || return 1
  options="$(printf '%s\n' "$inputs" | awk '/^        options:/ { o = 1; next } o && /^          - / { sub(/^          - /, ""); gsub(/[[:space:]]/, ""); print; next } o { exit }' | tr '\n' ' ')"
  [ "$options" = "local staging " ] || fail "target의 선택지가 local·staging이 아님: '$options'" || return 1
  # 고른 값은 verify.sh에 LOAD_TARGET으로 넘긴다. 받지 않는 값은 실행기(load/run.sh)가 거절한다.
  yaml_block "$LOAD_WORKFLOW" 2 load | grep -qE '^          LOAD_TARGET:[[:space:]]*\$\{\{[[:space:]]*inputs\.target[[:space:]]*\}\}[[:space:]]*$' ||
    fail "'verify.sh load-full' 단계가 LOAD_TARGET에 inputs.target을 넘기지 않음" || return 1
  # 워크플로에 운영 주소가 없다.
  prod="$(code_lines "$LOAD_WORKFLOW" | grep -E 'curtain-call\.cloud' | grep -vE 'staging\.curtain-call\.cloud' || true)"
  [ -z "$prod" ] || fail "load.yml에 운영 주소가 있음: $prod"
}

test_ci_failure_artifacts_include_load_results() {
  local f
  # PR의 부하 검사가 실패하면 백엔드 로그(load/results/check-backend.log)로 원인을 본다. 두 verify 잡이 같으므로 두 파일 모두 본다.
  for f in "$CI_WORKFLOW" "$CD_WORKFLOW"; do
    [ -f "$f" ] || fail "${f#"$REPO"/}이 없음" || return 1
    yaml_block "$f" 2 verify | code_lines /dev/stdin | grep -qE '^[[:space:]]+load/results/?[[:space:]]*$' ||
      fail "${f#"$REPO"/}: verify 잡의 실패 산출물에 load/results/가 없음" || return 1
  done
}

# new_scope_repo <이름>: docs/a.md, backend/A.java, 루트 CLAUDE.md를 커밋한 git 저장소를 만든다.
new_scope_repo() {
  local dir="$WORK/$1"
  mkdir -p "$dir/docs" "$dir/backend"
  echo a > "$dir/docs/a.md"
  echo A > "$dir/backend/A.java"
  echo c > "$dir/CLAUDE.md"
  { git -C "$dir" init -q && scope_commit "$dir" init; } >/dev/null 2>&1 ||
    { echo "임시 git 저장소를 만들지 못함: $dir" >&2; return 1; }
  echo "$dir"
}

# scope_commit <저장소> <메시지>: 지금 변경을 모두 커밋한다.
scope_commit() {
  git -C "$1" add -A &&
    git -C "$1" -c user.name=harness -c user.email=harness@example.invalid -c commit.gpgsign=false \
      commit -q --no-verify -m "$2"
}

# expect_scope <기대 출력> <저장소> <기준> <대상> <설명>: scripts/ci-scope.sh의 출력(stdout)과 종료 코드 0을 확인한다.
expect_scope() {
  local out code
  out="$(cd "$2" && bash "$REPO/scripts/ci-scope.sh" "$3" "$4" 2>/dev/null)"; code=$?
  [ "$code" -eq 0 ] && [ "$out" = "$1" ] && return 0
  echo "$5: 기대 '$1'(종료 코드 0), 실제 '$out'(종료 코드 $code)"
  return 1
}

test_ci_scope_docs_only_runs_harness() {
  local dir
  dir="$(new_scope_repo scope-docs)" || return 1
  echo b > "$dir/docs/b.md"
  echo a2 > "$dir/docs/a.md"
  mkdir -p "$dir/docs/history" && echo h > "$dir/docs/history/한글 이름.md"
  scope_commit "$dir" docs >/dev/null 2>&1 || return 1
  expect_scope harness "$dir" HEAD^ HEAD "docs/만 바뀜(한글·공백 파일 이름 포함)"
}

test_ci_scope_runs_all_otherwise() {
  local dir
  dir="$(new_scope_repo scope-all)" || return 1
  echo b > "$dir/docs/b.md"
  echo A2 > "$dir/backend/A.java"
  scope_commit "$dir" mixed >/dev/null 2>&1 || return 1
  expect_scope all "$dir" HEAD^ HEAD "docs/와 코드가 함께 바뀜" || return 1

  mkdir -p "$dir/load" && echo k > "$dir/load/check.js"
  scope_commit "$dir" load-only >/dev/null 2>&1 || return 1
  expect_scope all "$dir" HEAD^ HEAD "load/만 바뀜(부하 검사)" || return 1

  echo c2 > "$dir/CLAUDE.md"
  scope_commit "$dir" claude-md >/dev/null 2>&1 || return 1
  expect_scope all "$dir" HEAD^ HEAD "루트 CLAUDE.md만 바뀜(테스트가 오류 코드 표를 읽음)" || return 1

  git -C "$dir" mv backend/A.java docs/A.java >/dev/null 2>&1 &&
    scope_commit "$dir" move-into-docs >/dev/null 2>&1 || return 1
  expect_scope all "$dir" HEAD^ HEAD "코드 파일을 docs/로 옮김" || return 1

  expect_scope all "$dir" HEAD HEAD "바뀐 파일 없음" || return 1
  expect_scope all "$dir" 0123456789abcdef0123456789abcdef01234567 HEAD "없는 커밋"
}

# ---------- 배포 ----------

COMPOSE_PROD="$REPO/deploy/compose.prod.yaml"

# yaml_block <파일> <들여쓰기 칸 수> <키>: '<들여쓰기><키>:' 줄부터, 들여쓰기가 같거나 얕은 다음 줄(주석·빈 줄 제외) 전까지를 출력한다.
# 워크플로의 잡(jobs 아래 2칸)과 Compose의 서비스(services 아래 2칸)를 꺼낼 때 쓴다.
yaml_block() {
  awk -v ind="$2" -v key="$3" '
    function indent(s) { match(s, /^ */); return RLENGTH }
    BEGIN { pre = sprintf("%" ind "s", "") }
    {
      if (started) {
        if ($0 ~ /^[[:space:]]*[^[:space:]#]/ && indent($0) <= ind) exit
        print
        next
      }
      if (index($0, pre key ":") == 1 && indent($0) == ind) { started = 1; print }
    }
  ' "$1"
}

# check_deploy_job <잡> <브랜치> <환경> <대상>: CD의 배포 잡 하나가 verify를 기다리고, 그 브랜치의 push에서만, 그 GitHub 환경으로,
# 한 번에 하나씩 ./deploy/deploy.sh를 그 대상(DEPLOY_TARGET)으로 부르는지 본다.
check_deploy_job() {
  local job="$1" branch="$2" env="$3" target="$4" block cond
  block="$(yaml_block "$CD_WORKFLOW" 2 "$job" | grep -vE '^[[:space:]]*(#|$)')"
  [ -n "$block" ] || fail "cd.yml에 ${job} 잡이 없음" || return 1
  # verify가 통과한 커밋만 배포한다(Issue #74 '이미 정한 정책', 결정 0240).
  printf '%s\n' "$block" | grep -qE '^    needs:[[:space:]]*(verify|\[[[:space:]]*verify[[:space:]]*\])[[:space:]]*$' ||
    fail "${job} 잡에 needs: verify가 없음" || return 1
  # 그 브랜치의 push에서만 돈다. PR(같은 저장소의 브랜치 PR 포함)에서는 돌지 않는다.
  # 운영은 main push에서만, 스테이징은 develop push에서만 배포한다(결정 0553, Issue #143). 조건에 다른 브랜치를 더하지 못하게 조건 전체를 본다.
  cond="$(printf '%s\n' "$block" | grep -E '^    if:' | sed 's/[[:space:]]#.*//; s/[[:space:]]*$//')"
  [ "$cond" = "    if: github.event_name == 'push' && github.ref == 'refs/heads/$branch'" ] ||
    fail "${job} 잡의 조건이 ${branch} push 하나가 아님: '$cond'" || return 1
  # 접속 정보는 그 브랜치에서만 쓸 수 있는 환경에 둔다(결정 0243, Issue #143). 환경 이름을 글자 그대로 적는다(식으로 고르지 않는다).
  printf '%s\n' "$block" | grep -qE "^      name:[[:space:]]*$env[[:space:]]*$" ||
    fail "${job} 잡이 ${env} 환경을 쓰지 않음" || return 1
  [ "$(printf '%s\n' "$block" | grep -cE '^    environment:')" -eq 1 ] || fail "${job} 잡에 environment가 하나가 아님" || return 1
  # 배포는 대상마다 한 번에 하나씩. 진행 중인 배포를 취소하지 않는다.
  printf '%s\n' "$block" | grep -qE "^      group:[[:space:]]*deploy-$env[[:space:]]*$" || fail "${job} 잡의 concurrency 그룹이 deploy-${env}가 아님" || return 1
  printf '%s\n' "$block" | grep -qE '^      cancel-in-progress:[[:space:]]*false[[:space:]]*$' ||
    fail "${job} 잡의 concurrency가 cancel-in-progress: false가 아님" || return 1
  # 순서 꼬임 판단(서버의 커밋이 이 커밋의 조상인지)에 이력 전체가 필요하다.
  printf '%s\n' "$block" | grep -qE '^          fetch-depth:[[:space:]]*0[[:space:]]*$' || fail "${job} 잡의 checkout이 fetch-depth: 0이 아님" || return 1
  printf '%s\n' "$block" | grep -q '\./deploy/deploy\.sh' || fail "${job} 잡이 ./deploy/deploy.sh를 부르지 않음" || return 1
  # 배포 스크립트에 대상을 알려 준다. 스크립트는 도메인과 서버가 그 대상인지 확인하고, 배포 요약에 대상을 적는다.
  printf '%s\n' "$block" | grep -qE "^          DEPLOY_TARGET:[[:space:]]*$target[[:space:]]*$" || fail "${job} 잡이 DEPLOY_TARGET: ${target}을 넘기지 않음"
}

test_deploy_job_runs_after_verify_on_main_only() {
  local files f
  [ -f "$CD_WORKFLOW" ] || fail ".github/workflows/cd.yml이 없음" || return 1
  # 배포 명령을 부르는 워크플로는 CD 하나다(결정 0260). CI(PR)나 다른 워크플로에서 배포하지 않는다.
  files="$(workflow_files)" || fail ".github/workflows에 워크플로가 없음" || return 1
  while IFS= read -r f; do
    [ "$f" = "$CD_WORKFLOW" ] && continue
    if code_lines "$f" | grep -qE 'deploy/deploy\.sh|environment:'; then
      fail "${f#"$REPO"/}: CD 밖에서 deploy/deploy.sh를 부르거나 배포 환경을 씀"
      return 1
    fi
  done <<EOF
$files
EOF
  check_deploy_job deploy main production production || return 1
  check_deploy_job deploy-staging develop staging staging || return 1
  # 환경을 쓰는 잡은 이 둘뿐이다(검증 잡은 환경의 비밀값을 읽지 못한다).
  [ "$(code_lines "$CD_WORKFLOW" | grep -cE '^    environment:')" -eq 2 ] || fail "cd.yml에 배포 잡 둘 밖의 environment가 있음"
}

test_deploy_jobs_same_steps() {
  local prod staging
  [ -f "$CD_WORKFLOW" ] || fail ".github/workflows/cd.yml이 없음" || return 1
  # 운영과 스테이징은 같은 단계로 배포한다(이미지 빌드·확인·전송, 서버 교체, 되돌리기, 공개 주소 확인). 다른 것은 대상(DEPLOY_TARGET) 한 줄이다.
  # 그래야 스테이징 배포의 성공이 릴리스 뒤 운영 배포를 미리 보여 준다(Issue #143).
  prod="$(yaml_block "$CD_WORKFLOW" 2 deploy | without_trailing_comments | awk '/^    steps:/ { s = 1 } s' | grep -vE '^          DEPLOY_TARGET:')"
  staging="$(yaml_block "$CD_WORKFLOW" 2 deploy-staging | without_trailing_comments | awk '/^    steps:/ { s = 1 } s' | grep -vE '^          DEPLOY_TARGET:')"
  [ -n "$prod" ] && [ -n "$staging" ] || fail "cd.yml의 배포 잡에 steps가 없음" || return 1
  if [ "$prod" != "$staging" ]; then
    echo "deploy와 deploy-staging 잡의 단계가 DEPLOY_TARGET 밖에서 다름(< deploy, > deploy-staging):"
    diff <(printf '%s\n' "$prod") <(printf '%s\n' "$staging") | head -n 20
    return 1
  fi
}

test_secrets_only_in_deploy_job() {
  local files f total inside pattern job
  files="$(workflow_files)" || fail ".github/workflows에 워크플로가 없음" || return 1
  # secrets.X, toJSON(secrets), secrets: inherit 모두 잡는다. 환경 변수(vars.X, 배포 도메인)도 배포 접속 정보라 같이 본다.
  pattern='(^|[^[:alnum:]_])(secrets|vars)([^[:alnum:]_-]|$)'
  while IFS= read -r f; do
    total="$(code_lines "$f" | grep -cE "$pattern")"
    inside=0
    if [ "$f" = "$CD_WORKFLOW" ]; then
      # 운영 배포(deploy, production 환경)와 스테이징 배포(deploy-staging, staging 환경)만 쓴다(Issue #143).
      for job in deploy deploy-staging; do
        inside=$((inside + $(yaml_block "$f" 2 "$job" | grep -vE '^[[:space:]]*#' | grep -cE "$pattern")))
      done
    fi
    # 검증 잡(PR의 코드가 도는 곳)과 다른 워크플로는 비밀값을 쓰지 않는다.
    [ "$total" -eq "$inside" ] ||
      fail "${f#"$REPO"/}: 배포 잡 밖에서 비밀값·환경 변수를 씀(전체 ${total}곳, 배포 잡 ${inside}곳)" || return 1
  done <<EOF
$files
EOF
}

test_prod_compose_waits_for_db_and_opens_only_web() {
  local svc block deps
  [ -f "$COMPOSE_PROD" ] || fail "deploy/compose.prod.yaml이 없음" || return 1
  for svc in db redis backend web; do
    block="$(yaml_block "$COMPOSE_PROD" 2 "$svc")"
    [ -n "$block" ] || fail "서비스 ${svc}가 없음" || return 1
    # 시작에 실패하거나 메모리가 모자라 끝나도 다시 띄운다(결정 0214).
    printf '%s\n' "$block" | grep -qE '^    restart:[[:space:]]*(unless-stopped|always)[[:space:]]*$' ||
      fail "${svc}에 재시작 정책(unless-stopped 또는 always)이 없음" || return 1
    if [ "$svc" != web ] && printf '%s\n' "$block" | grep -qE '^    (ports|network_mode):'; then
      fail "${svc}가 바깥에 포트를 연다(백엔드·DB·Redis는 열지 않는다, 결정 0210·0612)"
      return 1
    fi
  done
  # 백엔드는 시작할 때 DB에 붙지 못하면 끝나므로, DB 상태 확인(pg_isready)이 통과한 뒤 시작한다(결정 0214).
  yaml_block "$COMPOSE_PROD" 2 db | grep -q 'pg_isready' || fail "db의 상태 확인이 pg_isready가 아님" || return 1
  deps="$(yaml_block "$COMPOSE_PROD" 2 backend | awk '/^    depends_on:/ { d = 1; next } d && /^    [^ ]/ { exit } d')"
  printf '%s\n' "$deps" | grep -A2 -E '^      db:' | grep -qE 'condition:[[:space:]]*service_healthy' ||
    fail "backend가 db의 service_healthy를 기다리지 않음" || return 1
  deps="$(yaml_block "$COMPOSE_PROD" 2 web | awk '/^    depends_on:/ { d = 1; next } d && /^    [^ ]/ { exit } d')"
  printf '%s\n' "$deps" | grep -A2 -E '^      backend:' | grep -qE 'condition:[[:space:]]*service_healthy' ||
    fail "web이 backend의 service_healthy를 기다리지 않음" || return 1
  # 바깥에는 웹만 연다: HTTP(인증서 발급·HTTPS로 보내기)와 HTTPS.
  block="$(yaml_block "$COMPOSE_PROD" 2 web)"
  printf '%s\n' "$block" | grep -qE '"80:80"' || fail "web이 80을 열지 않음" || return 1
  printf '%s\n' "$block" | grep -qE '"443:443"' || fail "web이 443을 열지 않음" || return 1
  # 웹은 서버 .env의 서버 종류를 받아 스테이징에서만 테스트 서버 표시와 검색 노출 막기를 켠다. 값이 없으면(지금의 운영 서버) production이다(Issue #143).
  printf '%s\n' "$block" | grep -qE '^      CURTAINCALL_ENVIRONMENT:[[:space:]]*\$\{CURTAINCALL_ENVIRONMENT:-production\}[[:space:]]*$' ||
    fail "web이 CURTAINCALL_ENVIRONMENT(없으면 production)를 받지 않음" || return 1
  # 백엔드와 DB는 서버 종류를 모른다. 스테이징과 운영은 같은 이미지·같은 동작이고 화면 표시와 응답 헤더만 다르다.
  if grep -vE '^[[:space:]]*#' "$COMPOSE_PROD" | grep -c 'CURTAINCALL_ENVIRONMENT' | grep -qvx 1; then
    fail "CURTAINCALL_ENVIRONMENT를 web 밖에서도 씀"
    return 1
  fi
}

test_prod_compose_runs_redis_for_queue() {
  local block deps cmd
  [ -f "$COMPOSE_PROD" ] || fail "deploy/compose.prod.yaml이 없음" || return 1
  block="$(yaml_block "$COMPOSE_PROD" 2 redis | grep -vE '^[[:space:]]*#')"
  [ -n "$block" ] || fail "서비스 redis가 없음(대기열 저장소, 결정 0612)" || return 1
  # 판과 다이제스트로 고정한다(DB 이미지와 같은 방식). 서버가 Docker Hub에서 받는다.
  printf '%s\n' "$block" | grep -qE '^    image:[[:space:]]*redis:[0-9]+\.[0-9]+\.[0-9]+[^@[:space:]]*@sha256:[0-9a-f]{64}[[:space:]]*$' ||
    fail "redis 이미지가 판과 다이제스트로 고정돼 있지 않음" || return 1
  # 다시 시작해도 줄과 입장을 남긴다(AOF, 1초마다 기록, 데이터 폴더는 볼륨). 메모리 64MB, 넘치면 내보내지 않고 쓰기를 거절한다(결정 0610의 6번·0612).
  cmd="$(printf '%s\n' "$block" | grep -E '^    command:')"
  for want in '--appendonly yes' '--appendfsync everysec' '--maxmemory 64mb' '--maxmemory-policy noeviction'; do
    printf '%s\n' "$cmd" | tr -d '[]",' | tr -s ' ' | grep -qF -- "$want" || fail "redis command에 '${want}'가 없음" || return 1
  done
  printf '%s\n' "$block" | grep -qE '^      - redis-data:/data[[:space:]]*$' || fail "redis의 데이터 폴더(/data)가 볼륨 redis-data에 있지 않음" || return 1
  grep -qE '^  redis-data:' "$COMPOSE_PROD" || fail "볼륨 redis-data가 정의돼 있지 않음" || return 1
  # 비밀번호를 두지 않는다(사람이 정함, 결정 0610의 10번). 내부 망에만 있고 포트를 열지 않는다(위 시험).
  if printf '%s\n' "$block" | grep -qiE 'requirepass|REDIS_PASSWORD'; then
    fail "redis에 비밀번호를 둔다(두지 않기로 했다, 결정 0610의 10번)"
    return 1
  fi
  printf '%s\n' "$block" | grep -qE 'redis-cli.*ping' || fail "redis의 상태 확인이 redis-cli ping이 아님" || return 1
  printf '%s\n' "$block" | grep -qE '^    logging:[[:space:]]*\*logging[[:space:]]*$' || fail "redis 로그가 10MB × 3개 설정(*logging)을 쓰지 않음" || return 1
  # 백엔드는 Redis 상태 확인이 통과한 뒤 시작한다.
  deps="$(yaml_block "$COMPOSE_PROD" 2 backend | awk '/^    depends_on:/ { d = 1; next } d && /^    [^ ]/ { exit } d')"
  printf '%s\n' "$deps" | grep -A2 -E '^      redis:' | grep -qE 'condition:[[:space:]]*service_healthy' ||
    fail "backend가 redis의 service_healthy를 기다리지 않음" || return 1
}

test_prod_compose_passes_toss_keys_only_to_backend() {
  local block name in_backend total
  [ -f "$COMPOSE_PROD" ] || fail "deploy/compose.prod.yaml이 없음" || return 1
  block="$(yaml_block "$COMPOSE_PROD" 2 backend | grep -vE '^[[:space:]]*#')"
  # 토스 테스트 키는 서버 .env에서만 읽는다. 기본값이 없고, 없거나 비어 있으면 Compose가 문서 위치('토스페이먼츠 테스트 키')를 알리며 멈춘다(Issue #147).
  for name in TOSS_CLIENT_KEY TOSS_SECRET_KEY; do
    [ "$(printf '%s\n' "$block" | grep -cE '^      '"$name"':[[:space:]]*\$\{'"$name"':\?[^}]*토스페이먼츠 테스트 키[^}]*\}[[:space:]]*$')" -eq 1 ] ||
      fail "backend가 ${name}를 '\${${name}:?…토스페이먼츠 테스트 키…}' 한 줄로 받지 않음" || return 1
  done
  # 백엔드에만 넘긴다(결정 0571 7번). DB와 웹(Caddy)은 토스 키를 받지 않는다. 화면용 키는 결제 준비 응답으로 화면에 간다.
  in_backend="$(printf '%s\n' "$block" | grep -c 'TOSS_')"
  total="$(grep -vE '^[[:space:]]*#' "$COMPOSE_PROD" | grep -c 'TOSS_')"
  [ "$in_backend" -eq 2 ] && [ "$total" -eq 2 ] ||
    fail "TOSS_는 backend의 두 줄에만 있어야 함(backend ${in_backend}줄, 파일 전체 ${total}줄, 주석 제외)"
}

# ---------- 서버 준비 스크립트(.env) ----------

SETUP_SERVER="$REPO/deploy/setup-server.sh"

# setup_env_functions: deploy/setup-server.sh에서 .env를 만들고 고치는 함수(표식 줄 '# >>> env-file'과 '# <<< env-file' 사이)를 꺼낸다.
# 서버 준비 스크립트는 root·apt·systemd가 있어야 해 통째로 돌리지 않고, 이 부분만 이 기계에서 시험한다.
setup_env_functions() {
  awk '/^# <<< env-file/ { exit } s; /^# >>> env-file/ { s = 1 }' "$SETUP_SERVER"
}

# run_prepare_env <.env 경로> <도메인> <서버 종류>: 꺼낸 함수를 서버 준비 스크립트처럼(set -euo pipefail, UTF-8 로캘) 실행한다.
# .env 준비(prepare_env_file) 뒤 스크립트 끝의 토스 키 알림(remind_toss_keys)까지 부른다. log·die는 스크립트와 같은 형식의 가짜다.
run_prepare_env() {
  local functions
  functions="$(setup_env_functions)"
  [ -n "$functions" ] || { echo "deploy/setup-server.sh에서 .env 함수(표식 줄 사이)를 찾지 못함"; return 1; }
  env LC_ALL=C.UTF-8 bash -c 'set -euo pipefail
log() { printf "[setup] %s\n" "$*"; }
die() { printf "[setup] 실패: %s\n" "$*" >&2; exit 1; }
eval "$1"
shift
prepare_env_file "$@"
remind_toss_keys "$1"' harness "$functions" "$@" 2>&1
}

# assert_values_not_printed <출력> <.env> <이름...>: 출력에 .env의 그 이름들 값이 없는지 본다. 실패해도 값은 적지 않는다.
assert_values_not_printed() {
  local out="$1" file="$2" name value
  shift 2
  for name in "$@"; do
    value="$(sed -n "s/^${name}=//p" "$file" | head -n 1)"
    [ -n "$value" ] || continue
    case "$out" in
      *"$value"*) echo "출력에 ${name}의 값이 있음(값은 여기 적지 않는다)"; return 1 ;;
    esac
  done
}

# file_mode <파일>: ls -l의 권한 칸(예: -rw-------). macOS와 Linux의 stat 옵션이 달라 ls로 본다.
file_mode() {
  ls -l "$1" | cut -c1-10
}

test_setup_server_creates_env_without_toss_keys() {
  local dir="$WORK/setup-env-new" env out code outside
  mkdir -p "$dir"
  env="$dir/.env"
  # 시험하는 함수가 실제로 쓰인다: 표식 밖(스크립트 본문)에서 .env 준비와 토스 키 알림을 한 번씩 부르고, 토스 키 줄은 쓰지 않는다.
  outside="$(awk '/^# >>> env-file/ { s = 1; next } /^# <<< env-file/ { s = 0; next } !s' "$SETUP_SERVER" | grep -vE '^[[:space:]]*#')"
  [ "$(printf '%s\n' "$outside" | grep -cE '^[[:space:]]*prepare_env_file "\$env_file" "\$domain" "\$environment"[[:space:]]*$')" -eq 1 ] ||
    fail "setup-server.sh 본문이 prepare_env_file \"\$env_file\" \"\$domain\" \"\$environment\"를 한 번 부르지 않음" || return 1
  [ "$(printf '%s\n' "$outside" | grep -cE '^[[:space:]]*remind_toss_keys "\$env_file"[[:space:]]*$')" -eq 1 ] ||
    fail "setup-server.sh 본문이 remind_toss_keys \"\$env_file\"를 한 번 부르지 않음" || return 1
  if printf '%s\n' "$outside" | grep -q 'TOSS_'; then
    fail "setup-server.sh 본문(표식 밖)에서 TOSS_를 씀"
    return 1
  fi

  out="$(run_prepare_env "$env" staging.example.test staging)"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  [ -f "$env" ] || fail ".env를 만들지 않음" || return 1
  assert_values_not_printed "$out" "$env" DB_PASSWORD JWT_SECRET || return 1
  grep -qx 'CURTAINCALL_DOMAIN=staging.example.test' "$env" || fail "새 .env에 도메인이 없음" || return 1
  grep -qx 'CURTAINCALL_ENVIRONMENT=staging' "$env" || fail "새 .env에 서버 종류가 없음" || return 1
  grep -qE '^DB_PASSWORD=[0-9a-f]{48}$' "$env" || fail "새 .env에 무작위 DB_PASSWORD(16진수 48자)가 없음" || return 1
  grep -qE '^JWT_SECRET=[0-9a-f]{64}$' "$env" || fail "새 .env에 무작위 JWT_SECRET(16진수 64자)이 없음" || return 1
  # 토스 테스트 키는 스크립트가 만들 수 없다. 빈 줄이나 자리 표시를 넣지 않는다(사람이 맨 아래에 더하면 같은 이름이 둘이 된다).
  if grep -vE '^[[:space:]]*#' "$env" | grep -q 'TOSS_'; then
    fail "새 .env에 TOSS_ 줄이 있음"
    return 1
  fi
  [ "$(file_mode "$env")" = "-rw-------" ] || fail "새 .env의 권한이 600이 아님: $(file_mode "$env")" || return 1
  # 끝에 두 키 이름과 문서 위치를 알린다.
  assert_contains "$out" "TOSS_CLIENT_KEY" && assert_contains "$out" "TOSS_SECRET_KEY" &&
    assert_contains "$out" "docs/deploy.md '토스페이먼츠 테스트 키'" || return 1

  # 같은 값으로 다시 실행하면 한 바이트도 바뀌지 않고(비밀값을 새로 만들지 않는다), 키가 여전히 없으므로 다시 알린다.
  cp "$env" "$dir/first"
  out="$(run_prepare_env "$env" staging.example.test staging)"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  cmp -s "$dir/first" "$env" || fail "같은 값으로 다시 실행했는데 .env가 바뀜" || return 1
  assert_values_not_printed "$out" "$env" DB_PASSWORD JWT_SECRET || return 1
  assert_contains "$out" "TOSS_SECRET_KEY" || return 1
  [ "$(ls -A "$dir" | LC_ALL=C sort | tr '\n' ' ')" = ".env first " ] || fail "임시 파일이 남음: $(ls -A "$dir" | tr '\n' ' ')"
}

test_setup_server_rerun_keeps_secrets_and_toss_keys() {
  local dir="$WORK/setup-env-rerun" env out code
  mkdir -p "$dir"
  env="$dir/.env"
  # 서버 준비 스크립트가 만든 .env 맨 아래에 사람이 토스 테스트 키 두 줄을 더한 상태(docs/deploy.md '토스페이먼츠 테스트 키' 4번)
  printf '%s\n' '# 운영 Compose가 읽는 값' CURTAINCALL_DOMAIN=old.example.test CURTAINCALL_ENVIRONMENT=production \
    DB_PASSWORD=harness-db JWT_SECRET=harness-jwt TOSS_CLIENT_KEY=test_ck_harness TOSS_SECRET_KEY=test_sk_harness > "$env"
  chmod 600 "$env"
  cp "$env" "$dir/before"

  # 도메인을 바꿔 다시 실행한다(docs/deploy.md '운영'의 도메인 바꾸기).
  out="$(run_prepare_env "$env" new.example.test production)"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  assert_values_not_printed "$out" "$env" DB_PASSWORD JWT_SECRET TOSS_CLIENT_KEY TOSS_SECRET_KEY || return 1
  [ "$(sed -n 2p "$env")" = "CURTAINCALL_DOMAIN=new.example.test" ] || fail "도메인 줄이 제자리에서 바뀌지 않음" || return 1
  # 도메인 줄 말고는 한 바이트도 바뀌지 않는다(비밀값, 토스 키, 주석, 줄 순서). 비교 결과만 보고 내용은 출력하지 않는다.
  cmp -s <(grep -v '^CURTAINCALL_DOMAIN=' "$dir/before") <(grep -v '^CURTAINCALL_DOMAIN=' "$env") ||
    fail "도메인 줄 밖(비밀값·토스 키)이 바뀜" || return 1
  [ "$(file_mode "$env")" = "-rw-------" ] || fail ".env의 권한이 바뀜: $(file_mode "$env")" || return 1
  # 두 키가 다 있으면 알리지 않는다.
  case "$out" in
    *TOSS_* | *"토스페이먼츠 테스트 키"*) fail "토스 키가 있는데 알림을 냄:
$out"; return 1 ;;
  esac

  # 같은 값으로 다시 실행하면 그대로다.
  cp "$env" "$dir/second"
  out="$(run_prepare_env "$env" new.example.test production)"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  cmp -s "$dir/second" "$env" || fail "같은 값으로 다시 실행했는데 .env가 바뀜" || return 1
  assert_contains "$out" "그대로 둔다" || return 1
  [ "$(ls -A "$dir" | LC_ALL=C sort | tr '\n' ' ')" = ".env before second " ] || fail "임시 파일이 남음: $(ls -A "$dir" | tr '\n' ' ')"
}

test_setup_server_reminds_missing_toss_key() {
  local dir="$WORK/setup-env-partial" env out code
  mkdir -p "$dir"
  env="$dir/.env"
  # 서버 종류 줄이 없는(#143 전에 준비한) 운영 서버에서, 사람이 화면용 키만 넣고 서버용 키는 비워 둔 상태
  printf '%s\n' CURTAINCALL_DOMAIN=example.test DB_PASSWORD=harness-db JWT_SECRET=harness-jwt \
    TOSS_CLIENT_KEY=test_ck_harness TOSS_SECRET_KEY= > "$env"
  chmod 600 "$env"
  cp "$env" "$dir/before"
  out="$(run_prepare_env "$env" example.test production)"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  assert_values_not_printed "$out" "$env" DB_PASSWORD JWT_SECRET TOSS_CLIENT_KEY || return 1
  # 기존 줄은 그대로 두고 서버 종류만 맨 아래에 더한다.
  cmp -s <(cat "$dir/before"; echo CURTAINCALL_ENVIRONMENT=production) "$env" || fail "기존 줄이 바뀌었거나 서버 종류 한 줄만 더해지지 않음" || return 1
  # 비어 있는 키는 없는 것으로 보고 그 이름만 알린다.
  assert_contains "$out" "TOSS_SECRET_KEY" && assert_contains "$out" "docs/deploy.md '토스페이먼츠 테스트 키'" || return 1
  case "$out" in
    *TOSS_CLIENT_KEY*) fail "있는 키(TOSS_CLIENT_KEY)까지 없다고 알림:
$out"; return 1 ;;
  esac
}

# new_deploy_repo <이름>: 배포 스크립트를 시험할 임시 저장소, 가짜 도구, '서버' 폴더를 만든다.
# - repo/: backend/, frontend/, docs/, deploy/(실제 배포 스크립트와 운영 Compose)를 커밋한 git 저장소.
#   backend/scripts/check-image.sh는 부른 것을 남기는 가짜다(FAKE_CHECK_EXIT로 실패시킨다).
# - bin/: 가짜 docker·ssh·curl.
#   docker는 이미지를 <상태 폴더>/images/<이름:태그> 파일(내용은 'id-<이름:태그>')로 두고, 부른 명령을 <상태 폴더>/calls에 남긴다.
#   러너와 서버의 Docker는 다르므로, 러너는 runner-state, ssh로 부른 명령은 server-state를 쓴다.
#   compose up은 서버 폴더에서 compose.yaml·.env가 있어야 하고, 백엔드 :live 이미지 id가 <상태 폴더>/bad에 있으면 실패한다(상태 확인 실패 흉내).
#   ssh는 옵션과 대상을 ssh.log에 남기고 원격 명령을 이 기계에서 실행한다. curl은 FAKE_CURL_FAIL=1이면 실패한다.
#   curl의 화면 응답은 웹 서버(Caddy)처럼 서버 종류(server/.env의 CURTAINCALL_ENVIRONMENT, 없으면 production)를 따른다:
#   staging이면 -D -로 받은 헤더에 X-Robots-Tag: noindex가 있다. 화면의 <meta name="curtaincall-environment">는 서버 종류다.
#   FAKE_SITE_ENV를 주면 .env 대신 그 값으로 답한다(서버 설정과 다른 웹 이미지 흉내).
# - server/: 서버의 배포 폴더(DEPLOY_DIR). 서버 준비가 끝난 상태처럼 .env를 둔다.
new_deploy_repo() {
  local dir="$WORK/$1"
  mkdir -p "$dir/repo/backend/scripts" "$dir/repo/frontend" "$dir/repo/docs" "$dir/repo/deploy" \
    "$dir/bin" "$dir/server" "$dir/runner-state/images" "$dir/server-state/images"
  cp "$REPO/deploy/deploy.sh" "$REPO/deploy/server-deploy.sh" "$REPO/deploy/compose.prod.yaml" "$dir/repo/deploy/" || return 1
  echo A > "$dir/repo/backend/A.java"
  echo a > "$dir/repo/frontend/a.ts"
  echo d > "$dir/repo/docs/d.md"
  cat > "$dir/repo/backend/scripts/check-image.sh" <<'EOF'
#!/usr/bin/env bash
echo "check-image SKIP_BUILD=${SKIP_BUILD:-} CHECK_IMAGE=${CHECK_IMAGE:-}" >> "$FAKE_CHECK_LOG"
exit "${FAKE_CHECK_EXIT:-0}"
EOF
  chmod +x "$dir/repo/backend/scripts/check-image.sh" "$dir/repo/deploy/"*.sh
  { git -C "$dir/repo" init -q && scope_commit "$dir/repo" init; } >/dev/null 2>&1 ||
    { echo "임시 git 저장소를 만들지 못함: $dir/repo" >&2; return 1; }
  printf 'CURTAINCALL_DOMAIN=example.test\nDB_PASSWORD=harness\nJWT_SECRET=harness\n' > "$dir/server/.env"

  cat > "$dir/bin/docker" <<'EOF'
#!/usr/bin/env bash
state="${FAKE_DOCKER_STATE:?}"
echo "$*" >> "$state/calls"
img() { printf '%s/images/%s' "$state" "$1"; }
case "$1" in
  image)
    case "$2" in
      inspect) [ -f "$(img "$3")" ] ;;
      ls)
        for a in "$@"; do repo="$a"; done
        for f in "$state/images/$repo:"*; do [ -f "$f" ] && basename "$f"; done
        ;;
      rm) shift 2; for i in "$@"; do rm -f "$(img "$i")"; done ;;
      prune) ;;
    esac
    ;;
  build)
    tag=""; prev=""
    for a in "$@"; do [ "$prev" = "--tag" ] && tag="$a"; prev="$a"; done
    echo "id-$tag" > "$(img "$tag")"
    ;;
  save) shift; for i in "$@"; do printf 'IMAGE %s %s\n' "$i" "$(cat "$(img "$i")")"; done ;;
  load) while read -r kind name id; do [ "$kind" = IMAGE ] && echo "$id" > "$(img "$name")" && echo "Loaded image: $name"; done ;;
  tag) cp "$(img "$2")" "$(img "$3")" ;;
  compose)
    case "$2" in
      up)
        [ -f compose.yaml ] && [ -f .env ] || { echo "compose.yaml 또는 .env 없음: $PWD" >&2; exit 1; }
        b="$(cat "$(img curtain-call-backend:live)" 2>/dev/null)"
        w="$(cat "$(img curtain-call-web:live)" 2>/dev/null)"
        echo "backend=$b web=$w" >> "$state/compose-up"
        if [ -f "$state/bad" ] && grep -qxF "$b" "$state/bad"; then
          echo "container curtain-call-prod-backend-1 is unhealthy" >&2
          exit 1
        fi
        ;;
      *) echo "fake compose $2" ;;
    esac
    ;;
esac
EOF
  cat > "$dir/bin/ssh" <<'EOF'
#!/usr/bin/env bash
opts=""
while [ $# -gt 0 ]; do
  case "$1" in
    -i|-o|-p|-l) opts="$opts $1 $2"; shift 2 ;;
    -*) opts="$opts $1"; shift ;;
    *) break ;;
  esac
done
dest="$1"; shift
echo "ssh$opts $dest" >> "$FAKE_SSH_LOG"
FAKE_DOCKER_STATE="$FAKE_SERVER_STATE" exec bash -c "$*"
EOF
  cat > "$dir/bin/curl" <<'EOF'
#!/usr/bin/env bash
url=""; fmt=""; dump=""; prev=""
for a in "$@"; do
  [ "$prev" = "-w" ] && fmt="$a"
  [ "$prev" = "-D" ] && dump="$a"
  case "$a" in http://*|https://*) url="$a" ;; esac
  prev="$a"
done
echo "$url" >> "$FAKE_CURL_LOG"
if [ "${FAKE_CURL_FAIL:-0}" = 1 ]; then echo "curl: (22) The requested URL returned error: 502" >&2; exit 22; fi
site="${FAKE_SITE_ENV:-$(sed -n 's/^CURTAINCALL_ENVIRONMENT=//p' "$FAKE_SERVER_DIR/.env" 2>/dev/null)}"
site="${site:-production}"
if [ "$dump" = - ]; then
  printf 'HTTP/2 200\r\ncontent-type: text/html; charset=utf-8\r\n'
  [ "$site" = staging ] && printf 'x-robots-tag: noindex, nofollow\r\n'
  printf '\r\n'
fi
case "$url" in
  */api/*) if [ -n "$fmt" ]; then printf 'application/json'; else printf '[]'; fi ;;
  *) if [ -n "$fmt" ]; then printf 'text/html; charset=utf-8'
     else printf '<!doctype html><meta name="curtaincall-environment" content="%s" /><div id="root"></div>' "$site"; fi ;;
esac
EOF
  chmod +x "$dir/bin/"*
  : > "$dir/ssh.log"; : > "$dir/curl.log"; : > "$dir/check.log"
  echo "$dir"
}

# run_deploy <폴더> [환경변수=값 ...]: 가짜 도구로 deploy/deploy.sh를 실행한다(러너에서 워크플로가 하듯). 기본 대상은 운영(production)이다.
# 로캘은 C.UTF-8(macOS·Linux 모두 있음)로 둔다. macOS 기본 bash(3.2)는 UTF-8 로캘에서 '$deployed가'의 한글 바이트를
# 변수 이름의 일부로 읽어 set -u에서 멈춘다(#74에서 겪음, 사람의 터미널은 보통 UTF-8). 한글 앞의 변수는 ${deployed}처럼 감싼다.
# 이 로캘은 실행한 줄만 본다. 실행하지 않는 줄(실패할 때만 도는 줄 등)까지 모든 *.sh는 test_shell_vars_before_nonascii_wrapped가 본다(#79).
run_deploy() {
  local dir="$1"
  shift
  (cd "$dir/repo" && env LC_ALL=C.UTF-8 PATH="$dir/bin:$PATH" DEPLOY_TARGET=production DEPLOY_HOST=203.0.113.10 DEPLOY_DOMAIN=example.test \
    DEPLOY_SSH_KEY_FILE="$dir/key" DEPLOY_KNOWN_HOSTS_FILE="$dir/known_hosts" DEPLOY_DIR="$dir/server" \
    PUBLIC_CHECK_TIMEOUT=1 PUBLIC_CHECK_INTERVAL=1 \
    FAKE_DOCKER_STATE="$dir/runner-state" FAKE_SERVER_STATE="$dir/server-state" \
    FAKE_SSH_LOG="$dir/ssh.log" FAKE_CURL_LOG="$dir/curl.log" FAKE_CHECK_LOG="$dir/check.log" FAKE_SERVER_DIR="$dir/server" \
    "$@" bash deploy/deploy.sh 2>&1)
}

# tree_tag <폴더> <영역>: 배포 스크립트가 붙이는 이미지 태그(지금 커밋의 그 폴더 트리 해시 12자리)
tree_tag() {
  git -C "$1/repo" rev-parse --short=12 "HEAD:$2"
}

# release_value <폴더> <키>: 서버에 기록된 지금 배포의 값
release_value() {
  sed -n "s/^$2=//p" "$1/server/release" 2>/dev/null
}

live_id() {
  cat "$1/server-state/images/$2:live" 2>/dev/null
}

test_deploy_first_release() {
  local dir out code bt wt
  dir="$(new_deploy_repo deploy-first)" || return 1
  bt="$(tree_tag "$dir" backend)"; wt="$(tree_tag "$dir" frontend)"
  out="$(run_deploy "$dir")"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  # 서버에 없는 두 이미지를 러너에서 만들고(백엔드는 확인 스크립트로 본 뒤) 서버로 보낸다.
  grep -q "^build .*--tag curtain-call-backend:$bt backend" "$dir/runner-state/calls" || fail "백엔드 이미지를 만들지 않음" || return 1
  grep -q "^build .*--tag curtain-call-web:$wt frontend" "$dir/runner-state/calls" || fail "웹 이미지를 만들지 않음" || return 1
  grep -q "SKIP_BUILD=1 CHECK_IMAGE=curtain-call-backend:$bt" "$dir/check.log" || fail "백엔드 이미지 확인 스크립트를 부르지 않음" || return 1
  [ -f "$dir/server-state/images/curtain-call-backend:$bt" ] && [ -f "$dir/server-state/images/curtain-call-web:$wt" ] ||
    fail "서버에 이미지가 없음" || return 1
  # 서버는 그 이미지로 compose를 올리고 배포 기록을 남긴다.
  [ "$(live_id "$dir" curtain-call-backend)" = "id-curtain-call-backend:$bt" ] || fail "서버의 백엔드 :live가 새 이미지가 아님" || return 1
  cmp -s "$dir/repo/deploy/compose.prod.yaml" "$dir/server/compose.yaml" || fail "서버의 compose.yaml이 deploy/compose.prod.yaml과 다름" || return 1
  [ "$(release_value "$dir" COMMIT)" = "$(git -C "$dir/repo" rev-parse HEAD)" ] || fail "서버에 배포한 커밋이 기록되지 않음" || return 1
  [ "$(release_value "$dir" BACKEND)" = "$bt" ] && [ "$(release_value "$dir" WEB)" = "$wt" ] || fail "서버에 이미지 태그가 기록되지 않음" || return 1
  # 공개 주소로 화면과 API를 확인한다.
  grep -qx 'https://example.test/' "$dir/curl.log" || fail "공개 주소의 화면을 확인하지 않음" || return 1
  grep -qx 'https://example.test/api/performances' "$dir/curl.log" || fail "공개 주소의 API를 확인하지 않음" || return 1
  # ssh는 배포 사용자로, 등록한 호스트 키만 믿고(처음 보는 키를 받아들이지 않음) 비밀번호를 묻지 않는다(결정 0243).
  grep -q " deploy@203.0.113.10$" "$dir/ssh.log" || fail "ssh 대상이 deploy@<호스트>가 아님: $(head -1 "$dir/ssh.log")" || return 1
  if grep -v 'StrictHostKeyChecking=yes' "$dir/ssh.log" | grep -q .; then fail "StrictHostKeyChecking=yes 없이 ssh를 부름"; return 1; fi
  if grep -v "UserKnownHostsFile=$dir/known_hosts" "$dir/ssh.log" | grep -q .; then fail "등록한 known_hosts 파일 없이 ssh를 부름"; return 1; fi
  if grep -v 'BatchMode=yes' "$dir/ssh.log" | grep -q .; then fail "BatchMode=yes 없이 ssh를 부름"; return 1; fi
  assert_contains "$out" "===== 배포 요약" || return 1
  assert_contains "$out" "대상: 운영(production)" || return 1
  assert_contains "$out" "결과: 배포함"
}

test_deploy_sends_only_changed_images() {
  local dir out code bt wt old_wt
  dir="$(new_deploy_repo deploy-changed)" || return 1
  out="$(run_deploy "$dir")"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  old_wt="$(tree_tag "$dir" frontend)"
  : > "$dir/runner-state/calls"; : > "$dir/check.log"

  # 프론트엔드만 바뀌면 웹 이미지만 만들어 보낸다. 백엔드는 서버에 있는 이미지를 그대로 쓴다.
  echo a2 > "$dir/repo/frontend/a.ts"
  scope_commit "$dir/repo" frontend >/dev/null 2>&1 || return 1
  bt="$(tree_tag "$dir" backend)"; wt="$(tree_tag "$dir" frontend)"
  out="$(run_deploy "$dir")"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  grep -q "^build .*curtain-call-web:$wt" "$dir/runner-state/calls" || fail "바뀐 웹 이미지를 만들지 않음" || return 1
  if grep -q "^build .*curtain-call-backend" "$dir/runner-state/calls"; then fail "바뀌지 않은 백엔드 이미지를 다시 만듦"; return 1; fi
  if grep -q "^save .*curtain-call-backend" "$dir/runner-state/calls"; then fail "바뀌지 않은 백엔드 이미지를 다시 보냄"; return 1; fi
  [ -s "$dir/check.log" ] && { fail "백엔드가 바뀌지 않았는데 이미지 확인 스크립트를 부름"; return 1; }
  [ "$(release_value "$dir" WEB)" = "$wt" ] && [ "$(release_value "$dir" BACKEND)" = "$bt" ] || fail "배포 기록의 태그가 맞지 않음" || return 1
  # 직전 배포는 되돌리기에 쓰도록 남긴다.
  grep -qx "WEB=$old_wt" "$dir/server/release.previous" || fail "직전 배포 기록(release.previous)이 없음" || return 1
  [ -f "$dir/server-state/images/curtain-call-web:$old_wt" ] || fail "직전 웹 이미지를 지움(되돌리기에 필요)" || return 1
  : > "$dir/runner-state/calls"

  # 문서만 바뀌면 만들거나 보낼 이미지가 없다. 배포 기록은 새 커밋으로 바뀐다.
  echo d2 > "$dir/repo/docs/d.md"
  scope_commit "$dir/repo" docs >/dev/null 2>&1 || return 1
  out="$(run_deploy "$dir")"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  if grep -qE '^(build|save) ' "$dir/runner-state/calls"; then fail "바뀐 이미지가 없는데 만들거나 보냄"; return 1; fi
  [ "$(release_value "$dir" COMMIT)" = "$(git -C "$dir/repo" rev-parse HEAD)" ] || fail "배포 기록이 새 커밋이 아님" || return 1
  # 이미지와 Compose가 그대로인 배포(문서만 바뀐 병합, 같은 커밋 다시 실행)는 직전 배포를 덮지 않는다.
  # 덮으면 되돌리기가 지금과 같은 이미지로 '되돌려' 아무것도 바꾸지 못한다.
  grep -qx "WEB=$old_wt" "$dir/server/release.previous" || fail "이미지가 같은 배포가 직전 배포 기록을 덮음" || return 1
  out="$(run_deploy "$dir")"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  grep -qx "WEB=$old_wt" "$dir/server/release.previous" || fail "같은 커밋을 다시 배포하자 직전 배포 기록이 덮임"
}

test_deploy_skips_older_commit() {
  local dir out code first
  dir="$(new_deploy_repo deploy-older)" || return 1
  first="$(git -C "$dir/repo" rev-parse HEAD)"
  echo A2 > "$dir/repo/backend/A.java"
  scope_commit "$dir/repo" newer >/dev/null 2>&1 || return 1
  out="$(run_deploy "$dir")"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  : > "$dir/runner-state/calls"; : > "$dir/server-state/compose-up"

  # 더 새 커밋이 이미 배포됐으면(늦게 끝난 이전 커밋의 배포) 건너뛴다. 서버를 옛 판으로 되돌리지 않는다.
  git -C "$dir/repo" checkout -q "$first" 2>/dev/null || return 1
  out="$(run_deploy "$dir")"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  assert_contains "$out" "결과: 건너뜀" || return 1
  if grep -qE '^(build|save) ' "$dir/runner-state/calls"; then fail "건너뛸 배포에서 이미지를 만들거나 보냄"; return 1; fi
  [ -s "$dir/server-state/compose-up" ] && { fail "건너뛸 배포에서 compose를 올림"; return 1; }
  [ "$(release_value "$dir" COMMIT)" != "$first" ] || fail "서버의 배포 기록이 옛 커밋으로 바뀜"
}

test_deploy_rolls_back_when_server_unhealthy() {
  local dir out code old_bt new_bt
  dir="$(new_deploy_repo deploy-rollback)" || return 1
  out="$(run_deploy "$dir")"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  old_bt="$(tree_tag "$dir" backend)"
  cp "$dir/server/compose.yaml" "$dir/compose.before"

  # 새 백엔드가 상태 확인을 통과하지 못하면 직전 이미지로 되돌리고 실패로 끝난다.
  echo A2 > "$dir/repo/backend/A.java"
  echo "# 바뀐 운영 Compose" >> "$dir/repo/deploy/compose.prod.yaml"
  scope_commit "$dir/repo" broken >/dev/null 2>&1 || return 1
  new_bt="$(tree_tag "$dir" backend)"
  echo "id-curtain-call-backend:$new_bt" > "$dir/server-state/bad"
  out="$(run_deploy "$dir")"; code=$?
  assert_exit "$code" 1 "$out" || return 1
  assert_contains "$out" "되돌렸다" || return 1
  [ "$(live_id "$dir" curtain-call-backend)" = "id-curtain-call-backend:$old_bt" ] || fail "백엔드 :live가 직전 이미지로 돌아가지 않음" || return 1
  cmp -s "$dir/compose.before" "$dir/server/compose.yaml" || fail "서버의 compose.yaml이 직전 판으로 돌아가지 않음" || return 1
  [ "$(release_value "$dir" BACKEND)" = "$old_bt" ] || fail "실패한 배포를 배포 기록에 남김" || return 1
  # 공개 확인까지 가지 않는다.
  [ "$(grep -c . "$dir/curl.log")" -eq 2 ] || fail "실패한 배포 뒤에 공개 확인을 함"
}

test_deploy_fails_on_public_check() {
  local dir out code
  dir="$(new_deploy_repo deploy-public)" || return 1
  # 서버는 정상인데 공개 주소가 응답하지 않으면(DNS, 인증서, 방화벽) 되돌리지 않고 실패로 끝난다.
  out="$(run_deploy "$dir" FAKE_CURL_FAIL=1)"; code=$?
  assert_exit "$code" 1 "$out" || return 1
  assert_contains "$out" "공개 주소 확인 실패" || return 1
  [ "$(release_value "$dir" COMMIT)" = "$(git -C "$dir/repo" rev-parse HEAD)" ] || fail "서버 배포 기록이 없음"
}

test_deploy_stops_before_server_on_bad_input() {
  local dir out code
  dir="$(new_deploy_repo deploy-input)" || return 1
  # 필요한 값이 없으면 서버에 접속하지 않고 이름을 알려 준다.
  out="$(run_deploy "$dir" DEPLOY_HOST= DEPLOY_DOMAIN=)"; code=$?
  assert_exit "$code" 1 "$out" || return 1
  assert_contains "$out" "DEPLOY_HOST" || return 1
  assert_contains "$out" "DEPLOY_DOMAIN" || return 1
  [ -s "$dir/ssh.log" ] && { fail "값이 없는데 ssh를 부름"; return 1; }

  # 백엔드 이미지 확인이 실패하면 서버로 보내지 않는다.
  out="$(run_deploy "$dir" FAKE_CHECK_EXIT=1)"; code=$?
  assert_exit "$code" 1 "$out" || return 1
  if grep -qE '^(load|compose)' "$dir/server-state/calls" 2>/dev/null; then fail "이미지 확인이 실패했는데 서버에 올림"; return 1; fi

  # 서버 준비(.env)가 안 됐으면 compose를 올리지 않고 알려 준다.
  rm "$dir/server/.env"
  out="$(run_deploy "$dir")"; code=$?
  assert_exit "$code" 1 "$out" || return 1
  assert_contains "$out" ".env" || return 1
  [ -s "$dir/server-state/compose-up" ] && fail "서버 준비 전에 compose를 올림"
  return 0
}

# staging_env <폴더>: 서버 준비 스크립트를 마지막 값 staging으로 돌린 서버처럼 .env에 서버 종류를 적는다.
staging_env() {
  printf 'CURTAINCALL_DOMAIN=staging.example.test\nCURTAINCALL_ENVIRONMENT=staging\nDB_PASSWORD=harness\nJWT_SECRET=harness\n' > "$1/server/.env"
}

test_deploy_staging_target() {
  local dir out code bt
  dir="$(new_deploy_repo deploy-staging)" || return 1
  staging_env "$dir"
  bt="$(tree_tag "$dir" backend)"
  # 스테이징 배포는 운영과 같은 과정(이미지 빌드·확인·전송, 서버 교체, 공개 주소 확인)을 스테이징 서버와 주소로 한다(Issue #143).
  out="$(run_deploy "$dir" DEPLOY_TARGET=staging DEPLOY_DOMAIN=staging.example.test)"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  grep -q "SKIP_BUILD=1 CHECK_IMAGE=curtain-call-backend:$bt" "$dir/check.log" || fail "백엔드 이미지 확인 스크립트를 부르지 않음" || return 1
  [ "$(live_id "$dir" curtain-call-backend)" = "id-curtain-call-backend:$bt" ] || fail "서버의 백엔드 :live가 새 이미지가 아님" || return 1
  cmp -s "$dir/repo/deploy/compose.prod.yaml" "$dir/server/compose.yaml" || fail "스테이징 서버의 Compose가 운영 Compose와 다름" || return 1
  grep -qx 'https://staging.example.test/' "$dir/curl.log" && grep -qx 'https://staging.example.test/api/performances' "$dir/curl.log" ||
    fail "스테이징 주소의 화면과 API를 확인하지 않음: $(cat "$dir/curl.log")" || return 1
  # 배포 요약에 대상이 드러난다(실패해도 운영인지 스테이징인지 보인다).
  assert_contains "$out" "대상: 스테이징(staging)" && assert_contains "$out" "결과: 배포함" || return 1

  # 스테이징 화면에 테스트 서버 표시와 검색 노출 막기 헤더가 없으면(웹 이미지가 서버 종류를 읽지 못함) 실패로 끝난다.
  echo a2 > "$dir/repo/frontend/a.ts"
  scope_commit "$dir/repo" frontend >/dev/null 2>&1 || return 1
  out="$(run_deploy "$dir" DEPLOY_TARGET=staging DEPLOY_DOMAIN=staging.example.test FAKE_SITE_ENV=production)"; code=$?
  assert_exit "$code" 1 "$out" &&
    assert_contains "$out" "X-Robots-Tag" &&
    assert_contains "$out" "대상: 스테이징(staging)" || return 1

  # 운영 화면에 스테이징 표시나 검색 노출 막기가 있으면(운영 서버를 스테이징으로 준비함 등) 실패로 끝난다. 운영이 검색에서 사라지지 않게 한다.
  dir="$(new_deploy_repo deploy-prod-markers)" || return 1
  out="$(run_deploy "$dir" FAKE_SITE_ENV=staging)"; code=$?
  assert_exit "$code" 1 "$out" &&
    assert_contains "$out" "X-Robots-Tag" &&
    assert_contains "$out" "대상: 운영(production)"
}

test_deploy_target_guards() {
  local dir out code target
  dir="$(new_deploy_repo deploy-target)" || return 1
  # 대상(DEPLOY_TARGET)이 없거나 production·staging이 아니면 서버에 접속하지 않는다.
  for target in "" prod STAGING; do
    : > "$dir/ssh.log"
    out="$(run_deploy "$dir" DEPLOY_TARGET="$target")"; code=$?
    assert_exit "$code" 1 "$out" && assert_contains "$out" "DEPLOY_TARGET" || return 1
    [ -s "$dir/ssh.log" ] && { fail "대상이 '${target}'인데 ssh를 부름"; return 1; }
  done

  # 도메인이 대상과 맞지 않으면(환경의 접속 정보가 엇갈림) 서버에 접속하지 않는다. 스테이징 도메인은 staging.으로 시작한다.
  out="$(run_deploy "$dir" DEPLOY_TARGET=staging DEPLOY_DOMAIN=example.test)"; code=$?
  assert_exit "$code" 1 "$out" && assert_contains "$out" "스테이징 주소가 아니다" && assert_contains "$out" "대상: 스테이징(staging)" || return 1
  [ -s "$dir/ssh.log" ] && { fail "스테이징 대상에 운영 도메인인데 ssh를 부름"; return 1; }
  out="$(run_deploy "$dir" DEPLOY_TARGET=production DEPLOY_DOMAIN=staging.example.test)"; code=$?
  assert_exit "$code" 1 "$out" && assert_contains "$out" "운영 주소가 아니다" || return 1
  [ -s "$dir/ssh.log" ] && { fail "운영 대상에 스테이징 도메인인데 ssh를 부름"; return 1; }

  # 서버가 대상과 다른 종류로 준비됐으면(.env의 CURTAINCALL_ENVIRONMENT) 이미지를 보내거나 compose를 올리지 않는다.
  # 운영 서버의 접속 정보가 staging 환경에 들어가 스테이징 배포가 운영 서버를 바꾸는 일을 막는다.
  out="$(run_deploy "$dir" DEPLOY_TARGET=staging DEPLOY_DOMAIN=staging.example.test)"; code=$?
  assert_exit "$code" 1 "$out" && assert_contains "$out" "스테이징으로 준비되지 않았다" || return 1
  [ -s "$dir/server-state/compose-up" ] && { fail "스테이징 대상인데 운영으로 준비된 서버에 compose를 올림"; return 1; }
  if grep -qE '^(load|tag)' "$dir/server-state/calls" 2>/dev/null; then fail "대상과 다른 서버에 이미지를 보냄"; return 1; fi
  staging_env "$dir"
  out="$(run_deploy "$dir")"; code=$?
  assert_exit "$code" 1 "$out" && assert_contains "$out" "스테이징으로 준비된 서버" && assert_contains "$out" "대상: 운영(production)" || return 1
  [ -s "$dir/server-state/compose-up" ] && fail "운영 대상인데 스테이징으로 준비된 서버에 compose를 올림"
  return 0
}

test_server_manual_rollback() {
  local dir out code first_bt second_commit
  dir="$(new_deploy_repo deploy-manual-rollback)" || return 1
  out="$(run_deploy "$dir")"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  first_bt="$(tree_tag "$dir" backend)"
  echo A2 > "$dir/repo/backend/A.java"
  scope_commit "$dir/repo" second >/dev/null 2>&1 || return 1
  second_commit="$(git -C "$dir/repo" rev-parse HEAD)"
  out="$(run_deploy "$dir")"; code=$?
  assert_exit "$code" 0 "$out" || return 1

  # 사람이 서버에서 직전 배포로 되돌린다. 되돌린 뒤에는 둘이 바뀌어 다시 부르면 되돌리기 전으로 간다.
  out="$(cd "$dir/server" && env LC_ALL=C.UTF-8 PATH="$dir/bin:$PATH" DEPLOY_DIR="$dir/server" FAKE_DOCKER_STATE="$dir/server-state" \
    bash server-deploy.sh rollback 2>&1)"; code=$?
  assert_exit "$code" 0 "$out" || return 1
  [ "$(live_id "$dir" curtain-call-backend)" = "id-curtain-call-backend:$first_bt" ] || fail "백엔드 :live가 직전 이미지가 아님" || return 1
  [ "$(release_value "$dir" BACKEND)" = "$first_bt" ] || fail "배포 기록이 직전 배포로 바뀌지 않음" || return 1
  grep -qx "COMMIT=$second_commit" "$dir/server/release.previous" || fail "되돌리기 전 배포가 release.previous에 없음"
}

# ---------- 실행 ----------

echo "하네스 테스트"
run_test "verify.sh: 실행 권한이 있다" test_verify_is_executable
run_test "verify.sh: 표식 파일이 없는 영역은 CLAUDE.md가 있어도 SKIP하고 통과한다" test_skip_areas_without_marker
run_test "verify.sh: 표식 파일이 있는 영역은 실행하고, 실패하면 종료 코드 1로 끝난다" test_run_areas_with_marker
run_test "verify.sh: 실패 상세에 로그 앞쪽의 첫 오류 줄을 줄 번호와 함께 보여 준다" test_failure_shows_first_error_line
run_test "verify.sh: E2E는 개발 DB를 띄우지 않고 Docker 확인·프론트엔드 의존성·타입 검사 뒤 Playwright를 돌리며, 실패하면 리포트 경로를 보여 준다" test_e2e_runs_playwright_without_dev_db
run_test "verify.sh: 전체 검증은 하네스 테스트를 실행하고, 실패하면 전체를 실패로 본다" test_all_runs_harness_tests
run_test "verify.sh: mutation은 Docker 확인 뒤 백엔드 PIT만 돌리고 실패하면 리포트 경로를 보여 주며, all·quick에는 PIT가 없다" test_mutation_runs_pit_only
run_test "verify.sh: load는 Docker 확인 뒤 k6 정확성 검사(run.sh check)를, load-full은 전체 측정(run.sh full)을, load-queue는 대기열 효과 측정(run.sh queue)을 돌리고, all은 E2E 뒤에 정확성 검사만 넣으며(앞 단계 실패면 건너뜀) quick에는 없다" test_load_runs_k6_after_docker
run_test "verify.sh: load-full·load-queue의 대상이 스테이징이면 Docker를 확인하지 않고 run.sh full·queue에 대상을 넘기며, 정확성 검사(load, all)에는 대상을 넘기지 않는다" test_load_full_staging_target
run_test "verify.sh: 색을 켜는 환경(CI, FORCE_COLOR)에서도 단계 명령에 NO_COLOR=1만 넘겨(FORCE_COLOR는 지움) 로그에 색 코드를 남기지 않는다" test_steps_run_without_color
run_test "부하 실행기: 이 체크아웃의 백엔드를 bootE2eRun으로 127.0.0.1의 빈 포트(또는 준 포트)에 띄우고, 그 주소로 k6(check.js·full.js)를 사용 통계 없이 돌린 뒤 백엔드를 내린다" test_load_runner_starts_backend_and_runs_k6
run_test "부하 실행기: k6의 종료 코드(임계값 실패 99)를 그대로 돌려주고 백엔드를 내린다" test_load_runner_returns_k6_exit_and_stops_backend
run_test "부하 실행기: 백엔드가 뜨지 못하면 k6를 돌리지 않고 로그 끝을 보여 주며 실패한다" test_load_runner_fails_fast_when_backend_does_not_start
run_test "부하 실행기: 받은 k6의 SHA-256이 고정값과 다르면 쓰지 않고 캐시에 넣지 않으며 백엔드도 띄우지 않는다" test_load_runner_rejects_k6_with_bad_checksum
run_test "부하 실행기: 전체 측정·대기열 측정의 대상이 스테이징이면 백엔드를 띄우지 않고 스테이징 API를 확인한 뒤 그 주소로 full.js·queue.js를 돌리며, 응답이 없으면 k6를 돌리지 않는다" test_load_runner_staging_target
run_test "부하 실행기: 대상은 임시 환경(local)과 스테이징만 받는다(전체 측정·대기열 측정). 운영 주소·그 밖의 값과 정확성 검사의 스테이징 대상은 거절하고, 실행기에 운영 주소가 없다" test_load_runner_rejects_other_targets
run_test "Stop 훅: settings.json에 등록돼 있고 훅 스크립트를 실행할 수 있다" test_hook_registered
run_test "Stop 훅: verify.sh가 통과하면 아무것도 출력하지 않고 멈춤을 허용한다" test_hook_passes_silently
run_test "Stop 훅: verify.sh가 실패하면 종료 코드 2로 멈춤을 막고 결과를 에이전트에게 준다" test_hook_blocks_on_failure
run_test "Stop 훅: 이미 훅으로 이어 가는 중이면 다시 막지 않고 사용자에게 경고만 남긴다" test_hook_does_not_block_twice
run_test "메인 체크아웃 훅: settings.json에 Edit·Write·NotebookEdit만 잡는 PreToolUse 훅으로 등록돼 있다" test_guard_registered
run_test "메인 체크아웃 훅: 메인 워크트리의 파일(있는 파일, 아직 없는 경로, 공백 경로, 노트북)은 종료 코드 2로 막고 이유와 할 일을 알린다" test_guard_blocks_main_checkout
run_test "메인 체크아웃 훅: 워크트리 세션에서도 메인 체크아웃 파일은 막고, 상대 경로는 cwd 기준으로 판단한다" test_guard_blocks_main_checkout_from_worktree_session
run_test "메인 체크아웃 훅: 링크된 워크트리, 저장소 밖, 다른 저장소의 파일은 막지 않는다" test_guard_allows_worktree_and_outside
run_test "메인 체크아웃 훅: 대상 경로를 알 수 없는 입력은 막지 않는다" test_guard_ignores_invalid_input
run_test "메인 체크아웃 훅: jq가 없어도 판단한다" test_guard_works_without_jq
run_test ".gitignore: 생성 파일과 비밀값은 제외하고, 설정·스크립트·.env.example은 남긴다" test_gitignore_rules
run_test "문서 목차: docs/decisions와 docs/history의 목차가 실제 파일과 맞다" test_docs_index_matches_repo
run_test "문서 목차: 목차에 없는 파일과 파일이 없는 목차 항목을 찾아 실패한다" test_docs_index_detects_mismatch
run_test "셸 스크립트: 한글 등 ASCII 밖 문자 바로 앞의 변수는 \${...}로 감싼다(macOS bash 3.2)" test_shell_vars_before_nonascii_wrapped
run_test "셸 스크립트: 변수 검사는 '\$이름' 바로 뒤의 ASCII 밖 문자를 잡고, \${...}·위치 매개변수·주석 줄은 잡지 않는다" test_shell_vars_check_detects_bare_vars
run_test "셸 스크립트: 검사할 목록에 추적 중인 *.sh와 아직 git에 더하지 않은 새 *.sh가 있고, 무시 목록·지운 파일은 없다" test_shell_files_lists_tracked_and_new_scripts
run_test "CI 워크플로(ci.yml): PR에서만(브랜치·경로 필터 없이) 돌고, 잡은 verify 하나다(배포 잡 없음)" test_ci_runs_on_pull_request_only
run_test "CD 워크플로(cd.yml): main·develop push에서만(경로 필터 없이) 돌고, 잡은 verify, deploy, deploy-staging이다" test_cd_runs_on_main_and_develop_push
run_test "CI·CD 워크플로: 두 verify 잡은 주석까지 같고, 두 파일 모두 셸을 bash(pipefail)로 둔다" test_ci_cd_verify_jobs_identical
run_test "CI·CD 워크플로: 검증 범위는 PR(CI)과 develop push(CD, push 전 커밋부터)면 ci-scope.sh로 정하고, main push(CD)면 바뀐 파일과 관계없이 전체다" test_verify_scope_by_event
run_test "CI·CD 워크플로: ./scripts/verify.sh를 부르고 검증 명령(k6·부하 실행기 포함)을 직접 늘어놓지 않는다" test_ci_workflow_calls_verify_only
run_test "모든 워크플로: GitHub 공식 actions/*만 커밋 SHA와 버전 주석으로 고정해 쓴다" test_ci_workflows_pin_official_actions
run_test "모든 워크플로: 토큰은 contents: read만, 위험한 트리거(pull_request_target·workflow_run) 없음, checkout은 토큰을 남기지 않는다" test_ci_workflows_least_privilege
run_test "CI·CD 워크플로: verify.sh의 '검증 요약' 줄로 실행 화면 요약을 만든다" test_ci_workflow_summary_marker
run_test "뮤테이션 워크플로: 수동 실행만 받고 ./scripts/verify.sh mutation을 부르며, PIT 리포트를 산출물로 남긴다" test_mutation_workflow_manual_only
run_test "부하 워크플로(load.yml): 수동 실행만 받고 ./scripts/verify.sh load-full을 부르며(k6를 직접 부르지 않음), 측정 결과를 산출물로 남긴다" test_load_workflow_manual_only
run_test "부하 워크플로(load.yml): 대상은 고르기(local 기본, staging)로만 받아 LOAD_TARGET으로 넘기고, 운영 주소가 없다" test_load_workflow_target_choice
run_test "CI·CD 워크플로: verify 잡의 실패 산출물에 부하 검사 결과(load/results/)가 있다" test_ci_failure_artifacts_include_load_results
run_test "CI 범위: PR이 바꾼 파일이 모두 docs/ 아래면 하네스만 실행한다" test_ci_scope_docs_only_runs_harness
run_test "CI 범위: docs/ 밖 파일(load/, 루트 CLAUDE.md, docs/로 옮긴 코드 포함)이 바뀌었거나 알 수 없으면 전체를 실행한다" test_ci_scope_runs_all_otherwise
run_test "배포 잡: CD에서 verify가 통과한 뒤 운영(deploy)은 main push에서만 production 환경으로, 스테이징(deploy-staging)은 develop push에서만 staging 환경으로, 대상마다 한 번에 하나씩 ./deploy/deploy.sh를 부른다(다른 워크플로는 부르지 않는다)" test_deploy_job_runs_after_verify_on_main_only
run_test "배포 잡: 운영과 스테이징 배포 잡은 대상(DEPLOY_TARGET) 한 줄 말고 단계가 같다" test_deploy_jobs_same_steps
run_test "배포 잡: 비밀값과 환경 변수는 CD 워크플로의 두 배포 잡에서만 쓴다(검증 잡과 다른 워크플로는 쓰지 않는다)" test_secrets_only_in_deploy_job
run_test "운영 Compose: 백엔드는 DB 상태 확인(pg_isready)을 기다리고, 모두 재시작 정책이 있으며, 바깥에는 웹(80·443)만 열고, 서버 종류(없으면 production)는 웹만 받는다" test_prod_compose_waits_for_db_and_opens_only_web
run_test "운영 Compose: 대기열 Redis는 판·다이제스트 고정, AOF(1초마다)·64MB·쓰기 거절, 데이터 볼륨, 비밀번호 없음, 상태 확인과 로그 제한이 있고, 백엔드는 그 상태 확인을 기다린다" test_prod_compose_runs_redis_for_queue
run_test "운영 Compose: 토스 테스트 키 둘은 백엔드에만 서버 .env에서 넘기고(기본값 없음), 없으면 문서 위치를 알리며 멈춘다" test_prod_compose_passes_toss_keys_only_to_backend
run_test "서버 준비 스크립트: 새 .env에는 도메인·서버 종류·무작위 비밀값만 쓰고(토스 키 줄 없음, 600) 값은 출력하지 않으며, 토스 키 두 이름을 알린다. 다시 실행해도 그대로다" test_setup_server_creates_env_without_toss_keys
run_test "서버 준비 스크립트: 다시 실행하면 도메인만 제자리에서 바꾸고 비밀값·사람이 더한 토스 키는 한 바이트도 바꾸지 않으며, 키가 다 있으면 알리지 않는다" test_setup_server_rerun_keeps_secrets_and_toss_keys
run_test "서버 준비 스크립트: 토스 키가 없거나 비어 있으면 그 이름만 알리고, 서버 종류가 없던 .env에는 그 한 줄만 더한다" test_setup_server_reminds_missing_toss_key
run_test "배포 스크립트: 첫 배포는 두 이미지를 만들어(백엔드는 확인 뒤) 서버로 보내고, compose를 올리고 기록한 뒤 공개 주소로 화면과 API를 확인한다" test_deploy_first_release
run_test "배포 스크립트: 바뀐 폴더의 이미지만 만들어 보내고, 문서만 바뀌면 보내지 않으며, 직전 배포를 되돌리기용으로 남긴다" test_deploy_sends_only_changed_images
run_test "배포 스크립트: 서버에 더 새 커밋이 배포돼 있으면 옛 커밋은 건너뛴다" test_deploy_skips_older_commit
run_test "배포 스크립트: 새 컨테이너가 상태 확인에 실패하면 직전 이미지·Compose로 되돌리고 실패로 끝난다" test_deploy_rolls_back_when_server_unhealthy
run_test "배포 스크립트: 서버는 정상인데 공개 주소 확인이 실패하면 되돌리지 않고 실패로 끝난다" test_deploy_fails_on_public_check
run_test "배포 스크립트: 필요한 값이 없거나 백엔드 이미지 확인이 실패하거나 서버 준비(.env)가 안 됐으면 서버에 올리지 않는다" test_deploy_stops_before_server_on_bad_input
run_test "배포 스크립트: 스테이징 대상은 같은 과정으로 스테이징 주소에 배포하고, 스테이징 화면에 테스트 서버 표시·검색 노출 막기가 없거나 운영 화면에 있으면 실패하며, 요약에 대상을 적는다" test_deploy_staging_target
run_test "배포 스크립트: 대상이 없거나 다르면, 도메인이나 서버 종류가 대상과 맞지 않으면 서버를 바꾸지 않는다" test_deploy_target_guards
run_test "서버 배포 스크립트: 사람이 서버에서 직전 배포로 되돌릴 수 있다" test_server_manual_rollback

echo
echo "결과: 통과 $PASSED, 실패 $FAILED"
[ "$FAILED" -eq 0 ]
