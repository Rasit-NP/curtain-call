# 0580. 토스 결제의 결제(주문) 스키마(V12): 결제 행에 주문 번호·결제 키·승인 시각·저장한 승인 응답과 그 요청, 예전 결제는 빈 값, 멱등 기록 표는 지우지 않음(되돌리기 호환), 주문 정리용 부분 인덱스

- 상태: 에이전트 결정
- 날짜: 2026-12-02
- 결정한 사람: 에이전트(Issue #147 '에이전트가 정하는 것': 마이그레이션 구성 — 결제 행에 더할 열과 제약, 예전 결제의 빈 값, 지금 멱등 기록 표를 남길지(결정 0572의 2번))
- 관련: Issue [#147](https://github.com/Rasit-NP/curtain-call/issues/147), 결정 [0006](0006-idempotency-record.md), [0211](0211-prod-demo-data.md), [0241](0241-deploy-downtime-allowed.md), [0572](0572-toss-confirm-flow-and-records.md),
  [0582](0582-toss-cancel-key-after-decline.md), spec 2.1, 2.3, 6.7.1, 6.7.4, `backend/src/main/resources/db/migration/V12__add_toss_payment.sql`

## 결정

1. **결제(payments) 행에 더하는 열**(모두 NULL을 받는다, `cancel_declines`만 `NOT NULL DEFAULT 0`)
   - `order_id VARCHAR(64)` 유니크: 결제 준비가 만든 UUID. NULL은 여럿(예전 결제).
   - `payment_key VARCHAR(200)`, `approved_at`: 승인한 토스 결제 키와 승인 시각(판정 시각, 예매 시각과 같다).
   - `confirm_payment_key VARCHAR(200)`, `confirm_amount BIGINT`, `response_status INTEGER`, `response_body TEXT`: 저장한 승인 응답과 그 응답을 만든 요청.
     같은 주문 번호로 다시 보낸 요청이 같은 결제 키·금액이면 저장한 응답을 주고 다르면 400이다(spec 6.7.1). 저장 형식은 지금 멱등 기록과 같다(201은 본문 JSON, 402·404·409는 code·detail, 결정 0150).
   - `cancel_declines INTEGER NOT NULL DEFAULT 0`: 토스가 결제 취소를 거절한 횟수([0582](0582-toss-cancel-key-after-decline.md)).
2. **상태**: `READY`·`CLOSED`를 더해 `READY`·`SUCCEEDED`·`FAILED`·`CLOSED`·`REFUNDED`. 예약 연결 제약(V10, 승인된 결제에만 예매)은 그대로다.
3. **제약**(서비스가 지키는 모양을 DB도 막는다)
   - `READY`·`CLOSED`는 주문 번호가 있는 토스 주문만.
   - 결제 키와 승인 시각은 함께 있고, 주문 번호가 있는 승인된 결제(`SUCCEEDED`, `REFUNDED`)에만 꼭 있다.
   - 저장한 응답 네 값은 함께 있거나 함께 없고, 상태는 201·402·404·409만, 토스 주문에만 있다. 승인·거절·환불된 토스 결제에는 꼭 있다(`READY`·`CLOSED`는 404·409를 저장했거나 없다).
4. **예전 결제**(토스로 바꾸기 전의 모의 결제): 새 열을 비워 둔다(지난 데이터를 지어내지 않는다, 결정 0572의 1번). 예매 취소는 결제 키가 없으면 토스를 부르지 않는다.
5. **멱등 기록 표(`idempotency_records`)는 지우지 않는다**. 코드(엔티티·저장소·헤더 검사)는 지운다. 표는 비어 가는 채로 남는다.
6. **주문 정리용 인덱스**: `payments (hold_id) WHERE status = 'READY'` 부분 인덱스. 정리는 READY 결제를 선점과 이어 만료 시각으로 찾는다(결정 0572 '남은 점').

## 근거

- 5번·1번의 '모두 NULL': 배포가 상태 확인에 실패하면 서버가 직전 배포의 백엔드로 되돌린다(`deploy/server-deploy.sh`, 결정 0241·0244). 그 백엔드는 이 마이그레이션을 모르고
  (Flyway는 앞선 버전의 마이그레이션을 무시한다) Hibernate `validate`로 자기 엔티티의 표·열이 있는지 본다. 멱등 기록 표를 지우면 되돌린 백엔드가 뜨지 않는다.
  새 열이 NOT NULL이거나 제약이 예전 모양의 결제를 막으면 되돌린 백엔드의 결제가 실패한다. 그래서 새 열은 비워 둘 수 있고, 주문 번호가 없는 행에는 지금(V4·V10) 모양만 요구한다.
- 요청(결제 키, 금액)을 따로 두는 이유: 404·409는 금액 확인(오류 표 7번)보다 앞이라, 저장한 응답의 요청 금액이 준비한 금액과 다를 수 있다. 결제 키도 승인된 결제에만 남기는 `payment_key`와 뜻이 다르다.
- 제약을 넉넉히 두는 이유: 상태 전이(`Payment`)와 저장한 응답이 어긋나는 결함을 DB가 바로 막는다. `TossPaymentSchemaTest`가 SQL로 직접 넣어 본다.

## 고려했지만 고르지 않은 것

- 멱등 기록 표를 새 마이그레이션으로 지우기: 위 근거(되돌린 백엔드가 뜨지 않음). 다음 큰 정리 때 되돌리기가 이 마이그레이션 뒤의 판으로만 가게 되면 지울 수 있다.
- 저장한 응답을 따로 표(주문별 응답)로 두기: 결정 0572의 1번(결제 행이 곧 주문, 한 행에서 잠그고 맞춘다).
- 예전 결제의 주문 번호를 채우기: 토스에 없는 주문이라 쓸 곳이 없고, 지어낸 값이 된다.

## 적용과 남은 점

- 마이그레이션 `V12__add_toss_payment.sql`, 엔티티 `payment.domain.Payment`, 테스트 `TossPaymentSchemaTest`, `PaymentTest`.
- develop에 병합되면 이 파일은 고치지 않는다. 바꿀 것이 생기면 새 마이그레이션으로 한다.
