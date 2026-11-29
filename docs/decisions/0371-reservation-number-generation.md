# 0371. 예매번호 만드는 방법: SecureRandom으로 8자리를 뽑고 DB에 있으면 다시 뽑는다(10번까지), 마지막은 유니크 제약

- 상태: 에이전트 결정
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #104 '에이전트가 정하는 것': 예매번호를 만드는 방법, 무작위 값의 출처, 겹치면 다시 만들기)
- 관련: Issue [#104](https://github.com/Rasit-NP/curtain-call/issues/104), 결정 [0360](0360-reservation-cancel-adopted.md)(형식·고유성, 사람), [0370](0370-cancel-schema-migration.md)(DB 제약·기존 예매 채우기), spec 2.1

## 결정

- 형식은 명세 그대로다: `YYYY-MMDD-NNNN-NNNN`. 앞 8자리는 예매 시각(`reservedAt`, 결제가 만료를 판정한 시각)의 한국 날짜(`Asia/Seoul`), 뒤 8자리는 0~99,999,999를 0으로 채운 무작위 숫자다.
- `reservation.domain.ReservationNumber`(순수 함수):
  - `format(reservedAt, digits)`: 번호를 만든다. 범위 밖 숫자는 `IllegalArgumentException`.
  - `issue(reservedAt, 뽑기, 이미 쓰임)`: 뽑은 번호가 이미 쓰였으면 다시 뽑는다. 10번을 뽑아도 모두 쓰였으면 `IllegalStateException`(500, 번호 없이 예매를 만들지 않는다).
- `reservation.application.ReservationNumbers`(스프링 빈): 뽑기는 `SecureRandom.nextInt(100_000_000)`, '이미 쓰임'은 `ReservationRepository.existsByReservationNumber`.
  결제(`PaymentService`)가 예매를 만들 때 같은 트랜잭션에서 부른다.
- 마지막 보장은 DB 유니크 제약(`uk_reservations_reservation_number`, 결정 0370)이다.

## 근거

- 같은 번호는 같은 한국 날짜의 예매끼리만 나올 수 있고, 하루 1억 개 중 하나라 겹치는 일은 드물다. 그래도 겹치면 결제가 500이 되므로 미리 확인해 다시 뽑는다.
  10번을 모두 겹치려면 그날 예매가 1억 개에 가까워야 한다.
- 확인과 저장 사이에 다른 결제가 같은 번호를 커밋하면(같은 날, 같은 순간, 1억 분의 1) 유니크 제약이 막아 그 결제가 500으로 끝난다. 결제 트랜잭션 전체가 되돌려져
  멱등 기록도 남지 않으므로(spec 6.7.1) 같은 키로 다시 보내면 처음처럼 처리된다. 이 경우를 위해 저장점(savepoint)이나 `ON CONFLICT`로 예매를 넣는 코드를 두지 않았다.
- `SecureRandom`: 예매번호는 티켓에 보이는 값이라 다음 번호를 짐작하기 어려운 편이 낫다. 예매 상세 API는 로그인한 주인에게만 주므로(404) 번호를 알아도 남의 예매를 보지는 못한다.
  스레드 사이에 안전하고 결제마다 한 번 부르므로 비용은 작다.
- 순수 함수와 빈을 나눈 것: 형식(한국 날짜 경계)과 '겹치면 다시'를 스프링 없이 단위 테스트로 본다(`ReservationNumberTest`). 빈은 출처 두 개를 넘길 뿐이다.

## 고려했지만 고르지 않은 것

- DB 시퀀스를 섞어(예: id를 바꾼 값) 겹치지 않게 만들기: 겹치지 않음은 보장되지만 '무작위 숫자'(spec 2.1)가 아니고 번호에서 예매 순서가 드러난다.
- `ThreadLocalRandom`: 짐작하기 쉬운 값이다. 성능 차이는 결제 한 번에 의미가 없다.
- 저장하다 유니크 위반이 나면 저장점으로 되돌려 다시 뽑기: JPA로 저장점을 다루는 코드가 늘고, 막으려는 경우가 1억 분의 1의 동시 충돌뿐이다.
- 확인 없이 유니크 제약에만 맡기기: 겹치면(드물지만) 결제가 500이 된다.

## 적용과 남은 점

- 코드: `ReservationNumber`, `ReservationNumbers`, `PaymentService.process`, `ReservationRepository.existsByReservationNumber`.
  테스트: `ReservationNumberTest`(형식·15:00Z 경계·해 바뀜·0 채움·다시 뽑기·10번 한도), `ReservationDetailApiTest`(결제로 만든 예매의 번호가 한국 날짜로 시작하고 서로 다름).
- 기존 예매는 V10이 같은 방법(무작위로 뽑고 겹치면 다시)을 SQL의 `random()`으로 채운다(결정 0370). 새 예매와 기존 예매의 번호 모양은 같다.
- 예매번호는 예매 상세(`ReservationDetail`)에만 나간다. 결제 응답과 내 예매(`Reservation`)에는 넣지 않는다(결정 0360 3번).
