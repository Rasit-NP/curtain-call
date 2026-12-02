# 0583. 뮤테이션 측정 대상(토스 결제): 멱등 기록·Idempotency-Key 헤더 검사를 빼고 결제(주문) 행 Payment와 토스 응답을 나누는 TossPaymentsClient를 더해 27개, 기준 93% 그대로

- 상태: 에이전트 결정
- 날짜: 2026-12-02
- 결정한 사람: 에이전트(Issue #147 '에이전트가 정하는 것': 뮤테이션 측정 대상 갱신(결정 0453을 잇는다))
- 관련: Issue [#147](https://github.com/Rasit-NP/curtain-call/issues/147), 결정 [0201](0201-pit-target-classes.md), [0203](0203-pit-threshold.md), [0204](0204-pit-survivor-classification.md),
  [0453](0453-pit-targets-r11.md), [0581](0581-toss-integration-impl.md), `docs/mutation-testing.md` '토스 결제(#147)'

## 결정

- 기준은 0201·0453과 같다: '이 클래스의 코드가 규칙(R1~R11)의 허용·거부를 정하거나, 규칙의 오류 코드를 낸다'.
- 뺀다(코드가 없어졌다): `payment.domain.IdempotencyRecord`, `payment.api.IdempotencyKeyHeader`.
- 더한다:

  | 규칙 | 클래스 | 하는 일 |
  |---|---|---|
  | R5·R9 | `payment.domain.Payment` | 결제(주문)의 상태 전이(READY만 승인·거절·닫기, SUCCEEDED만 환불), 저장한 응답을 한 번만 저장하고 같은 결제 키·금액인지 판정(R5), 토스 멱등 키(거절 뒤 새 키, 결정 0582) |
  | R5·R9 | `payment.infra.TossPaymentsClient` | 토스 응답을 승인·거절·결과 모름·설정 오류로 나눈다. 같은 주문으로 다시 보내도 안전한지(502는 저장하지 않음, R5)와 402 PAYMENT_FAILED·REFUND_FAILED(R9)를 정한다 |

- 그대로 둔다: `PaymentService`(이제 결제 준비와 승인), `StoredPaymentResponses`, `ReservationCancelService`(이제 토스 결제 취소). 수는 27개 그대로다.
- 뺀 것: `FakeTossPayments`(시험용 흉내, 0201이 모의 결제를 뺀 것과 같다), `TossKeys`·`TossPaymentsConfig`(키 검사. 규칙이 아니라 배포 설정이고 단위 테스트가 모든 경우를 본다),
  `OrderCleanup`·`OrderCleanupScheduler`(주문 정리. 규칙의 허용·거부나 오류 코드가 없고, 주문마다 트랜잭션과 토스 호출이라 변이가 통합 테스트 시간만 늘린다. 통합·동시성 테스트와 되돌림 확인으로 본다),
  `OrderName`(주문 이름 글자 만들기).
- 기준(`mutationThreshold`)은 93%로 둔다(결정 0203).

## 근거

- `Payment`는 R5의 '같은 요청이면 저장한 응답, 다르면 400'과 '한 주문은 한 번만 정해진다', R9의 '환불은 한 번'을 정한다. 지금까지 대상이던 `IdempotencyRecord`가 하던 일을 이어받았다.
- `TossPaymentsClient`의 나누기가 틀리면(예: 처리 중을 거절로) 토스에서 승인된 결제가 FAILED로 저장되어 같은 주문으로 다시 보내도 맞춰지지 않는다(R5). 가짜 HTTP 서버로 빠르게 돌아 변이를 싸게 죽인다.

## 적용과 남은 점

- 코드: `backend/build.gradle`(`targetClasses`), `backend/CLAUDE.md`(27개 클래스). 결과: `docs/mutation-testing.md` '토스 결제(#147)', 진행 기록 #147.
