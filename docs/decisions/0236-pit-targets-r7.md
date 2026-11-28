# 0236. 뮤테이션 측정 대상(개정): R1~R7을 판정하거나 규칙의 오류 코드를 내는 17개 클래스. R7의 Performance와 PerformanceQueryService를 더하고 기준 93%는 그대로

- 상태: 대체됨(→0274)
- 날짜: 2026-11-28
- 결정한 사람: 에이전트(Issue #73 '에이전트가 정하는 것': 뮤테이션 측정 대상에 더할 R7 판정 클래스)
- 관련: Issue [#73](https://github.com/Rasit-NP/curtain-call/issues/73), 결정 [0200](0200-pit-setup.md), [0201](0201-pit-target-classes.md)(대체), [0202](0202-pit-when-to-run.md), [0203](0203-pit-threshold.md),
  [0204](0204-pit-survivor-classification.md), [0233](0233-r7-impl.md), `docs/mutation-testing.md` 'R7 대상 추가'

## 결정

- 측정 대상 기준은 0201과 같다: '이 클래스의 코드가 규칙(이제 R1~R7)의 허용·거부를 정하거나, 규칙의 오류 코드를 낸다'.
- 0201의 15개 클래스에 둘을 더해 17개다(`backend/build.gradle`의 `pitest.targetClasses`).

| 규칙 | 클래스 | 하는 일 |
|---|---|---|
| R7 | `performance.domain.Performance` | 시작한 공연 판정(`hasStartedAt`: 현재 시각 ≥ startsAt) |
| R7 | `performance.application.PerformanceQueryService` | 공연 목록에서 시작한 공연 빼기(현재 시각을 넘김), 공연 상세의 404 → 409 PERFORMANCE_STARTED |

- 선점·결제의 R7 거절은 이미 대상인 `HoldService`·`PaymentService`에 들어갔다.
- 뺀 것: 공연 주기 생성(`PerformanceSchedule`, `PerformanceGenerator`, `PerformanceGenerationScheduler`)은 시연용 데이터를 채우는 코드이고 규칙의 허용·거부를 정하지 않는다.
  `PerformanceRepository`의 목록 쿼리는 JPQL 문자열이라 PIT가 바꾸지 못한다(경계는 통합 테스트와 되돌림 확인으로 지킨다, `docs/mutation-testing.md`).
- 기준(`mutationThreshold`)은 93%로 둔다(결정 0203). 대상을 바꿨으므로 #69의 점수와 그대로 비교하지 않는다(0201 '적용과 남은 점').

## 근거

- 0201은 '조회(`PerformanceQueryService`)'를 좌석의 API 상태가 `SeatAvailability`에 있다는 이유로 뺐다. R7로 이 클래스가 규칙의 오류 코드(`409 PERFORMANCE_STARTED`)를 내고
  목록에서 시작한 공연을 빼는 일을 맡았으므로 0201의 기준에 든다.
- `Performance`는 0201에서 '값을 담는다'고 뺐지만, 이제 R7 판정이 여기 있다(결정 0233). 판정 한 곳을 재야 경계 변이를 테스트가 잡는지 알 수 있다.
  나머지(게터)는 응답 값을 보는 기존 테스트가 잡는다(측정 결과 8개 모두 죽음).
- 측정 결과(2026-11-28, 로컬 `verify.sh mutation`): 228개 중 214개를 죽여 93.9%(기준 93% 통과). 새 변이 19개는 모두 죽었고, 남은 14개는 #69에서 분류한 것과 같다.

## 고려했지만 고르지 않은 것

- `Performance`만 더하기: 공연 상세의 409와 목록 거르기(현재 시각을 넘기는 부분)를 재지 못한다.
- 공연 주기 생성까지 더하기: 규칙이 아닌 데이터 생성이라 점수가 규칙 테스트의 품질을 덜 보여 준다(0201의 근거와 같다).
- 기준을 다시 정하기(예: 93.9%의 버림 93% 그대로가 아니라 94%): 대상이 바뀐 첫 측정이고, 0203의 '보강 후 재측정 점수의 버림'과 같은 값(93%)이 나와 바꿀 이유가 없다.

## 적용과 남은 점

- 코드: `backend/build.gradle`(`targetClasses`에 두 줄), `backend/CLAUDE.md`(17개 클래스). 결과: `docs/mutation-testing.md` 'R7 대상 추가'.
- 0201의 표와 뺀 클래스 설명 중 바뀐 것은 위 두 클래스뿐이다. 나머지는 0201을 그대로 읽는다.
