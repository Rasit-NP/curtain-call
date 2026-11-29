# 0374. 뮤테이션 측정 대상(개정): R1~R9를 판정하거나 규칙의 오류 코드를 내는 21개 클래스. R9의 Cancellation과 ReservationCancelService를 더하고 기준 93%는 그대로

- 상태: 대체됨(→0413)
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #104 '에이전트가 정하는 것': R9를 판정하거나 R9의 오류 코드를 내는 클래스를 뮤테이션 측정 대상에 넣을지. 규칙 코드이므로 넣는 것을 기본으로 한다)
- 관련: Issue [#104](https://github.com/Rasit-NP/curtain-call/issues/104), 결정 [0200](0200-pit-setup.md), [0201](0201-pit-target-classes.md), [0203](0203-pit-threshold.md),
  [0204](0204-pit-survivor-classification.md), [0274](0274-pit-targets-r8.md)(대체), [0373](0373-r9-cancel-impl.md), `docs/mutation-testing.md` 'R9 대상 추가'

## 결정

- 측정 대상 기준은 0201·0236·0274와 같다: '이 클래스의 코드가 규칙(이제 R1~R9)의 허용·거부를 정하거나, 규칙의 오류 코드를 낸다'.
- 0274의 19개 클래스에 둘을 더해 21개다(`backend/build.gradle`의 `pitest.targetClasses`).

| 규칙 | 클래스 | 하는 일 |
|---|---|---|
| R9(R7) | `reservation.domain.Cancellation` | 취소 마감 판정 `AVAILABLE`·`ON_SITE`·`CLOSED`(시작 20분 전·시작 경계). 예매 상세의 `cancellation`과 취소 거절이 함께 쓴다 |
| R9 | `reservation.application.ReservationCancelService` | 404 → 이미 취소함 → 409 `PERFORMANCE_STARTED` → 409 `CANCEL_DEADLINE_PASSED` → 402 `REFUND_FAILED`의 순서, 잠금, 승인 뒤의 상태 전이 |

- 이미 대상인 클래스가 R9를 함께 맡게 됐다: `Reservation`(취소 전이, 보유 좌석 수의 예매 몫에서 취소한 예매 빼기, R2), `Seat`(판매 취소), `HoldService`(그 예매 몫을 씀).
- 뺀 것(0201과 같은 이유): `ReservationController`·`ReservationDetailResponse`·`SeatPlaceResponse`(컨트롤러·DTO), `ReservationQueryService`(조회. 판정은 `Cancellation`에 맡긴다),
  `ReservationRepository`(인터페이스, 잠금·상태 거르기는 애노테이션·JPQL), `Payment`(값. 환불 상태는 취소 서비스가 정한다), `FakeRefundGateway`·`FakeGateway`(모의 환불·결제),
  `ReservationNumber`·`ReservationNumbers`(예매번호는 규칙 밖 명세 동작이다).
- 기준(`mutationThreshold`)은 93%로 둔다(결정 0203).

## 근거

- `Cancellation`은 R9의 허용·거부를 정하는 곳이고 경계가 둘이다(시작 20분 전, 시작). `ReservationCancelService`는 R9의 오류 코드를 내고 오류 순서를 정한다.
  0236이 `PerformanceQueryService`를, 0274가 `SignupService`를 더한 이유(규칙의 오류 코드를 냄)와 같다.
- 측정 결과(2026-11-29, 로컬 `./gradlew pitest --rerun`): 297개 중 280개 감지(죽음 278, 시간 초과 2) 94.3%(기준 93% 통과). 새 대상 두 클래스의 변이 18개 중 17개가 죽었다.
  남은 1개는 테스트로 만들 수 없는 상태에서만 다른 죽은 코드다(아래 '적용과 남은 점').

## 고려했지만 고르지 않은 것

- `ReservationQueryService`도 넣기: 취소했거나 다른 사용자의 예매를 404로 거르는 것은 규칙 밖 명세 동작이고, `cancellation` 판정은 `Cancellation`이 한다.
  넣으면 규칙과 관계없는 조회 코드가 점수에 섞인다(0201의 '조회' 제외와 같다).
- 살아남은 방어 코드(예매의 결제가 없을 때의 예외)를 지우기: 지우면 그 상태에서 `NoSuchElementException`으로 바뀔 뿐이고, 원인을 적은 메시지가 사라진다. 0204대로 분류한다.

## 적용과 남은 점

- 코드: `backend/build.gradle`(`targetClasses`에 두 줄), `backend/CLAUDE.md`(21개 클래스). 결과: `docs/mutation-testing.md` 'R9 대상 추가'.
- 새로 덮이지 않은 변이 1개의 분류:
  - `ReservationCancelService.cancel`의 람다(예매의 승인된 결제를 찾지 못할 때 예외를 만든다, 덮이지 않음): **죽은 코드**. 결제가 승인될 때 예매와 승인된 결제를 한 트랜잭션에서 함께 만들고,
    결제 행을 지우는 기능이 없다. `SignupService`의 '넣은 계정을 다시 찾지 못할 때'(0274)와 같은 갈래다.
- 시간 초과 2개(`PaymentService.process`의 시작 판정·만료 판정을 늘 참으로)는 PIT가 감지로 센다. #96 측정에서는 '죽음'이었다. 결제가 늘 409가 되는 변이라,
  PIT가 먼저 돌린 테스트가 모의 결제에 들어오기를 기다리는 동시성 테스트(대기 10초)였던 것으로 보인다. 다시 잴 때 '죽음'으로 바뀔 수 있다.
- 0274의 표와 뺀 클래스 설명 중 바뀐 것은 위 두 클래스와 R9를 함께 맡게 된 기존 대상뿐이다. 나머지는 0201·0236·0274를 그대로 읽는다.
