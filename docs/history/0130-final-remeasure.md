# #130 PIT·k6 재측정: 규칙 코드의 뮤테이션 점수와 부하 전체 측정을 지금의 main으로 다시 재고 보고서에 이어 쓰기

- 기간: 2026-12-01
- Issue: [#130](https://github.com/Rasit-NP/curtain-call/issues/130), PR: [#134](https://github.com/Rasit-NP/curtain-call/pull/134)
- 동시 진행: [#131](https://github.com/Rasit-NP/curtain-call/issues/131)(README, 이 Issue의 측정값을 옮긴다. PR은 이 Issue가 병합된 뒤),
  [#132](https://github.com/Rasit-NP/curtain-call/issues/132)(프론트엔드 간헐 실패 테스트). 각각 다른 워크트리 세션
- 관련 결정: [0500](../decisions/0500-final-remeasure.md)(에이전트). 기존 [0200](../decisions/0200-pit-setup.md)·[0202](../decisions/0202-pit-when-to-run.md)·[0203](../decisions/0203-pit-threshold.md)·
  [0204](../decisions/0204-pit-survivor-classification.md)·[0453](../decisions/0453-pit-targets-r11.md)(PIT), [0312](../decisions/0312-load-full-when-to-run.md)·[0313](../decisions/0313-load-full-scenario.md)(k6)을 따른다

## 배경

- 로드맵 2(#64) 7단계(최종 측정과 제출 준비)의 항목이다. 사람이 2026-12-01 메인 세션에서 Issue 세 개(#130~#132)를 승인해 등록했다.
- PIT는 #120(R11 대상 추가, 96.1%)에서, k6 전체 측정은 #91(기준값, #96보다 앞섬)에서 마지막으로 쟀다. 그 뒤 작품, R9~R11, 남은 좌석 수가 들어왔다.
- 이미 정한 정책(사람): 측정 방법과 기준(PIT 설정·대상·93%·실행 시점·분류, k6는 정합성만 판정)은 바꾸지 않는다. 시연 서버에는 부하를 걸지 않는다. 운영 코드는 바꾸지 않는다.
- '아직 정하지 않은 정책'은 없었고, 측정하며 새로 보인 정책 결정도 없었다.

## 진행

1. Issue #130, 루트·`backend/`·`load/`의 `CLAUDE.md`, 결정 0200·0202~0204·0312·0313·0453, 두 보고서의 '다시 잴 때' 절을 읽었다.
   워크트리 브랜치를 `origin/main`(`0cde540`, #127 병합 뒤)에 맞추고 이름을 `test/130-remeasure`로 바꿨다.
2. **CI 측정을 먼저 걸었다.** `gh workflow run mutation.yml --ref main`([실행 46594138414](https://github.com/Rasit-NP/curtain-call/actions/runs/46594138414)),
   `gh workflow run load.yml --ref main`([실행 46594142634](https://github.com/Rasit-NP/curtain-call/actions/runs/46594142634)). 둘 다 `0cde540`에서 돌았다.
3. **로컬 PIT**(`./scripts/verify.sh mutation`, 15분 17초): 465개 중 448개 감지, 96.3%(기준 93% 통과). CI(PIT 1,167초)도 클래스별 변이 수와 남은 17개, 시간 초과 4개까지 같았다.
   - #120(460개, 96.1%)보다 변이가 5개 늘었다. #120 뒤 바뀐 대상 클래스는 `PerformanceQueryService`(#126) 하나이고(`git diff 90f8814 0cde540`), 늘어난 5개는 모두 죽었다.
   - 남은 17개를 #16~#32와 메서드·연산자로 하나씩 대조했다. 같았다(줄 번호만 옮겨짐). 새로 살아남거나 덮이지 않은 변이가 없어 새로 나누거나 더할 테스트가 없었다.
4. **손 변이 S1~S4, J1~J6**: 10개를 스크립트로 하나씩 넣고 인증 통합 테스트(`AuthenticationTest`, `E2eProfileAuthTest`, `TestDataReset*`, `LoginApiTest`)와 `JwtConfigTest`를 돌린 뒤 되돌렸다.
   10개 모두 통합 테스트가 실패했고(1~60개), J1~J6은 `JwtConfigTest`도 실패했다. 끝난 뒤 `git status`가 깨끗한 것을 확인했다. 로컬 PIT가 끝난 뒤에 돌렸다
   (#104에서 PIT가 도는 동안 되돌림 확인을 함께 돌려 결과를 버린 일이 있었다).
5. **CI k6 전체 측정**: 정합성 통과(5xx·정해지지 않은 응답·끝난 뒤 불일치·재결제 불일치 0, SOLD 101석). 3·4단계 초당 1,256·1,291건, 4단계 p95 538ms로 기준(1,257건, 555ms)과 같은 자리에서 포화했다.
6. **이 Mac k6 전체 측정 — 첫 결과가 기준과 크게 달랐다.**
   - 첫 측정도 정합성은 통과했지만 4단계가 초당 798건, p95 855ms였다(기준 1,998건, 2.6ms). 3단계(1,335건)보다 낮았다.
   - 가설: 코드의 퇴보가 아니라 이 Mac의 다른 부하다. 같은 커밋의 CI 값이 기준과 같았다. 측정 직후 1분 부하 평균이 21(10코어)이었고,
     #132 세션의 컨테이너(`cc132-after`)와 다른 JVM·PostgreSQL 컨테이너가 돌고 있었다.
   - 확인: 1분 부하 평균이 4 아래로 내려가기를 기다렸다가(3.7) 다시 쟀다. 4단계 초당 2,130건, p95 3.6ms·p99 5.3ms로 기준과 같은 정도였고 버린 반복은 0회였다. 가설이 맞았다.
   - 두 결과를 모두 보고서에 적고, 첫 결과는 '비교에 쓰지 않음'으로 남겼다(결정 0500).
7. **PR 정확성 검사**(`./scripts/verify.sh load`, 9.0초): 요청 771건, 검사 120개, 라운드 39개 모두 통과, 5xx 0건. 지연 시간 중앙값 20.8ms, p95 193.6ms(기록만).
8. 문서: `docs/mutation-testing.md` '7단계 재측정(#130)'(결과 요약, #120과 비교, 클래스별, 손 변이), `docs/load-testing.md` '7단계 재측정(#130)'(정합성, rush, churn, 엔드포인트별, 해석)과
   '측정 이력' 3줄, '시간과 지연 시간(기록)' 1줄, 결정 0500. 테스트를 더하지 않아 `docs/test-matrix.md`는 고치지 않았다. 결함을 찾지 않아 `docs/agent-log.md`도 고치지 않았다.
9. 그사이 #132가 main에 병합돼(프론트엔드 테스트만) 브랜치를 main(`9080633`) 위로 다시 올렸다. 두 목차의 충돌은 번호 순으로 풀었다(0130·0132, 0500·0520).
   로컬 `./scripts/verify.sh` 전체(하네스 → 백엔드 → 프론트엔드 → E2E → 부하 검사)가 통과했고 PR [#134](https://github.com/Rasit-NP/curtain-call/pull/134)를 열었다.

## 결과

- PIT: 96.3%(448/465), 이전(#120) 96.1%(443/460). CI와 로컬이 같다. 새로 남은 변이 0개. 손 변이 10개 모두 테스트가 잡음.
- k6: 정합성은 CI·이 Mac(두 번) 모두 통과. CI 러너의 처리량 한계(초당 약 1,250~1,290건)와 이 Mac(조용할 때 초당 2,000건 넘게 p99 5ms 남짓)은 기준과 같다.
  R11이 쓰기 트랜잭션마다 NOTIFY를 더했지만 이 시나리오에서 처리량이 줄어든 흔적은 없다.
- 운영 코드는 바꾸지 않았다. 운영 코드의 결함은 찾지 않았다.
- 사람이 PR [#134](https://github.com/Rasit-NP/curtain-call/pull/134)를 PR CI `verify`가 통과한 뒤 2026-12-01 16:42(한국 시간)에 main에 병합했다(병합 커밋 `9a37e75`). main CD([실행 46600576691](https://github.com/Rasit-NP/curtain-call/actions/runs/46600576691))의 `verify`가 통과하고 `deploy`가 배포했다(바뀐 이미지가 없어 다시 띄운 컨테이너는 없음). 이 줄은 병합 뒤 [#136](https://github.com/Rasit-NP/curtain-call/issues/136)에서 더했다.

## 배운 점

- 한 기기에서 부하를 만드는 쪽과 받는 쪽이 함께 도는 측정은 그 기기의 다른 작업에 크게 흔들린다. 여러 세션이 한 Mac에서 동시에 돌 때는 측정 전에 부하 평균을 보고,
  다른 환경(CI 러너)의 같은 커밋 값과 맞춰 본 뒤 결과를 해석해야 한다. 처리량이 절반 아래로 떨어진 결과를 곧바로 '퇴보'로 읽지 않았다.
