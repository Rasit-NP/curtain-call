# 0372. 모의 환불: PaymentGateway와 따로 둔 RefundGateway, 모의 결제와 함께 쓰는 흉내 바탕(FakeGateway)

- 상태: 에이전트 결정
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #104 '에이전트가 정하는 것': 모의 환불 인터페이스를 `PaymentGateway`에 더할지 따로 둘지, spec 6.7.3)
- 관련: Issue [#104](https://github.com/Rasit-NP/curtain-call/issues/104), 결정 [0143](0143-payment-concurrency-test-latch.md), [0152](0152-idempotency-test.md), [0361](0361-cancel-locking.md), spec 6.7.2, 6.7.3

## 결정

- 인터페이스: `payment.domain.RefundGateway`를 `PaymentGateway`와 따로 둔다. `refund(Request(userId, reservationId, amount)) → APPROVED | DECLINED`. 금액은 예매의 결제 금액 전액이다.
- 구현: `payment.infra.FakeRefundGateway`(`@Component`, 모든 프로필). 아무것도 지정하지 않으면 늘 승인한다.
- 테스트 조작(spec 6.7.3): 다음 호출 거절(`declineNext`), 다음 호출 예외(`failNext`), 호출 횟수(`callCount`), 멈췄다 풀기(`pauseNext` → `Pause`), 초기화(`reset`).
  환불 금액을 보도록 받은 요청(`requests`)도 남긴다. 통합 테스트 기반(`IntegrationTest`)이 매 테스트 전에 모의 결제와 함께 초기화한다.
- 모의 결제와 같은 조작은 추상 클래스 `payment.infra.FakeGateway`로 옮기고, `FakePaymentGateway`와 `FakeRefundGateway`가 상속한다. 둘은 상태를 따로 가진다.
  `Pause`는 `FakeGateway`의 중첩 클래스이고, 기존 테스트의 `FakePaymentGateway.Pause`는 상속된 이름으로 그대로 쓴다.

## 근거

- 한 인터페이스·한 흉내에 두면 '다음 호출 거절'과 호출 횟수가 결제와 환불에 함께 걸린다. 예: 결제 거절을 지정한 테스트가 그 전에 취소를 부르면 환불이 거절되고,
  "모의 환불을 부르지 않는다"를 호출 횟수로 보려면 결제 호출을 빼고 세야 한다. 따로 두면 테스트가 무엇을 지정했는지 이름으로 드러난다(`FakeRefundGatewayTest`의 '나눈다' 테스트).
- 조작 코드(원자적 상태, 래치, 30초 상한)는 결제와 같아야 한다. 복사하면 한쪽만 고쳐질 수 있어 바탕 클래스로 나눴다. 기존 모의 결제의 동작과 공개 메서드는 그대로다(`FakePaymentGatewayTest` 통과).
- 받은 요청을 남기는 것: 명세 6.7.3의 "금액은 예매의 amount 전액"을 호출 횟수만으로는 볼 수 없다.

## 고려했지만 고르지 않은 것

- `PaymentGateway`에 `refund`를 더하고 `FakePaymentGateway` 하나로 흉내: 위 근거(지정·횟수가 섞임).
- `FakeRefundGateway`를 `FakePaymentGateway`와 따로 복사해 만들기: 같은 동시성 조작 코드가 두 벌이 된다.

## 적용과 남은 점

- 코드: `RefundGateway`, `FakeGateway`, `FakePaymentGateway`, `FakeRefundGateway`, `support/IntegrationTest`. 테스트: `FakeRefundGatewayTest`, `FakePaymentGatewayTest`(그대로 통과).
- 모의 환불은 뮤테이션 측정 대상이 아니다(모의 결제와 같은 이유, 결정 0201).
- 실제 PG 연동은 범위 밖이다(spec 8). 환불 시도 기록은 두지 않는다(결정 0362).
