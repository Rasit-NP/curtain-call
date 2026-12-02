-- 토스 결제(Issue #147, spec 2.1, 2.3, 6.7, 6.7.1, 6.7.4, 결정 0570·0572·0580).
--
-- 결제(payments) 행이 곧 주문이다. 결제 준비마다 READY 행 하나가 주문 번호(order_id)·금액과 함께 생기고, 결제 승인이 그 행을 잠가
-- SUCCEEDED(토스 결제 키, 승인 시각, 예매)·FAILED(토스 거절)로 바꾸며, 승인 응답(201·402·404·409)을 이 행에 저장한다(같은 주문 번호의 멱등, R5).
-- 결과를 모른 채 남은 READY는 주문 정리가 CLOSED로 닫는다.
--
-- 토스로 바꾸기 전의 결제(예전 결제)는 order_id·payment_key가 없다. 이미 있는 행의 새 열은 비워 둔다(지난 데이터를 지어내지 않는다).
-- 배포가 상태 확인에 실패하면 직전 배포(이 마이그레이션을 모르는 백엔드)로 되돌리므로, 그 백엔드가 넣는 예전 모양의 결제도 들어가야 한다.
-- 그래서 새 열은 모두 NULL을 받고, 제약은 order_id가 없는 행에는 지금 모양(V4·V10)만 요구한다. 멱등 기록 표(V5)도 되돌린 백엔드가 쓰므로 지우지 않는다.
-- develop에 병합된 V1~V11은 고치지 않는다.

-- 주문 번호: 서버가 만든 UUID(36자). 토스 규칙(영문·숫자·-_=, 6~64자) 안에 있다. 모든 결제에서 하나뿐이다.
ALTER TABLE payments ADD COLUMN order_id VARCHAR(64);
ALTER TABLE payments ADD CONSTRAINT uk_payments_order_id UNIQUE (order_id);
-- 승인한 토스 결제 키와 승인 시각(판정 시각, 예매 시각과 같다).
ALTER TABLE payments ADD COLUMN payment_key VARCHAR(200);
ALTER TABLE payments ADD COLUMN approved_at TIMESTAMP WITH TIME ZONE;
-- 저장한 승인 응답과 그 응답을 만든 요청(결제 키, 금액). 같은 주문 번호로 다시 보낸 요청이 같은 결제 키·금액이면 이 응답을 주고, 다르면 400이다.
-- 201: 응답 본문(JSON) 그대로. 402·404·409: 오류 본문을 만드는 code와 detail(JSON). 오류 본문은 공통 처리기가 만든다(멱등 기록과 같다, 결정 0150).
ALTER TABLE payments ADD COLUMN confirm_payment_key VARCHAR(200);
ALTER TABLE payments ADD COLUMN confirm_amount BIGINT;
ALTER TABLE payments ADD COLUMN response_status INTEGER;
ALTER TABLE payments ADD COLUMN response_body TEXT;

-- 토스가 결제 취소를 거절한 횟수(결정 0582). 거절 뒤 다시 취소할 때 새 토스 멱등 키(cancel-{결제 id}-{횟수 + 1})로 보낸다.
-- 같은 키로 보내면 토스가 처음 거절을 되풀이할 수 있다. 전액 취소는 두 번 되지 않으므로(이미 취소된 결제는 토스가 알려 준다) 키를 바꿔도 두 번 환불되지 않는다.
-- 이미 있는 행과 되돌린 백엔드가 넣는 행은 0이다.
ALTER TABLE payments ADD COLUMN cancel_declines INTEGER NOT NULL DEFAULT 0;
ALTER TABLE payments ADD CONSTRAINT ck_payments_cancel_declines_not_negative CHECK (cancel_declines >= 0);

-- 상태: READY(준비함, 승인 전)와 CLOSED(승인 없이 닫힘)를 더한다.
ALTER TABLE payments DROP CONSTRAINT ck_payments_status;
ALTER TABLE payments ADD CONSTRAINT ck_payments_status
    CHECK (status IN ('READY', 'SUCCEEDED', 'FAILED', 'CLOSED', 'REFUNDED'));
-- READY·CLOSED는 결제 준비가 만든 토스 주문에만 있다.
ALTER TABLE payments ADD CONSTRAINT ck_payments_order_for_toss_states
    CHECK (status NOT IN ('READY', 'CLOSED') OR order_id IS NOT NULL);
-- 결제 키와 승인 시각은 함께 있고, 승인된 토스 결제(SUCCEEDED, 환불한 뒤의 REFUNDED)에만 꼭 있다. 예매 취소의 환불이 이 키로 토스 결제를 취소한다.
ALTER TABLE payments ADD CONSTRAINT ck_payments_approval_together
    CHECK ((payment_key IS NULL) = (approved_at IS NULL));
ALTER TABLE payments ADD CONSTRAINT ck_payments_approval_only_when_toss_approved
    CHECK ((payment_key IS NOT NULL) = (order_id IS NOT NULL AND status IN ('SUCCEEDED', 'REFUNDED')));
-- 저장한 응답은 네 값이 함께 있거나 함께 없고, 처리한 승인(201, 402, 404, 409)만 저장한다. 400·500·502는 저장하지 않는다(spec 6.7.1).
ALTER TABLE payments ADD CONSTRAINT ck_payments_response_together
    CHECK ((confirm_payment_key IS NULL) = (confirm_amount IS NULL)
        AND (confirm_amount IS NULL) = (response_status IS NULL)
        AND (response_status IS NULL) = (response_body IS NULL));
ALTER TABLE payments ADD CONSTRAINT ck_payments_response_status
    CHECK (response_status IN (201, 402, 404, 409));
-- 응답은 토스 주문에만 저장하고, 승인·거절·환불된 토스 결제에는 꼭 있다(READY·CLOSED는 404·409를 저장했을 수도 있고 아무 응답도 없을 수도 있다).
ALTER TABLE payments ADD CONSTRAINT ck_payments_response_only_for_toss
    CHECK (response_status IS NULL OR order_id IS NOT NULL);
ALTER TABLE payments ADD CONSTRAINT ck_payments_decided_toss_has_response
    CHECK (order_id IS NULL OR status IN ('READY', 'CLOSED') OR response_status IS NOT NULL);

-- 주문 정리(spec 6.7.4): READY인 결제를 선점과 이어 만료 시각으로 찾는다. 대부분의 결제는 READY가 아니므로 부분 인덱스로 작게 둔다.
CREATE INDEX ix_payments_ready_hold ON payments (hold_id) WHERE status = 'READY';
