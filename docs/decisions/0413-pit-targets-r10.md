# 0413. 뮤테이션 측정 대상(개정): R1~R10을 판정하거나 규칙의 오류 코드를 내는 24개 클래스. R10의 ReservationGiftService와 함께 쓰는 Nickname·OwnedSeats를 더하고 기준 93%는 그대로

- 상태: 대체됨(→0453)
- 날짜: 2026-11-30
- 결정한 사람: 에이전트(Issue #112 '에이전트가 정하는 것': R10을 판정하거나 R10의 오류 코드를 내는 클래스를 뮤테이션 측정 대상에 넣을지. 규칙 코드이므로 넣는 것을 기본으로 한다)
- 관련: Issue [#112](https://github.com/Rasit-NP/curtain-call/issues/112), 결정 [0200](0200-pit-setup.md), [0201](0201-pit-target-classes.md), [0203](0203-pit-threshold.md),
  [0204](0204-pit-survivor-classification.md), [0374](0374-pit-targets-r9.md)(대체), [0411](0411-r10-gift-impl.md), `docs/mutation-testing.md` 'R10 대상 추가'

## 결정

- 측정 대상 기준은 0201·0236·0274·0374와 같다: '이 클래스의 코드가 규칙(이제 R1~R10)의 허용·거부를 정하거나, 규칙의 오류 코드를 낸다'.
- 0374의 21개 클래스에 셋을 더해 24개다(`backend/build.gradle`의 `pitest.targetClasses`).

| 규칙 | 클래스 | 하는 일 |
|---|---|---|
| R10 | `reservation.application.ReservationGiftService` | 400 → 이미 선물함 → 404 → 409 `PERFORMANCE_STARTED` → 409 `REGIFT_NOT_ALLOWED` → 404 `RECIPIENT_NOT_FOUND` → 400 `GIFT_TO_SELF` → 409 `HOLD_LIMIT_EXCEEDED`의 순서, 잠금(받는 사람이 나면 잠그지 않음), 승인 뒤의 전이 |
| R2·R10 | `hold.application.OwnedSeats` | 보유 좌석 수 읽기. `HoldService`(대상)에 있던 코드를 옮겼고 받는 사람 4석도 맡는다 |
| R8·R10 | `auth.domain.Nickname` | 닉네임 규칙과 NFC. `NewAccount`(대상)에 있던 코드를 옮겼고 받는 사람 닉네임도 맡는다 |

- 이미 대상인 클래스가 R10을 함께 맡게 됐다: `Reservation`(선물 전이와 그 불변식), `ReservationCancelService`(환불을 결제의 사용자로), `HoldService`(보유 좌석 수를 `OwnedSeats`로).
- 뺀 것(0201과 같은 이유): `ReservationController`·`GiftRequest`·`MyReservationResponse`·`ReservationDetailResponse`(컨트롤러·DTO), `ReservationQueryService`·`MyReservation`(조회, `giftedBy`를 채울 뿐 판정하지 않는다),
  `UserRepository`(인터페이스, 같은 닉네임 판정은 JPQL), `StrictStringDeserializer`(본문 형식 검사. 규칙의 허용·거부가 아니라 400 `INVALID_INPUT`이다, 결정 0412).
- 기준(`mutationThreshold`)은 93%로 둔다(결정 0203).

## 근거

- `ReservationGiftService`는 R10의 오류 코드 셋을 내고 오류 순서를 정한다. 0374가 `ReservationCancelService`를 더한 이유와 같다.
- `OwnedSeats`와 `Nickname`은 대상 클래스에 있던 코드를 옮긴 것이다. 대상에서 빼면 옮긴 만큼 R2·R8의 측정이 줄어든다.
- 측정 결과는 아래 '적용과 남은 점'과 `docs/mutation-testing.md` 'R10 대상 추가'에 있다.

## 고려했지만 고르지 않은 것

- `ReservationQueryService`도 넣기: 0374와 같은 이유(조회 코드가 점수에 섞인다). `giftedBy`는 통합 테스트(내 예매·예매 상세)와 되돌림 확인으로 본다.
- `StrictStringDeserializer`도 넣기: 본문 형식 검사라 0201의 기준 밖이다. 400 본문 표의 통합 테스트가 본다.

## 적용과 남은 점

- 코드: `backend/build.gradle`(`targetClasses`에 세 줄), `backend/CLAUDE.md`(24개 클래스). 결과: `docs/mutation-testing.md` 'R10 대상 추가'.
- 측정(2026-11-30, 로컬 `./scripts/verify.sh mutation`): 344개 중 327개 감지 95.1%(기준 93% 통과). 새 대상 세 클래스의 변이 38개가 모두 죽었다. 새로 남은 변이는 없다.
- 첫 측정(94.2%)에서 남은 3개를 고친 뒤 다시 쟀다.
  - `ReservationGiftService`의 '받는 사람이 나면 잠그지 않는다' 조건 2개: 결과가 같아 살아남은 것이라 래치 테스트(`ReservationGiftConcurrencyTest`의 나에게 선물)를 더해 죽였다.
  - `NewAccount.parse`의 `nickname == null`: 닉네임 규칙을 옮기며 중복이 된 검사라 지웠다(동등 변이였다).
