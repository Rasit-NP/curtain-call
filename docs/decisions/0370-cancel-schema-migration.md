# 0370. 예매 취소 스키마(V10): 예매 상태·취소 시각·예매번호 열, 결제 REFUNDED, 좌석 제약은 예매 좌석 행의 예매 상태(ON UPDATE CASCADE 복합 외래 키)와 부분 유니크 인덱스

- 상태: 에이전트 결정
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #104 '에이전트가 정하는 것': 새 마이그레이션의 모양, 좌석 제약을 바꾸는 방법, 기존 예매에 예매번호를 채우는 SQL)
- 관련: Issue [#104](https://github.com/Rasit-NP/curtain-call/issues/104), 결정 [0140](0140-reservation-payment-schema.md), [0211](0211-prod-demo-data.md), [0360](0360-reservation-cancel-adopted.md)~[0362](0362-cancel-internal-states.md), [0371](0371-reservation-number-generation.md), spec 2.1, 2.3

## 결정

새 마이그레이션 `V10__add_reservation_cancellation.sql` 하나로 바꾼다. main에 병합된 V1~V9는 고치지 않는다.

| 대상 | 바꾸는 것 |
|---|---|
| `reservations.status` | `VARCHAR(20) NOT NULL`, `CHECK IN ('CONFIRMED', 'CANCELED')`. 이미 있는 행은 기본값 `CONFIRMED`로 채운 뒤 기본값을 지운다(앱이 늘 넣는다) |
| `reservations.canceled_at` | `TIMESTAMPTZ`, `CHECK ((status = 'CANCELED') = (canceled_at IS NOT NULL))` |
| `reservations.reservation_number` | `VARCHAR(19) NOT NULL`, `UNIQUE`(취소한 예매 포함), `CHECK (~ '^[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{4}$')` |
| 기존 예매의 예매번호 | `DO` 블록이 예매를 id 순서로 하나씩: `reserved_at`의 한국 날짜(`AT TIME ZONE 'Asia/Seoul'`) + `random()`의 4자리 두 개, 이미 있으면 다시 뽑는다. 유니크 제약을 먼저 걸어 확인이 인덱스를 쓴다 |
| 좌석 제약 | V4의 `uk_reservation_seats_seat UNIQUE (seat_id)`를 지우고, `reservation_seats.reservation_status`(기본값 `CONFIRMED`)를 더해 `(reservation_id, reservation_status) → reservations (id, status) ON UPDATE CASCADE` 외래 키로 예매의 상태를 따르게 한 뒤, `UNIQUE (seat_id) WHERE reservation_status = 'CONFIRMED'` 부분 유니크 인덱스를 건다 |
| `payments.status` | `CHECK IN ('SUCCEEDED', 'FAILED', 'REFUNDED')`, 예매 유무 제약을 `(status IN ('SUCCEEDED', 'REFUNDED')) = (reservation_id IS NOT NULL)`로 바꾼다 |

## 근거

- 좌석 제약('좌석 하나는 취소하지 않은 예매 하나에만', spec 2.1)은 예매 좌석 행(`reservation_seats`)과 예매 행의 상태를 함께 봐야 한다. PostgreSQL의 유니크·부분 인덱스는 한 테이블의 열만 볼 수 있다.
  그래서 예매 좌석 행에 예매의 상태를 옮겨 두고, 복합 외래 키의 `ON UPDATE CASCADE`로 DB가 그 값을 예매와 늘 같게 만든다. 앱이 두 곳을 따로 고치다 어긋날 일이 없고, 앱 코드는 예매의 상태만 바꾼다.
  - 취소한 예매를 SQL로 되살려 같은 좌석이 취소하지 않은 예매 둘에 들어가게 되면 연쇄 갱신이 부분 유니크 인덱스에 걸려 막힌다(`ReservationSchemaTest`가 확인한다).
  - JPA는 예매 좌석을 `@ElementCollection`(좌석 id만)으로 넣으므로 새 열을 모른다. 결제가 예매를 만들 때 예매는 늘 `CONFIRMED`라 기본값이 맞다.
- 기존 예매에 번호를 채우는 방법은 앱의 예매번호(결정 [0371](0371-reservation-number-generation.md))와 같게 '무작위로 뽑고 겹치면 다시'다. 배포 서버의 예매는 많지 않아 한 행씩 돌아도 된다.
  `to_char(... 'YYYY-MMDD')`는 앱의 `ReservationNumber.format`과 같은 모양이다(앞 8자리는 한국 날짜).
- 예매 상태의 기본값을 지운 것: 예매를 만드는 길은 결제 하나이고 상태를 직접 넣는다. 기본값이 남으면 상태를 빼먹은 코드가 조용히 `CONFIRMED`를 넣는다.
  예매 좌석 행의 기본값은 위 이유로 남긴다.

## 고려했지만 고르지 않은 것

- 예매 좌석 행에 `canceled` 열을 두고 앱이 취소할 때 직접 바꾸기: 두 값이 어긋날 수 있고, 다른 길(SQL, 나중 기능)이 한쪽만 바꾸면 조용히 틀린다.
- 트리거로 같은 좌석의 취소하지 않은 예매를 검사: 동시에 들어오는 두 예매를 트리거가 서로 보지 못해(READ COMMITTED) 잠금이 따로 필요하고, 제약이 숨는다.
- 취소할 때 예매 좌석 행을 지우거나 다른 테이블로 옮기기: 취소한 예매의 좌석 목록(판매 이력)이 사라진다(결정 0362 '취소한 예매는 지우지 않는다').
- 좌석 행(`seats`)에 지금 팔린 예매 id를 두기: 예매 좌석 행끼리의 중복은 막지 못한다.

## 적용과 남은 점

- 코드: `backend/src/main/resources/db/migration/V10__add_reservation_cancellation.sql`, `Reservation`(상태·취소 시각·예매번호), `PaymentStatus.REFUNDED`.
  테스트: `ReservationSchemaTest`(좌석 제약, 예매번호 유일·형식, 상태·취소 시각, REFUNDED), `ProdMigrationOrderTest`(V9까지의 DB에 넣은 예매에 번호가 채워짐).
- 결정 0361은 "취소가 바꾸는 열은 키가 아니므로 외래 키 확인의 `FOR KEY SHARE`와 부딪히지 않는다"고 적었다. 이 결정으로 `reservations.status`는 유니크 제약
  `(id, status)`의 열이 되어, 취소의 갱신은 예매 행을 `FOR UPDATE`로 올려 잡는다. 이미 있는 예매 행을 참조하는 행을 새로 넣는 요청(외래 키 확인의 `FOR KEY SHARE`)은
  그 예매를 만든 결제 트랜잭션뿐이라 부딪히는 요청이 없다. 동시성 테스트(`ReservationCancelConcurrencyTest`)와 k6 R9 라운드에서 500·교착 상태가 나지 않았다.
- 배포 서버에서는 다음 배포의 Flyway가 V10을 적용한다. V10을 적용한 뒤 서버가 직전 판으로 되돌아가면(`server-deploy.sh`의 되돌리기) 이전 판의 앱은 뜨고 조회·선점은 되지만,
  이전 판의 결제는 예매의 상태·예매번호를 넣지 않아 `NOT NULL`에 걸려 500이다. 다음 배포가 덮을 때까지다. 이전 판을 위해 DB 기본값(무작위 예매번호)을 두는 방법은
  예매번호를 만드는 곳이 둘이 되고(앱과 DB) 평소에는 쓰이지 않는 숨은 동작이라 고르지 않았다. 되돌리기는 급할 때만 쓴다(`docs/deploy.md` '운영').
