-- 입장 QR 코드와 직원용 입장 처리(Issue #175, R14·R15, spec 2.1·2.7·3.4, 결정 0702·0710).
--
-- 예매마다 입장 코드(QR 코드에 담는 값)를 두고, 입장 처리한 시각과 처리한 직원을 예매 행에 남긴다. 나누기·통째 선물로 바뀐 예전 입장 코드는 지난 입장 코드 표에 남긴다.
-- 직원은 직원 표에 행이 있는 사용자이고, 모든 공연장을 맡거나(all_venues) 맡은 공연장 표의 공연장을 맡는다.
--
-- 되돌리기 호환(결정 0241·0702의 7번): 배포가 상태 확인에 실패하면 직전 판(이 마이그레이션을 모르는 백엔드)으로 되돌린다. 그 백엔드가 넣는 예매에는 입장 코드 열이 없으므로
-- 열 기본값으로 입장 코드를 받는다. 새 백엔드도 이 열을 INSERT에 넣지 않고 기본값을 받는다(Reservation 엔티티). develop에 병합된 V1~V14는 고치지 않는다.

-- 입장 코드: 'CC1-' + UUID v4의 16진수 32자를 대문자로(36자, 무작위 122비트, 결정 0702의 2번). gen_random_uuid()는 PostgreSQL 13부터 확장 없이 쓰는 강한 난수다.
-- 휘발성 기본값은 열을 더할 때 행마다 따로 계산되므로, 이미 있는 예매(취소한 예매 포함)도 서로 다른 값을 받는다.
ALTER TABLE reservations ADD COLUMN entry_code VARCHAR(36) NOT NULL
    DEFAULT ('CC1-' || upper(replace(gen_random_uuid()::text, '-', '')));
-- 모든 예매(취소한 예매 포함)에서 고유하다. 입장 처리가 이 값으로 예매를 찾는다(spec 6.18).
ALTER TABLE reservations ADD CONSTRAINT uk_reservations_entry_code UNIQUE (entry_code);

-- 입장 기록(R15): 입장한 시각과 처리한 직원. 입장 전이면 둘 다 비어 있고, 함께 있거나 함께 없다.
ALTER TABLE reservations ADD COLUMN checked_in_at TIMESTAMPTZ;
ALTER TABLE reservations ADD COLUMN checked_in_by_user_id BIGINT REFERENCES users (id);
ALTER TABLE reservations ADD CONSTRAINT ck_reservations_check_in_pair
    CHECK ((checked_in_at IS NULL) = (checked_in_by_user_id IS NULL));

-- 지난 입장 코드(R14): 나눠 선물·통째 선물이 예매의 입장 코드를 바꿀 때 바꾸기 전 값을 그 예매와 바꾼 시각으로 넣는다. 지우지 않는다.
-- 입장 처리가 이 값을 받으면 모르는 표가 아니라 예전 QR 코드로 거절한다(409 TICKET_REPLACED).
CREATE TABLE retired_entry_codes (
    entry_code     VARCHAR(36) PRIMARY KEY,
    reservation_id BIGINT      NOT NULL REFERENCES reservations (id),
    retired_at     TIMESTAMPTZ NOT NULL
);

-- 직원(R6·R15, spec 3.4): 이 표에 행이 있는 사용자가 직원이다. all_venues가 참이면 모든 공연장(나중에 더한 공연장 포함)을 맡는다.
-- 직원을 만들거나 바꾸는 API는 없다. 마이그레이션(시드, 운영 시연 데이터)으로만 넣는다.
CREATE TABLE staff_members (
    user_id    BIGINT  PRIMARY KEY REFERENCES users (id),
    all_venues BOOLEAN NOT NULL DEFAULT false
);

-- 맡은 공연장: all_venues가 거짓인 직원이 맡는 공연장.
CREATE TABLE staff_venues (
    user_id  BIGINT NOT NULL REFERENCES staff_members (user_id),
    venue_id BIGINT NOT NULL REFERENCES venues (id),
    PRIMARY KEY (user_id, venue_id)
);
