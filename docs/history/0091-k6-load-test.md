# #91 k6 부하 테스트: PR마다 동시성 정확성 검사(R1·R5), 수동 전체 측정과 보고서

- 기간: 2026-11-29
- Issue: [#91](https://github.com/Rasit-NP/curtain-call/issues/91), PR: [#95](https://github.com/Rasit-NP/curtain-call/pull/95)
- 관련 결정: [0310](../decisions/0310-k6-runner.md)~[0313](../decisions/0313-load-full-scenario.md)(에이전트). 기존 [0001](../decisions/0001-verify-single-entry.md), [0161](../decisions/0161-e2e-environment.md)·[0162](../decisions/0162-e2e-setup-impl.md),
  [0190](../decisions/0190-ci-scope-docs-only.md)~[0193](../decisions/0193-ci-workflow-impl.md), [0202](../decisions/0202-pit-when-to-run.md), [0262](../decisions/0262-ci-cd-verify-job-sync.md)을 따른다

## 배경

- 로드맵 2(#64) 4단계 항목이다. 동시성 규칙(R1, R2, R5, R8)은 백엔드 통합 테스트가 MockMvc와 스레드 10개로 검증한다.
  실제 HTTP 서버(톰캣 스레드, DB 연결 풀)에 많은 사용자가 몰릴 때는 확인하지 않았다.
- 사람이 2026-11-28 브레인스토밍(로드맵 #64)에서 정한 것(Issue '이미 정한 정책'):
  PR마다 짧은 정확성 검사(R1, R5)를 돌리고 지연 시간은 기록만 한다. 전체 측정은 사람이 수동으로 돌린다. 가상 사용자마다 계정을 따로 만든다.
  배포 서버에는 부하를 걸지 않는다. 워크플로 액션은 공식 `actions/*`만 커밋 SHA로 고정한다(결정 0191).
- 사람이 2026-11-29 메인 세션에서 Issue 본문 초안을 그대로 승인했다. #92(E2E 회원가입 시나리오), #60(README)과 다른 워크트리 세션에서 동시에 진행한다.

## 진행

1. Issue, 로드맵, 루트·`backend/`·`e2e/`의 `CLAUDE.md`, 결정 목차와 관련 결정(0001, 0152, 0161·0162, 0190~0193, 0200~0204, 0260~0262), `verify.sh`, 하네스, 세 워크플로,
   선점·결제·가입 코드(`HoldService`, `SeatRepository`, `PaymentService`, `NewAccount`)와 명세 2.4·6장을 읽었다. `origin/main`(`7d2c8f8`, #90 병합 뒤)에서 브랜치를 `test/91-k6-load-test`로 바꿨다.
2. 도구를 확인했다. k6 최신 안정판은 v2.4.0(2026-11-12)이고, 이 Mac에는 Homebrew로 같은 판이 있었다. GitHub 릴리스에 플랫폼별 압축 파일과 SHA-256 체크섬 파일이 있다.
   Docker는 Docker Desktop(엔진 29.9.3), 이 Mac은 Apple Silicon 10코어·32GB, 셸은 bash 3.2.57이다.
3. 실행 방법을 정했다(결정 [0310](../decisions/0310-k6-runner.md)). k6는 고정한 판(v2.4.0)의 바이너리를 GitHub 릴리스에서 받아 저장소에 적은 SHA-256과 맞을 때만 쓰고 캐시에 둔다.
   백엔드는 E2E와 같은 `bootE2eRun`(e2e 프로필, 실행마다 새 PostgreSQL)을 127.0.0.1의 빈 포트에 띄운다. 실행기 `load/run.sh check|full`이 k6 준비 → 백엔드 → k6 → 백엔드 종료를 맡는다.
   - k6 Docker 이미지는 고르지 않았다. 컨테이너 안의 k6가 호스트의 127.0.0.1에 닿는 방법이 Linux(`--network host`)와 macOS Docker Desktop(`host.docker.internal`)에서 다르고,
     같게 하려면 부하 대상 서버를 0.0.0.0에 열어야 했다.
   - k6가 실행이 끝날 때 Grafana로 익명 사용 통계를 보내는 것을 `--no-usage-report`로 껐다.
4. PR 정확성 검사(`load/check.js`, 결정 [0311](../decisions/0311-load-pr-check.md))를 썼다. R1은 20명이 한 좌석을 동시에 선점하기 10라운드와 같은 두 좌석을 반대 순서로 담은 묶음 5라운드,
   R5는 같은 키 결제 10건 동시 5라운드, R8(더한 검사)은 같은 아이디·같은 닉네임(대소문자·NFC/NFD만 다름) 가입 10건 동시 각 3라운드다.
   '동시에'는 `http.batch`(요청마다 연결을 따로 열어 한꺼번에 보냄)로 만들고, 라운드의 검사가 모두 맞을 때만 `rN_rounds_passed`를 올려 임계값을 '모든 라운드 통과'(`count==라운드 수`)로 걸었다.
   이 Mac에서 첫 실행은 k6 받기부터 백엔드를 내리기까지 15.6초에 통과했고, 끝난 뒤 백엔드 프로세스와 임시 DB 컨테이너가 남지 않았다.
5. 되돌림 확인을 했다.
   - R1: `SeatRepository`의 좌석 잠금(`@Lock(PESSIMISTIC_WRITE)`)을 빼자 15라운드 모두 실패했다. 라운드마다 201이 4~10건이었고, 10건은 DB 연결 풀 크기(10)와 같았다.
     연결을 얻은 요청이 모두 좌석을 AVAILABLE로 읽고 함께 선점한 것이다. k6 종료 코드 99.
   - R5: `PaymentService.pay`에서 저장한 응답을 돌려주는 줄을 빼자(같은 키도 다시 처리) 5라운드 모두 실패했다. 나중 요청 9건은 멱등 기록을 두 번 채우려다 500이 됐다.
   - 원래대로 돌린 뒤 통과했다.
6. `verify.sh`에 `load`(정확성 검사, `all`의 E2E 뒤)와 `load-full`(전체 측정, 수동) 모드를 더하고, '첫 오류로 보이는 줄' 패턴에 k6의 실패 표시 `✗`를 더했다.
   CI·CD의 두 `verify` 잡 실패 산출물에 `load/results/`(백엔드 로그)를 같게 더했다.
7. 전체 측정(`load/full.js`, 결정 [0313](../decisions/0313-load-full-scenario.md))을 썼다. 좌석이 약 600석뿐이라 결제까지 하는 흐름은 몇 초 만에 매진된다.
   그래서 매진 자체를 시나리오(rush: 200명이 인기 공연 3개, 110석을 노림)로 두고, 긴 부하는 좌석을 소모하지 않는 선점·해제 반복(churn: 도착률 초당 50→400회)으로 걸었다.
   끝난 뒤에는 모든 좌석과 모든 계정의 예매를 읽어 중복 판매, SOLD·예매 불일치, 4석 초과를 본다.
   - 첫 측정(이 Mac): 정합성은 통과했지만 rush의 409 선점 응답 중앙값이 243ms로 201(2.2ms)보다 훨씬 느렸다. 409는 거의 모두 rush에서 나왔고, rush는 막 뜬 JVM에 몰린 첫 요청이었다.
     클래스 로딩·JIT 전의 서버를 잰 것으로 보고, 20초 데우기 단계를 더하고 측정 구간(`phase:measure`)만 모으게 바꿨다. 엔드포인트별 요청 수가 비어 있던 것과 churn 단계별 지연 시간도 더했다.
   - 두 번째 측정(이 Mac): 정합성 통과. rush는 2.2초 만에 110석이 팔렸고(예매 83명, 포기 117명) 409 선점 응답 중앙값은 40ms로 내려갔다.
     churn은 초당 약 2,000건에서도 p99 4.2ms라 이 기기에서는 한계에 닿지 않았다.
8. 하네스 테스트를 더했다(52개 통과): `verify.sh`의 두 모드, 부하 실행기 4개(가짜 gradlew·curl·k6), 수동 실행 워크플로, CI·CD 실패 산출물, `load/`만 바뀐 PR의 범위.
   실행기를 여섯 가지로 망가뜨려(백엔드를 0.0.0.0에 엶, 종료 `trap` 없음, 체크섬 확인 없음, 준비 전에 k6 실행, k6 종료 코드 삼킴, 사용 통계 켬) 모두 하나 이상의 테스트가 잡는 것을 확인했다.
   종료 `trap`을 뺀 변형에서 가짜 백엔드 프로세스가 남는 것을 보고, 하네스가 실패하더라도 가짜 백엔드를 끝내게 고쳤다.
9. 수동 실행 워크플로 `Load`(`load.yml`, 결정 [0312](../decisions/0312-load-full-when-to-run.md))는 main에 있어야 실행할 수 있어, #69처럼 이 브랜치에 임시 push 트리거를 넣은 커밋을 올려 한 번 돌렸다.
   [실행 46198069912](https://github.com/Rasit-NP/curtain-call/actions/runs/46198069912)이 성공했다(잡 4분 3초, `verify.sh load-full` 3분 54초). 실행 화면 요약의 보고서와 산출물 `load-results-1`을 확인한 뒤 임시 커밋을 되돌렸다.
   - CI 러너(4코어)에서는 정합성은 그대로 통과했지만 churn 3단계(도착률 초당 200→400회)부터 처리량이 초당 약 1,250건에 머물고 p95가 450~555ms로 늘었다.
     가상 사용자 300명이 모두 일하는 중이라 k6가 반복 4,734회를 버렸다. 포화 구간에서도 5xx·정해지지 않은 응답·중복 판매가 없었다.
   - 제품 결함은 아니라고 판단했다(오류 없이 늦어지기만 함, 4코어를 k6·백엔드·PostgreSQL이 나눠 씀). 성능 개선은 Issue 범위 밖이라 원인 분석(CPU, 연결 풀)은 하지 않고 관찰로 남겼다.
     이 측정을 기준값으로 `docs/load-testing.md`를 썼다.
10. 그사이 #92(E2E 회원가입)와 #60(README)이 먼저 병합됐다. `origin/main`을 병합해 두 목차와 대응표의 충돌을 풀고(양쪽 행을 모두 남김), #60 세션의 인계 메모대로 README '검증'의 명령 블록에
    `./scripts/verify.sh load` 한 줄을 더하고 전체 검증 순서에 부하 검사를 적었다.
11. 로컬 `./scripts/verify.sh` 전체(하네스 → 백엔드 → 프론트엔드 → E2E → 부하 검사)가 통과했다.
12. PR [#95](https://github.com/Rasit-NP/curtain-call/pull/95)을 열었다. CI [실행 46198642195](https://github.com/Rasit-NP/curtain-call/actions/runs/46198642195)이 통과했다(잡 4분 14초).
    부하 검사 단계(`load-docker`·`load-check`)는 15.6초였다. 이전 PR의 잡은 3분 27초~3분 38초였고, 나머지 차이는 먼저 병합된 #92의 E2E 시나리오다.
13. 리뷰는 `/code-review medium`으로 했다. 병합을 막는 지적은 없었고 nit 2개가 나왔다: churn 단계 태그가 단계 경계를 걸친 반복에서 앞 단계로 기록되는 것(경계마다 몇 건),
    임시 트리거를 되돌린 커밋 메시지가 git 기본 형식인 것(#69와 같음, 병합 때 스쿼시됨). 고치지 않고 남겼다.

## 결과

사람이 PR [#95](https://github.com/Rasit-NP/curtain-call/pull/95)를 PR CI `verify`가 통과한 뒤 2026-11-29 13:20(한국 시간)에 main에 병합했다(병합 커밋 `1bd292d`). main CD([실행 46224387012](https://github.com/Rasit-NP/curtain-call/actions/runs/46224387012))의 `verify`가 통과하고 `deploy`가 배포했다(바뀐 이미지가 없어 다시 띄운 컨테이너는 없음).
병합한 내용: test: k6 부하 테스트 — PR마다 동시성 정확성 검사(R1·R5·R8), 수동 전체 측정(Load)과 보고서.

이 절은 처음에 없었다. 병합 뒤 [#136](https://github.com/Rasit-NP/curtain-call/issues/136)에서 더했다.
