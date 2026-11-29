# 0310. k6 실행 방법: 고정한 판의 k6 바이너리를 GitHub 릴리스에서 받아 SHA-256을 확인하고, 백엔드는 E2E처럼 127.0.0.1의 빈 포트에 임시 DB와 띄운다

- 상태: 에이전트 결정
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #91 '에이전트가 정하는 것': k6 설치·실행 방법, 대상 서버를 띄우는 방식)
- 관련: Issue [#91](https://github.com/Rasit-NP/curtain-call/issues/91), 결정 [0001](0001-verify-single-entry.md), [0161](0161-e2e-environment.md)·[0162](0162-e2e-setup-impl.md),
  [0191](0191-ci-workflow-security.md), [0311](0311-load-pr-check.md)·[0312](0312-load-full-when-to-run.md)

## 결정

- **실행기**: `load/run.sh check|full` 하나가 k6를 준비하고, 백엔드를 띄우고, 시나리오(`check.js`·`full.js`)를 돌린 뒤 백엔드를 내린다. `verify.sh`(`load`, `load-full`)가 이것을 부른다.
- **k6**: v2.4.0(2026-11-12, 지금 최신 안정판). GitHub 릴리스(`github.com/grafana/k6/releases`)의 플랫폼별 파일(Linux amd64·arm64 `.tar.gz`, macOS arm64·amd64 `.zip`)을 받아
  `run.sh`에 적은 SHA-256(릴리스의 `k6-v2.4.0-checksums.txt`에서 옮김)과 맞을 때만 쓴다. 맞으면 `~/.cache/curtain-call/k6/v2.4.0/k6`에 두고 다음부터는 받지 않는다.
  다른 k6를 쓰려면 `K6=<경로>`, 캐시 위치는 `K6_CACHE_DIR`로 바꾼다.
- **백엔드**: E2E와 같다(0161·0162). `./gradlew bootE2eRun`(e2e 프로필, 실행마다 새 PostgreSQL 17 컨테이너)을 `--server.address=127.0.0.1 --server.port=<포트>`로 띄우고
  `/actuator/health`가 답할 때까지 기다린다(기본 180초, 그 전에 프로세스가 끝나면 바로 실패하고 로그 끝을 보여 준다).
  포트는 127.0.0.1에서 아무도 듣지 않는 20000~31999 중에 고른다(bash `/dev/tcp`로 확인, 운영체제의 임시 포트 범위를 피함). `LOAD_BACKEND_PORT`로 정할 수 있다.
  끝나면(실패·중단 포함, `trap`) Gradle 클라이언트에 SIGTERM을 보내 데몬이 실행을 취소하게 하고, 포트가 닫힐 때까지 기다린다.
- **k6 실행**: `k6 run --quiet --no-usage-report -e BASE_URL=… -e RESULTS_DIR=load/results …`. 종료 코드를 그대로 돌려준다(임계값 실패 99).
- **로그**: Gradle과 백엔드 출력은 `load/results/<check|full>-backend.log`, k6 출력은 `verify.sh`의 단계 로그(`.verify-logs/load-check.log`, `load-full.log`).
- **하네스**: 가짜 gradlew(SIGTERM까지 떠 있는 '서버')·curl·k6로 실행기를 시험한다. 백엔드 주소·포트, k6 인자, k6 종료 코드 전달과 백엔드 종료, 백엔드가 뜨지 못할 때, 체크섬이 다를 때.

## 근거

- **바이너리 + SHA-256**: k6는 의존성 없는 Go 바이너리 하나다. macOS(이 Mac)와 Linux 러너(ubuntu-24.04)에서 같은 판을 같은 방법으로 받는다. 받는 데 1초 남짓(약 30MB)이고 그다음부터는 캐시를 쓴다.
  체크섬을 저장소에 적어 두면 릴리스 파일이 바뀌어도(태그를 옮기는 공격, 0191 근거) 검토하지 않은 실행 파일이 돌지 않는다. Playwright가 브라우저를 받는 것(`verify.sh e2e`)과 같은 방식으로 도구를 준비한다.
- **백엔드를 E2E처럼**: 사람의 8080·5432를 건드리지 않고(0161), 워크트리 여러 곳에서 동시에 돌려도 부딪히지 않는다. 이미 검증된 실행기(`bootE2eRun`)와 정리(Testcontainers의 Ryuk)를 그대로 쓴다.
  배포 서버에는 부하를 걸지 않는다는 정책(Issue #91)을 지키고, PR의 코드를 그대로 잰다.
- **127.0.0.1에만**: 부하 대상 서버를 다른 기기에 열 이유가 없다. 아래 'Docker 이미지'를 고르지 않은 이유이기도 하다.
- **`--no-usage-report`**: k6는 기본으로 실행이 끝날 때 Grafana로 익명 사용 통계를 보낸다. 검증 중에 외부로 보내는 것을 줄인다.
- **확인**: 이 Mac에서 정확성 검사가 k6 받기부터 백엔드를 내리기까지 15.6초였고, 끝난 뒤 백엔드 프로세스와 임시 DB 컨테이너가 남지 않았다.

## 고려했지만 고르지 않은 것

- **k6 Docker 이미지(`grafana/k6`, 다이제스트 고정)**: 컨테이너 안의 k6가 호스트의 127.0.0.1에 닿으려면 Linux는 `--network host`, macOS Docker Desktop은 `host.docker.internal`을 써야 해 두 환경의 방법이 다르다.
  백엔드를 0.0.0.0에 열면 같은 방법이 되지만 부하 대상 서버를 바깥에 연다. 컨테이너 안팎의 네트워크 지연도 측정값에 섞인다.
- **패키지 관리자(Homebrew, apt)**: 기기마다 설치된 판이 달라질 수 있다. apt는 Grafana 저장소와 서명 키를 러너에 더해야 한다. 이 Mac에는 Homebrew로 같은 판이 있지만, 실행기는 그것에 기대지 않는다(`K6`로 쓸 수는 있다).
- **서드파티 k6 GitHub 액션(`grafana/setup-k6-action` 등)**: 공식 `actions/*`만 쓰는 규칙(0191)에 어긋난다. 로컬에서는 쓸 수 없다.
- **Spring이 포트를 고르게(`--server.port=0`) 하고 로그에서 읽기**: 포트를 고르고 열 때까지의 틈은 없어지지만 로그 문구에 기댄다. E2E와 같은 '빈 포트 고르기'로 두고 틈은 같은 방식으로 받아들인다(0162).

## 적용과 남은 점

- 코드: `load/run.sh`, `load/lib/api.js`, `scripts/verify.sh`(`load_step`), `scripts/harness.test.sh`(부하 실행기 테스트 4개), `.gitignore`(`load/results/`), `load/CLAUDE.md`.
- k6를 올릴 때는 `run.sh`의 `K6_VERSION`과 플랫폼별 SHA-256 네 줄을 함께 바꾸고, `docs/load-testing.md`에 판이 바뀌었음을 적는다(판이 다르면 지연 시간을 그대로 비교하지 않는다).
- Windows는 다루지 않는다(이 저장소의 셸 스크립트가 모두 그렇다).
