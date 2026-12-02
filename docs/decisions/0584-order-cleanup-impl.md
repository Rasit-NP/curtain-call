# 0584. 주문 정리 구현: OrderCleanup(주문마다 트랜잭션, 결제 행만 잠금, 실패는 다음 번에), 스케줄러는 test가 아닌 프로필에서 앞 정리가 끝나고 1분 뒤마다(시작 1분 뒤부터), 토스 결제 취소 사유 '주문 정리', 닫힌 주문은 승인 전에 500

- 상태: 에이전트 결정
- 날짜: 2026-12-02
- 결정한 사람: 에이전트(Issue #147 '에이전트가 정하는 것': 주문 정리의 스케줄 구현(1분마다, test 프로필에서는 돌지 않음))
- 관련: Issue [#147](https://github.com/Rasit-NP/curtain-call/issues/147), 결정 [0234](0234-performance-generation-impl.md), [0572](0572-toss-confirm-flow-and-records.md)의 4·5번, [0582](0582-toss-cancel-key-after-decline.md), spec 6.7.4

## 결정

- `payment.application.OrderCleanup.run()`: READY인 결제 중 그 선점의 `expires_at`이 '지금 − 1분'과 같거나 이전인 것의 id를 잠그지 않고 읽은 뒤(부분 인덱스, 결정 0580),
  주문마다 새 트랜잭션에서 결제 행 하나를 `FOR NO KEY UPDATE`로 잠그고 다시 READY인지 본다. 토스에 주문 번호로 조회해 승인돼 있으면 그 결제 키로 전액 취소(사유 '주문 정리',
  토스 멱등 키는 예매 취소와 같은 `cancel-{결제 id}`)하고 CLOSED, 아니면 그대로 CLOSED다. 결과를 모르거나 예외면 그 주문만 되돌려 READY로 두고 다음 주문으로 간다.
  취소가 거절되면 거절 횟수를 올리고 READY로 둔다(결정 0582). 닫은 수를 돌려주고, 닫은 주문이 있으면 로그(info)를 남긴다.
- `payment.infra.OrderCleanupScheduler`: `@Profile("!test")`, `@Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")`. 공연 주기 생성(결정 0234)처럼 설정 없이 켜진다.
- 승인 쪽 방어: 결제 승인이 선점·공연·금액 판정을 통과했는데 주문이 READY가 아니면(정리가 닫은 주문) 토스를 부르지 않고 예상하지 못한 오류(500)로 끝낸다.
  정리는 선점 만료 + 1분 뒤에만 닫고 승인은 만료를 먼저 보므로 정상 흐름에는 없다. 시계가 거꾸로 가는 등의 일로 닫힌 주문이 토스에서 승인되는 것을 막는다.

## 근거

- fixedDelay: 토스가 느려(호출마다 최대 20초) 정리가 1분을 넘겨도 다음 정리가 겹쳐 돌지 않는다. 정리는 같은 주문을 결제 행 잠금으로 다시 확인하므로 겹쳐도 결과는 맞지만, 토스 호출이 쓸데없이 늘어난다.
- 주문마다 트랜잭션: 한 주문의 토스 오류가 다른 주문의 정리를 되돌리지 않고, 잠금을 짧게 쥔다. 승인이 그 결제 행을 쥐고 있으면 정리는 기다렸다가 SUCCEEDED를 보고 건너뛴다(spec 2.4).
- 결제 행만 잠근다(결정 0572의 5번): 잠금 순서(사용자 행 → 결제 행 → 선점 행 → 좌석)에서 결제 행 하나만 쥐므로 승인·해제·취소와 교착 상태가 생기지 않는다.
- 사유 '주문 정리': 토스 상점 관리자 화면에서 예매 취소(사유 '예매 취소')와 구분된다.

## 고려했지만 고르지 않은 것

- 정리를 공연 주기 생성 스케줄러에 함께 두기: 하는 일과 주기가 다르고, 테스트에서 따로 끄고 켤 수 없다.
- 한 트랜잭션에서 모든 주문 정리: 한 주문의 토스 오류가 전체를 되돌리고, 잠금을 오래 쥔다.
- 승인 쪽 방어를 두지 않기: 정상 흐름에는 없지만, 생기면 토스에서 승인된 채 닫힌 주문이 되어 돈이 남는다.

## 적용과 남은 점

- 코드: `OrderCleanup`, `OrderCleanupScheduler`, `PaymentRepository.findReadyIdsWithHoldExpiredAtOrBefore`·`lockById`, `PaymentService`(방어). 테스트: `OrderCleanupTest`(경계, 승인된 주문 취소, 실패 다시 하기, 승인과 겹침), `OrderCleanupSchedulerTest`, `PaymentConfirmApiTest`(닫힌 주문).
- 서버가 여럿이면 각 서버가 정리를 돌려 같은 주문을 동시에 노릴 수 있다. 결제 행 잠금과 READY 재확인으로 한 번만 닫고, 토스 취소는 같은 토스 멱등 키라 한 번이다.
