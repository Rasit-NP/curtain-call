-- 예매 선물(Issue #112, R10, spec 2.1, 2.3, 결정 0402·0410).
--
-- 선물하면 예매의 주인(user_id)이 받는 사람으로 바뀌고, 보낸 사람(gifted_by_user_id)과 선물한 시각(gifted_at)이 생긴다.
-- 결제·선점·좌석·멱등 기록은 바꾸지 않는다(결제한 사용자는 payments.user_id에 남고 취소의 환불은 그 결제로 한다).
-- 배포 서버의 DB는 초기화하지 않으므로(결정 0211) 이미 있는 예매는 두 열이 비어 선물하지 않은 예매가 된다. main에 병합된 V1~V10은 고치지 않는다.

ALTER TABLE reservations ADD COLUMN gifted_by_user_id BIGINT REFERENCES users (id);
ALTER TABLE reservations ADD COLUMN gifted_at TIMESTAMP WITH TIME ZONE;

-- 보낸 사람과 선물한 시각은 함께 있거나 함께 없다(선물은 예매 하나에 한 번뿐이고 되돌리지 않는다).
ALTER TABLE reservations ADD CONSTRAINT ck_reservations_gifted_together
    CHECK ((gifted_by_user_id IS NULL) = (gifted_at IS NULL));
-- 보낸 사람은 지금 주인이 아니다(자기 자신에게는 선물하지 않고, 다시 선물해 보낸 사람에게 돌아가는 일도 없다).
ALTER TABLE reservations ADD CONSTRAINT ck_reservations_gifted_by_not_owner
    CHECK (gifted_by_user_id IS NULL OR gifted_by_user_id <> user_id);
