# 0673. 좌석 골라 선물하기 백엔드의 시험 방법과 클래스 구조: 새 규칙 클래스 없음(뮤테이션 대상 그대로), 가짜 토스 엄격 모드·clearCalls, 응답 모양 테스트의 항목 수 갱신, 테스트 먼저의 범위

- 상태: 에이전트 결정
- 날짜: 2026-12-05
- 결정한 사람: 에이전트(Issue #166 '에이전트가 정하는 것': 클래스 구조, 테스트 방법)
- 관련: Issue [#166](https://github.com/Rasit-NP/curtain-call/issues/166), 결정 [0665](0665-gift-seats-test-matrix-and-docs.md)(6번 뮤테이션), [0670](0670-fake-toss-partial-cancel-design.md), [0453](0453-pit-targets-r11.md), [0583](0583-pit-targets-toss.md)

## 결정

1. **클래스 구조**: 예매 나누기(`Reservation.splitOff`), 환불 금액(`Reservation.refundAmount`), 키 고르기(`Reservation.splitCancelIdempotencyKey`, `ReservationCancelService.refund`)는
   이미 뮤테이션 측정 대상인 `Reservation`·`ReservationCancelService`·`ReservationGiftService`·`Payment`·`TossPaymentsClient`에 둔다. 새 규칙 클래스를 만들지 않으므로 측정 대상(`build.gradle`의 `targetClasses`)은 바꾸지 않는다.
   새 요청 DTO(`CancelReservationRequest`)와 `GiftRequest`의 `seatIds`는 형식 검사(400)뿐이라 대상 밖이다(지금 요청 DTO와 같다).
2. **가짜 토스 엄격 모드**: 통합 테스트 기반(`IntegrationTest`)이 매 테스트 전에 `toss.reset()` 뒤 `toss.strictPayments(true)`를 켠다. 가짜가 승인하지 않은 토스 결제의 취소는 500으로 끝나,
   남은 금액 판정 없이 지나가는 경로가 없다(0670).
   - 이 때문에 테스트 중간에 `toss.reset()`을 부르던 두 동시성 테스트(`ReservationCancelConcurrencyTest`, `ReservationGiftConcurrencyTest`)는 호출 기록만 지우는 `toss.clearCalls()`로 바꿨다(결제 장부까지 지우면 그 뒤 취소가 '모르는 결제'가 된다).
   - `setApproval`(조회 결과 지정, `OrderCleanupTest`)로 승인을 만든 결제도 가짜의 장부에 올린다(그 결제를 뒤에 취소할 수 있게).
3. **응답 모양 테스트**: 내 예매·예매 상세 응답에 `splittable`이 더해져(명세 5장, 0664) 항목 수를 세는 테스트(`ReservationApiTest`, `ReservationDetailApiTest`)의 기대 수를 하나씩 올리고 `splittable` 값을 함께 확인한다.
   명세가 바뀐 결과라 '테스트를 통과시키려고 기대값을 바꾸기'가 아니다. 결제 승인 응답에는 `splittable`이 없음도 확인한다.
4. **테스트 먼저의 범위**: 토스 구현(`TossPaymentsClient`)과 가짜 토스의 새 테스트는 구현 전에 써서 실패를 확인했다. 서비스·API 통합 테스트는 구현과 함께 썼으므로, 실패해야 할 때 실패하는지는
   Issue의 되돌림 확인 7가지(대응표 R9·R10 메모)로 보였다. 이 점을 진행 기록과 PR에 숨기지 않고 적는다.
5. **동시성 반복 수**: 같은 결제의 두 예매 동시 취소, 같은 예매의 나눠 선물·취소, 받는 사람의 선점과 나눠 선물은 20회, 같은 좌석·다른 좌석 나눠 선물은 5회 반복한다(대응표 행의 값).
   앞 요청을 멈춰야 하는 경우(결제 행을 기다림, 기다리지 않음, 앞 일부 취소의 거절)는 가짜 토스의 멈추기 래치와 `DatabaseLocks`로 잠금 대기를 확인한다(0143).

## 고려했지만 고르지 않은 것

- 나누기·환불 금액을 새 클래스(`ReservationSplit` 등)로: 예매의 좌석·금액을 바꾸는 일이라 예매 엔티티 안에 있어야 불변식(좌석 집합, 금액 = 1석 가격 × 좌석 수)을 한곳에서 지킨다. 대상 목록을 늘릴 이유도 없어진다.
- 엄격 모드를 테스트마다 켜기: 켜는 것을 잊은 테스트가 판정 없이 지나간다.
