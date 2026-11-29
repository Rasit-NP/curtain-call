-- 예매 취소(R9)와 예매번호(Issue #104, spec 2.1, 2.3, 결정 0360·0362·0370).
--
-- 예매 상태(CONFIRMED·CANCELED)와 취소 시각, 예매번호를 더한다. 결제 상태에 REFUNDED를 더한다.
-- 좌석 제약을 '좌석 하나는 예매 하나에만'(V4의 uk_reservation_seats_seat)에서 '좌석 하나는 취소하지 않은 예매 하나에만'으로 바꾼다.
-- 배포 서버의 DB는 초기화하지 않으므로(결정 0211) 이미 있는 예매도 CONFIRMED가 되고 예매번호를 받는다. main에 병합된 V1~V9는 고치지 않는다.

-- 예매 상태: 결제가 승인되면 CONFIRMED, 취소가 승인되면 CANCELED와 취소 시각. 이미 있는 예매는 모두 취소하지 않은 예매다.
-- 기본값은 이미 있는 행을 채우는 데만 쓰고 지운다. 예매를 만드는 코드(결제)는 상태를 직접 넣는다.
ALTER TABLE reservations ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'CONFIRMED';
ALTER TABLE reservations ALTER COLUMN status DROP DEFAULT;
ALTER TABLE reservations ADD COLUMN canceled_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE reservations ADD CONSTRAINT ck_reservations_status CHECK (status IN ('CONFIRMED', 'CANCELED'));
ALTER TABLE reservations ADD CONSTRAINT ck_reservations_canceled_at_only_when_canceled
    CHECK ((status = 'CANCELED') = (canceled_at IS NOT NULL));

-- 예매번호: YYYY-MMDD-NNNN-NNNN(예매한 한국 날짜 + 무작위 숫자 8자리). 모든 예매(취소한 예매 포함)에서 유일하다.
-- 유니크 제약을 먼저 걸고(NULL은 겹쳐도 된다) 이미 있는 예매를 하나씩 채운다. 같은 번호가 나오면 다시 뽑는다(앱의 ReservationNumber와 같은 방법, 결정 0371).
ALTER TABLE reservations ADD COLUMN reservation_number VARCHAR(19);
ALTER TABLE reservations ADD CONSTRAINT uk_reservations_reservation_number UNIQUE (reservation_number);

DO $$
DECLARE
    existing RECORD;
    candidate VARCHAR(19);
BEGIN
    FOR existing IN SELECT id, reserved_at FROM reservations ORDER BY id LOOP
        LOOP
            candidate := to_char(existing.reserved_at AT TIME ZONE 'Asia/Seoul', 'YYYY-MMDD')
                || '-' || lpad(floor(random() * 10000)::int::text, 4, '0')
                || '-' || lpad(floor(random() * 10000)::int::text, 4, '0');
            EXIT WHEN NOT EXISTS (SELECT 1 FROM reservations WHERE reservation_number = candidate);
        END LOOP;
        UPDATE reservations SET reservation_number = candidate WHERE id = existing.id;
    END LOOP;
END
$$;

ALTER TABLE reservations ALTER COLUMN reservation_number SET NOT NULL;
ALTER TABLE reservations ADD CONSTRAINT ck_reservations_reservation_number_format
    CHECK (reservation_number ~ '^[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{4}$');

-- 좌석 제약: 좌석 하나는 취소하지 않은 예매 하나에만 들어간다(spec 2.1). 취소한 예매의 좌석은 다시 팔 수 있다.
-- 예매 좌석 행에 그 예매의 상태를 두고, (예매 id, 상태) 외래 키의 ON UPDATE CASCADE로 DB가 예매의 상태를 따라 바꾼다.
-- 그래서 두 값이 어긋날 수 없고, 상태가 CONFIRMED인 행에만 거는 부분 유니크 인덱스가 같은 좌석을 두 번 파는 것을 막는다.
-- 예매 좌석 행은 결제가 예매와 함께 넣고(그때 예매는 늘 CONFIRMED) 앱은 이 열을 쓰지 않으므로 기본값으로 둔다.
ALTER TABLE reservations ADD CONSTRAINT uk_reservations_id_status UNIQUE (id, status);
ALTER TABLE reservation_seats ADD COLUMN reservation_status VARCHAR(20) NOT NULL DEFAULT 'CONFIRMED';
ALTER TABLE reservation_seats ADD CONSTRAINT fk_reservation_seats_reservation_status
    FOREIGN KEY (reservation_id, reservation_status) REFERENCES reservations (id, status) ON UPDATE CASCADE;
ALTER TABLE reservation_seats DROP CONSTRAINT uk_reservation_seats_seat;
CREATE UNIQUE INDEX uk_reservation_seats_seat_confirmed ON reservation_seats (seat_id) WHERE reservation_status = 'CONFIRMED';

-- 결제 상태: 예매를 취소해 모의 환불이 승인되면 그 예매의 결제가 SUCCEEDED → REFUNDED(spec 2.3). 환불한 결제도 예매를 가리킨다.
ALTER TABLE payments DROP CONSTRAINT ck_payments_status;
ALTER TABLE payments ADD CONSTRAINT ck_payments_status CHECK (status IN ('SUCCEEDED', 'FAILED', 'REFUNDED'));
ALTER TABLE payments DROP CONSTRAINT ck_payments_reservation_only_when_succeeded;
ALTER TABLE payments ADD CONSTRAINT ck_payments_reservation_only_when_approved
    CHECK ((status IN ('SUCCEEDED', 'REFUNDED')) = (reservation_id IS NOT NULL));
