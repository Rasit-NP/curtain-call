# 0410. 예매 선물 스키마(V11): 보낸 사람(gifted_by_user_id, 사용자 외래 키)·선물한 시각(gifted_at) 열, 둘이 함께 있거나 함께 없음, 보낸 사람 ≠ 지금 주인

- 상태: 에이전트 결정
- 날짜: 2026-11-30
- 결정한 사람: 에이전트(Issue #112 '에이전트가 정하는 것': 새 마이그레이션의 모양, 보낸 사람·선물한 시각 열, DB 제약)
- 관련: Issue [#112](https://github.com/Rasit-NP/curtain-call/issues/112), 결정 [0211](0211-prod-demo-data.md), [0370](0370-cancel-schema-migration.md), [0401](0401-gift-locking.md), [0402](0402-gift-internal-and-api-details.md), spec 2.1, 2.3

## 결정

새 마이그레이션 `V11__add_reservation_gift.sql` 하나로 더한다. main에 병합된 V1~V10은 고치지 않는다.

| 대상 | 바꾸는 것 |
|---|---|
| `reservations.gifted_by_user_id` | `BIGINT REFERENCES users (id)`, NULL 허용. 보낸 사람(선물하기 전의 주인 = 결제한 사용자) |
| `reservations.gifted_at` | `TIMESTAMPTZ`, NULL 허용. 선물한 시각(잠근 뒤 읽은 현재 시각) |
| `ck_reservations_gifted_together` | `(gifted_by_user_id IS NULL) = (gifted_at IS NULL)` |
| `ck_reservations_gifted_by_not_owner` | `gifted_by_user_id IS NULL OR gifted_by_user_id <> user_id` |

- 이미 있는 예매(배포 서버 포함)는 두 열이 비어 선물하지 않은 예매가 된다. 채울 값이 없어 `UPDATE`가 없다.
- 인덱스는 더하지 않는다. 보낸 사람으로 예매를 찾는 화면·API가 없다(보낸 선물 목록은 만들지 않는다, spec 8장).

## 근거

- 결정 0402가 내부 저장을 '예매의 `user_id`를 받는 사람으로 바꾸고 보낸 사람·선물한 시각을 남긴다'로 정했다. 선물은 예매 하나에 한 번뿐이라(다시 선물·되돌리기 없음) 열 둘로 충분하다.
- 함께 있거나 함께 없음: 취소의 `canceled_at`(결정 0370의 `ck_reservations_canceled_at_only_when_canceled`)과 같은 꼴이다. 한쪽만 채운 코드가 생기면 DB가 막는다.
- 보낸 사람 ≠ 지금 주인: 나에게 선물(400 `GIFT_TO_SELF`)과 다시 선물해 보낸 사람에게 돌아가는 일(409 `REGIFT_NOT_ALLOWED`)을 응용 코드가 놓쳐도 그 결과(주인 = 보낸 사람)가 저장되지 않는다.
- 사용자 외래 키: 보낸 사람은 있는 사용자여야 한다. 외래 키 확인은 보낸 사람의 사용자 행에 `FOR KEY SHARE`를 거는데, 선점·결제가 거는 `FOR NO KEY UPDATE`와 서로 막지 않으므로
  '보낸 사람의 사용자 행은 잠그지 않는다'(결정 0401)를 바꾸지 않는다. 주인(`user_id`)을 받는 사람으로 바꿀 때의 외래 키 확인도 선물이 이미 쥔 받는 사람의 행과 막지 않는다.
- 선물이 바꾸는 열은 예매의 키(`id`, 유니크 `(id, status)`, 예매번호)가 아니어서 예매 좌석 행의 복합 외래 키(`ON UPDATE CASCADE`, 결정 0370)가 움직이지 않는다.

## 고려했지만 고르지 않은 것

- 선물 기록 테이블(`gifts`): 한 예매에 한 번뿐이라 필요 없다(결정 0402와 같은 이유).
- '선물받은 예매는 주인을 다시 바꿀 수 없다'를 트리거로 막기: 응용 코드의 판정(`REGIFT_NOT_ALLOWED`)과 예매 행 잠금이 막고, 위 '보낸 사람 ≠ 지금 주인'이 가장 흔한 잘못(돌려주기)을 막는다.
  트리거는 이 저장소에서 처음 쓰는 장치라 이해하고 고칠 곳이 늘어난다.
- 보낸 사람 = 결제한 사용자를 DB로 막기: 결제 테이블을 함께 봐야 해 CHECK로 쓸 수 없다. 다시 선물이 없으므로 응용 코드가 지금 주인을 보낸 사람으로 남기는 한 늘 같다.

## 적용과 남은 점

- 코드: `backend/src/main/resources/db/migration/V11__add_reservation_gift.sql`, `Reservation`(`giftedByUserId`, `giftedAt`).
- 테스트: `ReservationSchemaTest`(두 제약과 외래 키), `ProdMigrationOrderTest`(#112 전 스키마 V10에 넣은 예매(취소한 예매 포함)가 V11 뒤에도 선물하지 않은 예매이고 다른 값이 그대로).
