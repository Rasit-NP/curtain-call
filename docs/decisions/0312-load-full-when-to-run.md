# 0312. 전체 측정 실행: 로컬 verify.sh load-full과 수동 실행 워크플로 Load. 전체 검증·quick·PR CI에는 넣지 않고, 결과는 성공해도 산출물로 남긴다

- 상태: 에이전트 결정
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #91 '에이전트가 정하는 것': verify.sh 모드 이름과 수동 실행 워크플로). '전체 측정은 사람이 수동으로 실행'은 사람이 정했다(Issue '이미 정한 정책')
- 관련: Issue [#91](https://github.com/Rasit-NP/curtain-call/issues/91), 결정 [0001](0001-verify-single-entry.md), [0191](0191-ci-workflow-security.md), [0193](0193-ci-workflow-impl.md),
  [0202](0202-pit-when-to-run.md)(같은 방식의 선례), [0310](0310-k6-runner.md), [0313](0313-load-full-scenario.md)(시나리오)

## 결정

- 로컬: `./scripts/verify.sh load-full`. Docker 확인(`load-docker`) 뒤 `load/run.sh full`(`load-full`). 결과는 `load/results/full-report.md`(보고서), `full-summary.json`(k6 요약 전체),
  `full-backend.log`(백엔드 로그).
- CI: 수동 실행 워크플로 `.github/workflows/load.yml`(이름 `Load`, 잡 `load`, `workflow_dispatch`만). 같은 `verify.sh load-full`을 부른다.
  실행 화면 요약에 보고서(`full-report.md`)와 검증 요약을 올리고, `load/results/`와 `.verify-logs/`를 성공해도 산출물 `load-results-<시도>`로 30일 남긴다.
- `verify.sh` 전체(`all`), `quick`, PR·main push CI에는 넣지 않는다. PR마다 도는 것은 짧은 정확성 검사(`verify.sh load`, 결정 0311)다.
- 워크플로 규칙은 다른 워크플로와 같다(0191: 공식 `actions/*`만 커밋 SHA로, `contents: read`, `persist-credentials: false`). 러너 `ubuntu-24.04`, Gradle 캐시(`setup-java`).
  시간 제한은 단계 20분, 잡 30분. 비밀값을 쓰지 않는다.
- 하네스: 트리거가 `workflow_dispatch` 하나, `./scripts/verify.sh load-full`을 부르고 k6·Gradle·실행기를 직접 부르지 않음, `load/results/`를 산출물로 올림. CI·CD 워크플로가 k6나 실행기를 직접 부르지 않는지도 본다.
- 로드맵 7단계의 재측정은 이 워크플로(같은 러너, 같은 시나리오)로 한다.

## 근거

- 사람이 정한 정책: 전체 측정은 PR·push마다 돌리지 않고 사람이 수동으로 실행한다.
- 뮤테이션 테스트(0202)와 같은 짜임이다: 로컬 명령과 수동 워크플로가 같은 `verify.sh` 모드를 부르고, 측정 기록이라 성공해도 산출물을 남긴다. 사람과 에이전트가 하나의 방식만 익히면 된다.
- 수동 실행 워크플로는 누구나 같은 조건(CI 표준 러너, 4코어)에서 다시 잴 수 있게 한다. 기기마다 다른 로컬 측정값보다 7단계 비교의 기준으로 알맞다. 공개 저장소라 실행 시간 비용이 없다.
- 보고서를 실행 화면 요약에 그대로 올리면 산출물을 받지 않고도 결과를 본다(로그인한 사람에게만 보인다, 0193).

## 고려했지만 고르지 않은 것

- 정기 실행(`schedule`): 코드가 바뀌지 않은 날에도 돌고, 결과를 볼 사람이 정해지지 않는다. 필요하면 7단계에서 다시 본다.
- 로컬 명령만: 결과가 측정한 기기에 따라 달라지고 기록이 남지 않는다(0202와 같은 이유).
- 입력값(가상 사용자 수, 시간)을 받는 워크플로: 실행마다 조건이 달라져 비교가 어렵고, 입력값을 셸에 넘기는 부분을 따로 지켜야 한다. 시나리오는 파일에 고정한다.

## 적용과 남은 점

- 코드: `scripts/verify.sh`(`load-full` 모드), `.github/workflows/load.yml`, `scripts/harness.test.sh`(워크플로 테스트, 모드 테스트).
- 수동 실행 워크플로는 기본 브랜치(main)에 있어야 Actions 화면과 `gh workflow run`에 나타난다. 0202처럼 이 브랜치에 임시 push 트리거를 넣은 커밋(`8eb518b`)으로 한 번 돌려 확인하고 되돌렸다:
  [실행 46198069912](https://github.com/Rasit-NP/curtain-call/actions/runs/46198069912) 성공, 잡 4분 3초, `verify.sh load-full` 단계 3분 54초(백엔드 기동 17초, k6 받기 포함, Gradle 캐시 적중).
  실행 화면 요약에 보고서가 올라가고 산출물 `load-results-1`(보고서, 요약 JSON, 백엔드 로그, 단계 로그)이 남는 것을 확인했다. 시간 제한(단계 20분)은 그대로 둔다.
