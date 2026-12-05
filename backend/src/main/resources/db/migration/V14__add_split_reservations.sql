-- 좌석 골라 선물하기(Issue #166, R2·R9·R10, spec 2.1·2.3, 결정 0661·0662·0671).
--
-- 나눠 선물하면 고른 좌석으로 받는 사람의 새 예매(나눠 선물로 생긴 예매)를 만들고 그 좌석의 예매 좌석 행을 옮긴다. 원래 예매는 남은 좌석과 줄어든 금액으로 남는다.
-- 그래서 결제 하나에 예매가 여럿이 되고(예매가 결제를 가리킨다), 나눠 선물로 생긴 예매는 원래 예매와 같은 선점을 가리킨다.
--
-- 되돌리기 호환(결정 0241·0661): 배포가 상태 확인에 실패하면 직전 판(이 마이그레이션을 모르는 백엔드)으로 되돌린다. 그 백엔드가 넣는 예매에는 새 열이 없으므로
-- 예매의 결제(payment_id)는 빈 값을 받고, 새 백엔드는 비어 있으면 결제의 reservation_id로 결제를 찾는다. 거절 횟수는 기본값 0을 둔다.
-- develop에 병합된 V1~V13은 고치지 않는다.

-- 예매를 산 결제. 기존 예매는 결제의 reservation_id(결제 승인이 만든 예매)로 채운다. 모든 예매에는 승인된 결제가 하나 있다(V4·V10).
ALTER TABLE reservations ADD COLUMN payment_id BIGINT REFERENCES payments (id);
UPDATE reservations r SET payment_id = p.id FROM payments p WHERE p.reservation_id = r.id;
-- 결제의 예매들(취소의 '그 결제에 취소하지 않은 예매가 남았는지', 내 예매의 나눠 선물 가능 여부).
CREATE INDEX ix_reservations_payment ON reservations (payment_id);

-- 나뉘어 나온 원래 예매. 나눠 선물로 생긴 예매에만 있다. 나눠 선물로 생긴 예매는 다시 나뉘지 않으므로 연결은 한 단계다.
ALTER TABLE reservations ADD COLUMN split_from_reservation_id BIGINT REFERENCES reservations (id);
-- 같은 나눠 선물을 다시 보냈는지 찾기(spec 6.15 '이미 선물함'). 대부분의 예매는 비어 있으므로 부분 인덱스로 둔다.
CREATE INDEX ix_reservations_split_from ON reservations (split_from_reservation_id) WHERE split_from_reservation_id IS NOT NULL;
-- 나눠 선물로 생긴 예매는 선물받은 예매이고(보낸 사람이 있다) 결제를 가리킨다(새 백엔드만 만든다).
ALTER TABLE reservations ADD CONSTRAINT ck_reservations_split_is_gift
    CHECK (split_from_reservation_id IS NULL OR (gifted_by_user_id IS NOT NULL AND payment_id IS NOT NULL));

-- 토스가 나눠 선물로 생긴 예매의 결제 취소를 거절한 횟수(결정 0662의 3번). 다음 취소의 토스 멱등 키 cancel-{결제 id}-r{예매 id}-{횟수 + 1}을 정한다.
-- 원래 예매의 거절 횟수는 지금처럼 결제 행(payments.cancel_declines)에 있다.
ALTER TABLE reservations ADD COLUMN cancel_declines INTEGER NOT NULL DEFAULT 0;
ALTER TABLE reservations ADD CONSTRAINT ck_reservations_cancel_declines_not_negative CHECK (cancel_declines >= 0);

-- 선점 하나에 예매 하나는 원래 예매에만 건다. 나눠 선물로 생긴 예매도 원래 예매의 선점을 가리킨다(직전 판이 hold_id를 빈 값이 될 수 없는 수로 읽기 때문, 결정 0661의 4번).
-- 같은 선점으로 두 번 결제되지 않는 것은 그대로 DB가 지킨다.
ALTER TABLE reservations DROP CONSTRAINT uk_reservations_hold;
CREATE UNIQUE INDEX uk_reservations_hold_original ON reservations (hold_id) WHERE split_from_reservation_id IS NULL;

-- 승인할 때 토스가 준 일부 취소 가능 여부(isPartialCancelable, 결정 0662의 1번). false인 결제의 예매는 통째로만 선물한다.
-- 예전 결제, 이 열이 생기기 전에 승인한 토스 결제, 응답에 값이 없는 결제는 비어 있고 나눠 선물할 수 있다고 본다.
ALTER TABLE payments ADD COLUMN partial_cancelable BOOLEAN;
