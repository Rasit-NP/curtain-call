#!/usr/bin/env bash
# 커튼콜 검증 스크립트: 모든 검증의 단일 진입점
#
# 사용법: ./scripts/verify.sh [quick|harness|backend|frontend|e2e|load|mutation|load-full|load-queue|all]
#   quick     백엔드 단위 테스트 + 프론트엔드 테스트 (작업 중 수시로, Stop 훅)
#   harness   검증 스크립트와 Stop 훅 자체 테스트 (scripts/harness.test.sh)
#   backend   백엔드 단위·통합 테스트, 빌드, 커버리지
#   frontend  프론트엔드 타입 검사, 린트, 테스트(커버리지), 빌드
#   e2e       Playwright E2E 테스트(이 체크아웃의 백엔드·프론트엔드·임시 DB를 빈 포트에 띄운다. 개발 DB는 쓰지 않는다)
#   load      k6 동시성 정확성 검사(R1·R5·R8·R9·R10·R12·R13·R15, 1분 안쪽. 한국 23:49~23:59에 시작하면 가장 오래 10분 남짓 더, 결정 0711). 이 체크아웃의 백엔드·임시 DB를 빈 포트에 띄운다(load/run.sh check, 결정 0311)
#   mutation  백엔드 규칙 코드의 뮤테이션 테스트(PIT, 이 Mac 30분 남짓(#175)·CI 20분 남짓(#130)). 점수가 기준값보다 낮으면 실패한다. all·quick에는 넣지 않는다(결정 0202)
#   load-full k6 전체 측정(수동, 5분 남짓). 정합성이 깨지면 실패하고 지연 시간은 기록만 한다. all·quick에는 넣지 않는다(결정 0312)
#             대상은 LOAD_TARGET: local(기본, 이 체크아웃의 백엔드·임시 DB) 또는 staging(스테이징 서버, Issue #143)
#   load-queue k6 대기열 효과 측정(수동, 몇 분, Issue #159). 정확성(입장 인원 초과 등)이 깨지면 실패하고 나머지는 기록만 한다. 대상은 load-full과 같다
#   all       harness → backend → frontend → e2e → load (기본값, PR 전에 반드시 통과)
#
# - 단계별 전체 로그는 .verify-logs/<단계>.log 에 남는다.
# - 실패하면 마지막에 실패한 단계마다 첫 오류로 보이는 줄(줄 번호 포함), 로그 끝부분, 리포트 경로를 출력한다.
#   로그 끝만 보면 원인이 잘리는 도구가 있기 때문이다(예: npm ci는 원인을 맨 앞에 쓰고 도움말을 길게 붙인다).
# - 아직 만들지 않은 영역은 SKIP으로 표시하고 실패로 보지 않는다. 영역을 만들었는지는 폴더가 아니라
#   표식 파일(backend/gradlew, frontend/package.json, e2e/package.json, load/run.sh)로 판단한다.
#   영역 폴더에는 코드보다 CLAUDE.md가 먼저 생기기 때문이다.
# - macOS 기본 bash(3.2)에서도 돌아가도록 연관 배열 등은 쓰지 않는다.

set -o pipefail

# 단계 로그는 파일로 남겨 사람과 에이전트가 읽는다. 색 코드를 넣지 않는다.
# GitHub Actions 러너에서는 Vitest·Vite가 파일로 보내는 출력에도 색 코드를 넣었다(#67). 두 도구는 NO_COLOR를 가장 먼저 본다.
# 커버리지 표(istanbul)와 Rolldown은 FORCE_COLOR가 있으면 NO_COLOR보다 그것을 따르므로 FORCE_COLOR는 지운다.
export NO_COLOR=1
unset FORCE_COLOR

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOG_DIR="$ROOT/.verify-logs"
MODE="${1:-all}"
TAIL_LINES=40
FIRST_ERROR_LINES=10
# 첫 오류로 보이는 줄의 패턴: Gradle·Vitest·Playwright·k6의 실패 표시(FAIL, FAILED, ✘, ×, ✗),
# javac·tsc·ESLint·npm의 error, 예외 이름. 대소문자를 구분해 일반 출력(errorMessages.ts 등)과 덜 겹치게 한다.
ERROR_PATTERN='FAIL|(^|[[:space:]])error([[:space:]]|:)|Error:|Exception|✘|×|✗'

SUMMARY=""
FAILED_STEPS=""
FAILED=0

# record <단계> <상태> <로그 경로> <리포트 경로>
record() {
  SUMMARY="${SUMMARY}$(printf '%-22s %-5s %s' "$1" "$2" "$4")"$'\n'
  if [ "$2" = "FAIL" ]; then
    FAILED=1
    FAILED_STEPS="${FAILED_STEPS}$1|$3|$4"$'\n'
  fi
}

# area_ready <영역> <표식 파일(루트 기준)>
# 표식 파일이 있으면 만든 영역으로 보고 0을 돌려준다. 없으면 SKIP을 기록하고 1을 돌려준다.
area_ready() {
  if [ -f "$ROOT/$2" ]; then
    return 0
  fi
  echo "SKIP  $1 ($2 없음)"
  record "$1" "SKIP" "-" "-"
  return 1
}

# run_step <단계> <작업 폴더(루트 기준)> <리포트 경로> <명령...>
run_step() {
  local name="$1" dir="$2" report="$3"
  shift 3
  local log="$LOG_DIR/$name.log"

  echo "RUN   $name: $*"
  if (cd "$ROOT/$dir" && "$@") >"$log" 2>&1; then
    echo "PASS  $name"
    record "$name" "PASS" "$log" "$report"
    return 0
  fi

  echo "FAIL  $name (로그: ${log#"$ROOT"/})"
  record "$name" "FAIL" "$log" "$report"
  return 1
}

# 의존성이 없을 때만 설치한다 (frontend/, e2e/ 안에서 실행됨)
# shellcheck disable=SC2329  # run_step을 통해 간접 호출된다
ensure_node_modules() {
  [ -d node_modules ] || npm ci
}

# shellcheck disable=SC2329  # run_step을 통해 간접 호출된다
ensure_e2e_deps() {
  ensure_node_modules || return 1
  npx playwright install chromium
}

harness_all() {
  area_ready harness scripts/harness.test.sh || return 0
  run_step harness scripts "-" bash harness.test.sh
}

backend_unit() {
  run_step backend-unit backend "backend/build/reports/tests/test/index.html" \
    ./gradlew test
}

backend_quick() {
  area_ready backend backend/gradlew || return 0
  backend_unit
}

backend_all() {
  area_ready backend backend/gradlew || return 0
  backend_unit
  run_step backend-integration backend "backend/build/reports/tests/integrationTest/index.html" \
    ./gradlew integrationTest
  run_step backend-build backend "backend/build/reports/jacoco/test/html/index.html" \
    ./gradlew assemble jacocoTestReport
}

# 뮤테이션 테스트(PIT)는 단위·통합 테스트를 모두 쓰므로 Docker가 필요하다. 꺼져 있으면 Gradle 실패 대신 첫 단계에서 바로 보이게 한다.
backend_mutation() {
  area_ready backend backend/gradlew || return 0
  run_step mutation-docker . "-" docker info || return 1
  run_step backend-mutation backend "backend/build/reports/pitest/index.html" \
    ./gradlew pitest
}

frontend_quick() {
  area_ready frontend frontend/package.json || return 0
  run_step frontend-install frontend "-" ensure_node_modules || return 1
  run_step frontend-test frontend "-" npm run test
}

frontend_all() {
  area_ready frontend frontend/package.json || return 0
  run_step frontend-install frontend "-" ensure_node_modules || return 1
  run_step frontend-typecheck frontend "-" npm run typecheck
  run_step frontend-lint frontend "-" npm run lint
  run_step frontend-test frontend "frontend/coverage/index.html" npm run test:coverage
  run_step frontend-build frontend "-" npm run build
}

# k6 부하 테스트(load/run.sh)는 이 체크아웃의 백엔드를 임시 DB와 함께 띄우므로 백엔드와 Docker가 필요하다(결정 0311).
# 전체 측정(full)과 대기열 측정(queue)은 LOAD_TARGET=staging이면 스테이징 서버에 건다(Issue #143·#159). 백엔드를 띄우지 않으므로 Docker를 확인하지 않는다.
# 정확성 검사(check, PR CI와 전체 검증)는 LOAD_TARGET과 관계없이 늘 임시 환경에서 돈다. 받지 않는 대상은 run.sh가 거절한다.
# load_step <단계 이름> <run.sh 모드> <리포트 경로>
load_step() {
  area_ready load load/run.sh || return 0
  area_ready load backend/gradlew || return 0
  if [ "$2" != check ] && [ "${LOAD_TARGET:-}" = staging ]; then
    run_step "$1" load "$3" bash run.sh "$2"
    return
  fi
  run_step load-docker . "-" docker info || return 1
  if [ "$2" != check ]; then
    run_step "$1" load "$3" bash run.sh "$2"
  else
    run_step "$1" load "$3" env -u LOAD_TARGET bash run.sh "$2"
  fi
}

e2e_all() {
  area_ready e2e e2e/package.json || return 0
  # E2E 백엔드는 실행마다 임시 DB를 Docker 컨테이너로 띄운다(결정 0162). 개발 DB(compose db)는 띄우지 않는다(결정 0161).
  run_step e2e-docker . "-" docker info || return 1
  # E2E가 이 체크아웃의 프론트엔드 개발 서버를 띄우므로 프론트엔드 의존성도 있어야 한다.
  run_step e2e-frontend-install frontend "-" ensure_node_modules || return 1
  run_step e2e-install e2e "-" ensure_e2e_deps || return 1
  run_step e2e-typecheck e2e "-" npm run typecheck
  run_step e2e-test e2e "e2e/playwright-report/index.html (백엔드 로그: e2e/test-results/backend.log)" npx playwright test
}

case "$MODE" in
  quick|harness|backend|frontend|e2e|load|mutation|load-full|load-queue|all) ;;
  *)
    echo "사용법: $0 [quick|harness|backend|frontend|e2e|load|mutation|load-full|load-queue|all]" >&2
    exit 2
    ;;
esac

mkdir -p "$LOG_DIR"

case "$MODE" in
  quick)
    backend_quick
    frontend_quick
    ;;
  harness)
    harness_all
    ;;
  backend)
    backend_all
    ;;
  frontend)
    frontend_all
    ;;
  e2e)
    e2e_all
    ;;
  load)
    load_step load-check check "load/results/check-backend.log"
    ;;
  mutation)
    backend_mutation
    ;;
  load-full)
    load_step load-full full "load/results/full-report.md (백엔드 로그: load/results/full-backend.log)"
    ;;
  load-queue)
    load_step load-queue queue "load/results/queue-report.md (백엔드 로그: load/results/queue-backend.log)"
    ;;
  all)
    harness_all
    backend_all
    frontend_all
    # 실제 서버를 띄우는 느린 단계(E2E, 부하 검사)는 앞 단계가 모두 통과했을 때만 돌린다.
    if [ "$FAILED" -eq 0 ]; then
      e2e_all
    else
      echo "SKIP  e2e (앞 단계 실패)"
      record "e2e" "SKIP" "-" "-"
    fi
    if [ "$FAILED" -eq 0 ]; then
      load_step load-check check "load/results/check-backend.log"
    else
      echo "SKIP  load (앞 단계 실패)"
      record "load" "SKIP" "-" "-"
    fi
    ;;
esac

echo
echo "===== 검증 요약: $MODE ====="
printf '%s' "$SUMMARY"

if [ "$FAILED" -ne 0 ]; then
  echo
  echo "===== 실패 상세 ====="
  printf '%s' "$FAILED_STEPS" | while IFS='|' read -r name log report; do
    [ -n "$name" ] || continue
    echo "--- $name (로그: ${log#"$ROOT"/}) ---"
    echo "[첫 오류로 보이는 줄: 최대 ${FIRST_ERROR_LINES}개, 앞의 숫자는 로그 줄 번호]"
    grep -n -m "$FIRST_ERROR_LINES" -E "$ERROR_PATTERN" "$log" || echo "(찾지 못함)"
    echo "[로그 마지막 ${TAIL_LINES}줄]"
    tail -n "$TAIL_LINES" "$log"
    if [ "$report" != "-" ]; then
      echo "리포트: $report"
    fi
    echo
  done
  echo "결과: 실패"
  exit 1
fi

echo "결과: 통과"
exit 0