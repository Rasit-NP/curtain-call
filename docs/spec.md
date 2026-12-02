# 커튼콜 명세

커튼콜의 도메인 모델, API, 화면 동작을 정한다. 규칙(R1~R11)과 오류 코드 표의 원본은 루트 `CLAUDE.md`이고,
이 문서는 그것을 구현할 수 있는 수준으로 구체화한다. 이 문서와 `CLAUDE.md`가 어긋나거나 이 문서에 없는 규칙이
필요하면 구현하지 말고 사람에게 넘긴다.

- 규칙별 테스트 계획: [`test-matrix.md`](test-matrix.md)
- 정한 경위: [9. 결정 기록](#9-결정-기록)

## 1. 예매 흐름

CGV 예매 방식을 따른다.

1. 공연 목록에서 공연을 고른다.
2. 좌석 화면에서 좌석을 1~4석 고른다. 고르는 동안에는 서버에 아무것도 잡지 않는다.
   좌석 화면은 다른 사용자의 선점·해제·결제·취소와 선점 만료로 바뀐 좌석을 좌석 알림으로 바로 보여 준다(R11, 6.16, 7.2).
3. '좌석 선택 완료'를 누르면 고른 좌석을 한 번에 선점한다. 선점 1건은 좌석 묶음이고, 전부 잡히거나 하나도 잡히지 않는다.
4. 결제 화면에서 선점 후 5분 안에 결제한다. 결제는 토스페이먼츠 테스트 모드다(실제 돈은 나가지 않는다, [결정 0570](decisions/0570-toss-payment-adopted.md)).
   1. '결제하기'를 누르면 서버가 선점을 확인하고 주문 번호와 금액을 저장한다(결제 준비, 6.7).
   2. 토스 결제창이 열리고, 사용자가 카드(간편결제 포함)로 인증한다. 개발자 컴퓨터와 자동 검증에서는 토스 대신 가짜 결제창이 뜬다(6.7.2, 7.3).
   3. 결제창이 같은 결제 화면으로 돌려보내면 화면이 곧바로 서버에 승인을 요청한다. 서버가 선점·공연 시작·금액을 확인한 뒤 토스 승인 API를 부르고, 승인되면 예매가 생긴다(결제 승인, 6.7).
   서버가 승인을 부르기 전에는 돈이 나가지 않는다. 결제창에 있는 동안에도 선점은 그대로 5분 뒤 만료되고 보유 좌석 수에 든다(R2, R3).
5. 결제가 승인되기 전에 앱 안의 다른 화면으로 가면 선점을 해제한다(결제가 거절된 뒤에 가도 같다). 창을 닫거나 새로고침하면 해제하지 않고, 5분이 지나면 만료된다.
   토스 결제창으로 가는 것은 앱 안의 이동이 아니라 해제하지 않는다. 결제창이 뜬 탭을 닫으면 창을 닫은 것과 같다.
6. 예매는 내 예매 → 예매 상세에서 공연 시작 20분 전까지 전체를 취소할 수 있고, 결제 금액 전액을 환불한다(토스 결제 취소, R9, 6.13, 7.12).
7. 예매는 공연 시작 전까지 내 예매 → 예매 상세에서 다른 회원에게 닉네임으로 선물할 수 있다. 예매 전체가 받는 사람의 것이 되고, 취소하면 결제한 사람에게 환불한다(R10, 6.15, 7.12).

## 2. 도메인 모델

### 2.1 엔티티

| 엔티티 | 주요 속성 | 설명 |
|---|---|---|
| 사용자(User) | `id`, `username`, `passwordHash`, `nickname` | 회원가입(6.11)이나 시드(2.5)로 만든다. `username`은 고유하다. `nickname`은 로그인한 뒤 화면 헤더에 "OO님"으로 보이는 이름이고, NFC로 바꾼 값을 입력한 대소문자 그대로 둔다. 같은 닉네임 판정은 2.2를 따르고 그 기준으로 고유하다(R8). 바꾸는 기능은 없다(8장). 아이디·비밀번호·닉네임 규칙은 6.11이다([결정 0270](decisions/0270-signup-nickname-poster-adopted.md)). |
| 공연장(Venue) | `id`, `name`, 좌석 배치 | `name`은 고유하고 공연 응답의 `venue`로 나간다. 좌석 배치는 공연장마다 다르고, 통로와 빈자리까지 표현한다. |
| 공연장 좌석 배치(VenueSeat) | `id`, `venueId`, `row`, `number`, `gridRow`, `gridColumn` | 공연장 배치의 좌석 하나다. 같은 공연장에서 (`row`, `number`)는 고유하고 (`gridRow`, `gridColumn`)은 겹치지 않는다. |
| 작품(Work) | `id`, `title`, `posterUrl` | 공연(회차)이 가리키는 작품이다. 작품 정보는 제목과 포스터뿐이고, 장소와 가격은 회차에 있다([결정 0330](decisions/0330-works-adopted.md)). `title`은 고유하다. `posterUrl`은 작품 포스터의 같은 출처 경로이거나 없음이다(5장, [결정 0270](decisions/0270-signup-nickname-poster-adopted.md)). 작품을 만들거나 바꾸는 API는 없다(8장). 공연 주기 생성과 시드가 만든다(2.5). |
| 공연(Performance) | `id`, `workId`, `venueId`, `startsAt`, `price` | 날짜와 시간이 정해진 한 회차다. 작품 하나를 가리키고, 응답의 `title`·`posterUrl`은 그 작품의 것이다. 한 공연장에서 열린다. `price`는 1석 가격(원)이고 전석이 같다. 같은 공연장에 같은 `startsAt`의 공연은 하나뿐이다(유니크 제약, 2.5의 공연 주기 생성). |
| 좌석(Seat) | `id`, `performanceId`, `row`, `number`, `gridRow`, `gridColumn`, `status`, `holdId` | 공연마다 있고, 공연을 만들 때 그 공연장 배치를 복사한다. 그래서 같은 공연장의 공연은 같은 배치다. (`performanceId`, `row`, `number`)는 고유하고 (`performanceId`, `gridRow`, `gridColumn`)은 겹치지 않는다. 표시 이름은 `{row}{number}`(예: `A3`)다([결정 0080](decisions/0080-frontend-seat-selection-human.md)). 좌석 위치는 아래 '좌석 위치'를 따른다. `status`는 `AVAILABLE`, `HELD`, `SOLD`. `holdId`는 지금 이 좌석을 잡은 선점이고 `HELD`일 때만 있다. 만료된 선점의 좌석을 새 선점이 덮어쓰면 한 좌석이 두 선점의 좌석 목록에 들어 있게 되므로, 좌석을 잡은 선점은 이 값으로 판단한다. |
| 선점(Hold) | `id`, `userId`, `performanceId`, 좌석 1~4개, `createdAt`, `expiresAt`, `status` | 한 공연의 좌석 묶음을 결제 전에 잡아 둔다. `expiresAt`은 `createdAt` + 5분(R3)이고 늘리지 않는다. `status`는 `ACTIVE`, `RELEASED`, `PAID`. |
| 예매(Reservation) | `id`, `reservationNumber`, `userId`, `performanceId`, 좌석, `amount`, `reservedAt`, `status`, `canceledAt`, `giftedByUserId`, `giftedAt` | 결제가 승인된 선점으로 만든다. `userId`는 지금 이 예매를 가진 사용자다. 처음에는 결제한 사용자이고, 선물하면(R10, 6.15) 받는 사람으로 바뀌며 `giftedByUserId`(보낸 사람)와 `giftedAt`(선물한 시각)이 생긴다. 선물받은 예매는 다시 선물할 수 없으므로 `giftedByUserId`는 늘 결제한 사용자다([결정 0402](decisions/0402-gift-internal-and-api-details.md)). `reservationNumber`(예매번호)는 아래 '예매번호'를 따른다. `status`는 `CONFIRMED`, `CANCELED`이고, 취소하면(R9, 6.13) `CANCELED`가 되고 `canceledAt`이 생긴다. 취소는 예매 전체만 한다(부분 취소 없음). 취소한 예매는 지우지 않지만 API로는 나오지 않는다(6.8, 6.14). 좌석 하나는 취소되지 않은 예매 하나에만 들어간다(같은 좌석을 두 번 파는 것을 DB가 막는다. 취소한 예매의 좌석은 다시 팔 수 있다, [결정 0370](decisions/0370-cancel-schema-migration.md)). |
| 결제(Payment) | `id`, `userId`, `holdId`, `orderId`, `amount`, `status`, `paymentKey`, `approvedAt`, `reservationId`, 저장한 승인 응답, `createdAt` | 주문이다. 결제 준비(6.7)마다 하나 생긴다. `orderId`(주문 번호)는 서버가 만든 UUID이고 모든 결제에서 고유하며, 토스에 보내는 주문 번호이자 멱등 키다(R5, 6.7.1). `amount`는 결제 준비 때의 결제 금액(2.2)이다. `userId`는 결제한 사용자이고, 예매를 선물해도 바뀌지 않는다(취소하면 이 결제로 환불한다, R10). `status`는 `READY`(준비함, 승인 전), `SUCCEEDED`(승인), `FAILED`(토스가 승인 거절), `CLOSED`(승인 없이 닫힘, 6.7.4), `REFUNDED`(예매 취소로 환불). 승인되면 `paymentKey`(토스 결제 키)·`approvedAt`·`reservationId`가 있다. 예매를 취소해 환불이 승인되면 그 예매의 결제가 `SUCCEEDED` → `REFUNDED`가 된다(2.3). 같은 주문 번호로 다시 승인을 요청하면 돌려줄 응답(상태 코드와 본문)을 이 행에 저장한다(6.7.1, [결정 0572](decisions/0572-toss-confirm-flow-and-records.md)). 토스로 바꾸기 전에 모의 결제로 만든 결제(예전 결제)는 `orderId`·`paymentKey`가 없다. 토스가 이 결제의 취소를 거절한 횟수도 남긴다(다음 취소의 토스 멱등 키를 바꾼다, 6.7.3, [결정 0582](decisions/0582-toss-cancel-key-after-decline.md)). 열과 제약은 [결정 0580](decisions/0580-toss-payment-schema.md)이다. |
| 멱등 기록(IdempotencyRecord) | `userId`, `idempotencyKey`, `holdId`, 저장한 응답, `createdAt` | 토스로 바꾸기 전의 결제 요청(`Idempotency-Key` 헤더)이 남긴 기록이다. 토스 결제에서는 더 쓰지 않고, 저장한 응답은 결제 행에 둔다([결정 0570](decisions/0570-toss-payment-adopted.md), [0572](decisions/0572-toss-confirm-flow-and-records.md)). 표는 지우지 않는다: 배포가 실패해 직전 판으로 되돌린 백엔드가 이 표를 쓴다([결정 0580](decisions/0580-toss-payment-schema.md)). |

**좌석 위치**: 좌석 배치는 격자다. `gridRow`·`gridColumn`은 1부터 세는 정수이고, 좌석이 격자의 몇 번째 줄·칸에 있는지를 나타낸다.
격자 1번째 줄이 무대 쪽이다. 좌석이 없는 칸이 통로와 빈자리다. `row`·`number`는 표시 이름이라 위치와 다를 수 있다(예: 통로 오른쪽 `A5`가 격자 6번째 칸).
격자 크기는 따로 두지 않고, 좌석 위치의 최댓값으로 정한다(`gridRow` 최댓값 = 줄 수, `gridColumn` 최댓값 = 칸 수). 방향과 크기는 [결정 0051](decisions/0051-seat-grid-orientation-and-size.md)이다.

**예매번호**: 서버가 예매를 만들 때 무작위로 만들고, 모든 예매(취소한 예매 포함)에서 고유하다. 형식은 `YYYY-MMDD-NNNN-NNNN`이다.
앞 8자리는 예매한 날짜(`reservedAt`의 한국 날짜), 뒤 8자리는 무작위 숫자다(예: `2026-1201-4839-2071`). 무작위 숫자를 뽑아 이미 쓰인 번호면 다시 뽑는다([결정 0371](decisions/0371-reservation-number-generation.md)).
예매번호가 생기기 전에 만든 예매(배포 서버 포함)에도 새 마이그레이션이 같은 형식으로 채운다([결정 0360](decisions/0360-reservation-cancel-adopted.md)).

### 2.2 판정 규칙

- **유효한 선점**: `status`가 `ACTIVE`이고 현재 시각 < `expiresAt`.
- **만료된 선점**: `status`가 `ACTIVE`이고 현재 시각 ≥ `expiresAt`(R3). 만료는 저장하지 않는다.
  선점·조회·결제·해제 때 현재 시각과 비교해 판정하고, 선점 만료로 상태를 바꾸는 스케줄러는 두지 않는다.
  좌석 알림(R11)을 위해 만료 시각에 좌석을 다시 판정해 알리는 예약은 두지만, 이 예약은 저장 상태를 바꾸지 않는다(아래 '좌석 알림의 상태', 6.16).
  2.5의 공연 주기 생성은 공연 데이터를 채우는 일이라 만료 판정과 관계없다([결정 0230](decisions/0230-r7-and-performance-generation-adopted.md)).
- **좌석의 API 상태**: 저장 상태가 `HELD`라도 그 좌석을 잡은 선점(좌석의 `holdId`)이 만료됐으면 `AVAILABLE`로 본다.
  새 선점은 이런 좌석을 덮어쓸 수 있다.

  | 저장 상태 | 좌석을 잡은 선점(`holdId`) | API 상태 |
  |---|---|---|
  | `AVAILABLE` | 없음 | `AVAILABLE` |
  | `HELD` | 유효 | `HELD` |
  | `HELD` | 만료 | `AVAILABLE` |
  | `SOLD` | 결제됨 | `SOLD` |

- **좌석 알림의 상태(R11)**: 좌석 알림(6.16)이 보내는 좌석 상태는 위 좌석의 API 상태다(6.3과 같은 판정). 저장 상태가 아니라 API 상태가 바뀌었는지로 알린다.
  예를 들어 만료된 선점의 좌석을 새 선점이 덮어쓰면 저장 상태는 `HELD` 그대로지만 API 상태가 `AVAILABLE` → `HELD`로 바뀌므로 알린다.
  만료는 저장하지 않으므로 서버가 그 좌석을 잡은 선점의 `expiresAt`에 좌석을 다시 판정해 알리고, 공연 시작(R7)도 `startsAt`에 판정해 알린다.
  두 예약은 판정해 알리기만 하고 저장 상태를 바꾸지 않는다([결정 0440](decisions/0440-realtime-seats-adopted.md), [0441](decisions/0441-seat-event-server.md)).
- **보유 좌석 수(R2)**: 같은 사용자·같은 공연에서 유효한 선점의 좌석 수 + 취소하지 않은 예매(`CONFIRMED`)의 좌석 수.
  R2의 "만료되지 않은 선점"은 유효한 선점을 뜻한다. 만료·해제된 선점은 세지 않고, 결제된 선점의 좌석은 예매로 한 번만 센다.
  취소한 예매(R9)의 좌석은 세지 않는다. 결제된 선점은 예매를 취소해도 `PAID` 그대로이므로(2.3) 선점으로도 세지 않는다.
  예매는 지금 가진 사용자(`userId`, 2.1)의 것으로 센다. 선물받은 예매의 좌석은 받는 사람의 보유 좌석 수에 들고, 선물한 예매의 좌석은 보낸 사람의 수에서 빠진다(R10).
  선물은 받는 사람의 보유 좌석 수 + 그 예매의 좌석 수가 4를 넘으면 거절한다(6.15). 선물한 예매의 선점은 보낸 사람의 `PAID` 선점이라 누구의 수에도 선점으로 세지 않는다.
- **결제 금액**: 공연 `price` × 선점 좌석 수. 결제 준비(6.7) 때 결제 행의 `amount`에 저장하고, 결제 승인은 요청의 `amount`(토스가 돌려준 금액)가 이 값과 같을 때만 토스 승인을 부른다.
- **예전 결제**: `orderId`·`paymentKey`가 없는 결제(토스로 바꾸기 전에 모의 결제로 만든 결제). 그 예매를 취소하면 토스를 부르지 않고 곧바로 환불 승인으로 본다(6.13, [결정 0570](decisions/0570-toss-payment-adopted.md)의 4번).
- **시작한 공연(R7)**: 현재 시각 ≥ 공연 `startsAt`. 시작 시각과 같으면 시작한 공연이다.
  시작한 공연은 공연 목록(6.2)에 나오지 않고, 공연 상세와 좌석(6.3)·선점(6.4)·결제(6.7)는 `409 PERFORMANCE_STARTED`다.
  내 선점 조회(6.5)·해제(6.6)와 내 예매(6.8)는 그대로이고, 응답에 공연 정보를 그대로 담는다([결정 0230](decisions/0230-r7-and-performance-generation-adopted.md)).
  - 공연 단위 조건이라 좌석·선점 조건보다 먼저 본다: 오류 표에서 `404 NOT_FOUND` 다음, 다른 `409` 앞이다([결정 0231](decisions/0231-r7-error-order.md)).
    예를 들어 19:00 공연을 18:56에 선점하고(만료 19:01) 19:02에 결제하면 `HOLD_EXPIRED`가 아니라 `PERFORMANCE_STARTED`다.
  - 시작한 공연의 선점도 해제할 수 있다([결정 0232](decisions/0232-r7-release-unchanged.md)). 해제는 예매를 만들지 않는다.
  - 내 예매 상세(6.14)도 그대로다. 시작한 공연의 예매 취소(6.13, R9)와 예매 선물(6.15, R10)은 `409 PERFORMANCE_STARTED`로 거절한다.
  - 좌석 알림(6.16, R11)은 시작한 공연이면 연결을 `409 PERFORMANCE_STARTED`로 거절하고, 연결 중에 `startsAt`이 되면 `started`를 보내고 연결을 닫는다.
- **취소 마감(R9)**: 현재 시각 ≥ 공연 `startsAt` − 20분이면 앱(API)으로 예매를 취소할 수 없다. 20분 전과 같은 시각부터 거절한다(R3·R7처럼 '같거나 이후').
  그중 현재 시각 < `startsAt`이면 `409 CANCEL_DEADLINE_PASSED`(현장에서만 취소할 수 있음), 현재 시각 ≥ `startsAt`이면 `409 PERFORMANCE_STARTED`(R7)다.
  예: 19:00 공연은 18:39:59까지 취소할 수 있고, 18:40:00부터 18:59:59까지는 `CANCEL_DEADLINE_PASSED`, 19:00부터는 `PERFORMANCE_STARTED`다.
- **취소 가능 여부(`ReservationDetail.cancellation`, 5장)**: 위 취소 마감을 응답을 만들 때의 서버 시각으로 판정한 값이다.

  | 현재 시각 | `cancellation` | 뜻 |
  |---|---|---|
  | < `startsAt` − 20분 | `AVAILABLE` | 앱에서 취소할 수 있다 |
  | ≥ `startsAt` − 20분, < `startsAt` | `ON_SITE` | 현장에서만 취소할 수 있다(API는 `409 CANCEL_DEADLINE_PASSED`) |
  | ≥ `startsAt` | `CLOSED` | 시작한 공연이라 취소할 수 없다(API는 `409 PERFORMANCE_STARTED`) |

  화면이 기기 시계로 마감을 판단하지 않게 하려는 것이다(7.3의 만료와 같은 원칙).
- **취소한 예매**: `status`가 `CANCELED`인 예매. 내 예매(6.8)·예매 상세(6.14)에 나오지 않고, 보유 좌석 수에 들지 않으며, 그 좌석은 다시 선점·판매할 수 있다.
- **선물받은 예매(R10)**: `giftedByUserId`가 있는 예매. 받는 사람의 내 예매(6.8)·예매 상세(6.14)에 `giftedBy`(보낸 사람의 닉네임, 5장)와 함께 나오고, 다시 선물할 수 없다(`409 REGIFT_NOT_ALLOWED`).
  취소는 R9대로 받는 사람이 하고(마감도 같다), 환불은 결제한 사용자(보낸 사람)의 결제로 한다(6.7.3).
- **선물할 수 있는 예매(R10)**: 내 예매(취소하지 않음) 중 선물받은 예매가 아니고 현재 시각 < `startsAt`인 예매. 취소 마감(시작 20분 전)이 지나도 시작 전이면 선물할 수 있다.
  화면은 `giftedBy`가 `null`이고 `cancellation`이 `CLOSED`가 아니면 선물할 수 있다고 본다. 이것을 따로 담는 응답 항목은 없다(5장, 7.12).
  받는 사람의 조건(있음, 내가 아님, 4석)은 선물 요청에서 서버가 본다(6.15).
- **선물한 예매(R10)**: 보낸 사람에게는 다른 사용자의 예매다. 보낸 사람의 내 예매(6.8)에서 빠지고, 예매 상세·취소·선물은 `404 NOT_FOUND`다.
  같은 받는 사람으로 다시 선물하는 것만 `204`다(6.15, 응답을 받지 못했을 때 다시 보내도 안전하게).
- **같은 닉네임(R8)**: 두 닉네임을 표준 형태(NFC)로 바꾼 뒤 대소문자를 무시해 같으면 같은 닉네임이다(예: `Kim`이 있으면 `kim`·`KIM`도 같다).
  화면에 보이는 글자는 NFC로 바꿔도 같다. 저장과 표시는 NFC로 바꾼 값을 입력한 대소문자 그대로 한다.
- 현재 시각은 주입한 `Clock`으로만 얻는다.

### 2.3 상태 전이

| 일 | 선점 | 좌석 | 그 밖 |
|---|---|---|---|
| 선점 성공 | `ACTIVE`로 생성 | 묶음의 좌석 모두 `HELD`, `holdId`는 새 선점 | |
| 결제 준비 | 그대로 | 그대로 | 결제 `READY`로 생성(주문 번호, 금액). 한 선점에 여러 번 준비할 수 있고, 승인되는 것은 하나뿐이다(2.4) |
| 결제 승인 | `ACTIVE` → `PAID` | `HELD` → `SOLD` | 예매 생성(`CONFIRMED`, 예매번호), 결제 `READY` → `SUCCEEDED`(`paymentKey`, `approvedAt`), 결제 행에 `201` 응답 저장 |
| 결제 거절(토스 거절) | `ACTIVE` 그대로(만료 시각도 그대로) | 그대로 | 결제 `READY` → `FAILED`, 결제 행에 `402` 응답 저장 |
| 결제 거부(404, 409) | 그대로 | 그대로 | 결제 `READY` 그대로, 결제 행에 응답 저장. 토스 승인을 부르지 않는다 |
| 결과를 모르는 승인(502), 예상하지 못한 오류(500), 금액 불일치(400) | 그대로 | 그대로 | 아무것도 저장하지 않는다(되돌린다). 결제 `READY` 그대로 |
| 주문 정리(6.7.4) | 그대로 | 그대로 | `READY`인 결제를 `CLOSED`로. 토스에서 승인돼 있었으면 토스 결제를 전액 취소한다 |
| 해제 | `ACTIVE` → `RELEASED` | `holdId`가 이 선점인 좌석만 `AVAILABLE`(`holdId`를 비움) | |
| 만료 | 저장 상태는 `ACTIVE` 그대로 | 저장 상태는 `HELD` 그대로, API 상태는 `AVAILABLE` | 새 선점이 좌석의 `holdId`를 덮어쓸 수 있다. 좌석 알림이 만료 시각에 `AVAILABLE`을 알린다(R11, 저장 상태는 그대로) |
| 취소 승인(R9) | `PAID` 그대로 | 예매의 좌석 모두 `SOLD` → `AVAILABLE`(`holdId`는 비어 있다) | 예매 `CONFIRMED` → `CANCELED`(`canceledAt`은 취소한 시각), 결제 `SUCCEEDED` → `REFUNDED`(토스 결제는 전액 취소됨, 예전 결제는 토스 없이) |
| 환불 거절(R9) | 그대로 | 그대로 | 예매 `CONFIRMED`, 결제 `SUCCEEDED` 그대로. 토스가 거절했으면 결제의 거절 횟수만 하나 올린다(다음 취소는 새 토스 멱등 키, 6.7.3) |
| 결과를 모르는 환불(502) | 그대로 | 그대로 | 환불 거절과 같다(되돌린다). 같은 예매를 다시 취소하면 같은 토스 취소로 맞춰진다(6.13) |
| 이미 취소한 예매의 취소 | 그대로 | 그대로 | 아무것도 바꾸지 않고 토스 결제 취소를 부르지 않는다(`204`) |
| 취소 거부(404, 409) | 그대로 | 그대로 | 토스 결제 취소를 부르지 않는다 |
| 선물(R10) | 그대로(`PAID`) | 그대로(`SOLD`) | 예매의 `userId`가 받는 사람으로 바뀌고 `giftedByUserId`(보낸 사람)·`giftedAt`(선물한 시각, 잠근 뒤 읽은 현재 시각)이 생긴다. 예매의 상태·좌석·금액·예매번호·`reservedAt`, 결제(저장한 승인 응답 포함)는 그대로다 |
| 이미 같은 받는 사람에게 선물한 예매의 선물 | 그대로 | 그대로 | 아무것도 바꾸지 않는다(`204`) |
| 선물 거부(400, 404, 409) | 그대로 | 그대로 | 아무것도 바꾸지 않는다 |

- 예매의 좌석은 예매가 `CONFIRMED`인 동안 늘 `SOLD`다. `SOLD` 좌석을 바꾸는 일은 취소 승인뿐이다.
- 선점은 예매를 취소해도 `PAID` 그대로다. 그래서 그 선점으로 다시 결제를 준비하거나 다른 주문으로 승인하면 지금처럼 `404 NOT_FOUND`이고(6.7, 이미 결제된 선점), 선점 조회·해제도 `404`다(6.5, 6.6).
- 선물은 예매의 주인만 바꾼다. 좌석은 `SOLD` 그대로라 다른 사용자가 선점할 수 없고, 선점·결제는 결제한 사용자(보낸 사람)의 것으로 남는다.
  그래서 보낸 사람이 같은 주문 번호로 다시 승인을 요청하면 저장한 `201`을 그대로 받고(6.7.1), 그 선점의 조회·해제·결제는 지금처럼 `404`다.
- 선물받은 예매의 취소 승인도 위 '취소 승인'과 같다. `REFUNDED`가 되는 결제는 그 예매의 결제(결제한 사용자의 것)다.
- 좌석의 API 상태(2.2)를 바꾸는 일(선점 성공, 결제 승인, 해제, 취소 승인, 만료)은 그 공연의 좌석 알림(6.16, R11)으로 알린다. 만료를 뺀 넷은 커밋된 뒤에만 알린다(2.4).
  결제 준비, 결제 거절·거부, 결과를 모르는 승인·환불, 주문 정리, 환불 거절, 취소·선물 거부, 선물은 좌석이 그대로라 알리지 않는다. 토스로 바꿔도 알림은 그대로다.
- 내부 상태 이름(`CONFIRMED`, `CANCELED`, 결제의 `READY`·`SUCCEEDED`·`FAILED`·`CLOSED`·`REFUNDED`)은 응답에 나오지 않는다([결정 0362](decisions/0362-cancel-internal-states.md)).
  `giftedByUserId`·`giftedAt`도 응답에 나오지 않고, 응답은 보낸 사람의 닉네임(`giftedBy`, 5장)만 준다([결정 0402](decisions/0402-gift-internal-and-api-details.md)).

### 2.4 동시성

구현 방법은 `backend/CLAUDE.md`를 따른다(DB로 보장하고 JVM 안의 락은 쓰지 않는다). 이 명세가 요구하는 결과는 다음과 같다.

- R1: 같은 좌석이 들어간 선점 요청이 동시에 와도 그 좌석은 한 선점만 잡는다. 묶음은 전부 성공하거나 전부 실패하고,
  실패한 요청의 좌석은 하나도 잡히지 않는다. 같은 좌석들을 다른 순서로 담은 묶음끼리도 교착 상태(deadlock)가 나서
  500으로 끝나면 안 된다. 요청에 담긴 순서와 상관없이 좌석은 언제나 `id` 오름차순으로 잠근다.
- R2: 같은 사용자의 선점 요청이 동시에 와도 보유 좌석 수가 4를 넘지 않는다. 같은 사용자의 결제와 선점 요청이 동시에 와도
  (결제가 만료 시각을 넘겨 끝나도) 보유 좌석 수가 4를 넘지 않는다. 그래서 선점과 결제는 요청한 사용자의 행을 가장 먼저 잠가
  같은 사용자의 선점·결제 요청을 한 줄로 세운다. 선물은 받는 사람의 보유 좌석 수를 늘리므로 받는 사람의 행을 가장 먼저 잠가,
  받는 사람의 선점·결제와 같은 사람에게 오는 다른 선물과 한 줄로 선다(R10).
- R4: 결제 승인을 처리하는 동안 그 선점의 좌석을 다른 선점이 가져가지 못한다. 좌석을 잠근 뒤 현재 시각을 읽어 만료를 판정하고,
  판정을 통과했으면 토스 승인이 늦게 끝나도 결제를 마친다. 토스 승인은 잠금을 잡은 트랜잭션 안에서 부른다([결정 0572](decisions/0572-toss-confirm-flow-and-records.md)).
- R5: 같은 사용자의 같은 주문 번호 승인 요청은 결제(주문) 행에서 하나씩 처리한다. 나중 요청은 먼저 온 요청이 끝날 때까지 기다렸다가 6.7.1대로 응답을 받는다.
  그래서 같은 주문의 승인이 동시에 여러 번 와도 토스 승인은 한 번만 부르고 예매는 하나다.
- 토스 결제창에 있는 동안(결제 준비 뒤, 승인 전): 선점은 그대로 `ACTIVE`이고 보유 좌석 수에 들며(R2) `expiresAt`에 만료된다(R3). 서버는 결제창에 있는지 모른다.
  - 그동안 다른 탭이나 앱 안의 이동으로 선점을 해제하면, 돌아온 승인은 `404 NOT_FOUND`이고 토스 승인을 부르지 않는다(돈이 나가지 않는다).
  - 그동안 만료되면 돌아온 승인은 `409 HOLD_EXPIRED`이고 토스 승인을 부르지 않는다(R4). 만료된 좌석은 다른 사용자가 선점할 수 있다.
  - 한 선점을 두 탭에서 각각 결제 준비하고 둘 다 결제창에서 인증해도, 승인은 사용자 행과 선점 행에서 한 줄로 서므로 먼저 처리된 주문만 승인된다.
    나중 주문의 승인은 선점이 `PAID`라 `404 NOT_FOUND`이고 토스 승인을 부르지 않는다. 그 토스 인증은 승인되지 않아 만료된다.
  - 승인과 예매 취소는 겹치지 않는다. 예매는 승인이 커밋된 뒤에야 생기므로, 그 전의 취소는 예매가 없어 `404`다. 승인된 뒤 취소하고 같은 주문 번호로 다시 승인을 요청하면 저장한 `201`을 그대로 받는다(6.7.1).
- R8: 같은 아이디나 같은 닉네임(2.2)의 가입 요청이 동시에 와도 한 명만 가입된다. 나머지는 `409 USERNAME_TAKEN` 또는 `409 NICKNAME_TAKEN`이고 `500`이 나면 안 된다.
  중복은 미리 조회하지 않고 DB 유니크 제약(아이디, 대소문자를 무시한 닉네임)으로 판정한다. 조회한 뒤 넣으면 그 사이에 다른 요청이 같은 값을 넣을 수 있기 때문이다.
  같은 값을 넣은 다른 요청이 아직 끝나지 않았으면 그 요청이 끝날 때까지 기다렸다가, 그쪽이 가입됐으면 409, 실패했으면 이 요청이 가입된다([결정 0271](decisions/0271-signup-impl.md)).
  가입은 아래 잠금 순서(사용자 행 → 선점 행 → 예매 행 → 좌석)와 관계없다.
- R9: 예매 취소는 예매 행을 잠그고, 이어서 그 예매의 좌석을 `id` 오름차순으로 잠근 뒤 현재 시각을 읽어 마감을 판정한다(6.13).
  - 같은 예매에 취소 요청이 동시에 와도 예매 행에서 하나씩 처리한다. 먼저 처리된 요청이 취소를 승인했으면 나중 요청은 이미 취소한 예매로 보고 토스 결제 취소 없이 `204`다.
    그래서 동시에 몇 번을 보내도 환불은 한 번이고 모두 `204`를 받는다. 먼저 처리된 요청이 환불 거절(`402`), 결과 모름(`502`)이나 마감(`409`)으로 끝났으면 예매가 그대로이므로 나중 요청은 보통처럼 처리된다.
  - 취소와 다른 사용자의 선점이 같은 좌석에 겹치면: 취소가 커밋되기 전에는 그 좌석이 `SOLD`라 선점은 `409 SEAT_ALREADY_HELD`이고, 커밋된 뒤에는 선점할 수 있다.
    취소가 좌석을 잠근 동안(토스 결제 취소를 기다리는 동안 포함) 그 좌석을 담은 선점은 취소가 끝날 때까지 기다렸다가, 취소가 승인됐으면 선점되고 환불이 거절됐으면 `409 SEAT_ALREADY_HELD`다.
  - 취소로 풀린 좌석을 여러 사용자가 동시에 선점해도 R1대로 한 선점만 잡는다.
  - 토스 결제 취소가 늦게 끝날 때: 잠근 뒤 읽은 현재 시각으로 판정을 통과했으면, 환불이 마감 시각이나 공연 시작 시각을 넘겨 끝나도 취소를 마친다(R4의 결제와 같다). 토스 결제 취소는 잠금을 잡은 트랜잭션 안에서 부른다.
    그동안 같은 예매의 다른 취소 요청과 그 좌석을 담은 선점은 기다린다.
  - 취소는 보유 좌석 수(R2)를 줄이기만 하므로 사용자 행을 잠그지 않는다(해제와 같다). 같은 사용자의 선점이 취소가 커밋되기 전의 예매를 세어 `409 HOLD_LIMIT_EXCEEDED`가 되더라도,
    선점이 취소보다 먼저 처리된 것과 같은 결과다.
- R10: 예매 선물은 받는 사람의 사용자 행을 잠그고, 이어서 예매 행을 잠근 뒤 현재 시각을 읽어 판정한다(6.15).
  받는 사람은 잠그기 전에 닉네임으로 찾는다(닉네임은 바뀌지 않고 사용자는 지워지지 않는다, 8장). 받는 사람이 없거나 나면 사용자 행은 잠그지 않고 예매 행만 잠근다(6.15의 순서대로 오류로 끝난다).
  보낸 사람의 사용자 행, 선점 행, 좌석은 잠그지 않는다.
  - 같은 예매에 선물과 취소가 겹치면 예매 행에서 하나씩 처리한다. 선물이 먼저 커밋되면 보낸 사람의 취소는 잠근 뒤 다른 사용자의 예매를 읽어 `404`이고 토스 결제 취소를 부르지 않는다.
    취소가 먼저 승인되면 선물은 취소한 예매로 보아 `404`다. 먼저 처리된 쪽이 거절(`402`, `409` 등)이나 예상하지 못한 오류로 끝나 예매가 그대로면 나중 요청은 보통처럼 처리된다.
    그래서 한 예매에 선물과 취소가 둘 다 처리되는 일(받은 예매가 이미 환불되어 있거나, 취소한 예매가 옮겨지는 일)은 없다.
  - 같은 예매에 선물이 동시에 여러 번 와도 예매 행에서 하나씩 처리한다. 먼저 처리된 선물이 옮겼으면 나중 선물은 받는 사람이 같으면 `204`(이미 선물함), 다르면 `404`다. 예매는 한 번만 옮겨진다.
  - 선물과 받는 사람의 선점·결제, 같은 사람에게 오는 다른 선물은 받는 사람의 사용자 행에서 한 줄로 선다. 나중 요청은 앞 요청이 커밋한 보유 좌석 수를 세므로 받는 사람은 4석을 넘지 않는다.
    결제는 판정을 통과하면 만료 시각을 넘겨 커밋될 수 있어(R4), 줄을 세우지 않으면 선물이 만료로 보고 세지 않은 선점이 뒤에 예매로 바뀌어 4석을 넘을 수 있다
    (R2의 결제와 선점이 겹칠 때와 같은 이유, [결정 0100](decisions/0100-hold-concurrency-v2.md)).
  - 선물은 보낸 사람의 보유 좌석 수를 줄이기만 하므로 보낸 사람의 사용자 행을 잠그지 않는다(해제·취소와 같다).
    보낸 사람의 선점이 선물이 커밋되기 전의 예매를 세어 `409 HOLD_LIMIT_EXCEEDED`가 되더라도, 선점이 선물보다 먼저 처리된 것과 같은 결과다.
  - 선물은 좌석과 선점을 바꾸지 않으므로 잠그지 않는다. 그 좌석은 선물 전후 모두 `SOLD`라 다른 사용자의 선점은 `409 SEAT_ALREADY_HELD`이고, 해제와는 겹치는 잠금이 없다.
  - 선물받은 예매를 받는 사람이 취소하는 것은 R9의 취소와 같다(같은 잠금, 같은 동시성). 토스 결제 취소는 그 예매의 결제(결제한 사람의 토스 결제)로 한다(6.7.3).
- R11: 좌석 알림(6.16)은 커밋된 변경만 알리고, 알림을 놓쳐도 다시 연결하면 화면이 서버와 같아진다. 서버 구조는 [결정 0441](decisions/0441-seat-event-server.md), 화면의 순서 처리는 [결정 0442](decisions/0442-seat-event-screen.md)다.
  - 커밋된 변경만: 좌석의 저장 상태나 `holdId`를 바꾸는 트랜잭션(선점, 결제 승인, 해제, 취소 승인)은 같은 트랜잭션 안에서 PostgreSQL `NOTIFY`를 보낸다
    (채널 `seat_changes`, 내용 `{"performanceId":1,"seatIds":[101,104]}`). PostgreSQL은 커밋된 트랜잭션의 `NOTIFY`만, 커밋한 뒤에 전한다.
    그래서 되돌려진 요청(R1·R2로 거절된 선점, 500으로 끝난 결제·취소 등)과 좌석을 바꾸지 않은 요청(결제 거절, 환불 거절, 선물)은 알리지 않는다.
  - 서버(백엔드마다)는 `LISTEN`으로 받은 공연·좌석을 모아 두었다가, 보낼 때(6.16 '보내는 때') 그 좌석의 API 상태를 DB에서 다시 읽어 마지막으로 알린 상태와 다른 좌석을 보낸다.
    `NOTIFY`에 상태를 담지 않고 다시 읽는 것은, 알림이 늦거나 여러 개가 겹쳐도 보내는 값이 늘 그 순간의 커밋된 상태이게 하려는 것이다.
    백엔드가 여럿이어도 각자 `LISTEN`하므로 같다.
  - 서버가 `LISTEN` 연결을 잃었다가 다시 붙으면 그동안의 `NOTIFY`를 받지 못했을 수 있으므로, 알림을 받는 공연의 모든 좌석을 바뀐 것으로 보고 다시 읽어 보낸다.
  - 처음 불러오기와 알림의 순서: 화면은 알림 연결이 열린 뒤 6.3을 불러오고, 그 응답이 올 때까지 받은 알림은 모아 두었다가 응답을 반영한 뒤 받은 순서대로 반영한다(7.2).
    알림과 6.3이 모두 좌석의 지금 상태(차이가 아님)를 담으므로, 6.3에 이미 든 변경을 한 번 더 반영해도 결과가 같다.
    서버는 연결한 지 15초가 지나지 않은 연결에는 바뀌었다가 돌아온 좌석도 보낸다. 그 연결의 6.3이 좌석이 바뀌어 있던 동안의 상태를 읽었을 수 있기 때문이다(6.16).
  - 다시 연결 뒤 맞추기: 알림에는 이어 받기가 없다. 화면은 연결이 열릴 때마다 6.3으로 좌석 전체를 다시 불러와 위 순서대로 맞춘다. 그래서 끊긴 동안 놓친 알림이 있어도 다시 연결하면 서버와 같아진다.
  - 알림은 잠금을 더하지 않는다. 아래 잠금 순서와 교착 상태가 생기지 않는 근거는 그대로다. 알림을 보내려고 좌석을 읽을 때는 잠그지 않고, 좌석 알림 연결은 열려 있는 동안 DB 연결을 잡지 않는다.
- 잠금 순서는 사용자 행 → 선점 행 → 예매 행 → 좌석(`id` 오름차순) 하나다. 요청마다 필요한 잠금만 이 순서로 건다.
  모든 요청이 같은 순서로 잠그므로 선점, 결제, 해제, 취소, 선물이 서로 교착 상태가 되지 않는다.
  사용자 행은 한 요청이 하나만 잠근다(선점·결제는 요청한 사용자, 선물은 받는 사람).

  | 요청 | 잠금 순서 |
  |---|---|
  | 선점(6.4) | 요청한 사용자 행 → 좌석 |
  | 결제 준비(6.7) | 잠그지 않는다. 선점·공연을 읽어 확인하고 결제 행을 넣을 뿐이고, 승인이 잠근 뒤 다시 확인한다. |
  | 결제 승인(6.7) | 요청한 사용자 행 → 같은 주문 번호의 결제 행(6.7.1) → 선점 행 → 좌석 |
  | 주문 정리(6.7.4) | 결제 행 하나. 다른 행은 잠그지 않는다. |
  | 해제(6.6) | 선점 행 → 좌석. 해제는 보유 좌석 수를 줄이기만 하므로 사용자 행은 잠그지 않는다. |
  | 취소(6.13) | 예매 행 → 좌석. 취소도 보유 좌석 수를 줄이기만 하므로 사용자 행을 잠그지 않고, 선점 행은 바꾸지 않으므로 잠그지 않는다. |
  | 선물(6.15) | 받는 사람의 사용자 행 → 예매 행. 보낸 사람의 사용자 행은 보유 좌석 수를 줄이기만 하므로 잠그지 않고, 선점 행과 좌석은 바꾸지 않으므로 잠그지 않는다. |

- 결제 승인과 해제는 선점 행을 잠그므로 같은 선점에 승인, 해제, 다른 주문의 승인이
  동시에 와도 하나씩 처리된다. 먼저 처리된 쪽이 결제 승인이나 해제였으면 나중 요청은 `404 NOT_FOUND`를 받는다.
  먼저 처리된 결제가 거절(`402`)이나 만료(`409`)로 끝났으면 선점이 그대로이므로 나중 요청은 보통처럼 처리된다.
- 잠금 순서와 교착 상태가 생기지 않는 근거는 [결정 0100](decisions/0100-hold-concurrency-v2.md)이고, 취소(예매 행의 자리)는 [결정 0361](decisions/0361-cancel-locking.md), 선물(받는 사람의 사용자 행)은 [결정 0401](decisions/0401-gift-locking.md)이다.

### 2.5 시드 데이터

`local`, `e2e` 프로필의 시드는 시드 파일(`db/seed`)과 아래 공연 주기 생성을 합친 것이다([결정 0235](decisions/0235-seed-with-performance-generation.md)).
E2E를 돌릴 수 있게 날짜와 상관없이 최소한 다음을 넣는다.

- 시작하지 않은 공연(R7) 2개 이상, 공연마다 빈 좌석 5석 이상(시나리오 3은 5번째 좌석이 필요하다).
  시드 파일의 공연은 일시가 고정이라 날짜가 지나면 시작한 공연이 되어 목록에서 빠지고, 공연 주기 생성이 만든 공연이 이 조건을 채운다.
- 배치가 서로 다른 공연장, 통로나 빈자리가 있는 배치
- 시연용 계정 1개(README에 안내)와 E2E용 계정 2개(시나리오 2의 '다른 사용자'). 모든 계정에 가입 규칙(6.11)에 맞는 닉네임이 있다([결정 0272](decisions/0272-seed-nicknames.md)).
- 모든 공연이 작품을 가리키고, 그 작품에 포스터 경로가 있다([결정 0273](decisions/0273-poster-url-storage.md), [0331](decisions/0331-works-schema-migration.md)). 작품별 공연 목록(6.12)에 작품이 2개 이상이다.

공연장, 배치, 공연, 일시, 가격 같은 시드 값은 샘플 데이터다. 코드와 테스트는 시드 값에 기대지 않는다(테스트는 데이터를 직접 만들고,
시드 테스트는 위 조건만 확인한다). E2E도 공연·좌석 ID나 제목을 가정하지 않고 공연 목록·상세 API로 찾는다(6.9).

**공연 주기 생성**: 배포 서버는 데이터를 초기화하지 않으므로([결정 0211](decisions/0211-prod-demo-data.md)) 서버가 앞으로의 공연을 만든다
([결정 0230](decisions/0230-r7-and-performance-generation-adopted.md), 구현은 [결정 0234](decisions/0234-performance-generation-impl.md)).

- test가 아닌 프로필(`local`, `e2e`, `prod`)에서 따로 설정하지 않아도 켜진다. 서버가 뜰 때(요청을 받기 전) 한 번, 그 뒤 매일 한국 시간 00:05에 돈다.
  통합 테스트(`test`)는 데이터를 직접 만들므로 끈다.
- DB에 있는 공연장마다 한국 시간으로 내일부터 7일 동안 하루 한 회차를 만든다. 오늘 공연은 만들지 않는다.
  작품은 공연장 id 순서대로 돌려 쓴다. 공연장이 작품 수만큼 있으면 공연장마다 다른 작품이다([결정 0333](decisions/0333-works-seed.md)).
  같은 공연장·시작 시각의 공연이 이미 있으면 건너뛰고 그 공연은 건드리지 않는다. 그래서 다시 돌려도 중복이 생기지 않는다.
- 공연 좌석은 그 공연장 배치를 복사하고 모두 `AVAILABLE`이다(2.1).
- 작품의 제목·포스터, 가격, 시각(평일 19:30, 주말 15:00)은 시드 값이다. 지난 공연은 지우지 않는다. R7로 목록에서 빠진다.
- 작품은 제목으로 찾고, 없으면 제목·포스터 경로로 만든다. 같은 제목의 작품이 이미 있으면 그 작품을 쓰고 건드리지 않는다([결정 0331](decisions/0331-works-schema-migration.md)).
- 작품과 포스터 경로: '작은 방의 햄릿' `/posters/small-room-hamlet.svg`, '다락방의 갈매기' `/posters/attic-seagull.svg`(두 경로는 사람이 정한 값, [결정 0270](decisions/0270-signup-nickname-poster-adopted.md)),
  '옥상의 세 자매' `/posters/rooftop-three-sisters.svg`, '지하실의 한여름 밤의 꿈' `/posters/basement-midsummer-dream.svg`([결정 0333](decisions/0333-works-seed.md)).
  파일은 프론트엔드의 `public/posters/`에 있고 웹 서버가 같은 출처로 준다.
- E2E 초기화(6.9)도 시드 파일을 다시 실행한 뒤 공연 주기 생성을 부른다.
- `prod`에는 시드 파일 대신 운영 시연 데이터(공연장·배치, 닉네임이 있는 시연 계정)를 넣는다. 운영의 공연과 작품은 공연 주기 생성만 만든다.
  배포 서버에 이미 있던 시연 계정과 공연은 닉네임·포스터 경로가 생길 때 마이그레이션이 같은 값으로 채운다([결정 0272](decisions/0272-seed-nicknames.md), [0273](decisions/0273-poster-url-storage.md)).
  작품이 생길 때도 마이그레이션(V9)이 이미 있는 공연을 같은 제목·포스터의 작품에 잇는다([결정 0331](decisions/0331-works-schema-migration.md)).
- 공연 등록(8장)과 다르다. 정해진 시연용 일정을 서버가 채울 뿐이고, 공연을 만들거나 바꾸는 API·화면·권한은 없다.

## 3. API 공통

- 경로는 `/api`로 시작하고 요청·응답 본문은 JSON(UTF-8)이다. 좌석 알림(6.16)만 성공 응답이 `text/event-stream`(SSE)이고, 이벤트의 `data`가 JSON이다.
- 시각은 ISO 8601 UTC 문자열(`Instant`, 예: `2026-12-20T10:00:00Z`)이다. 화면에는 한국 시간으로 보여 준다.
- 금액은 원 단위 정수, ID는 정수다.
- 로그인이 필요한 API는 `Authorization: Bearer <accessToken>` 헤더를 받는다.
- 공개 API에는 토큰을 붙이지 않는다. 공개 API라도 잘못되거나 만료된 토큰을 붙이면 401이 나기 때문이다(3.1).

### 3.1 오류 응답

`ProblemDetail`(RFC 9457) 형식에 `code`를 더한다.

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "이미 선점되거나 판매된 좌석입니다.",
  "instance": "/api/holds",
  "code": "SEAT_ALREADY_HELD"
}
```

- 클라이언트는 `code`만 보고 판단한다. `type`, `title`, `instance`는 있을 수 있지만 쓰지 않는다.
  `detail`은 사람이 읽는 설명이고 바뀔 수 있으므로, 화면 문구는 `code`로 고른다(7.6).
- 엔드포인트마다 오류 표에 적은 순서대로 검사해 처음 걸린 오류 하나만 돌려준다.
- 모든 엔드포인트에 공통으로 적용한다.
  - `400 INVALID_INPUT`: 본문이 올바른 JSON이 아님, 본문의 숫자 필드에 JSON 숫자가 아닌 값이나 정수 자리에 소수가 옴(예: `"1"`, `1.5`, `1e3`.
    잘라 받거나 바꿔 받지 않는다, [결정 0072](decisions/0072-json-numbers-strict.md)), 경로·쿼리 값의 형식이 틀림(예: 숫자 자리에 문자.
    정수 값은 ASCII 10진 정수 표기 `[+-]?[0-9]+`이고 long 범위 안일 때만 받는다. 공백·16진수(`0x2`, `#2`)·ASCII가 아닌 숫자(`２`)는
    형식 오류이고, `+2`·`02`는 2다, [결정 0090](decisions/0090-path-id-ascii-decimal.md)), 필드 검증 실패,
    지원하지 않는 메서드나 `Content-Type`. 마지막 두 경우는 Spring 기본값(405, 415) 대신 400으로 응답한다. 표에 있는 코드만 쓰기 위해서다.
  - `401 AUTH_REQUIRED`: 로그인이 필요한 API에 토큰이 없거나, 서명·형식이 잘못됐거나, 만료됨(R6).
    공개 API라도 잘못되거나 만료된 토큰을 붙이면 401이다(Spring Security 리소스 서버의 기본 동작).
  - `404 NOT_FOUND`: 없는 경로. 인증이 필요한 경로라면 토큰 검사(401)가 먼저다.
  - `500 INTERNAL_ERROR`: 그 밖의 예상하지 못한 오류. 본문에 스택 트레이스를 넣지 않는다.

### 3.2 액세스 토큰

- 로그인 응답의 `accessToken`은 HS256 JWT다. `sub`는 사용자 `id`(문자열), `exp`는 발급 시각 + 1시간이다. 갱신 토큰은 없다.
- 만료는 주입한 `Clock`으로 판정하고 허용 오차(clock skew)는 0으로 둔다. `exp`가 지난 토큰은 `401 AUTH_REQUIRED`다.
- `exp`와 같은 시각의 토큰은 유효하다(Spring Security `JwtTimestampValidator`의 동작). 같은 시각이면 만료로 보는 선점(R3)과 다르다.

### 3.3 401 처리(프론트엔드)

로그인 실패와 토큰 문제는 둘 다 401이므로 반드시 `code`로 구분한다.
"401이면 토큰을 지우고 로그인 화면으로 보낸다"는 `AUTH_REQUIRED`에만 적용한다.

| code | 처리 |
|---|---|
| `AUTH_REQUIRED` | 저장된 토큰을 지우고 로그인 화면으로 보낸다. 로그인하면 원래 화면으로 돌아간다. 요청한 화면에는 문구를 그리지 않고, 로그인 화면이 '로그인이 필요합니다.'를 보여 준다([결정 0132](decisions/0132-frontend-late-responses-and-auth-notice.md)). |
| `INVALID_CREDENTIALS` | 위 처리를 하지 않는다. 로그인 화면에 머물러 안내 문구만 보여 준다. |

## 4. 엔드포인트 목록

| 메서드 | 경로 | 인증 | 설명 |
|---|---|---|---|
| POST | `/api/auth/login` | 공개 | 로그인 |
| POST | `/api/auth/signup` | 공개 | 회원가입(6.11) |
| GET | `/api/performances` | 공개 | 공연 목록 |
| GET | `/api/performances/{performanceId}` | 공개 | 공연 상세와 좌석 |
| GET | `/api/performances/{performanceId}/seat-events` | 공개 | 좌석 알림(6.16, R11, SSE) |
| GET | `/api/works` | 공개 | 작품별 공연 목록(6.12) |
| POST | `/api/holds` | 필요 | 좌석 묶음 선점 |
| GET | `/api/holds/{holdId}` | 필요 | 내 선점 조회 |
| DELETE | `/api/holds/{holdId}` | 필요 | 내 선점 해제 |
| POST | `/api/payments` | 필요 | 결제 준비(6.7): 주문 번호와 금액 |
| POST | `/api/payments/confirm` | 필요 | 결제 승인(6.7): 토스 승인, 예매 확정 |
| GET | `/api/reservations` | 필요 | 내 예매 목록 |
| GET | `/api/reservations/{reservationId}` | 필요 | 내 예매 상세(6.14) |
| POST | `/api/reservations/{reservationId}/cancel` | 필요 | 예매 취소(6.13, R9) |
| POST | `/api/reservations/{reservationId}/gift` | 필요 | 예매 선물(6.15, R10) |
| POST | `/api/test-support/reset` | 공개(`e2e` 프로필에만 있음) | 데이터 초기화 |
| GET | `/actuator/health` | 공개 | 상태 확인 |

인증이 필요한 엔드포인트는 모두 토큰이 없거나 잘못되면 `401 AUTH_REQUIRED`다(R6). 6장 오류 표의 첫 줄이 이것이다.

## 5. 응답 객체

같은 이름의 객체는 모든 응답에서 모양이 같다.

```text
PerformanceSummary { id, title, venue, startsAt, price, posterUrl }
WorkSummary        { id, title, posterUrl, performances: WorkPerformance[] }
WorkPerformance    { id, startsAt, venue, price, remainingSeats, totalSeats }
Seat               { id, row, number, gridRow, gridColumn, status }   status: AVAILABLE | HELD | SOLD
SeatRef            { id, row, number }
Hold               { id, status, performance: PerformanceSummary, seats: SeatRef[], amount, expiresAt }
                                                 status: ACTIVE | EXPIRED
Reservation        { id, performance: PerformanceSummary, seats: SeatRef[], amount, reservedAt }
MyReservation      { id, performance: PerformanceSummary, seats: SeatRef[], amount, reservedAt, giftedBy }
ReservationDetail  { id, reservationNumber, performance: PerformanceSummary, seats: SeatRef[], amount, reservedAt,
                     cancellation, seatMap: SeatPlace[], giftedBy }
                                                 cancellation: AVAILABLE | ON_SITE | CLOSED
SeatPlace          { id, row, number, gridRow, gridColumn }
SeatStatus         { id, status }                status: AVAILABLE | HELD | SOLD
```

- `PerformanceSummary.posterUrl`은 작품 포스터의 같은 출처 경로(예: `/posters/small-room-hamlet.svg`)이거나 `null`이다. `null`이어도 항목은 빠지지 않고,
  화면은 기본 이미지를 보여 준다. 다른 출처의 주소는 오지 않는다([결정 0273](decisions/0273-poster-url-storage.md)).
- `PerformanceSummary`의 `title`·`posterUrl`은 그 공연이 가리키는 작품의 제목·포스터다. 같은 작품의 회차는 같은 값이다([결정 0330](decisions/0330-works-adopted.md)).
- `WorkSummary`는 작품 하나와 그 작품의 시작하지 않은 회차다. `title`·`posterUrl`은 `PerformanceSummary`와 같은 규칙이다.
  `WorkPerformance`는 그 회차의 `id`(좌석 선택 화면과 6.3의 `performanceId`), `startsAt`, `venue`(공연장 이름), `price`(1석 가격)다. 장소와 가격은 회차마다 다를 수 있다.
  `remainingSeats`는 그 회차의 남은 좌석 수, `totalSeats`는 전체 좌석 수다(0 이상의 정수, 6.12, [결정 0480](decisions/0480-remaining-seats-adopted.md)).
- 좌석 목록은 `row`, `number` 오름차순이다. `row`는 문자열 코드 포인트 순서, `number`는 숫자 순서다(`A2`가 `A10`보다 앞).
- `Seat.gridRow`·`gridColumn`은 2.1 '좌석 위치'의 격자 위치다. 화면은 이 값을 CSS Grid의 `grid-row`·`grid-column`에 넣어 그린다.
- `Hold.status`는 유효한 선점이면 `ACTIVE`, 만료된 선점이면 `EXPIRED`다. 해제·결제된 선점은 응답으로 나오지 않는다(조회하면 404).
- `Reservation`, `MyReservation`, `ReservationDetail`은 취소하지 않은 예매만 나온다(취소한 예매는 목록에서 빠지고 상세는 404, 6.8·6.14).
- `MyReservation`은 내 예매(6.8)의 항목이다. `Reservation`의 항목에 `giftedBy`를 더한 것이다([결정 0400](decisions/0400-gift-adopted.md)).
  `Reservation`에 더하지 않는 이유는 `reservationNumber`와 같다: 결제 응답(6.7)도 `Reservation`을 쓰는데, 이미 저장된 멱등 응답(6.7.1)에는 이 값이 없어 같은 객체의 모양이 달라진다.
- `giftedBy`(`MyReservation`, `ReservationDetail`): 선물받은 예매(2.2)면 보낸 사람의 닉네임(2.1의 `nickname`, 저장한 대로), 아니면 `null`이다. `null`이어도 항목은 빠지지 않는다.
  화면은 이 값과 `cancellation`으로 '선물하기'를 누를 수 있는지 정한다(7.12). 선물할 수 있는지를 따로 담는 항목은 없다.
- `ReservationDetail`은 예매 상세 화면(7.12)이 쓰는 예매 하나의 자세한 모양이다. `id`·`performance`·`seats`·`amount`·`reservedAt`은 `Reservation`과 같다.
  - `reservationNumber`: 예매번호(2.1 '예매번호', 예: `2026-1201-4839-2071`). `ReservationDetail`에만 둔다.
    `Reservation`에 더하면 결제 응답(6.7)도 바뀌는데, 이미 저장된 멱등 응답(6.7.1)에는 이 값이 없어 같은 객체의 모양이 달라지기 때문이다.
  - `cancellation`: 취소 가능 여부(2.2). 응답을 만들 때의 서버 시각으로 판정한다.
  - `seatMap`: 그 공연의 모든 좌석 위치(`SeatPlace`)다. 좌석 상태는 담지 않는다(다른 사용자가 산 좌석을 보여 줄 필요가 없다).
    내 좌석은 `seats`의 `id`로 찾는다. 순서는 위의 좌석 순서(`row`, `number` 오름차순)다.
- `SeatPlace`는 `Seat`에서 `status`를 뺀 좌석 위치다. `gridRow`·`gridColumn`은 `Seat`와 같은 격자 위치(2.1 '좌석 위치')다.
- `SeatStatus`는 좌석 알림(6.16)의 `seats` 이벤트 항목이다. `id`는 `Seat.id`, `status`는 `Seat.status`와 같은 API 상태(2.2)다. 선점·사용자는 담지 않는다.

## 6. 엔드포인트

### 6.1 `POST /api/auth/login` 로그인

공개.

요청:

```json
{ "username": "아이디", "password": "비밀번호" }
```

`200 OK`:

```json
{ "accessToken": "eyJhbGciOiJIUzI1NiJ9...", "expiresIn": 3600, "nickname": "시연관객" }
```

`expiresIn`은 초 단위다. `nickname`은 그 계정의 닉네임이다. 화면은 토큰과 함께 저장해 헤더에 "OO님"으로 보여 준다.
닉네임을 바꾸는 기능이 없어 저장한 값이 낡지 않으므로 내 정보 API(`GET /api/me`)는 두지 않는다.

| 순서 | 상태 | code | 상황 |
|---|---|---|---|
| 1 | 400 | `INVALID_INPUT` | `username`이나 `password`가 없거나, 비었거나, 공백뿐이거나, 문자열이 아님(숫자·불리언·배열·객체. 문자열로 바꿔 비교하지 않는다, [결정 0540](decisions/0540-auth-non-string-input-adopted.md)) |
| 2 | 401 | `INVALID_CREDENTIALS` | 없는 아이디이거나 비밀번호가 틀림. 둘을 구분하지 않는다. |

### 6.2 `GET /api/performances` 공연 목록

공개. `200 OK`: 시작하지 않은 공연(R7, 현재 시각 < `startsAt`)의 `PerformanceSummary[]`, `startsAt` 오름차순(같으면 `id` 오름차순).
공연이 없거나 모두 시작했으면 `[]`.

```json
[
  { "id": 1, "title": "작은 방의 햄릿", "venue": "대학로 커튼홀", "startsAt": "2026-12-20T10:00:00Z", "price": 30000,
    "posterUrl": "/posters/small-room-hamlet.svg" }
]
```

### 6.3 `GET /api/performances/{performanceId}` 공연 상세와 좌석

공개. `200 OK`: `PerformanceSummary`에 `seats: Seat[]`를 더한다.

```json
{
  "id": 1,
  "title": "작은 방의 햄릿",
  "venue": "대학로 커튼홀",
  "startsAt": "2026-12-20T10:00:00Z",
  "price": 30000,
  "posterUrl": "/posters/small-room-hamlet.svg",
  "seats": [
    { "id": 101, "row": "A", "number": 1, "gridRow": 1, "gridColumn": 1, "status": "AVAILABLE" },
    { "id": 102, "row": "A", "number": 2, "gridRow": 1, "gridColumn": 2, "status": "HELD" },
    { "id": 103, "row": "A", "number": 3, "gridRow": 1, "gridColumn": 4, "status": "SOLD" },
    { "id": 104, "row": "A", "number": 4, "gridRow": 1, "gridColumn": 5, "status": "AVAILABLE" }
  ]
}
```

예시의 A줄은 2번과 3번 좌석 사이(격자 3번째 칸)가 통로다.

- `status`는 2.2의 API 상태다(R3 만료 반영). 누가 선점했는지는 알려 주지 않는다.
- 좌석 상태가 바뀌는 것은 좌석 알림(6.16, R11)으로 받는다. 좌석 선택 화면은 알림 연결이 열릴 때마다 이 API로 좌석 전체를 다시 불러와 맞춘다(7.2).

| 순서 | 상태 | code | 상황 |
|---|---|---|---|
| 1 | 400 | `INVALID_INPUT` | `performanceId`가 정수가 아님(long 범위를 넘는 값 포함, [결정 0050](decisions/0050-performance-detail-id-errors.md). 공백·16진수·ASCII가 아닌 숫자 포함, [결정 0090](decisions/0090-path-id-ascii-decimal.md)) |
| 2 | 404 | `NOT_FOUND` | 공연이 없음(0이나 음수 포함) |
| 3 | 409 | `PERFORMANCE_STARTED` | 시작한 공연(현재 시각 ≥ `startsAt`, R7). 좌석을 주지 않는다. 그래서 시작한 공연의 좌석 선택 화면으로는 들어갈 수 없다(7.2) |

### 6.4 `POST /api/holds` 좌석 묶음 선점

로그인 필요. 고른 좌석을 한 번에 선점한다.

요청:

```json
{ "performanceId": 1, "seatIds": [101, 104] }
```

`201 Created`: `Hold`. 요청 시각이 `2026-12-01T10:00:00Z`인 경우:

```json
{
  "id": 31,
  "status": "ACTIVE",
  "performance": { "id": 1, "title": "작은 방의 햄릿", "venue": "대학로 커튼홀", "startsAt": "2026-12-20T10:00:00Z", "price": 30000,
                   "posterUrl": "/posters/small-room-hamlet.svg" },
  "seats": [
    { "id": 101, "row": "A", "number": 1 },
    { "id": 104, "row": "A", "number": 4 }
  ],
  "amount": 60000,
  "expiresAt": "2026-12-01T10:05:00Z"
}
```

| 순서 | 상태 | code | 상황 |
|---|---|---|---|
| 1 | 401 | `AUTH_REQUIRED` | 토큰이 없거나 잘못됨(R6) |
| 2 | 400 | `INVALID_INPUT` | `performanceId`가 없거나 양수가 아님. `seatIds`가 없거나 비었거나, 중복이나 양수가 아닌 값이 있음. 정수가 아닌 값(소수, 숫자 문자열)도 여기에 걸린다(3.1) |
| 3 | 404 | `NOT_FOUND` | 공연이 없거나, `seatIds`에 그 공연의 좌석이 아닌 것이 있음 |
| 4 | 409 | `PERFORMANCE_STARTED` | 시작한 공연(현재 시각 ≥ `startsAt`, R7) |
| 5 | 409 | `HOLD_LIMIT_EXCEEDED` | 보유 좌석 수 + 요청 좌석 수 > 4(R2). 5석 이상을 한 번에 요청해도 여기에 걸린다. |
| 6 | 409 | `SEAT_ALREADY_HELD` | 요청 좌석 중 하나라도 유효한 선점이 있거나(내 선점 포함) `SOLD`임(R1) |

- 전부 성공하거나 전부 실패한다. 실패하면 어떤 좌석도 선점되지 않는다.
- 만료된 선점이 잡고 있던 좌석은 선점할 수 있다(R3).
- 같은 공연에 내 유효한 선점이 이미 있어도 새 선점을 막지 않는다. 보유 좌석 수 한도(R2)만 적용한다.
- 이 요청은 멱등하지 않다. 클라이언트는 자동으로 다시 보내지 않는다(다시 보내면 자기 선점과 부딪혀 409가 난다).

### 6.5 `GET /api/holds/{holdId}` 내 선점 조회

로그인 필요. 결제 화면을 새로고침했을 때 선점을 다시 불러온다. `200 OK`: `Hold`. 만료됐으면 `status`가 `EXPIRED`다.

| 순서 | 상태 | code | 상황 |
|---|---|---|---|
| 1 | 401 | `AUTH_REQUIRED` | 토큰이 없거나 잘못됨(R6) |
| 2 | 400 | `INVALID_INPUT` | `holdId`가 정수가 아님(6.3의 `performanceId`와 같은 규칙, [결정 0090](decisions/0090-path-id-ascii-decimal.md)) |
| 3 | 404 | `NOT_FOUND` | 선점이 없음, 다른 사용자의 선점, 해제됐거나 결제된 선점 |

- 공연이 시작했어도 그대로다(R7). 응답의 `performance`에 공연 정보를 그대로 담는다.

### 6.6 `DELETE /api/holds/{holdId}` 내 선점 해제

로그인 필요. 묶음 전체를 해제한다. `204 No Content`.

| 순서 | 상태 | code | 상황 |
|---|---|---|---|
| 1 | 401 | `AUTH_REQUIRED` | 토큰이 없거나 잘못됨(R6) |
| 2 | 400 | `INVALID_INPUT` | `holdId`가 정수가 아님(6.3의 `performanceId`와 같은 규칙, [결정 0090](decisions/0090-path-id-ascii-decimal.md)) |
| 3 | 404 | `NOT_FOUND` | 선점이 없음, 다른 사용자의 선점, 이미 해제됐거나 결제된 선점 |

- 만료된 내 선점도 `204`로 해제한다.
- 이 선점이 아직 잡고 있는 좌석만 `AVAILABLE`로 되돌린다. 만료 뒤 다른 사용자가 새로 선점한 좌석은 건드리지 않는다.
- 해제한 선점은 보유 좌석 수(R2)에서 빠진다.
- 공연이 시작했어도 그대로 해제한다(R7, [결정 0232](decisions/0232-r7-release-unchanged.md)). 결제 화면은 `409 PERFORMANCE_STARTED` 뒤 떠날 때도 해제를 보낸다(7.3).

### 6.7 결제: `POST /api/payments` 결제 준비, `POST /api/payments/confirm` 결제 승인

로그인 필요. 결제는 토스페이먼츠 테스트 모드로 한다(실제 돈은 나가지 않는다). 정책은 Issue [#145](https://github.com/Rasit-NP/curtain-call/issues/145)에서 사람이 정했다([결정 0570](decisions/0570-toss-payment-adopted.md)).
토스 연동의 세부는 [결정 0571](decisions/0571-toss-integration-details.md), 서버 처리는 [0572](decisions/0572-toss-confirm-flow-and-records.md)다.

```text
화면 ──POST /api/payments {holdId}──▶ 서버: 선점·공연 확인, 결제(주문) READY 저장 ──201 {orderId, amount, …}──▶ 화면
화면 ──토스 결제창(가짜 토스면 가짜 결제창)──▶ 사용자 인증 ──▶ /holds/{holdId}?payment=success&paymentKey=…&orderId=…&amount=…
화면 ──POST /api/payments/confirm {orderId, paymentKey, amount}──▶ 서버: 잠금, 선점·공연·금액 확인, 토스 승인 ──201 {paymentId, amount, reservation}──▶ 화면
```

#### 결제 준비 `POST /api/payments`

토스 결제창을 열기 전에 부른다. 선점과 공연을 확인하고, 주문 번호(`orderId`)와 금액을 결제 행(`READY`)에 저장한다(2.1, 2.3).
한 선점에 여러 번 부를 수 있고 부를 때마다 새 주문이다. 승인되는 주문은 하나뿐이다(2.4). 요청 헤더 `Idempotency-Key`는 받지 않는다(있어도 쓰지 않는다).

요청:

```json
{ "holdId": 31 }
```

`201 Created`:

```json
{
  "orderId": "c3f1a9e2-6b7d-4e0a-9f12-3a4b5c6d7e8f",
  "orderName": "작은 방의 햄릿 2석",
  "amount": 60000,
  "gateway": "TOSS",
  "clientKey": "test_ck_..."
}
```

- `orderId`: 서버가 만든 UUID v4 문자열(36자). 토스에 보내는 주문 번호이고, 결제 승인의 멱등 키다(6.7.1).
- `orderName`: 토스 결제창에 보이는 주문 이름. `{작품 제목} {좌석 수}석`이고 100자를 넘으면 제목을 잘라 맞춘다.
- `amount`: 결제 금액(2.2). 화면은 이 값으로 결제창을 연다.
- `gateway`: `TOSS`(토스 테스트 모드, 운영·스테이징 서버) 또는 `FAKE`(가짜 토스, 그 밖의 서버). 화면은 `FAKE`면 토스 대신 가짜 결제창을 띄운다(6.7.2, 7.3).
- `clientKey`: 토스 결제창 SDK에 넣는 화면용 키(공개 값, `test_ck_`로 시작). `gateway`가 `FAKE`면 `null`이다.
  운영과 스테이징이 같은 이미지로 서로 다른 키를 쓰도록 서버가 준다(6.7.5).

| 순서 | 상태 | code | 상황 |
|---|---|---|---|
| 1 | 401 | `AUTH_REQUIRED` | 토큰이 없거나 잘못됨(R6) |
| 2 | 400 | `INVALID_INPUT` | `holdId`가 없거나 양수가 아님(정수가 아닌 값 포함, 3.1) |
| 3 | 404 | `NOT_FOUND` | 선점이 없음, 다른 사용자의 선점, 해제됐거나 이미 결제된 선점 |
| 4 | 409 | `PERFORMANCE_STARTED` | 공연이 시작함(R7). 선점이 만료됐어도 이것이 먼저다 |
| 5 | 409 | `HOLD_EXPIRED` | 선점이 만료됨(R4) |

- 4·5번은 결제창을 열기 전에 알려 주려는 것이다. 결제 준비는 잠그지 않으므로(2.4) 통과해도 승인 때 다시 확인한다.
- 오류(400~409)면 결제 행을 만들지 않는다. 결제 준비는 응답을 저장하지 않는다.

#### 결제 승인 `POST /api/payments/confirm`

토스 결제창이 성공 주소(`/holds/{holdId}?payment=success&paymentKey=…&orderId=…&amount=…`, 7.3)로 돌려보내면 화면이 곧바로 부른다.
요청은 토스가 붙여 준 값 그대로다. 서버가 확인을 모두 통과하면 토스 승인 API를 부르고, 승인되면 예매를 만든다.

요청:

```json
{ "orderId": "c3f1a9e2-6b7d-4e0a-9f12-3a4b5c6d7e8f", "paymentKey": "tgen_20261202140312abcde", "amount": 60000 }
```

`201 Created`(지금 결제 응답과 같다):

```json
{
  "paymentId": 9,
  "amount": 60000,
  "reservation": {
    "id": 5,
    "performance": { "id": 1, "title": "작은 방의 햄릿", "venue": "대학로 커튼홀", "startsAt": "2026-12-20T10:00:00Z", "price": 30000,
                     "posterUrl": "/posters/small-room-hamlet.svg" },
    "seats": [
      { "id": 101, "row": "A", "number": 1 },
      { "id": 104, "row": "A", "number": 4 }
    ],
    "amount": 60000,
    "reservedAt": "2026-12-01T10:03:00Z"
  }
}
```

`402 Payment Required`(토스가 승인 거절):

```json
{ "status": 402, "code": "PAYMENT_FAILED", "detail": "결제가 승인되지 않았습니다." }
```

| 순서 | 상태 | code | 상황 |
|---|---|---|---|
| 1 | 401 | `AUTH_REQUIRED` | 토큰이 없거나 잘못됨(R6) |
| 2 | 400 | `INVALID_INPUT` | `orderId`가 없거나 토스 주문 번호 형식(영문 대소문자·숫자·`-`·`_`·`=`, 6~64자)이 아님. `paymentKey`가 없거나 ASCII 출력 문자(0x21~0x7E) 1~200자가 아님. `amount`가 없거나 양의 정수가 아님(3.1) |
| 3 | 저장된 응답 또는 400 | 저장된 응답의 code 또는 `INVALID_INPUT` | 같은 사용자·같은 주문의 승인이 처리 중이면 끝날 때까지 기다린다. 그 주문에 저장된 응답이 있으면 6.7.1대로 응답하고 끝낸다 |
| 4 | 404 | `NOT_FOUND` | 내 주문이 아님(없는 주문 번호, 다른 사용자의 주문). 주문의 선점이 해제됐거나 이미 결제됨(다른 주문으로 결제된 경우 포함) |
| 5 | 409 | `PERFORMANCE_STARTED` | 공연이 시작함(현재 시각 ≥ 공연 `startsAt`, R7). 선점이 만료됐어도 이것이 먼저다 |
| 6 | 409 | `HOLD_EXPIRED` | 선점이 만료됨(현재 시각 ≥ `expiresAt`, R4) |
| 7 | 400 | `INVALID_INPUT` | 요청 `amount`가 결제 준비 때 저장한 금액과 다름(돌아온 주소를 고친 경우뿐) |
| 8 | 402 | `PAYMENT_FAILED` | 토스가 승인을 거절함(카드 거절, 인증 만료 등). 선점은 그대로 남는다(만료 시각도 그대로) |
| 9 | 502 | `PAYMENT_GATEWAY_ERROR` | 토스가 응답하지 않거나(연결 실패, 시간 초과) 토스 쪽 오류(5xx)라 승인 결과를 모름. 같은 주문 번호로 다시 보내면 안전하다(6.7.1) |

- 1~7번은 토스 승인을 부르지 않는다. 그래서 돈이 나가지 않고, 토스 인증은 승인되지 않아 만료된다.
- 5~7번의 현재 시각은 같은 값이고, 잠금(2.4)을 모두 건 뒤에 읽는다. 4~6번과 승인(`201`), 8번의 응답은 그 주문의 결제 행에 저장한다(6.7.1).
  4번 중 내 주문이 아닌 경우(없는 주문, 다른 사용자의 주문)는 저장할 내 결제 행이 없어 저장하지 않는다. 7·9번과 `500`도 저장하지 않는다.
- 승인되면 좌석은 `SOLD`, 선점은 `PAID`, 결제는 `SUCCEEDED`가 되고 예매가 생긴다(2.3). 토스 응답이 `DONE`이고 금액·주문 번호가 저장한 값과 같을 때만 승인으로 본다.
- 토스 응답을 우리 응답으로 바꾸는 규칙(키 문제는 `500 INTERNAL_ERROR` 등)은 [결정 0571](decisions/0571-toss-integration-details.md)의 5번이다. 같은 요청이 토스에서 아직 처리 중이라는 응답과
  승인이 아닌 2xx(상태가 다르거나 주문 번호·금액이 다름)는 결과를 모름(`502`)으로 본다([결정 0581](decisions/0581-toss-integration-impl.md)). 거절로 저장하면 토스가 끝내 승인한 결제를 놓친다.
- 새 오류 코드 `502 PAYMENT_GATEWAY_ERROR`는 이 명세(Issue #145)에서 정했다. 루트 `CLAUDE.md` 'API 오류 코드' 표, 백엔드 `ErrorCode`, 프론트엔드 문구 파일(7.6)에는 백엔드 Issue #147이 함께 더했다.
  본문에 `code`가 있는 502이므로 화면은 '응답 없음'(7.5)이 아니라 이 코드의 문구로 처리한다.

#### 6.7.1 멱등 키: 주문 번호(R5)

- 결제 승인의 멱등 키는 결제 준비가 만든 주문 번호(`orderId`)다. 클라이언트가 따로 키를 만들지 않고 `Idempotency-Key` 헤더도 보내지 않는다([결정 0570](decisions/0570-toss-payment-adopted.md)).
  주문 번호가 이미 '이 결제'를 가리키기 때문이다. 토스로 바꾸기 전의 헤더 규칙([결정 0141](decisions/0141-idempotency-key-format.md))은 대체됐다.
- 주문은 사용자별이다. 다른 사용자의 주문 번호로 승인을 요청하면 `404 NOT_FOUND`다(오류 표 4번).
- 처리한 승인은 결과가 `201`, `402`, `404`, `409` 중 무엇이든 그 결제 행에 요청(`paymentKey`, `amount`)과 응답(상태 코드와 본문)을 저장한다.
  같은 사용자가 같은 주문 번호로 다시 요청하면:
  - `paymentKey`와 `amount`가 같으면 다시 처리하지 않고(토스 승인도 부르지 않고) 저장한 응답을 그대로 돌려준다. 그 사이 선점이 만료되거나 해제됐어도 같다.
    승인된 결제의 예매를 그 사이 취소했어도(R9) 저장한 `201`을 그대로 준다. 예매가 다시 생기거나 환불이 되돌려지지 않는다.
    예매를 그 사이 다른 사용자에게 선물했어도(R10) 저장한 `201`을 그대로 준다. 예매는 받는 사람의 것 그대로이고, 응답의 예매(`Reservation`)는 결제할 때의 값이다.
  - `paymentKey`나 `amount`가 다르면 `400 INVALID_INPUT`이고 아무것도 처리하지 않는다.
- 검증 실패(`400`), 금액 불일치(`400`, 오류 표 7번), 결과를 모르는 승인(`502`), 예상하지 못한 오류(`500`)는 저장하지 않는다. 끝난 처리가 없으므로 같은 주문 번호로 다시 보내면 처음 온 요청처럼 처리한다.
  - `502`·`500` 뒤에 다시 보내면 서버는 같은 토스 멱등 키(`confirm-{orderId}`)로 토스 승인을 다시 부른다. 토스는 같은 키의 요청을 15일 동안 다시 처리하지 않고 처음 결과를 주므로
    토스에서 이미 승인됐으면 그 결과로 예매를 만들고, 두 번 결제되지 않는다([결정 0571](decisions/0571-toss-integration-details.md)의 4번).
  - 그 사이 선점이 만료되면 다시 보낸 요청은 `409 HOLD_EXPIRED`이고, 토스에서 승인돼 있던 결제는 주문 정리(6.7.4)가 취소한다.
- 같은 주문의 승인이 동시에 오면 결제 행에서 하나씩 처리한다(2.4). 나중 요청은 먼저 요청이 끝날 때까지 기다렸다가 위 규칙대로 응답을 받는다.
- 토스가 거절(`402`)한 뒤 다시 결제하려면 결제 준비부터 다시 한다(새 주문). 같은 주문 번호는 계속 같은 `402`를 돌려준다.
- 저장한 응답은 지우지 않는다(보관 기간 제한 없음).
- 토스로 바꾸기 전의 결제 요청(`Idempotency-Key` 헤더)이 남긴 멱등 기록(2.1)은 더 쓰지 않는다. 그 예매는 내 예매·예매 상세·취소·선물에서 지금처럼 쓴다.

#### 6.7.2 가짜 토스

개발자 컴퓨터와 자동 검증(백엔드·프론트엔드 테스트, E2E, k6의 임시 환경)은 토스를 부르지 않고 가짜 토스를 쓴다([결정 0555](decisions/0555-toss-test-mode-scope.md), [0573](decisions/0573-fake-toss.md)).
토스 테스트 모드는 운영·스테이징 서버(`prod` 프로필)에서만 쓴다.

- 토스를 부르는 인터페이스(승인, 결제 취소, 주문 번호로 조회) 하나 뒤에 토스 구현과 가짜 구현을 둔다. `prod` 프로필은 토스, 그 밖(`local`, `e2e`, `test`)은 늘 가짜다. 바꾸는 설정은 두지 않는다.
- 가짜의 기본 동작: 승인은 어떤 `paymentKey`든 요청 금액으로 승인, 결제 취소는 승인, 조회는 가짜가 승인한 주문이면 그 상태(승인·취소), 아니면 없음.
  결제 키를 검사하지 않으므로 가짜 결제창(7.3)을 거치지 않은 요청(k6, 통합 테스트)도 승인된다.
- 테스트에서는 다음을 할 수 있어야 한다(승인과 결제 취소가 따로). 아무것도 지정하지 않으면 승인한다.
  - 다음 호출의 결과를 토스 거절로 지정한다(승인은 `402 PAYMENT_FAILED`, 취소는 `402 REFUND_FAILED`).
  - 다음 호출의 결과를 '모름'으로 지정한다(토스 5xx·시간 초과, `502 PAYMENT_GATEWAY_ERROR`). '토스에서는 처리됐는데 응답만 못 받음'과 '토스에서도 처리 안 됨'을 고를 수 있다.
  - 다음 호출을 우리 쪽 예상하지 못한 오류(예외)로 끝낸다(`500`, 저장하지 않음, 6.7.1).
  - 같은 토스 멱등 키의 두 번째 호출은 처음 결과를 그대로 준다(토스와 같다).
  - 호출 횟수와 받은 요청(주문 번호, 결제 키, 금액, 토스 멱등 키)을 확인한다. R4, R5, R7의 "토스 승인을 부르지 않는다"와 R9의 "환불은 한 번만"을 이것으로 검증한다.
  - 호출 중간에 멈추게 했다가 풀어 준다(예: 래치). 2.4의 동시성(결제 처리 중 만료, 같은 주문의 동시 승인, 같은 예매의 동시 취소 등)을 이것으로 검증한다.
  - 조회 결과를 지정한다(주문 정리, 6.7.4).
  - 통합 테스트는 스프링 컨텍스트를 공유하므로 매 테스트 전에 위 설정과 호출 횟수를 초기화한다.
- 토스 구현의 요청 모양(주소, 인증 헤더, 본문, 토스 멱등 키, 시간 제한)은 가짜 HTTP 서버를 둔 단위 테스트로 본다. 실제 토스는 부르지 않는다.
- 지금의 모의 결제(`PaymentGateway`, `FakePaymentGateway`)와 모의 환불(`RefundGateway`, `FakeRefundGateway`, [결정 0372](decisions/0372-refund-gateway.md))의 테스트 조작은 가짜 토스로 옮긴다.
  예전 결제의 환불(6.7.3)은 토스를 부르지 않으므로 흉내가 필요 없다.

#### 6.7.3 토스 결제 취소(예매 취소의 환불)

예매 취소(6.13, R9)가 부른다([결정 0570](decisions/0570-toss-payment-adopted.md), [0571](decisions/0571-toss-integration-details.md), [0572](decisions/0572-toss-confirm-flow-and-records.md)).

- 예매의 결제(결제한 사용자의 결제, 2.1)를 토스에서 전액 취소한다(`cancelAmount` 없이). 토스 멱등 키는 `cancel-{결제 id}`다. 부분 취소는 없다(8장).
  토스가 거절한 뒤 다시 취소하면 `cancel-{결제 id}-2`, `-3` …으로 바꿔 보낸다. 같은 키면 토스가 처음 거절을 되풀이해 다시 취소할 수 없을 수 있다. 결과를 모를 때는 바꾸지 않는다.
  전액 취소는 한 번만 되므로(이미 취소된 결제는 토스가 알려 준다) 키를 바꿔도 두 번 환불되지 않는다([결정 0582](decisions/0582-toss-cancel-key-after-decline.md)).
- 토스 응답이 취소 완료면 환불 승인이다. 앞선 취소가 토스에서 끝났는데 우리 저장이 되돌려진 경우(토스가 '이미 취소된 결제'라고 함)도 환불 승인으로 본다.
  토스가 취소를 거절하면 `402 REFUND_FAILED`, 토스가 응답하지 않거나 토스 쪽 오류면 `502 PAYMENT_GATEWAY_ERROR`다. 둘 다 예매·좌석·결제는 그대로이고 다시 취소할 수 있다.
- 예전 결제(`paymentKey` 없음, 2.2)는 토스를 부르지 않고 곧바로 환불 승인으로 본다. 사용자에게는 토스 결제의 취소와 똑같이 보인다(결정 0570의 4번).
- 금액은 예매의 `amount`(결제 금액) 전액이다. 수수료는 없다.
- 환불은 그 예매의 결제로 한다. 선물받은 예매를 받는 사람이 취소해도 결제한 보낸 사람의 토스 결제를 취소하므로, 돈은 보낸 사람의 결제수단으로 돌아간다(R10).
- 토스는 취소했는데 우리 저장이 되돌려지고(`502`, `500`) 사용자가 다시 취소하지 않으면 예매가 남는다. 다시 취소하면 같은 토스 멱등 키라 맞춰진다. 따로 정리하지 않는다([결정 0572](decisions/0572-toss-confirm-flow-and-records.md)의 6번).

#### 6.7.4 주문 정리

결제창을 열고 돌아오지 않은 주문, 승인 결과를 모른 채 끝난 주문(`502`, `500`, 서버가 멈춤)을 정리한다([결정 0572](decisions/0572-toss-confirm-flow-and-records.md)의 4·5번).

- 서버가 1분마다 `READY`인 결제 중 그 선점의 `expiresAt` + 1분이 지난 것을 찾는다. 결제 행만 잠그고 다시 `READY`인지 본 뒤 토스에 주문 번호로 조회한다.
  토스에서 승인돼 있으면 전액 취소하고(사유 '주문 정리', 토스 멱등 키는 6.7.3과 같다) `CLOSED`, 아니면(승인 전, 만료, 없음) 그대로 `CLOSED`다. 조회·취소의 결과를 모르면 `READY`로 두고 다음 번에 다시 한다.
  취소가 거절되면 거절 횟수를 올리고 `READY`로 두어 다음 번에는 새 토스 멱등 키로 보낸다. 구현은 [결정 0584](decisions/0584-order-cleanup-impl.md)다.
- 선점 `expiresAt`이 지난 주문의 승인은 `409`(또는 `404`)라 토스를 부르지 않으므로, 정리가 취소한 주문이 나중에 승인되는 일은 없다.
- 승인 결과를 모를 때 그 자리에서 토스 결제를 취소하지 않는다. 같은 주문 번호로 다시 보낸 승인이 토스의 저장된 승인 결과로 예매를 만들 수 있게 하려는 것이다.
- 선점·좌석·예매는 바꾸지 않는다. 선점 만료로 상태를 바꾸는 스케줄러가 아니다(R3). 좌석 알림도 보내지 않는다. `test` 프로필에서는 돌지 않고 테스트가 직접 부른다.

#### 6.7.5 토스 키

- 키는 토스페이먼츠 개발자센터의 API 개별 연동 테스트 키다. 화면용 키(`test_ck_…`)와 서버용 시크릿 키(`test_sk_…`)는 한 쌍이다([결정 0571](decisions/0571-toss-integration-details.md)의 7번).
- 서버마다 `/opt/curtain-call/.env`에 `TOSS_CLIENT_KEY`(화면용), `TOSS_SECRET_KEY`(서버용)로 두고 Compose가 백엔드에만 넘긴다. 운영과 스테이징은 다른 값이다. GitHub 환경과 저장소에는 두지 않는다([결정 0555](decisions/0555-toss-test-mode-scope.md)).
  사람이 넣는 절차는 [`deploy.md`](deploy.md) '토스페이먼츠 테스트 키'다.
- 화면용 키는 결제 준비 응답의 `clientKey`로 화면에 간다. 프론트엔드 빌드에는 넣지 않는다.
- `prod` 프로필은 두 값이 없거나 `test_ck_`·`test_sk_`로 시작하지 않으면 뜨지 않는다. 운영 키(`live_…`)로 실제 돈이 오가는 결제가 되지 않게 하려는 것이다(8장).
- 로컬 개발, E2E, k6, 통합 테스트는 가짜 토스라 키가 필요 없다(6.7.2).
- 서버용 키는 로그·오류 응답에 남기지 않는다.

### 6.8 `GET /api/reservations` 내 예매

로그인 필요. `200 OK`: 내 `MyReservation[]`(5장, `Reservation`에 `giftedBy`를 더한 것), `reservedAt` 내림차순(같으면 `id` 내림차순). 없으면 `[]`.
공연이 시작했어도 그 공연의 예매를 공연 정보와 함께 그대로 준다(R7). 취소한 예매(R9)는 빠진다.
선물받은 예매는 들어 있고(`giftedBy`에 보낸 사람의 닉네임) 선물한 예매는 빠진다(R10).
선물받은 예매의 `reservedAt`은 결제한 시각 그대로이고, 순서도 그 시각으로 정한다(선물한 시각이 아니다).

| 순서 | 상태 | code | 상황 |
|---|---|---|---|
| 1 | 401 | `AUTH_REQUIRED` | 토큰이 없거나 잘못됨(R6) |

### 6.9 `POST /api/test-support/reset` E2E 데이터 초기화

- `e2e` 프로필에서만 등록하고, 그 프로필에서만 인증 없이 연다. 데이터를 비우고 시드를 다시 넣는다(시드 파일을 다시 실행하고 공연 주기 생성을 부른다, 2.5). `204 No Content`.
- 다른 프로필에서는 등록하지 않는다. 이 경로도 다른 경로처럼 인증이 필요하므로 토큰 없이 부르면 `401 AUTH_REQUIRED`,
  유효한 토큰이 있으면 `404 NOT_FOUND`다.
- E2E는 초기화 뒤의 ID가 매번 같다고 가정하지 않는다. 필요한 ID는 공연 목록·상세 API로 찾는다.

### 6.10 `GET /actuator/health` 상태 확인

공개. E2E의 서버 준비 확인에 쓴다. Actuator 기본 응답(`{"status":"UP"}`)을 그대로 쓴다.

### 6.11 `POST /api/auth/signup` 회원가입

공개. 정책은 Issue [#83](https://github.com/Rasit-NP/curtain-call/issues/83)에서 사람이 정했다([결정 0270](decisions/0270-signup-nickname-poster-adopted.md)).
가입하면 곧바로 로그인된 상태가 된다.

요청(비밀번호 확인 칸은 화면에서만 비교하고 보내지 않는다. 이메일 같은 다른 개인정보는 받지 않는다):

```json
{ "username": "curtain_fan", "password": "비밀번호", "nickname": "커튼콜관객" }
```

`201 Created`: 로그인 응답(6.1)과 같은 모양이다.

```json
{ "accessToken": "eyJhbGciOiJIUzI1NiJ9...", "expiresIn": 3600, "nickname": "커튼콜관객" }
```

| 항목 | 규칙 |
|---|---|
| `username` | 영문 소문자·숫자·`-`·`_`로 4~20자, 첫 글자는 영문 소문자. 대문자가 섞이면 소문자로 바꾸지 않고 거절한다. |
| `password` | 8~64자, 공백을 뺀 ASCII 출력 문자(0x21~0x7E)만. 문자 종류 조합은 강제하지 않는다. `username`과 같으면 거절한다. 서버는 해시(BCrypt)만 저장한다. |
| `nickname` | 필수. 표준 형태(NFC)로 바꾼 뒤 완성형 한글(가~힣)·영문 대소문자·숫자로 2~10자. 공백, 특수문자, 자음이나 모음만 있는 글자는 받지 않는다. NFC로 바꾼 값을 입력한 대소문자 그대로 저장한다. |

- 공백을 잘라 내거나 다른 문자로 바꿔 받지 않는다. 화면도 같은 규칙을 먼저 검사해 칸 아래에 이유를 보여 주고, 서버 검사는 마지막 방어선이다.
- 비밀번호 규칙의 근거: BCrypt는 앞의 72바이트만 쓰는데 ASCII 64자는 늘 그 안이다. 한글 입력 상태로 친 비밀번호(예: `ㅔㅁㄴㄴㅈㅐㄱㅇ`)도 막는다.
  NIST SP 800-63B는 조합 강제 대신 길이를 보라고 한다.

| 순서 | 상태 | code | 상황 |
|---|---|---|---|
| 1 | 400 | `INVALID_INPUT` | 항목이 없거나(`null` 포함) 문자열이 아니거나 위 규칙에 맞지 않음, 비밀번호가 아이디와 같음, 본문이 올바른 JSON이 아님 |
| 2 | 409 | `USERNAME_TAKEN` | 이미 있는 아이디(R8). 아이디와 닉네임이 둘 다 겹쳐도 이것 하나만 준다. |
| 3 | 409 | `NICKNAME_TAKEN` | 이미 있는 닉네임(R8, 같은 닉네임 판정은 2.2) |

- 오류 응답의 모양(`code` 하나)은 다른 엔드포인트와 같다.
- 문자열이 아닌 값은 문자열로 바꿔 받지 않는다([결정 0540](decisions/0540-auth-non-string-input-adopted.md)). 예: `{"username":"alice","password":12345678,"nickname":1234}`는 400이고,
  닉네임 `1234`인 회원이 이미 있어도 409 `NICKNAME_TAKEN`이 아니라 400이다.
- 아이디 '중복 확인' API는 두지 않는다. 확인한 뒤 가입하기 전에 다른 사람이 같은 아이디를 가져갈 수 있어서, 어차피 가입 요청에서 다시 판정해야 하기 때문이다.
- 로그인(6.1)은 지금처럼 아이디가 있는지 숨긴다(`INVALID_CREDENTIALS`). 가입은 중복을 알려 줘야 하므로 아이디나 닉네임이 있는지는 드러나는데, 이것은 받아들인다.
- 공개 API라 토큰을 붙이지 않는다. 잘못된 토큰을 붙이면 다른 공개 API처럼 `401 AUTH_REQUIRED`다(3.1).
- 화면 흐름: 경로는 `/signup`이고, 로그인 화면 아래와 로그인 전의 헤더에 '회원가입' 링크를 둔다.
  로그인한 상태로 `/signup`에 오면 공연 목록으로 보낸다. 가입하면 원래 보던 화면으로 돌아가고, 돌아갈 화면이 없으면 공연 목록으로 간다.
  닉네임은 로그인한 뒤 헤더의 '로그아웃' 옆에 "OO님"으로만 보여 준다. 화면은 7.10, 헤더는 7.8이다.

### 6.12 `GET /api/works` 작품별 공연 목록

공개. 사람이 정했다(Issue [#96](https://github.com/Rasit-NP/curtain-call/issues/96), [결정 0330](decisions/0330-works-adopted.md)).
`200 OK`: `WorkSummary[]`. 공연 목록(6.2)의 공연을 작품별로 묶은 것이다.

- `performances`는 그 작품의 시작하지 않은 회차(R7, 현재 시각 < `startsAt`)만, `startsAt` 오름차순(같으면 `id` 오름차순)이다.
- 작품은 첫 회차의 `startsAt` 오름차순(같으면 작품 `id` 오름차순)이다. 시작하지 않은 회차가 없는 작품은 넣지 않는다. 그래서 `performances`는 비어 있지 않다.
- 작품이 없거나 모든 회차가 시작했으면 `[]`.
- 목록 경로 하나만 공개다. 이 아래 경로(`/api/works/1` 등)는 없고, 인증이 필요한 경로로 둔다(3.1의 없는 경로 처리, [결정 0332](decisions/0332-works-api-impl.md)).
- 회차마다 남은 좌석 수와 전체 좌석 수를 준다. 사람이 정했다(Issue [#126](https://github.com/Rasit-NP/curtain-call/issues/126), [결정 0480](decisions/0480-remaining-seats-adopted.md)).
  - `remainingSeats`: 그 회차의 좌석 중 좌석의 API 상태(2.2)가 `AVAILABLE`인 좌석 수다. 곧 좌석 선택 화면(6.3)에서 '선택 가능'으로 보일 좌석이다.
    빈 좌석과 만료된 선점(R3)의 좌석은 들고, 유효한 선점의 좌석과 판매된 좌석은 빠진다. 해제한 선점과 취소한 예매(R9)의 좌석은 다시 든다.
    요청 때의 서버 시계로 판정하므로, 같은 시각의 공연 상세(6.3)에서 `AVAILABLE`인 좌석 수와 같다. 만료 시각과 같은 시각부터 든다(R3).
  - `totalSeats`: 좌석 상태와 관계없이 그 회차의 좌석 수다. 화면의 '76/100석'에서 100이다(7.11).
  - 두 값은 응답할 때의 값이다. 작품 화면의 숫자는 실시간으로 바뀌지 않는다(8장). 다른 API(6.2, 6.3, 6.16 등)와 객체의 모양은 그대로다.

```json
[
  {
    "id": 1,
    "title": "작은 방의 햄릿",
    "posterUrl": "/posters/small-room-hamlet.svg",
    "performances": [
      { "id": 11, "startsAt": "2026-12-20T10:30:00Z", "venue": "대학로 커튼홀", "price": 30000, "remainingSeats": 76, "totalSeats": 100 },
      { "id": 15, "startsAt": "2026-12-21T10:30:00Z", "venue": "대학로 커튼홀", "price": 30000, "remainingSeats": 100, "totalSeats": 100 }
    ]
  },
  {
    "id": 2,
    "title": "다락방의 갈매기",
    "posterUrl": "/posters/attic-seagull.svg",
    "performances": [
      { "id": 12, "startsAt": "2026-12-20T10:30:00Z", "venue": "혜화 다락극장", "price": 25000, "remainingSeats": 0, "totalSeats": 42 }
    ]
  }
]
```

예시의 두 작품은 첫 회차의 시작 시각이 같아 작품 `id` 순서다. 회차 12는 남은 좌석이 없다(유효한 선점과 판매된 좌석뿐).

### 6.13 `POST /api/reservations/{reservationId}/cancel` 예매 취소

로그인 필요. 내 예매 전체를 취소하고 결제 금액 전액을 환불한다(토스 결제 취소, 6.7.3, R9). 정책은 Issue [#102](https://github.com/Rasit-NP/curtain-call/issues/102)에서 사람이 정했다([결정 0360](decisions/0360-reservation-cancel-adopted.md)).
요청 본문은 없다. 성공하면 `204 No Content`이고, 그 예매는 내 예매(6.8)에서 빠지며 좌석은 곧바로 다른 사용자가 선점할 수 있다(2.3).

- `Idempotency-Key`는 받지 않는다. 예매 상태로 중복을 막는다. 이미 취소한 예매를 다시 취소하면 환불하지 않고 `204`다.
  결제는 '같은 요청을 다시 보냄'과 '한 번 더 결제함'을 구별할 수 없어 키(지금은 주문 번호, 6.7.1)가 필요했지만, 취소는 예매 하나에 한 번만 일어나기 때문이다.
  토스 결제 취소에는 결제마다 정해진 토스 멱등 키(`cancel-{결제 id}`, 거절된 뒤에는 바꾼 키)를 붙여, 결과를 모른 채 다시 취소해도 토스에서 두 번 취소되지 않는다(6.7.3).
- 토스로 바꾸기 전에 만든 예매(예전 결제, 2.2)도 같은 요청·같은 결과다. 환불만 토스를 부르지 않고 곧바로 승인으로 본다(6.7.3).
- 부분 취소는 없다(좌석을 고르는 요청 항목이 없다). 수수료도 없다.
- 선물받은 예매(R10)는 받는 사람이 취소할 수 있고 마감도 같다. 환불은 결제한 사람(보낸 사람)의 결제로 한다(6.7.3).
  선물한 예매는 보낸 사람에게 다른 사용자의 예매라 `404`다.

| 순서 | 상태 | code | 상황 |
|---|---|---|---|
| 1 | 401 | `AUTH_REQUIRED` | 토큰이 없거나 잘못됨(R6) |
| 2 | 400 | `INVALID_INPUT` | `reservationId`가 정수가 아님(6.5의 `holdId`와 같은 규칙, [결정 0090](decisions/0090-path-id-ascii-decimal.md)) |
| 3 | 404 | `NOT_FOUND` | 예매가 없음, 다른 사용자의 예매(다른 사람에게 선물한 예매 포함, R10) |
| 4 | 204 | - | 이미 취소한 예매. 환불하지 않는다(시작한 공연이어도 같다) |
| 5 | 409 | `PERFORMANCE_STARTED` | 현재 시각 ≥ `startsAt`(R7). 토스 결제 취소를 부르지 않는다 |
| 6 | 409 | `CANCEL_DEADLINE_PASSED` | 현재 시각 ≥ `startsAt` − 20분(R9). 토스 결제 취소를 부르지 않는다 |
| 7 | 402 | `REFUND_FAILED` | 토스가 결제 취소를 거절함. 예매와 좌석은 그대로다(다시 취소할 수 있다) |
| 8 | 502 | `PAYMENT_GATEWAY_ERROR` | 토스가 응답하지 않거나 토스 쪽 오류라 취소 결과를 모름(6.7.3). 예매와 좌석은 그대로다. 다시 취소하면 같은 토스 취소로 맞춰진다 |

4~8번의 현재 시각은 같은 값이고, 잠금(2.4)을 모두 건 뒤에 읽는다(결제 6.7과 같다). 환불이 승인되면 예매는 `CANCELED`, 좌석은 `AVAILABLE`, 결제는 `REFUNDED`가 된다(2.3).
8번의 새 오류 코드는 결제 승인(6.7)과 같은 코드이고, 백엔드 Issue #147이 오류 코드 표에 더했다.

- 오류 응답의 모양은 다른 엔드포인트와 같다(3.1). 예: `{ "status": 409, "code": "CANCEL_DEADLINE_PASSED", "detail": "공연 시작 20분 전부터는 현장에서만 취소할 수 있습니다." }`
- 새 오류 코드 두 개(`402 REFUND_FAILED`, `409 CANCEL_DEADLINE_PASSED`)는 이 명세(Issue #102)에서 정하고, 루트 `CLAUDE.md` 'API 오류 코드' 표,
  백엔드 `ErrorCode`, 프론트엔드 문구 파일(7.6)에는 Issue #104가 함께 더했다.
- `PERFORMANCE_STARTED`(5번)가 `CANCEL_DEADLINE_PASSED`(6번)보다 먼저다. 시작한 공연은 마감도 지났지만, 현장에서도 취소할 수 없으므로 시작했다는 것을 알린다.
- 이미 취소한 예매(4번)는 공연 시작·마감보다 먼저 본다. 같은 예매에 보낸 앞 요청이 취소를 마쳤으면 나중 요청도 같은 `204`를 받게 하려는 것이다(R9 "모두 같은 결과").
- 같은 예매에 다시 보내도 환불이 두 번 되지 않는다. 그래서 화면은 응답을 받지 못했을 때 다시 보낼 수 있게 둔다(이미 취소됐으면 `204`, 7.12).

### 6.14 `GET /api/reservations/{reservationId}` 내 예매 상세

로그인 필요. 예매 상세 화면(7.12)이 부른다. `200 OK`: `ReservationDetail`(5장). 요청 시각이 `2026-12-20T09:30:00Z`(공연 시작 30분 전)인 경우:

```json
{
  "id": 5,
  "reservationNumber": "2026-1201-4839-2071",
  "performance": { "id": 1, "title": "작은 방의 햄릿", "venue": "대학로 커튼홀", "startsAt": "2026-12-20T10:00:00Z", "price": 30000,
                   "posterUrl": "/posters/small-room-hamlet.svg" },
  "seats": [
    { "id": 101, "row": "A", "number": 1 },
    { "id": 104, "row": "A", "number": 4 }
  ],
  "amount": 60000,
  "reservedAt": "2026-12-01T10:03:00Z",
  "cancellation": "AVAILABLE",
  "seatMap": [
    { "id": 101, "row": "A", "number": 1, "gridRow": 1, "gridColumn": 1 },
    { "id": 102, "row": "A", "number": 2, "gridRow": 1, "gridColumn": 2 },
    { "id": 103, "row": "A", "number": 3, "gridRow": 1, "gridColumn": 4 },
    { "id": 104, "row": "A", "number": 4, "gridRow": 1, "gridColumn": 5 }
  ],
  "giftedBy": null
}
```

예시의 `reservedAt`은 한국 시간으로 12월 1일이라 예매번호가 `2026-1201-`로 시작한다. 같은 요청을 `09:40:00Z`(시작 20분 전)에 보내면 `cancellation`은 `ON_SITE`, `10:00:00Z`부터는 `CLOSED`다.

| 순서 | 상태 | code | 상황 |
|---|---|---|---|
| 1 | 401 | `AUTH_REQUIRED` | 토큰이 없거나 잘못됨(R6) |
| 2 | 400 | `INVALID_INPUT` | `reservationId`가 정수가 아님(6.5의 `holdId`와 같은 규칙) |
| 3 | 404 | `NOT_FOUND` | 예매가 없음, 다른 사용자의 예매(다른 사람에게 선물한 예매 포함, R10), 취소한 예매 |

- 공연이 시작했어도 그대로 준다(R7). `cancellation`이 `CLOSED`이고 `seatMap`도 그대로 담는다.
- `cancellation`은 응답을 만들 때 한 번 읽은 서버 시각으로 판정한다(한 요청 안에서는 같은 현재 시각, [결정 0233](decisions/0233-r7-impl.md)).
- 선물받은 예매(R10)면 `giftedBy`가 보낸 사람의 닉네임이다(예: `"giftedBy": "커튼콜관객"`). 예매번호·`reservedAt`·`amount`는 결제할 때의 값 그대로다.

### 6.15 `POST /api/reservations/{reservationId}/gift` 예매 선물

로그인 필요. 내 예매 전체를 다른 사용자에게 선물한다(R10). 정책은 Issue [#110](https://github.com/Rasit-NP/curtain-call/issues/110)에서 사람이 정했다([결정 0400](decisions/0400-gift-adopted.md)). 오류 검사 순서와 세부는 [결정 0402](decisions/0402-gift-internal-and-api-details.md)다.

요청:

```json
{ "recipientNickname": "바다" }
```

성공하면 `204 No Content`이고 본문은 없다. 그 예매는 받는 사람의 것이 되어 받는 사람의 내 예매(6.8)에 `giftedBy`와 함께 나오고, 보낸 사람의 내 예매에서 빠진다.
좌석·선점·결제는 그대로다(2.3). 되돌리는 API는 없다(8장).

- `recipientNickname`은 받는 사람의 닉네임이다. NFC로 바꾼 뒤 닉네임 규칙(6.11의 `nickname`)으로 검사하고, 같은 닉네임 판정(2.2, 대소문자 무시)으로 사용자를 찾는다.
  공백을 잘라 내거나 다른 문자로 바꿔 받지 않는다(6.11과 같다).
- `Idempotency-Key`는 받지 않는다. 보낸 사람이 이미 같은 받는 사람에게 선물한 예매를 같은 받는 사람으로 다시 보내면 다시 옮기지 않고 `204`다(오류 표 3번).
  그래서 응답을 받지 못했을 때 다시 보내도 안전하다(6.13의 '이미 취소한 예매는 204'와 같은 생각). 다른 받는 사람으로 보내면 이미 다른 사용자의 예매라 `404`다.
- 좌석 일부만 고르는 항목과 선물 메시지 항목은 없다(8장).

| 순서 | 상태 | code | 상황 |
|---|---|---|---|
| 1 | 401 | `AUTH_REQUIRED` | 토큰이 없거나 잘못됨(R6) |
| 2 | 400 | `INVALID_INPUT` | `reservationId`가 정수가 아님(6.5의 `holdId`와 같은 규칙). 본문이 올바른 JSON이 아님, `recipientNickname`이 없거나(`null` 포함) 문자열이 아니거나 닉네임 규칙(6.11)에 맞지 않음 |
| 3 | 204 | - | 이미 이 받는 사람에게 선물한 예매: 예매의 보낸 사람이 나이고, 지금 가진 사람이 `recipientNickname`과 같은 닉네임(2.2)이다. 다시 옮기지 않는다(그 뒤 받는 사람이 취소했거나 공연이 시작했어도 같다) |
| 4 | 404 | `NOT_FOUND` | 예매가 없음, 다른 사용자의 예매(3번이 아닌, 다른 사람에게 이미 선물한 예매 포함), 취소한 예매 |
| 5 | 409 | `PERFORMANCE_STARTED` | 현재 시각 ≥ `startsAt`(R7) |
| 6 | 409 | `REGIFT_NOT_ALLOWED` | 선물받은 예매(2.2) |
| 7 | 404 | `RECIPIENT_NOT_FOUND` | 그 닉네임(2.2의 같은 닉네임)의 사용자가 없음 |
| 8 | 400 | `GIFT_TO_SELF` | 받는 사람이 나 |
| 9 | 409 | `HOLD_LIMIT_EXCEEDED` | 받는 사람의 보유 좌석 수(2.2) + 이 예매의 좌석 수 > 4(R2) |

3~9번은 잠금(2.4)을 모두 건 뒤 읽은 값으로 판정한다. 5번과 9번의 현재 시각은 같은 값이다(9번은 받는 사람의 유효한 선점을 이 시각으로 판정한다).
판정을 모두 통과하면 예매의 주인을 받는 사람으로 바꾸고 보낸 사람과 선물한 시각을 기록한다(2.3).

- 예매·공연 단위 조건(3~6번)을 받는 사람 조건(7~9번)보다 먼저 본다(6.13처럼). 예매를 선물할 수 없으면 닉네임을 고쳐도 소용없으므로 그것을 먼저 알린다.
- 이미 선물함(3번)은 404·공연 시작보다 먼저 본다. 선물이 끝난 뒤 다시 보낸 요청이 앞 요청과 같은 `204`를 받게 하려는 것이다(6.13의 4번과 같다). 보낸 사람이 아니면 3번에 걸리지 않는다.
- `PERFORMANCE_STARTED`(5번)가 `REGIFT_NOT_ALLOWED`(6번)보다 먼저다. 공연 단위 조건을 먼저 보고([결정 0231](decisions/0231-r7-error-order.md)),
  화면도 시작한 공연이면 선물받은 예매여도 안내 하나(`CLOSED`)만 보여 준다(7.12).
- 취소 마감(시작 20분 전)은 보지 않는다. 시작 전이면 마감이 지나도 선물할 수 있다(R10). 그때 받은 사람은 그 예매를 앱에서 취소할 수 없다(R9).
- `HOLD_LIMIT_EXCEEDED`는 받는 사람의 보유 좌석 수(R2)로 판정하고 보낸 사람의 수와는 관계없다. 같은 코드를 쓰지만 화면 문구는 선물 창의 것이다(7.6, 7.12).
- `RECIPIENT_NOT_FOUND`는 그 닉네임의 회원이 있는지 드러낸다. 가입(6.11)이 이미 같은 닉네임이 있는지 알려 주므로 받아들인다.
- 오류 응답의 모양은 다른 엔드포인트와 같다(3.1). 예: `{ "status": 404, "code": "RECIPIENT_NOT_FOUND", "detail": "이 닉네임의 회원을 찾을 수 없습니다." }`
- 새 오류 코드 세 개(`400 GIFT_TO_SELF`, `404 RECIPIENT_NOT_FOUND`, `409 REGIFT_NOT_ALLOWED`)는 이 명세(Issue #110)에서 정하고, 루트 `CLAUDE.md` 'API 오류 코드' 표,
  백엔드 `ErrorCode`, 프론트엔드 문구 파일(7.6)에는 백엔드 Issue #112가 함께 더했다.

### 6.16 `GET /api/performances/{performanceId}/seat-events` 좌석 알림

공개. 좌석 선택 화면(7.2)이 연결해 그 공연의 좌석 상태 변화를 받는다(R11). 정책은 Issue [#118](https://github.com/Rasit-NP/curtain-call/issues/118)에서 사람이 정했다([결정 0440](decisions/0440-realtime-seats-adopted.md)).
서버 구조(모아 보내기, 만료·시작 예약, 연결 수 한도)는 [결정 0441](decisions/0441-seat-event-server.md)이다.

- 공개 경로 `GET /api/performances/**`에 든다. 좌석 조회(6.3)와 같은 정보(좌석 `id`와 API 상태)만 보내므로 로그인이 필요 없다(R6).
  공개 API라 토큰을 붙이지 않는다. 잘못된 토큰을 붙이면 다른 공개 API처럼 `401 AUTH_REQUIRED`다(3.1).
- 요청 본문과 쿼리는 없다. `Last-Event-ID` 헤더가 와도 쓰지 않는다(이어 받기 없음, 8장).

성공하면 `200 OK`, `Content-Type: text/event-stream`(UTF-8)으로 응답하고 연결을 열어 둔다(SSE). 예:

```text
: connected

event: seats
data: {"seats":[{"id":102,"status":"HELD"},{"id":103,"status":"HELD"}]}

: ping

event: started
data: {}

```

| 이벤트 | `data` | 보내는 때 |
|---|---|---|
| `seats` | `{"seats": SeatStatus[]}`(5장). 좌석 순서(`row`, `number`, 5장)다 | 좌석의 API 상태(2.2)가 바뀌었을 때. 아래 '보내는 좌석'과 '보내는 때'를 따른다 |
| `started` | `{}` | 공연이 시작했을 때(`startsAt`, R7). 보낸 뒤 서버가 연결을 닫는다 |

- 이벤트에 `id`가 없다. 다시 연결하면 화면이 6.3으로 좌석 전체를 다시 불러온다(7.2, 2.4).
- 누가 바꿨는지(사용자, 선점)는 보내지 않는다.
- `started`의 `data`가 빈 객체인 것은 SSE가 `data` 줄이 없는 이벤트를 화면에 전하지 않기 때문이다. 담는 정보는 없다.
- **주석 줄**: 연결하자마자 `: connected` 한 줄을, 그 뒤 15초마다 `: ping`을 보낸다. 바뀐 것이 없어도 중간 서버와 브라우저가 연결을 끊지 않게 하고,
  화면이 닫혔는데 남은 연결을 서버가 쓰기 실패로 알아차려 닫게 하려는 것이다. 주석 줄은 알림이 아니다(화면에 이벤트로 오지 않고, 아래 '1초에 한 번'에 세지 않는다).
- **보내는 좌석**(바뀐 좌석과 새 상태만):
  - 서버는 공연마다 마지막으로 알린 좌석 상태를 기억하고, 보낼 때 지금 API 상태가 그것과 다른 좌석만 보낸다.
    그래서 그사이 바뀌었다가 원래 상태로 돌아온 좌석은 보내지 않고, 보낼 좌석이 없으면 알림이 없다.
  - 예외: 연결한 지 15초가 지나지 않은 연결에는 그사이 바뀐 좌석을 원래 상태로 돌아왔어도 지금 상태로 모두 보낸다.
    그 연결의 화면이 연결 직후 불러온 6.3이 좌석이 바뀌어 있던 동안의 상태를 읽었을 수 있기 때문이다(2.4). 15초는 화면의 요청 시간 제한(10초, 7.5)에 여유를 둔 값이다.
- **보내는 때**(모아 보내기): 한 연결에 알림(`seats`, `started`)은 1초에 한 번을 넘지 않는다. 서버는 공연마다 모아 그 공연의 모든 연결에 같은 때 보낸다.
  - 마지막 알림을 보낸 지 1초가 지났으면 바뀌자마자 보낸다(혼자 바뀌면 바로 간다).
  - 1초가 지나지 않았으면 모아 두었다가 마지막 알림 + 1초에 한 번에 보낸다.
  - 예(R11): 18:00:20.0에 B가 A3를 선점하면 바로 A3 `HELD`를 보낸다. 18:00:20.3에 C가 A5를 선점하고 18:00:20.6에 해제하면,
    18:00:21.0에 A5는 마지막으로 알린 `AVAILABLE`과 같아 보낼 좌석이 없고 알림도 없다.
- **만료(R3)**: 서버는 알림을 받는 공연의 `HELD` 좌석마다 그 좌석을 잡은 선점의 `expiresAt`에 좌석을 다시 판정한다. `AVAILABLE`이 됐으면 위 '보내는 때'대로 알린다.
  저장 상태는 바꾸지 않는다(2.2, 2.3). 예: 18:00:20에 선점된 A3는 B가 결제하지 않으면 18:05:20에 `AVAILABLE`로 알린다.
  - 서버가 다시 시작해 기억이 없어도, 그 공연에 첫 연결이 생길 때 좌석과 선점의 만료 시각을 DB에서 읽어 예약한다(서버가 다시 시작하면 연결도 모두 끊겨 화면이 다시 연결한다).
- **공연 시작(R7)**: `startsAt`이 되면 그 공연의 모든 연결에 `started`를 보내고 연결을 닫는다. 마지막 알림을 보낸 지 1초가 지나지 않았으면 1초가 지날 때 보낸다.
  그때 모아 둔 좌석 변화는 보내지 않는다.
- **서버가 연결을 닫는 때**: `started`를 보낸 뒤, 쓰기가 실패할 때(화면이 닫힘), 서버가 멈출 때(배포, [결정 0241](decisions/0241-deploy-downtime-allowed.md)). 그 밖에는 시간 제한으로 닫지 않는다.
  화면은 닫힌 연결을 7.2대로 다시 연결한다.
- **연결 수 한도**: 서버(백엔드 하나)마다 좌석 알림 연결은 1,000개까지다. 한도에 닿으면 새 연결을 `503 CONNECTION_LIMIT_EXCEEDED`로 거절하고, 이미 있는 연결은 그대로 둔다.
  연결이 닫히면 자리가 난다. 값은 설정으로 바꿀 수 있다(테스트는 작은 값을 쓴다).
  누구나 연결할 수 있어서 두는 한도다. 한도에 닿아도 실시간 반영만 멈추고, 좌석 조회·선점·결제는 그대로다.

연결 전 오류(본문은 3.1의 `ProblemDetail`이고 `text/event-stream`이 아니다):

| 순서 | 상태 | code | 상황 |
|---|---|---|---|
| 1 | 400 | `INVALID_INPUT` | `performanceId`가 정수가 아님(6.3과 같은 규칙) |
| 2 | 404 | `NOT_FOUND` | 공연이 없음(0이나 음수 포함) |
| 3 | 409 | `PERFORMANCE_STARTED` | 시작한 공연(현재 시각 ≥ `startsAt`, R7) |
| 4 | 503 | `CONNECTION_LIMIT_EXCEEDED` | 이 서버의 좌석 알림 연결 수가 한도(1,000)에 닿음 |

- 브라우저(EventSource)는 `Accept: text/event-stream`으로 요청한다. 그래도 위 오류는 이 상태 코드와 `ProblemDetail` 본문으로 응답한다(`406` 등으로 바뀌지 않는다).
- 브라우저 기본 기능(EventSource)은 거절 응답의 상태와 본문을 화면에 알려 주지 않는다. 그래서 화면은 어느 오류든 연결이 끊긴 것으로 보고 다시 연결한다(7.2). 위 code는 테스트와 다른 클라이언트를 위한 것이다.
- `503 CONNECTION_LIMIT_EXCEEDED`는 본문에 code가 있으므로 7.5의 '본문에 code가 없는 503은 응답 없음'에 들지 않는다.
- 새 오류 코드 `503 CONNECTION_LIMIT_EXCEEDED`는 이 명세(Issue #118)에서 정했고, 루트 `CLAUDE.md` 'API 오류 코드' 표,
  백엔드 `ErrorCode`, 프론트엔드 문구 파일(7.6)에는 백엔드 Issue #120이 함께 더했다(두 영역의 테스트가 표를 읽는다).

## 7. 화면(프론트엔드)

### 7.1 경로

| 경로 | 화면 | 로그인 |
|---|---|---|
| `/login` | 로그인 | - |
| `/signup` | 회원가입(7.10) | - (로그인한 상태로 오면 `/`로 보낸다) |
| `/` | 공연 목록 | 필요 없음 |
| `/works/:workId` | 작품 화면(회차 선택, 7.11). 고른 날짜는 `?date=2026-12-02`(한국 날짜)로 주소에 담는다 | 필요 없음 |
| `/performances/:performanceId` | 좌석 선택 | 필요 |
| `/holds/:holdId` | 결제·예매 확인. 토스 결제창(또는 가짜 결제창)에서 돌아올 때는 `?payment=success`·`?payment=fail`과 결제창이 붙인 값이 함께 온다(7.3) | 필요 |
| `/reservations` | 내 예매 | 필요 |
| `/reservations/:reservationId` | 예매 상세(7.12) | 필요 |

- 로그인이 필요한 화면에 토큰 없이 들어오면 `/login`으로 보내고, 로그인하면 원래 화면으로 돌아간다(R6).
- 로그인 화면의 입력 이름은 '아이디', '비밀번호'이고 버튼 이름은 '로그인'이다.
  버튼 아래에 '아직 회원이 아니신가요? 회원가입' 링크(`/signup`)를 둔다. 이 링크는 돌아갈 화면을 넘긴다(7.10).
- 로그인에 성공하면 응답의 토큰과 닉네임을 함께 저장한다. 닉네임이 없는 응답이면 전에 저장한 닉네임을 지운다(7.8).
- 로그인 요청 중에 로그인 화면을 떠났는데 나중에 성공 응답이 오면, 토큰은 저장하고(헤더가 '로그아웃'으로 바뀐다) 화면은 옮기지 않는다([결정 0132](decisions/0132-frontend-late-responses-and-auth-notice.md)).
- 로그인 화면을 포함한 모든 화면 맨 위에 시연 안내 배너(7.5)를, 그 아래에 공통 헤더(7.8)를 둔다.

### 7.2 좌석 선택

`GET /api/performances/{performanceId}`로 공연 상세와 좌석을 불러온다. 공개 API이므로 저장된 토큰이 있어도 붙이지 않는다(3장, R6).
화면 표시와 응답별 처리는 Issue #42에서 정했다([결정 0080](decisions/0080-frontend-seat-selection-human.md), [0081](decisions/0081-frontend-seat-selection-recommended.md)).
시작한 공연(R7, `409 PERFORMANCE_STARTED`)의 처리는 Issue #72에서 정했다([결정 0221](decisions/0221-frontend-r7-human.md), [0222](decisions/0222-frontend-deploy-prep-recommended.md)).
바뀐 좌석은 좌석 알림(6.16)으로 받아 바로 반영한다(R11). 정책과 문구는 Issue [#118](https://github.com/Rasit-NP/curtain-call/issues/118)에서 사람이 정했고([결정 0440](decisions/0440-realtime-seats-adopted.md)),
연결·다시 연결과 순서 처리는 [결정 0442](decisions/0442-seat-event-screen.md)다. 아래 '실시간 반영'에 모았다.

- 화면 제목은 '좌석 선택'이다. 그 아래에 공연 제목, `일시 · 장소`(예: `2026. 12. 20.(일) 19:00 · 대학로 커튼홀`), `1석 30,000원`을 보여 준다.
  공연 정보 왼쪽에 작은 포스터(7.5 '포스터')를 둔다.
- 배치([결정 0300](decisions/0300-screen-redesign-adopted.md), [0301](decisions/0301-screen-redesign-layout.md)): 위에서부터 공연 정보, 배치도(무대·좌석 격자·범례), 요약(고른 좌석·합계, 안내 문구, '공연 목록' 링크, '좌석 선택 완료') 순서다.
  - 휴대폰 폭에서는 요약을 화면 아래에 고정된 바로 둔다. 스크롤해도 늘 보이고, 끝까지 스크롤하면 바가 배치도 아래 제자리에 놓여 마지막 좌석 줄을 가리지 않는다.
    안내 문구와 '공연 목록' 링크도 바 안(합계와 '좌석 선택 완료' 사이)에 나타난다.
  - 넓은 화면(48rem 이상)에서는 요약을 배치도 오른쪽 칸에 두고, 스크롤해도 칸이 위에 붙어 따라온다.
- 좌석 격자(2.1 '좌석 위치') 위, 1번째 줄 쪽에 '무대'를 보여 준다. 격자 아래에 범례로 '선택 가능'·'선택 불가' 두 가지를 보여 준다.
- 좌석 버튼 안에는 표시 이름(`A3`)을 쓰고, 접근성 이름은 `{표시 이름} {상태}`다. 선점됨(`HELD`)과 판매됨(`SOLD`)은 같은 '선택 불가'로 보이고 이름도 같다.

  | 상태 | 이름 예 | 누르면 |
  |---|---|---|
  | `AVAILABLE`, 고르지 않음 | `A3 선택 가능` | 고른다 |
  | 내가 고름(선점 전) | `A3 선택됨` | 선택을 취소한다 |
  | `HELD`, `SOLD` | `A4 선택 불가` | 비활성 |
  | 시작한 공연의 모든 좌석(아래 `409 PERFORMANCE_STARTED` 뒤, R7) | `A1 선택 불가` | 비활성 |

- 최대 4석까지 고른다. 4석을 고른 상태에서 다른 좌석을 누르면 고르지 않고 `HOLD_LIMIT_EXCEEDED` 문구를 보여 준다(R2).
  남은 좌석 버튼은 막지 않는다. 눌렀을 때 고를 수 없는 이유를 바로 알 수 있게 하기 위해서다.
  화면은 이번에 고른 좌석만 센다. 이미 예매했거나 다른 창에서 선점한 좌석까지 합친 한도는 서버가 `409 HOLD_LIMIT_EXCEEDED`로 막는다.
- 고른 좌석과 합계 금액을 `선택한 좌석 A1, A3`, `합계 60,000원`으로 보여 준다. 좌석은 고른 순서가 아니라 좌석 순서(`row`, `number`, 5장)다.
  아무것도 고르지 않았으면 `선택한 좌석 없음`, `합계 0원`이다.
- 안내 문구(7.6)는 다음 행동(좌석을 고르거나 취소, '좌석 선택 완료')을 하면 지운다. 5번째 좌석을 다시 누르면 다시 보인다.
- '좌석 선택 완료' 버튼(1석 이상 골랐을 때만 누를 수 있음)이 고른 좌석을 `POST /api/holds`로 보낸다. 자동으로 다시 보내지 않는다(6.4).
  - 응답이 올 때까지 '좌석 선택 완료'와 좌석 버튼을 누를 수 없다. 선점 요청은 멱등하지 않아서, 두 번 누르면 두 번째 요청이 자기 선점과 부딪혀 409가 난다(6.4).
  - `201`: `/holds/{id}`로 일반 이동(기록에 쌓음)한다. 결제 화면에서 뒤로가기를 누르면 좌석 선택 화면으로 돌아오고, 선점은 7.3대로 해제된다.
    선점 요청 중에 이 화면을 떠났는데 나중에 `201`이 오면 이동하지 않고 그 선점을 해제(`DELETE /api/holds/{id}`)한다. 해제 결과는 보지 않는다.
    그때 저장된 토큰이 없으면(로그아웃) 보내지 않는다([결정 0132](decisions/0132-frontend-late-responses-and-auth-notice.md)).
  - `409 SEAT_ALREADY_HELD`: 안내 문구를 보여 주고, 고른 좌석을 모두 비운 뒤 좌석 상태를 다시 불러와 잡힌 좌석을 '선택 불가'로 보여 준다(R1).
    다시 불러오는 동안에는 격자와 문구를 그대로 두고(로딩 문구 없음) 좌석과 '좌석 선택 완료'를 막는다.
    다시 불러오기가 실패하면 격자를 그대로 두고, 이 문구 아래에 실패한 code의 문구를 함께 보여 준다.
  - `409 HOLD_LIMIT_EXCEEDED`: 안내 문구를 보여 준다(R2). 고른 좌석은 그대로 두고 다시 불러오지 않는다.
  - `409 PERFORMANCE_STARTED`: 안내 문구와 '공연 목록' 링크(`/`)를 보여 주고, 모든 좌석을 '선택 불가'로 바꿔 막는다(R7). 고른 좌석은 비어 보이고
    '좌석 선택 완료'도 누를 수 없다. 다시 눌러도 같은 거절이라 막는 것이고, 다시 불러오지 않는다.
    `409 SEAT_ALREADY_HELD` 뒤 다시 불러오기가 `409 PERFORMANCE_STARTED`로 실패해도(그 사이 공연이 시작함) 두 문구와 링크를 보여 주고 모든 좌석을 같게 막는다.
  - `404 NOT_FOUND`: 안내 문구와 공연 목록 링크를 보여 준다. 고른 좌석은 그대로 둔다.
  - 그 밖의 오류와 응답 없음: code별 문구(7.6)를 보여 주고 고른 좌석은 그대로 둔다. 다시 누르면 다시 보낸다.
    응답 없음이면 서버에 선점이 생겼을 수 있어, 다시 누르면 자기 선점과 부딪혀 409가 나고 그 좌석이 5분 동안 '선택 불가'로 보인다(8장).
  - `401 AUTH_REQUIRED`: 화면에서 따로 처리하지 않고 공통 처리(3.3)가 맡는다.
- 로딩과 오류는 7.5를 따른다. 화면을 열 때 공연 상세가 `404 NOT_FOUND`이거나 `409 PERFORMANCE_STARTED`(시작한 공연, R7)면
  안내 문구와 '공연 목록' 링크(`/`)를 보여 주고 좌석은 보여 주지 않는다. 그 밖의 오류는 문구만 보여 준다.
  시작한 공연인지는 서버만 판단한다. 화면은 기기 시계로 `startsAt`을 비교하지 않는다(결정 0130과 같은 이유).
- 좌석이 하나도 없으면 공연 정보 아래에 '좌석 정보가 없습니다.'(`role="status"`)를 보여 주고, 무대·범례·고른 좌석·'좌석 선택 완료'는 보여 주지 않는다.
  모든 좌석이 팔린 공연은 빈 상태가 아니라 '선택 불가' 좌석으로 격자를 보여 준다.
- **실시간 반영(R11)**: 좌석 상태를 정해진 간격으로 다시 불러오지 않는다(폴링 없음). 바뀐 좌석은 좌석 알림(6.16)으로 받고,
  6.3은 화면을 열 때, 알림 연결이 열릴 때(아래 '맞추기'), `409 SEAT_ALREADY_HELD` 뒤에만 불러온다.
  - **연결**: 화면을 열면 지금처럼 6.3을 불러와 그리고, 함께 좌석 알림에 연결한다(브라우저 기본 기능 EventSource, 토큰 없음).
    화면을 떠나면(결제 화면으로 가는 것 포함) 연결을 닫는다. 화면을 열 때 6.3이 `404`·`409 PERFORMANCE_STARTED`라 좌석을 보여 주지 않으면 연결하지 않는다(이미 열었으면 닫는다).
  - **맞추기**: 알림 연결이 열릴 때마다(처음 포함) 6.3으로 좌석 전체를 다시 불러와 맞춘다. 이 다시 불러오기에는 로딩 문구가 없고 좌석과 '좌석 선택 완료'를 막지 않는다.
    6.3을 불러오는 동안(화면을 열 때, `409 SEAT_ALREADY_HELD` 뒤 포함) 받은 알림은 모아 두었다가, 응답을 반영한 뒤 받은 순서대로 반영한다(2.4).
    맞추려고 불러온 6.3이 `409 PERFORMANCE_STARTED`면 아래 `started`와 같이, `404`면 화면을 열 때의 `404`와 같이 보여 주고 연결을 닫는다.
    그 밖의 오류와 응답 없음이면 맞추지 못한 것으로 보고, 연결을 닫아 끊긴 것처럼 다시 연결한다(안내 문구는 보여 주지 않는다).
  - **받은 좌석 상태**로 배치도를 바꾼다. 내가 고르지 않은 좌석은 문구나 강조 없이 상태(좌석 버튼의 접근성 이름 포함)만 바뀐다.
  - **고른 좌석이 잡힘**: 내가 고른 좌석이 '선택 불가'(`HELD`·`SOLD`)가 되면 그 좌석만 선택에서 빼고, 남은 고른 좌석으로 합계를 다시 센다. 나머지 고른 좌석은 그대로다.
    요약의 안내 자리(7.6의 안내 문구와 같은 `role="alert"` 영역)에 '{좌석} 좌석을 다른 고객이 먼저 선택해 선택에서 뺐습니다.'를 보여 준다.
    {좌석}은 표시 이름을 좌석 순서(5장)로 쉼표로 이은 것이다(예: 'A3, A5 좌석을 다른 고객이 먼저 선택해 선택에서 뺐습니다.').
    - 다른 안내(예: 5번째 좌석의 `HOLD_LIMIT_EXCEEDED` 문구)가 이미 떠 있으면 지우지 않고 그 아래 줄에 더한다.
      이 안내가 떠 있는 동안 고른 좌석이 또 잡히면 새 좌석을 더해 그 줄을 고친다('A3 좌석을…' → 'A3, A5 좌석을…'). (Issue #118 세션에서 사람이 정함)
    - 지금의 안내 문구처럼 다음 행동(좌석을 고르거나 취소, '좌석 선택 완료')을 하면 모두 지운다.
    - 다시 연결한 뒤 맞추기에서 고른 좌석이 그사이 잡혔어도 같다.
  - **선점 요청 중**: '좌석 선택 완료'를 누른 뒤 응답이 오기 전에는 알림이나 맞추기로 고른 좌석을 빼지 않는다(고르지 않은 좌석은 바뀐다).
    내 선점의 알림이 응답보다 먼저 올 수 있어서다. 그대로 빼면 결제 화면으로 넘어가기 직전에 '다른 고객이 먼저 선택해…'라는 틀린 안내가 보인다.
    응답이 오면 지금처럼 응답대로 처리한다(`201`은 결제 화면으로 가고, `409 SEAT_ALREADY_HELD`는 선택을 비우고 다시 불러온다).
    그 밖의 응답이면 응답을 처리한 뒤 그동안 받은 좌석 상태로 고른 좌석을 맞춘다(잡힌 좌석은 위대로 빼고, 안내는 응답의 문구 아래 줄에 더한다).
    요청 중에 받은 `started`도 응답을 처리한 뒤 반영한다.
  - **`started`**: 선점 요청이 `409 PERFORMANCE_STARTED`를 받은 뒤와 같이 보여 준다. 안내 문구(7.6)와 '공연 목록' 링크(`/`)를 보여 주고,
    고른 좌석을 비우고 모든 좌석을 '선택 불가'로 바꿔 막는다. 떠 있던 다른 안내와 끊김 안내는 지운다. 연결을 닫고 다시 연결하지 않는다.
    선점 요청이 `409 PERFORMANCE_STARTED`를 받았을 때도 연결을 닫고 다시 연결하지 않는다.
  - **끊김**: 연결이 끊기거나 연결하지 못하면(EventSource의 `error`) 화면이 그 연결을 닫고 직접 다시 연결한다.
    간격은 1초, 2초, 4초, 8초, 그 뒤로는 15초마다이고, 간격마다 0~1초를 무작위로 더한다(서버가 다시 뜰 때 많은 화면이 한꺼번에 붙지 않게).
    브라우저가 다시 온라인이 되거나(`online`) 탭이 다시 보이면 기다리지 않고 바로 다시 연결한다. 다시 연결되면 위 '맞추기'를 한다.
    서버가 거절한 연결(`503` 연결 수 한도, `409` 시작한 공연 등)도 같다. 브라우저가 거절 이유를 화면에 알려 주지 않기 때문이다(6.16).
  - **끊김 안내**: 끊긴 지(화면을 연 뒤 한 번도 맞추지 못했으면 화면을 연 지) 5초가 넘으면 배치도 위에 '실시간 좌석 반영이 끊겼습니다. 다시 연결하는 중입니다.'(`role="status"`)를 보여 주고,
    다시 연결해 맞추면 지운다. 연결 수 한도(`503`)로 거절될 때도 같다(7.6의 `CONNECTION_LIMIT_EXCEEDED` 문구는 보여 주지 못한다).
    끊긴 동안에도 좌석을 고르고 '좌석 선택 완료'를 누를 수 있다(선점은 서버가 판정한다).
  - **끊긴 동안 공연이 시작함**: `started`를 받지 못했으면 다시 연결이 `409`로 거절되지만 화면은 그 이유를 모르므로, 끊김 안내가 남고 다시 연결을 계속한다.
    이유를 알려고 6.3을 따로 불러오지 않는다(폴링 없음). '좌석 선택 완료'를 누르면 지금처럼 `409 PERFORMANCE_STARTED`로 처리된다(Issue #118 세션에서 사람이 정함).

### 7.3 결제·예매 확인

화면 표시와 응답별 처리, 떠날 때의 해제는 Issue #52에서 정했다([결정 0130](decisions/0130-frontend-payment-human.md), [0131](decisions/0131-frontend-payment-recommended.md)).
시작한 공연(R7)의 처리는 Issue #72에서 정했다([결정 0222](decisions/0222-frontend-deploy-prep-recommended.md)).
토스 결제(테스트 모드)의 결제창, 돌아온 화면, 실패·취소 처리, 문구는 Issue #145에서 정했다([결정 0570](decisions/0570-toss-payment-adopted.md), [0574](decisions/0574-payment-screen-details-adopted.md)).
결제창 SDK 호출은 [결정 0571](decisions/0571-toss-integration-details.md), 가짜 결제창은 [0573](decisions/0573-fake-toss.md)이다.

- 화면 제목은 '결제'다. 들어오면 `GET /api/holds/{holdId}`로 선점을 불러와 그 아래에 공연 제목, `일시 · 장소`, `좌석 A1, A2`, `금액 60,000원`을 보여 준다.
  공연 정보 왼쪽에 작은 포스터(7.5 '포스터')를 둔다. 예매 완료(아래 `201`)에서도 결제 응답의 예매 공연 포스터를 같은 자리에 둔다.
  그 아래에 '선택한 좌석은 5분 동안 잡아 둡니다. 5분 안에 결제해 주세요.'를 평범한 글씨로 보여 주고, 바로 아래에 '테스트 결제라 실제로 돈이 나가지 않습니다.'를 같은 평범한 글씨로 보여 준다.
  그 아래에 '결제하기'와 '뒤로 가기' 버튼을 둔다. 두 안내는 결제 전에만 보이고 예매 완료에서는 지운다.
- 남은 시간(시계)은 보여 주지 않고, 화면은 시간을 세지 않는다. 만료는 서버만 판단한다(R3). 기기 시계가 서버 시계와 같다는 보장이 없기 때문이다.
  기기 시계로 만료 시각이 지났어도 선점이 `ACTIVE`로 왔으면 결제할 수 있고, 만료됐으면 결제 준비·승인 응답 `409 HOLD_EXPIRED`로 막힌다.
  - `status`가 `EXPIRED`: `HOLD_EXPIRED` 문구를 보여 주고 '결제하기'를 누를 수 없게 한다(버튼은 남긴다).
  - `404 NOT_FOUND`: 안내 문구와 '내 예매' 링크를 보여 준다(이미 결제했거나 해제한 선점일 수 있다).
  - 그 밖의 오류와 응답 없음: code별 문구만 보여 준다(7.5).
- '뒤로 가기'는 선점을 불러온 뒤 결제가 승인되기 전에는 늘 보인다(만료, 결제 거절, 결제창 취소, 결제 응답 `404`·`409 PERFORMANCE_STARTED`, 승인 결과를 모를 때 포함). 누르면 그 공연의 좌석 선택 화면으로 돌아간다.
  선점을 불러오는 중이거나 불러오지 못했으면 보이지 않는다(돌아갈 공연을 모른다. 위의 '문구만'과 같다).
  좌석 선택 화면에서 왔으면 브라우저 뒤로가기와 같고, 그렇지 않으면(주소로 바로 들어옴, 로그인 뒤 돌아옴, 결제창에서 돌아옴) 지금 기록을 좌석 선택 화면으로 바꾼다(replace).
  화면을 떠나는 것이므로 아래대로 선점을 해제한다.
- 화면은 멱등 키를 만들지 않는다. 결제 승인의 멱등 키는 결제 준비가 준 주문 번호다(6.7.1). `Idempotency-Key` 헤더도 보내지 않는다.

**'결제하기': 결제 준비 → 결제창**

- '결제하기'를 누르면 `POST /api/payments`(결제 준비, 6.7)를 보낸다. 요청 중에는 '결제하기'와 '뒤로 가기'를 누를 수 없고 '결제를 처리하는 중입니다.'(`role="status"`)를 보여 준다.
  다시 누르면 이전 안내 문구를 지운다. 결제 준비는 다시 보내도 새 주문이 생길 뿐이라 안전하다(승인되는 주문은 하나, 2.4).
- `201`이면 결제창을 연다. 열기 전까지 '결제를 처리하는 중입니다.'를 그대로 둔다.
  - `gateway`가 `TOSS`: 토스 결제창 SDK v2를 `clientKey`로 불러와 카드 결제창을 연다(`method: "CARD"`, 카드·간편결제 통합결제창, 비회원).
    주문 번호·주문 이름·금액은 응답 값 그대로, 돌아올 주소는 `successUrl` `/holds/{holdId}?payment=success`, `failUrl` `/holds/{holdId}?payment=fail`(이 사이트 주소)이다.
    PC에서는 이 화면 위에 결제창이 뜨고, 휴대폰에서는 결제창 페이지로 이동한다(토스 기본값).
  - `gateway`가 `FAKE`: 토스 SDK를 불러오지 않고 아래 '가짜 결제창'을 연다.
  - SDK를 불러오지 못하거나 결제창을 여는 호출이 오류로 끝나면(네트워크, 광고 차단기 등) `PAYMENT_GATEWAY_ERROR` 문구 '결제 서비스에서 응답을 받지 못했습니다. 잠시 후 다시 시도해 주세요.'를 보여 주고
    '결제하기'를 다시 누를 수 있게 한다(결정 0574의 B). 구매자가 결제창을 닫은 것은 오류가 아니라 실패 주소로 돌아온다(아래).
- 결제 준비의 오류는 지금 결제 응답과 같게 처리한다.
  - `409 HOLD_EXPIRED`: `HOLD_EXPIRED` 문구를 보여 주고 '결제하기'를 누를 수 없게 한다(들어올 때 `EXPIRED`인 경우와 같다).
  - `409 PERFORMANCE_STARTED`: 안내 문구와 '공연 목록' 링크(`/`)를 보여 주고 '결제하기'를 누를 수 없게 한다(버튼은 남긴다, R7).
    좌석을 다시 골라도 예매할 수 없으므로 다른 공연을 고를 링크를 둔다. 링크나 '뒤로 가기'로 떠나면 아래대로 선점을 해제한다.
  - `404 NOT_FOUND`: 안내 문구와 '내 예매' 링크를 보여 주고 '결제하기'를 지운다.
  - 그 밖의 오류와 응답 없음: code별 문구를 보여 준다. '결제하기'를 다시 누를 수 있다.
  - `401 AUTH_REQUIRED`: 화면에서 따로 처리하지 않고 공통 처리(3.3)가 맡는다.

**결제창에서 돌아옴**

토스 결제창(또는 가짜 결제창)은 같은 결제 화면 주소에 결과를 붙여 돌려보낸다. 화면은 평소처럼 선점을 불러와 보여 주면서 결과를 처리한다.

- 성공(`?payment=success&paymentKey=…&orderId=…&amount=…`): 곧바로 `POST /api/payments/confirm`(결제 승인, 6.7)에 세 값을 그대로 보낸다. 버튼을 다시 누르지 않는다.
  선점 응답을 기다리지 않고 보내며, 선점이 이미 결제돼 선점 조회가 `404`여도 승인 응답이 `201`이면 예매 완료를 보여 준다(같은 주문을 다시 보낸 경우, 6.7.1).
  세 값 중 하나라도 없으면 승인을 보내지 않고 들어온 것처럼만 처리한다.
  - 요청 중에는 '결제하기'와 '뒤로 가기'를 누를 수 없고 '결제를 처리하는 중입니다.'(`role="status"`)를 보여 준다.
  - `201`: 화면 제목을 '예매 완료'로 바꾸고 '예매가 완료되었습니다.'(`role="status"`)를 보여 준다. 그 아래에 공연 제목, `일시 · 장소`,
    `좌석 A1, A2`, `금액 60,000원`(결제 응답의 예매 값)과 '내 예매' 링크를 보여 준다. '결제하기', '뒤로 가기', 두 안내는 지운다.
  - `402 PAYMENT_FAILED`: 안내 문구('결제가 승인되지 않았습니다. 다시 시도해 주세요.')를 보여 준다. 선점이 남아 있으므로 '결제하기'로 다시 결제할 수 있다(새 주문).
  - `409 HOLD_EXPIRED`: '좌석 선점 시간(5분)이 지나 결제하지 않았습니다. 좌석을 다시 선택해 주세요.'를 보여 주고 '결제하기'를 누를 수 없게 한다(R4, 결정 0570의 3번 ④).
    결제창에서 결제를 마쳤어도 서버가 승인하지 않아 돈이 나가지 않았다는 것을 알리려고 7.6의 `HOLD_EXPIRED` 문구 대신 쓴다. 결제 승인 응답에만 쓴다.
  - `409 PERFORMANCE_STARTED`, `404 NOT_FOUND`: 결제 준비의 같은 응답과 같다.
  - 승인 결과를 모름(`502 PAYMENT_GATEWAY_ERROR`, `500 INTERNAL_ERROR`, 응답 없음): code별 문구를 보여 주고 '결제하기' 자리에 '다시 시도'를 둔다. '뒤로 가기'는 남긴다(결정 0574의 A).
    '다시 시도'는 같은 세 값으로 승인을 다시 보낸다(같은 주문 번호라 두 번 결제되지 않는다, 6.7.1). 자동으로 다시 보내지는 않는다.
    `500`도 같은 주문 번호로 다시 보내면 안전하므로 여기에 넣는다(토스 승인 뒤 우리 쪽 오류일 수 있다, 6.7.1).
    '뒤로 가기'로 떠나면 선점을 해제한다. 토스에서 결제가 됐더라도 주문 정리(6.7.4)가 취소한다.
  - 그 밖의 오류(`400 INVALID_INPUT` 등): code별 문구를 보여 준다. '결제하기'로 다시 결제할 수 있다(새 주문).
  - `401 AUTH_REQUIRED`: 공통 처리(3.3)가 맡는다. 로그인 화면은 돌아온 값이 붙은 주소 그대로 돌려보내므로, 다시 로그인하면 같은 세 값으로 승인을 다시 보낸다.
- 실패(`?payment=fail&code=…`): 승인을 보내지 않는다(토스 인증이 끝나지 않아 돈이 나가지 않았다).
  - `code`가 `PAY_PROCESS_CANCELED`(결제창에서 '취소'를 누르거나 결제창을 닫음): '결제를 취소했습니다.'(`role="status"`)를 보여 준다.
  - 그 밖의 `code`(카드 거절 등): `PAYMENT_FAILED` 문구 '결제가 승인되지 않았습니다. 다시 시도해 주세요.'를 보여 준다.
  - 둘 다 선점은 그대로이고 '결제하기'로 다시 결제할 수 있다(새 주문). 토스가 붙인 `message`는 보여 주지 않는다(문구는 화면이 정한다, 3.1).
  - 선점을 불러와 보니 이미 `EXPIRED`면 위 문구 대신 `HOLD_EXPIRED` 처리를 따른다.
- 결과를 처리한 뒤에는 주소를 결과가 붙지 않은 `/holds/{holdId}`로 바꾼다(replace). 새로고침이나 뒤로가기로 같은 결과를 다시 처리하지 않게 하려는 것이다.
  승인 결과를 모를 때는 '다시 시도'가 같은 값을 쓰도록 바꾸지 않는다(새로고침하면 같은 값으로 다시 보낸다. 같은 주문 번호라 안전하다).
  이 주소 바꾸기는 같은 화면 안의 일이라 아래의 '떠날 때의 해제'에 들지 않는다.
- 결제창에서 돌아오지 않으면(결제창이 뜬 탭을 닫음) 화면이 할 일은 없다. 창을 닫은 것과 같고 선점은 5분 뒤 만료된다.

**가짜 결제창**(결제 준비 응답의 `gateway`가 `FAKE`일 때만. 개발자 컴퓨터와 E2E, 운영·스테이징에서는 열리지 않는다)

- 결제 화면 위의 앱 안의 창(`role="dialog"`, [결정 0380](decisions/0380-app-dialog-a11y.md)의 창 규칙)이다. 제목은 '가짜 결제창'이고,
  그 아래에 '개발·자동 검증용 결제창입니다. 토스를 부르지 않습니다.', 주문 이름(예: '작은 방의 햄릿 2석')과 금액(`60,000원`), 버튼 '승인', '카드 거절', '결제 취소'를 둔다([결정 0574](decisions/0574-payment-screen-details-adopted.md)의 C).
- '승인'은 성공 주소에 `paymentKey=fake_<UUID>`, `orderId`, `amount`(결제 준비 응답 값)를 붙여, '카드 거절'은 실패 주소에 `code=REJECT_CARD_COMPANY`, `message`, `orderId`를 붙여 이동한다.
  '결제 취소'와 Esc는 실패 주소에 `code=PAY_PROCESS_CANCELED`, `message`를 붙여 이동한다(토스처럼 `orderId` 없음).
- 토스와 같은 주소로 돌아오므로 그 뒤의 처리는 위 '결제창에서 돌아옴'과 같다.

**떠날 때의 해제**

- 결제가 승인(`201`)되기 전에 앱 안의 다른 화면으로 이동하면 `DELETE /api/holds/{holdId}`를 보낸다.
  결제가 거절(`402`)되거나 결제창에서 취소한 뒤의 이동, 승인 결과를 모를 때의 이동, 브라우저 뒤로가기, '뒤로 가기', 헤더 메뉴 이동, 로그아웃이 모두 여기에 들어간다. 화면을 불러오지 못했어도(`404`, `500`) 보낸다.
  - 해제 응답을 받은 뒤 이동한다. 그동안 '결제하기'를 누를 수 없다. 해제 요청이 실패해도 이동은 막지 않는다(선점은 5분 뒤 만료된다).
    로그아웃은 해제한 뒤 토큰을 지운다.
  - 결제 준비·승인 요청 중(응답 전)에는 이동을 막는다. 뒤로가기·헤더 메뉴·로그아웃을 눌러도 화면에 머문다. 응답을 받은 뒤 다시 이동하면 위대로 한다.
    결제와 해제가 경쟁하지 않게 하고(2.4), 사용자가 결제 결과를 보고 떠나게 하려는 것이다.
  - 저장된 토큰이 없으면 보내지 않는다. `401 AUTH_REQUIRED`로 로그인 화면에 갈 때가 그렇다. 다시 로그인하면 결제 화면으로 돌아오고, 5분 안이면 같은 선점으로 결제할 수 있다.
  - 승인된 뒤에는 보내지 않는다.
- 토스 결제창으로 가는 것(휴대폰의 페이지 이동, PC의 결제창)과 결제창에서 돌아오는 것, 가짜 결제창의 버튼이 돌아올 주소로 가는 것은 앱 안의 다른 화면으로 가는 것이 아니므로 해제하지 않는다.
- 새로고침하거나 창·탭을 닫으면 해제하지 않는다. 새로고침하면 같은 선점을 다시 불러오고, 닫으면 5분 뒤 만료된다.
- 구현 주의: 화면을 떠나는지는 라우터 이동으로 판단한다(예: React Router의 `useBlocker`). 같은 결제 화면 주소의 검색 값만 바뀌는 이동(돌아온 결과 지우기, 가짜 결제창의 버튼)은 떠나는 것이 아니다.
  컴포넌트 정리 함수(`useEffect` cleanup)로 판단하면 개발 모드의 `StrictMode`가 effect를 한 번 더 실행할 때
  들어오자마자 해제된다. E2E는 개발 서버로 돌기 때문에 이 문제가 그대로 드러난다. 같은 이유로 돌아온 결과의 승인도 한 번만 보내야 한다(effect가 두 번 돌아도).

### 7.4 내 예매

`GET /api/reservations`로 내 예매를 API가 준 순서(최신순, 6.8)대로 보여 준다. 예매마다 공연 제목, 일시, 장소, 좌석, 금액을 보여 준다.

- 화면 제목은 '내 예매'다. 예매마다 공연 제목, `일시 · 장소`(예: `2026. 12. 20.(일) 19:00 · 대학로 커튼홀`),
  `좌석 A1, A2`, `금액 60,000원`을 보여 준다. 좌석은 API가 준 순서(`row`, `number` 오름차순, 5장)대로 표시 이름(`{row}{number}`, 2.1)을 쉼표로 잇는다.
  예매마다 공연 정보 왼쪽에 작은 포스터(7.5 '포스터')를 둔다.
- 예매마다 그 예매의 예매 상세 화면(`/reservations/{reservationId}`, 7.12) 링크다. 예매 카드 전체가 링크이고, 링크 이름은 카드의 글자(공연 제목, 일시·장소, 좌석, 금액)다.
  포스터는 꾸밈 그림이라 이름에 들지 않는다(7.5 '포스터').
- 선물받은 예매(`giftedBy`가 있음, 6.8)는 카드의 공연 제목 위에 '{보낸 사람 닉네임}님이 보낸 선물'(예: '커튼콜관객님이 보낸 선물')을 작은 꼬리표로 보여 준다.
  카드의 글자이므로 링크 이름에도 든다(R10, [결정 0402](decisions/0402-gift-internal-and-api-details.md)).
- 취소한 예매와 선물한 예매는 API가 주지 않으므로(6.8) 목록에 없다.
- 예매 상세에서 예매를 취소하고 오면(7.12의 `204`) 화면 제목 아래에 '예매를 취소했습니다. 60,000원이 환불됩니다.'(`role="status"`, 금액은 취소한 예매의 `amount`)를 보여 준다.
  예매 상세가 이 화면으로 옮길 때 넘긴 값으로 보여 주고, 다른 화면으로 갔다가 다시 오면 보이지 않는다. 목록은 다시 불러오므로 취소한 예매는 빠져 있다.
  남은 예매가 없으면 이 문구와 '예매 내역이 없습니다.'를 함께 보여 준다.
  - 받은 선물을 취소하고 오면 위 문구 대신 '예매를 취소했습니다. 결제한 {보낸 사람 닉네임}님에게 60,000원이 환불됩니다.'를 보여 준다(보낸 사람은 취소한 예매의 `giftedBy`, R10).
- 예매 상세에서 예매를 선물하고 오면(7.12의 선물 `204`) 화면 제목 아래에 '{닉네임}님에게 예매를 선물했습니다.'(`role="status"`)를 보여 준다.
  {닉네임}은 선물 창에 입력한 받는 분 닉네임(NFC로 바꾼 값)이다(선물 응답에는 본문이 없다, 6.15).
  넘긴 값으로 보여 주고 다른 화면에 갔다 오면 보이지 않으며, 남은 예매가 없으면 '예매 내역이 없습니다.'와 함께 보여 주는 것은 취소 안내와 같다. 목록은 다시 불러오므로 선물한 예매는 빠져 있다.
- 예매가 없으면 '예매 내역이 없습니다.'와 '공연 목록' 링크(`/`)를 보여 준다.
- 로딩과 오류는 공연 목록 화면(7.7)과 같다. `401 AUTH_REQUIRED`는 화면에서 따로 처리하지 않고 공통 처리(3.3)가 맡는다.

### 7.5 화면 공통

- 모든 화면 맨 위(공통 헤더 위)에 시연 안내 배너를 한 줄로 보여 준다. 문구는 '시연용 서비스입니다. 실제 결제는 이루어지지 않습니다.'이고,
  모든 환경(개발, E2E, 운영)에서 보인다([결정 0220](decisions/0220-deploy-prep-frontend-adopted.md)). 라우터의 오류 화면(없는 경로 등)에도 보인다.
  결제를 토스 테스트 모드로 바꿔도 돈은 나가지 않으므로 문구를 그대로 둔다([결정 0570](decisions/0570-toss-payment-adopted.md)의 5번).
  알림(`alert`, `status`)이 아니라 이름이 '시연 안내'인 영역(`region`)이다.
- 스테이징 서버(`staging.curtain-call.cloud`)에서만 시연 안내 배너 위에 스테이징 안내 배너를 하나 더 보여 준다([결정 0560](decisions/0560-staging-banner-adopted.md)).
  주황 띠에 '개발 중인 테스트 서버입니다. 데이터가 초기화될 수 있습니다.'와 운영 사이트(`https://curtain-call.cloud/`)로 가는 링크 '실제 서비스로 가기'가 있고,
  이름이 '테스트 서버 안내'인 영역이다. 시연 안내 배너는 운영과 같게 그대로 둔다. 휴대폰 폭에서는 두 줄이 될 수 있다.
  스테이징인지는 웹 서버가 `index.html`에 채운 서버 종류(7.9)로 판단하고, 운영·개발 서버·E2E에서는 보이지 않는다.
- 데이터를 불러오는 화면은 로딩, 빈 목록, 오류 상태를 모두 보여 준다.
  - 로딩 문구는 '불러오는 중입니다.'이고, 로딩·빈 목록 문구는 `role="status"` 영역에 보여 준다.
  - 오류는 7.6의 code별 안내 문구를 보여 준다(응답 없음 포함).
- 모든 API 요청은 10초 안에 응답이 없으면 끊고(`AbortController`) 응답을 받지 못한 것으로 본다. `fetch`에는 기본 시간 제한이 없어,
  응답이 오지 않으면 로딩이나 막힌 버튼이 풀리지 않기 때문이다.
- 본문에 오류 코드 표의 `code`가 없는 502·503·504도 응답을 받지 못한 것으로 본다. 백엔드가 아니라 중간 서버(개발 서버의 프록시 등)가 만든 응답이라,
  백엔드에 닿지 못했거나 처리했는지 알 수 없기 때문이다. 그 밖의 상태에서 `code`가 없으면 `INTERNAL_ERROR`로 본다([결정 0133](decisions/0133-frontend-error-fallback-v2.md)).
- 안내 문구(7.6)는 `role="alert"` 영역에 보여 준다. 단위 테스트와 E2E가 이 역할로 찾는다.
- 휴대폰 폭 360px부터 데스크톱까지 모든 화면이 가로 스크롤 없이 보인다. 좌석 배치도는 좁은 화면에서 좌석 칸이 줄어든다(최대 44px, 최소 28px.
  칸 수가 많아 최소 크기로도 들어가지 않는 배치도만 배치도 안에서 가로로 스크롤한다). 색·글꼴 등 UI 방향은 [결정 0280](decisions/0280-ui-direction-adopted.md),
  구현은 [결정 0285](decisions/0285-responsive-impl.md)에 있다.
- 일시는 한국 시간으로 `2026. 12. 20.(일) 19:00` 형식(월·일은 앞에 0을 붙이지 않고, 시·분은 두 자리)으로 보여 준다.
  예: `2027-01-15T15:30:00Z`는 `2027. 1. 16.(토) 00:30`이다. 회차 선택 화면(7.11)만 고른 날짜를 연도를 뺀 `1. 16.(토)`, 시간 버튼을 `00:30` 형식으로 쓴다. 금액은 `30,000원` 형식이다.
- **포스터**: 공연 목록, 회차 선택(7.11), 좌석 선택, 결제(예매 완료 포함), 내 예매, 예매 상세(7.12) 화면은 공연(공연 목록과 회차 선택은 작품) 응답의 `posterUrl`(5장)로 포스터를 보여 준다([결정 0300](decisions/0300-screen-redesign-adopted.md)).
  `posterUrl`이 `null`이거나(항목이 없는 응답 포함, 6.7의 저장된 결제 응답) 그림을 불러오지 못하면 기본 이미지(`/posters/default.svg`)를 보여 준다.
  여섯 화면 모두 포스터 옆(예매 상세는 포스터를 깐 배경 위 카드)에 공연 제목이 글자로 있어, 포스터는 대체 글을 비운 꾸밈 그림(`alt=""`)이다. 화면 읽기 프로그램이 제목을 두 번 읽지 않는다.
  회차 선택의 위쪽 포스터 줄(7.11)은 포스터마다 작품 제목이 이름인 링크라, 그 포스터도 꾸밈 그림이다.

### 7.6 안내 문구

프론트엔드는 아래 문구를 code별로 한 파일에 모은다.

| code | 문구 |
|---|---|
| `INVALID_INPUT` | 입력한 내용을 확인해 주세요. |
| `INVALID_CREDENTIALS` | 아이디 또는 비밀번호가 올바르지 않습니다. |
| `AUTH_REQUIRED` | 로그인이 필요합니다. (로그인 화면으로 보내면서 로그인 화면에만 보여 준다. 요청한 화면에는 그리지 않는다) |
| `PAYMENT_FAILED` | 결제가 승인되지 않았습니다. 다시 시도해 주세요. |
| `PAYMENT_GATEWAY_ERROR` | 결제 서비스에서 응답을 받지 못했습니다. 잠시 후 다시 시도해 주세요. (Issue #145에서 정함. 오류 코드 표와 문구 파일에는 백엔드 Issue #147이 더했다) |
| `REFUND_FAILED` | 환불이 처리되지 않아 예매를 취소하지 못했습니다. 다시 시도해 주세요. |
| `NOT_FOUND` | 요청한 정보를 찾을 수 없습니다. |
| `SEAT_ALREADY_HELD` | 이미 다른 고객이 선택한 좌석입니다. 다른 좌석을 선택해 주세요. |
| `HOLD_LIMIT_EXCEEDED` | 한 공연에서 최대 4석까지 예매할 수 있습니다. |
| `HOLD_EXPIRED` | 좌석 선점 시간(5분)이 지났습니다. 좌석을 다시 선택해 주세요. |
| `PERFORMANCE_STARTED` | 이미 시작된 공연이라 예매할 수 없습니다. |
| `CANCEL_DEADLINE_PASSED` | 공연 시작 20분 전부터는 현장에서만 취소할 수 있습니다. |
| `REGIFT_NOT_ALLOWED` | 선물받은 예매는 다시 선물할 수 없습니다. |
| `RECIPIENT_NOT_FOUND` | 이 닉네임의 회원을 찾을 수 없습니다. |
| `GIFT_TO_SELF` | 본인에게는 선물할 수 없습니다. |
| `USERNAME_TAKEN` | 이미 사용 중인 아이디입니다. |
| `NICKNAME_TAKEN` | 이미 사용 중인 닉네임입니다. |
| `CONNECTION_LIMIT_EXCEEDED` | 접속이 많아 실시간 좌석 반영을 잠시 쓸 수 없습니다. |
| `INTERNAL_ERROR` | 일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요. |
| (응답 없음) | 서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요. |

- 예매 상세(7.12)의 취소·선물 응답 `409 PERFORMANCE_STARTED`에는 위 문구('예매할 수 없습니다')를 쓰지 않고 `CLOSED` 안내 '시작한 공연은 취소하거나 선물할 수 없습니다.'를 보여 준다.
  예매 상세 화면에 맞지 않기 때문이다.
- 선물 창(7.12)의 `409 HOLD_LIMIT_EXCEEDED`에는 위 문구를 쓰지 않고 '받는 분이 이 공연에서 가질 수 있는 좌석(4석)을 넘어 선물할 수 없습니다.'를 보여 준다. 내 한도가 아니라 받는 사람의 한도이기 때문이다.
- 새 문구 세 개(`REGIFT_NOT_ALLOWED`, `RECIPIENT_NOT_FOUND`, `GIFT_TO_SELF`)는 Issue #110에서 정했고, 프론트엔드 문구 파일에는 백엔드 Issue #112가 오류 코드 표와 함께 더했다(6.15).
- `CONNECTION_LIMIT_EXCEEDED`(좌석 알림의 연결 수 한도, 6.16)의 문구는 Issue #118에서 정했다. 오류 코드 표와 문구 파일을 맞추려고 두며, 좌석 선택 화면은 이 문구를 보여 주지 못한다.
  브라우저(EventSource)가 거절 응답의 본문을 읽지 못해 화면은 대신 끊김 안내(7.2)를 보여 준다. 문구 파일에는 백엔드 Issue #120이 오류 코드 표와 함께 더했다.
- `PAYMENT_GATEWAY_ERROR`(6.7, 6.13)의 문구는 Issue #145에서 정했다([결정 0570](decisions/0570-toss-payment-adopted.md)의 7번). 결제 화면은 토스 결제창을 열지 못했을 때도 이 문구를 쓴다(7.3).
  예매 상세의 취소 응답이 이 코드면 '그 밖의 오류'처럼 이 문구를 보여 주고 다시 취소할 수 있다(7.12).
- 결제 화면(7.3)의 '결제를 취소했습니다.', 결제 승인 응답의 선점 만료 문구 '좌석 선점 시간(5분)이 지나 결제하지 않았습니다. 좌석을 다시 선택해 주세요.',
  '테스트 결제라 실제로 돈이 나가지 않습니다.', 가짜 결제창의 글은 code에 매인 문구가 아니거나 한 화면에만 쓰는 문구라서 7.3에 둔다.
- 좌석 선택 화면의 '{좌석} 좌석을 다른 고객이 먼저 선택해 선택에서 뺐습니다.'와 끊김 안내 '실시간 좌석 반영이 끊겼습니다. 다시 연결하는 중입니다.'는 code에 매인 문구가 아니라서 7.2에 둔다.

### 7.7 공연 목록

`GET /api/works`로 작품을 API가 준 순서(가장 이른 회차순)대로 작품마다 카드 하나로 보여 준다([결정 0343](decisions/0343-works-flow-cgv-adopted.md), [0350](decisions/0350-work-switcher-adopted.md)). 로그인이 필요 없다.
공개 API이므로 저장된 토큰이 있어도 붙이지 않는다(3장, R6). 시작한 회차와 회차가 모두 시작한 작품은 서버가 거른다(R7). 화면은 받은 순서 그대로 보여 주고 다시 정렬하지 않는다.

- 화면 제목은 '공연 목록'이다. 작품 카드에는 포스터(7.5 '포스터')와 제목만 둔다. 일시, 장소, 가격은 작품 화면(7.11)에서 본다.
- 카드 전체가 그 작품의 작품 화면(`/works/{workId}`) 링크다. 포스터도 링크 안에 있지만 대체 글이 없어 링크 이름은 작품 제목뿐이다.
- 포스터는 다섯 화면 중 가장 크다. 휴대폰 폭에서는 왼쪽 포스터·오른쪽 제목의 목록형, 넓은 화면(48rem 이상)에서는 포스터가 위·제목이 아래인 카드를
  여러 열(3열, 64rem 이상은 4열)로 놓는다([결정 0301](decisions/0301-screen-redesign-layout.md)).
- 작품이 없으면 '예정된 공연이 없습니다.'를 보여 준다. 로딩과 오류는 7.5를 따른다.

### 7.8 공통 헤더와 로그아웃

- 모든 화면 위(시연 안내 배너 아래, 7.5)에 '커튼콜'(공연 목록 `/` 링크), '내 예매'(`/reservations` 링크)를 둔다.
  로그인 전에는 '로그인' 링크와 그 옆의 '회원가입' 링크(`/signup`), 로그인 뒤에는 "OO님"(저장된 닉네임)과 '로그아웃' 버튼을 둔다.
- 로그인, 가입, 로그아웃, `AUTH_REQUIRED`(3.3)로 토큰이 바뀌면 '로그인'·'회원가입'과 "OO님"·'로그아웃'이 바로 바뀐다.
- "OO님"은 로그인·가입 응답의 `nickname`을 토큰과 함께 저장해 보여 준다(내 정보 API는 없다, 6.1).
  - 로그아웃하거나 `AUTH_REQUIRED`를 받으면 토큰과 함께 닉네임도 지운다.
  - 저장된 닉네임이 없으면(이 기능을 배포하기 전에 로그인하고 다시 로그인하지 않음) "OO님" 없이 '로그아웃'만 보인다.
  - 헤더가 한 줄에 들어가지 않는 좁은 화면에서는 닉네임만 '…'으로 줄이고 '님'은 남긴다(예: '커튼콜을사랑…님'). 넓은 화면에서는 줄이지 않는다.
    전체 닉네임은 마우스를 올리면 보이고, 화면 읽기 프로그램은 줄이지 않은 "OO님"을 읽는다([결정 0291](decisions/0291-header-nickname-impl.md)).
- 로그인 전에 '내 예매'를 누르면 다른 로그인 필요 화면처럼 `/login`으로 보내고, 로그인하면 내 예매로 돌아온다(7.1, R6).
- '로그인'으로 로그인하면 보던 화면(쿼리 포함)으로 돌아온다.
- 휴대폰 폭(360px)에서도 메뉴를 접지 않고(햄버거 메뉴 없이) '커튼콜'과 메뉴를 한 줄에 둔다([결정 0281](decisions/0281-mobile-header-one-row.md)).
- 로그인 화면에도 헤더를 보여 준다. '로그인' 링크는 지금 화면으로 표시(`aria-current="page"`)하고,
  눌러도 가드나 `AUTH_REQUIRED` 처리가 넘긴 돌아갈 화면을 잃지 않는다.
  회원가입 화면에서는 '회원가입' 링크를 지금 화면으로 표시한다. 두 화면에서 헤더의 '로그인'·'회원가입'도 그 화면이 받은 돌아갈 화면을 넘긴다(7.10).
- '로그아웃'은 서버 API 없이 저장된 토큰을 지우고 공연 목록(`/`)으로 보낸다. 안내 문구는 보여 주지 않는다.
- 결제 화면에서 헤더로 이동하거나 로그아웃할 때의 선점 해제는 7.3을 따른다. 로그아웃은 해제한 뒤 토큰을 지우고, 결제 요청 중에는 로그아웃도 막힌다.

### 7.9 운영 웹 서버(같은 출처)

운영에서는 `frontend/Dockerfile`로 만든 웹 이미지(Caddy)가 화면과 API를 한 출처로 내준다([결정 0220](decisions/0220-deploy-prep-frontend-adopted.md), [0223](decisions/0223-frontend-image-impl.md)).

- 화면 경로(`/performances/7` 등)는 파일이 없어도 `index.html`을 준다. 새로 고침해도 화면이 뜬다. 빌드 산출물(`/assets`)은 파일 그대로 주고 없으면 404다.
- 공연 포스터(`/posters/...`, 공연 응답의 `posterUrl`)는 파일 그대로 주고, 없는 파일은 `index.html`로 대체하지 않고 404다.
  화면은 `posterUrl`이 `null`이거나 불러오지 못한 포스터를 기본 이미지(`/posters/default.svg`)로 바꾼다([결정 0286](decisions/0286-poster-files-impl.md)).
- `/api`로 시작하는 요청만 경로를 바꾸지 않고 백엔드로 넘긴다. `/actuator` 등 그 밖의 경로는 넘기지 않는다.
  백엔드에 닿지 못하면 웹 서버가 본문에 `code`가 없는 502를 주고, 화면은 응답 없음으로 본다(7.5).
- 사이트 주소(도메인)를 주면 HTTPS 인증서를 자동으로 받고 갱신하며, HTTP 요청은 HTTPS로 보낸다.
- 모든 응답에 `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`를 하나씩 붙인다([결정 0222](decisions/0222-frontend-deploy-prep-recommended.md)).
- 운영 서버와 스테이징 서버는 같은 웹 이미지를 쓰고 서버 종류(`CURTAINCALL_ENVIRONMENT`, 기본 `production`)만 다르다([결정 0564](decisions/0564-staging-web-server-impl.md)).
  웹 서버는 `index.html`의 `<meta name="curtaincall-environment">`를 서버 종류로 채운다(화면은 이 값이 `staging`일 때 스테이징 안내 배너를 보여 준다, 7.5).
  `staging`이면 모든 응답(화면, 산출물, 포스터, API, 오류)에 `X-Robots-Tag: noindex, nofollow`를 하나 붙여 검색 엔진에 나오지 않게 한다.
  `robots.txt`로 수집을 막지는 않는다(막으면 검색 엔진이 이 헤더를 읽지 못한다). 운영 응답에는 이 헤더가 없다.
- 개발 서버(Vite)는 지금처럼 `/api`를 백엔드로 프록시한다. 코드는 어느 쪽이든 `/api`로 시작하는 상대 경로만 쓴다.
- 좌석 알림(6.16, R11)의 응답(`text/event-stream`)은 모아 두거나 압축하지 않고 백엔드가 보내는 대로 바로 화면에 흘려보낸다. 오래 열린 연결을 시간 제한으로 끊지 않는다.
  중간에서 모아 두면 알림이 늦게 가고, 연결이 열린 것을 화면이 늦게 알아 맞추기(7.2)가 늦어진다. 개발 서버(Vite)의 `/api` 프록시도 같다(E2E는 개발 서버로 돈다). 설정은 [결정 0442](decisions/0442-seat-event-screen.md)다.
- 배포로 백엔드를 바꾸는 동안([결정 0241](decisions/0241-deploy-downtime-allowed.md)) 좌석 알림 연결이 끊긴다. 화면은 7.2대로 다시 연결하고, 끊긴 지 5초가 넘으면 끊김 안내를 보여 준다.

### 7.10 회원가입

`POST /api/auth/signup`(6.11)으로 가입한다. 경로는 `/signup`이고 로그인이 필요 없다. 정책은 3단계([결정 0270](decisions/0270-signup-nickname-poster-adopted.md))와
Issue [#87](https://github.com/Rasit-NP/curtain-call/issues/87)에서 사람이 정했다([결정 0290](decisions/0290-signup-screen-adopted.md)). 구현은 [결정 0292](decisions/0292-signup-screen-impl.md)다.

- 화면 제목은 '회원가입'이다. 칸은 '아이디', '비밀번호', '비밀번호 확인', '닉네임'이고 버튼은 '가입하기'다.
  가입하기 아래에 '이미 계정이 있으신가요? 로그인' 링크(`/login`)를 둔다. 약관·개인정보 동의 체크, 비밀번호 보기 버튼, 비밀번호 강도 표시는 두지 않는다.
- 비밀번호 확인은 화면에서만 비교하고 보내지 않는다. 요청 본문은 `{ username, password, nickname }`이다.
- 칸 아래에 규칙 안내를 늘 회색 글자로 보여 준다(비밀번호 확인 칸에는 없다).

  | 칸 | 안내 |
  |---|---|
  | 아이디 | 영문 소문자로 시작, 영문 소문자·숫자·-·_ 4~20자 |
  | 비밀번호 | 영문·숫자·특수문자 8~64자(공백 제외) |
  | 닉네임 | 한글·영문·숫자 2~10자 |

- 화면도 6.11과 같은 규칙으로 먼저 검사한다. 규칙에 맞지 않으면 안내 글자를 빨간색(오류)으로 바꾼다. 다음 경우에는 따로 문구를 안내 글자 아래에 보여 준다(안내 글자는 회색 그대로).

  | 경우 | 문구 |
  |---|---|
  | 빈칸 | '아이디를 입력해 주세요.'(칸마다 이름만 바뀐다: '비밀번호를', '비밀번호 확인을', '닉네임을') |
  | 아이디에 대문자 | 아이디에는 대문자를 쓸 수 없습니다. |
  | 비밀번호에 한글(자모 포함) | 비밀번호에 한글이 들어 있습니다. 한/영 전환을 확인해 주세요. |
  | 비밀번호가 아이디와 같음 | 아이디와 다른 비밀번호를 입력해 주세요. |
  | 비밀번호 확인이 다름 | 비밀번호가 일치하지 않습니다. |

- 검사 시점: 칸을 떠날 때 그 칸을 검사해 문구를 보여 준다. '가입하기'를 누르면 모든 칸을 검사하고, 틀린 칸이 있으면 요청하지 않고 첫 번째로 틀린 칸으로 커서를 옮긴다.
  문구가 뜬 칸은 고치는 동안 바로 다시 검사해, 맞으면 문구가 사라진다(그 뒤에는 다시 칸을 떠날 때 검사한다).
  다른 칸에 따라 맞고 틀리는 칸(비밀번호와 아이디, 비밀번호 확인과 비밀번호)도 문구가 떠 있으면 다른 칸을 고칠 때 다시 검사한다.
- 서버 오류:
  - `409 USERNAME_TAKEN`·`NICKNAME_TAKEN`(R8)은 그 칸('아이디' 또는 '닉네임') 아래에 7.6의 문구를 보여 주고 커서를 그 칸으로 옮긴다.
    그 칸을 고치면 문구가 사라진다. 다른 칸을 고치거나 칸을 떠나는 것으로는 사라지지 않는다.
  - 그 밖의 오류(`400 INVALID_INPUT`, `500`, 응답 없음 등)는 로그인 화면처럼 가입하기 버튼 위 한 곳(`role="alert"`)에 7.6의 문구를 보여 준다.
  - 다시 '가입하기'를 누르면 이전 서버 문구를 지운다.
- 성공(`201`): 토큰과 닉네임을 저장하고(곧바로 로그인, 헤더가 바뀐다) 돌아갈 화면으로, 없으면 공연 목록(`/`)으로 간다.
- 가입 요청 중에는 가입하기 버튼을 누를 수 없고 두 번 제출되지 않는다. 요청 중에 화면을 떠났는데 나중에 성공 응답이 오면
  토큰과 닉네임은 저장하고 화면은 옮기지 않는다(로그인과 같다, [결정 0132](decisions/0132-frontend-late-responses-and-auth-notice.md)).
- 돌아갈 화면: 로그인 화면과 같은 값(가드나 `AUTH_REQUIRED` 처리가 넘긴 화면)을 쓴다. 두 화면 사이의 링크(화면 아래 링크와 헤더의 '로그인'·'회원가입')는
  돌아갈 화면을 넘겨, 어느 쪽으로 오가도 가입이나 로그인을 마치면 원래 보던 화면으로 돌아간다. '로그인이 필요합니다.' 안내는 넘기지 않는다.
  다른 화면에서 헤더의 '회원가입'을 누르면 그 화면(쿼리 포함)이 돌아갈 화면이다.
- 로그인한 상태로 `/signup`에 오면 공연 목록(`/`)으로 보낸다(들어올 때만 본다).

### 7.11 작품 화면(회차 선택)

공연 목록 → 작품 화면 → 좌석 선택 순서로 회차를 고른다(CGV 앱의 예매처럼, [결정 0350](decisions/0350-work-switcher-adopted.md)).
경로는 `/works/:workId`이고 로그인이 필요 없다. `GET /api/works`(공개, 토큰을 붙이지 않는다, R6)의 응답에서 주소의 작품을 찾아 그린다. 작품 하나만 주는 API는 없다.

- 화면 제목은 '회차 선택'이다. 그 아래에 위쪽 포스터 줄, 그 아래에 작품 제목을 둔다.
- **포스터 줄**: 모든 작품의 포스터를 서버가 준 순서(공연 목록과 같은 가장 이른 회차순)로 한 줄에 둔다. 지금 작품의 포스터는 크게, 강조색 테두리로 두고, 다른 작품은 작게 옆에 둔다.
  다른 작품의 제목은 글자로 보이지 않는다. 관람 등급·러닝타임은 없다([결정 0350](decisions/0350-work-switcher-adopted.md), 모양은 [0351](decisions/0351-work-switcher-layout.md)).
  - 포스터가 줄에 다 들어가지 않으면 줄 안에서만 옆으로 넘긴다(화면 전체에는 가로 스크롤이 없다). 넓은 화면(48rem 이상)에서는 줄이 넘칠 때만 양옆에 화살표 버튼('이전 작품 보기', '다음 작품 보기')을 두고,
    끝에 닿은 쪽은 흐리게 두고 누를 수 없다(키보드 초점은 반대쪽 화살표로 옮긴다). 휴대폰 폭에서는 화살표 없이 밀어서 넘긴다.
    터치 화면은 스크롤 막대를 숨기고, 마우스로 쓰는 화면은 얇은 스크롤 막대를 남긴다(화살표가 없는 좁은 창에서도 넘길 수 있다).
  - 줄은 이름이 '작품'인 navigation이고, 포스터마다 그 작품의 작품 화면 링크다. 링크 이름은 작품 제목이고, 지금 작품은 `aria-current="page"`다. 포스터 그림은 꾸밈 그림이다(7.5).
  - 다른 작품의 포스터를 누르면 그 작품의 작품 화면(`/works/{workId}?date=…`)으로 바뀌고 방문 기록에 쌓인다. 지금 고른 날짜에 그 작품의 회차가 있으면 그 날짜를 유지하고, 없으면 그 작품의 가장 이른 날을 고른다.
    지금 작품의 포스터를 다시 눌러도 기록에 쌓이지 않는다.
- **날짜 띠**: 그 작품의 회차가 있는 한국 날짜만 날짜순으로 버튼 하나씩 둔다. 회차가 없는 날은 넣지 않는다.
  주소의 날짜(`?date=2026-12-02`, 한국 날짜)가 골라져 있고, 주소에 날짜가 없거나 잘못됐거나 그날 회차가 없으면 가장 이른 날이 골라져 있다(오류 문구 없음).
  - 버튼 글자는 위에 요일(작게), 아래에 일(크게, 두 자리 `02`) 두 줄이다. 달이 바뀌는 날짜만 일 자리에 `12.1`처럼 달을 붙이고, 첫 날짜에는 붙이지 않는다
    (몇 월인지는 아래의 고른 날짜 `11. 30.(월)`로 안다). 오늘(한국 날짜, 기기 시계)이면 요일 자리에 '오늘'을 쓴다([결정 0346](decisions/0346-date-strip-two-lines-adopted.md)).
  - 버튼은 테두리 없이 글자만 두고, 고른 날짜만 강조색으로 채운다.
  - 버튼의 접근성 이름은 `11. 30.(월)`(오늘이면 `11. 30.(월) 오늘`)이고, 고른 날짜는 `aria-pressed="true"`다([결정 0344](decisions/0344-works-page-layout.md)).
  - 날짜가 많으면 다음 줄로 넘긴다. 접거나 '더 보기'를 두지 않고, 360px에서도 가로 스크롤이 없다.
  - 날짜를 누르면 그 날짜를 주소에 담되 방문 기록에는 쌓지 않는다(뒤로가기가 날짜를 하나씩 되돌리지 않고 앞 화면으로 간다).
- **시간 버튼**: 날짜 띠 아래에 고른 날짜를 `11. 30.(월)` 형식으로 쓰고, 그날의 회차를 시간순으로 `19:30` 형식의 버튼으로 둔다.
  - 누르면 그 회차의 좌석 선택 화면(`/performances/{performanceId}`)으로 간다. 로그인하지 않았으면 로그인 화면을 거쳐 그 회차로 돌아온다(7.1, R6).
  - **남은 좌석 수**: 시간 아래에 그 회차의 `remainingSeats`·`totalSeats`(6.12)를 `76/100석`(남은 좌석/전체 좌석) 형식으로 쓴다.
    남은 좌석이 0이면 `0/100석` 대신 `매진`이라 쓴다([결정 0490](decisions/0490-remaining-seats-adopted.md), Issue #127에서 사람이 정함).
    - `매진` 버튼도 누를 수 있고, 누르면 다른 시간 버튼처럼 좌석 선택 화면으로 간다. 결제 중이던 좌석이 풀리면 좌석 선택 화면의 실시간 반영(7.2, R11)으로 고를 수 있다.
    - 숫자는 작품 화면을 열 때 불러온 값 그대로다. 화면은 기기 시계로 다시 세지 않는다(R3·R9의 판정은 서버가 한다). 화면을 연 채로는 바뀌지 않고(8장),
      좌석 선택 화면에서 뒤로 돌아오면 작품 목록을 다시 불러와 새 값을 보여 준다. 날짜나 작품을 바꿀 때는 다시 불러오지 않는다(아래 '뒤로가기').
    - 좌석 수는 장소·가격보다 한 단계 큰 글자이고, 남은 좌석 숫자(`76`)만 진하고 굵게, `/100석`은 회색으로 쓴다. `매진`은 같은 크기의 강조색 글자다([결정 0492](decisions/0492-remaining-seats-bold-number.md)).
      버튼을 흐리게 하지 않는다. 모든 회차가 같은 모양이고, 매진 임박 강조(색·문구)는 두지 않는다.
  - 접근성 이름은 날짜와 버튼의 글자이고, 좌석 수는 남은 좌석과 전체 좌석을 풀어 쓴다(예: '11. 30.(월) 19:30 76/100석(남은 좌석 76석, 전체 100석)', 매진이면 '11. 30.(월) 14:00 매진').
    링크만 모아 듣는 화면 읽기 프로그램 사용자도 어느 날의 회차인지, 두 숫자 중 어느 것이 남은 좌석인지 안다.
  - 공연 목록의 작품 카드와 날짜 버튼에는 좌석 수·매진을 쓰지 않는다.
- **장소·가격**: 그 작품의 회차가 모두 같은 장소·가격이면 작품 제목 아래에 한 번 쓴다. 장소나 가격이 하나라도 다르면 거기에는 쓰지 않고,
  시간 버튼마다 그 회차의 장소·가격을 남은 좌석 수 아래에 함께 쓴다(접근성 이름에도 붙는다). 공연장별로 시간을 묶지 않는다.
- **뒤로가기**: 고른 날짜가 주소에 있으므로, 작품을 바꾼 뒤 뒤로가기를 하면 이전 작품과 그때 고른 날짜로, 시간을 눌러 좌석 선택 화면에 갔다가 뒤로 돌아오면 고른 날짜 그대로다.
  작품을 바꿔도 작품 목록을 다시 불러오지 않는다(로딩 문구 없음, 누른 포스터에 키보드 초점이 남는다).
- 없는 작품 번호(숫자가 아닌 주소 포함)이거나 회차가 모두 시작해 목록에 없는 작품이면 7.6의 `NOT_FOUND` 문구('요청한 정보를 찾을 수 없습니다.')를
  `role="alert"`로 보여 주고 '공연 목록' 링크(`/`)를 둔다. 로딩과 그 밖의 오류는 7.5를 따른다('공연 목록' 링크 없음). 이때는 포스터 줄도 두지 않는다.
- 작품 정보는 제목·포스터와 회차의 장소·가격뿐이다(소개, 러닝타임, 관람 연령은 없다). 달력은 두지 않는다.

### 7.12 예매 상세

내 예매(7.4)에서 예매를 누르면 오는 화면이다. 경로는 `/reservations/:reservationId`이고 로그인이 필요하다(R6). `GET /api/reservations/{reservationId}`(6.14)로 불러온다.
정책과 문구는 Issue [#102](https://github.com/Rasit-NP/curtain-call/issues/102)에서 사람이 정했다([결정 0360](decisions/0360-reservation-cancel-adopted.md)). 세부는 [결정 0362](decisions/0362-cancel-internal-states.md)다.
선물(R10)의 정책과 문구는 Issue [#110](https://github.com/Rasit-NP/curtain-call/issues/110)에서 사람이 정했고([결정 0400](decisions/0400-gift-adopted.md)), 세부는 [결정 0402](decisions/0402-gift-internal-and-api-details.md)다.

- 화면 제목은 '예매 상세'다.
- **티켓 카드**: 사람이 보여 준 CGV 앱의 모바일 티켓 화면을 참고한 짜임이다. 색과 글꼴은 지금 디자인([결정 0280](decisions/0280-ui-direction-adopted.md))을 따른다.
  - 포스터(7.5 '포스터')를 흐리게 깐 배경 위에 티켓 카드 하나를 둔다.
  - 카드 위쪽에 `예매번호 2026-1201-4839-2071`, 가운데에 큰 공연 제목, 그 아래에 일시를 크게(7.5 형식, `2026. 12. 20.(일) 19:00`) 쓴다.
  - 선물받은 예매(`giftedBy`가 있음)면 예매번호 아래(공연 제목 위)에 '{보낸 사람 닉네임}님이 보낸 선물'을 쓴다(R10).
  - 그 아래에 항목 이름과 값을 한 줄씩 쓴다: `장소 대학로 커튼홀`, `매수 2매`, `좌석 A1, A2`, `금액 60,000원`. 내 예매(7.4)·결제(7.3)의 `좌석`·`금액`과 같은 꼴이다.
    매수는 좌석 수이고, 좌석은 API가 준 순서대로 표시 이름을 쉼표로 잇는다(7.4와 같다).
  - 카드 아래 가장자리는 절취선처럼 톱니 모양이다.
  - 넣지 않는 것: 관람 등급·종료 시각·관 이름(결정 0330대로 작품 정보는 제목·포스터·장소·가격만).
  - QR 코드는 아직 없다. 로드맵 3의 5단계(입장 QR 코드와 직원용 입장 처리)에서 정한다([결정 0550](decisions/0550-roadmap3-scope-change.md)).
- 카드 밑에 버튼 세 개('예매 취소', '좌석 보기', '선물하기')를 가로 한 줄로 둔다(360px에서도 한 줄). 화면 맨 아래에는 안내 문구 목록을 늘 보여 준다.
  - 공연 시작 20분 전까지 이 화면에서 예매를 취소할 수 있습니다.
  - 공연 시작 20분 전부터 공연 시작 전까지는 현장에서 취소할 수 있습니다.
  - 취소하면 결제 금액 전액이 환불됩니다.
  - 공연 시작 전까지 다른 회원에게 닉네임으로 예매를 선물할 수 있습니다. 선물받은 예매는 다시 선물할 수 없습니다.
- **'예매 취소'·'선물하기' 버튼**은 응답의 `cancellation`(2.2)과 `giftedBy`(5장)로 정한다. 누를 수 없을 때도 버튼은 남긴다(7.3의 만료된 선점과 같은 방식). '좌석 보기'는 늘 누를 수 있다.

  | `cancellation` | `giftedBy` | '예매 취소' | '선물하기' | 안내(`role="alert"`, 버튼 아래) |
  |---|---|---|---|---|
  | `AVAILABLE` | `null` | 누를 수 있다 | 누를 수 있다 | 없음 |
  | `AVAILABLE` | 있음 | 누를 수 있다 | 누를 수 없다 | 선물받은 예매는 다시 선물할 수 없습니다. |
  | `ON_SITE` | `null` | 누를 수 없다 | 누를 수 있다 | 공연 시작 20분 전부터는 현장에서만 취소할 수 있습니다. |
  | `ON_SITE` | 있음 | 누를 수 없다 | 누를 수 없다 | 위 두 안내를 현장 취소 안내, 다시 선물 안내 순서로 두 줄 |
  | `CLOSED` | 상관없음 | 누를 수 없다 | 누를 수 없다 | 시작한 공연은 취소하거나 선물할 수 없습니다. (이 안내 하나만) |

  화면을 열어 둔 채 시간이 지나도 `cancellation`을 다시 판정하지 않는다(기기 시계로 판단하지 않는다). 마감이나 시작 시각이 지난 뒤 누르면 아래 `409` 처리대로 바뀐다.
- **확인 창**: '예매 취소'를 누르면 앱 안의 확인 창(브라우저 기본 창이 아님, `role="dialog"`)을 연다.
  - 제목은 '예매를 취소할까요?'이고, 내용은 공연 제목, `일시 · 장소`(7.5 형식), `좌석 A1, A2`, `환불 금액 60,000원`(예매의 `amount`)이다. 버튼은 '예매 취소'와 '닫기'다.
  - 선물받은 예매면 `환불 금액` 아래에 '환불은 결제한 {보낸 사람 닉네임}님에게 됩니다.'를 더한다(R10).
  - '닫기'는 창만 닫는다. 창의 '예매 취소'가 `POST /api/reservations/{reservationId}/cancel`(6.13)을 보낸다. 자동으로 다시 보내지 않는다.
  - 요청 중에는 창의 두 버튼을 누를 수 없고 '예매를 취소하는 중입니다.'(`role="status"`)를 보여 준다.
    화면을 떠나는 것은 막지 않는다(취소는 서버에서 끝나고, 다시 보내도 `204`다, 6.13).
- **취소 응답별 처리**: `204`가 아닌 응답은 모두 확인 창을 닫고 상세 화면(버튼 아래)에 보여 준다(Issue #102 세션에서 사람이 정함).
  - `204`: 내 예매(`/reservations`)로 옮기고 '예매를 취소했습니다. 60,000원이 환불됩니다.'를 보여 준다(7.4).
    선물받은 예매면 '예매를 취소했습니다. 결제한 {보낸 사람 닉네임}님에게 60,000원이 환불됩니다.'다.
    지금 기록을 바꿔(replace) 뒤로가기가 취소한 예매의 상세로 돌아가지 않게 한다.
  - `402 REFUND_FAILED`: 7.6 문구를 보여 준다. 다시 취소할 수 있다.
  - `409 CANCEL_DEADLINE_PASSED`: `ON_SITE`와 같이 보여 준다(버튼을 누를 수 없고 현장 취소 안내).
  - `409 PERFORMANCE_STARTED`: `CLOSED`와 같이 보여 준다(두 버튼을 누를 수 없고 '시작한 공연은 취소하거나 선물할 수 없습니다.'). 7.6의 '예매할 수 없습니다' 문구는 쓰지 않는다.
  - `404 NOT_FOUND`: 7.6 문구와 '내 예매' 링크(`/reservations`)를 보여 준다.
  - 그 밖의 오류와 응답 없음: 7.6 문구를 보여 준다. 다시 취소할 수 있다(이미 취소됐으면 `204`).
  - `401 AUTH_REQUIRED`: 화면에서 따로 처리하지 않고 공통 처리(3.3)가 맡는다.
  - 다시 '예매 취소'를 누르면 이전 응답의 안내 문구를 지운다.
  - 요청 중에 화면을 떠났는데 나중에 응답이 오면 화면을 옮기지 않는다([결정 0132](decisions/0132-frontend-late-responses-and-auth-notice.md)와 같다). 취소가 됐으면 내 예매에서 빠져 있다.
- **'좌석 보기'**: 상세 화면 위의 창(`role="dialog"`)에 공연장 배치도를 연다. 제목 '좌석 보기', 배치도 위 '무대', 좌석 격자(`seatMap`, 2.1 '좌석 위치'), 범례 '내 좌석', 버튼 '닫기'를 둔다.
  - 내 좌석(`seats`의 `id`)만 강조하고, 다른 좌석은 상태 없이 모두 같은 모양으로 둔다(다른 사용자가 산 좌석을 드러내지 않는다, 5장). 좌석은 누를 수 없다.
  - 좌석 안에는 표시 이름(`A3`)을 쓰고, 내 좌석의 접근성 이름은 `{표시 이름} 내 좌석`이다.
  - 배치도는 좌석 선택(7.2, 7.5)과 같은 규칙으로 좁은 화면에서 좌석 칸을 줄인다. 공연이 시작한 뒤에도 볼 수 있다.
- **선물 창**: '선물하기'를 누르면 앱 안의 창(`role="dialog"`, [결정 0380](decisions/0380-app-dialog-a11y.md))을 두 단계로 연다(R10, 6.15).
  - 1단계: 제목 '예매 선물하기', 칸 '받는 분 닉네임', 버튼 '다음'과 '닫기'. 칸 아래에 '한글·영문·숫자 2~10자'를 늘 회색 글자로 보여 준다(회원가입의 닉네임 칸과 같다, 7.10).
    '다음'을 누르면 화면이 닉네임 규칙(6.11)을 먼저 검사하고, 틀렸으면 요청 없이 1단계에 머물러 칸에 커서를 둔다. 빈칸이면 안내 글자 아래에 '받는 분 닉네임을 입력해 주세요.'를 보여 주고(안내 글자는 회색 그대로),
    규칙에 맞지 않으면 안내 글자를 빨간색(오류)으로 바꾼다. 문구가 뜬 뒤에는 칸을 고치는 동안 바로 다시 검사해 맞으면 문구가 사라진다(7.10과 같다, Issue #110 세션에서 사람이 정함).
    규칙에 맞으면 서버에 묻지 않고 2단계로 간다.
  - 2단계: 제목 '{닉네임}님에게 선물할까요?'({닉네임}은 입력한 값을 NFC로 바꾼 것), 내용은 공연 제목, `일시 · 장소`(7.5 형식), `좌석 A1, A2`와
    안내 '선물하면 내 예매에서 빠지고 되돌릴 수 없습니다. 받는 분이 예매를 취소하면 결제 금액은 내게 환불됩니다.'다. 버튼은 '선물하기'와 '이전'이다.
    '이전'은 입력한 닉네임을 그대로 둔 1단계로 돌아간다.
  - '닫기'와 Esc는 요청 없이 창을 닫는다. 다시 열면 빈 칸의 1단계부터다.
  - 창의 '선물하기'가 `POST /api/reservations/{reservationId}/gift`(6.15, 본문 `recipientNickname`)를 보낸다. 자동으로 다시 보내지 않는다.
  - 요청 중에는 창의 두 버튼을 누를 수 없고 '예매를 선물하는 중입니다.'(`role="status"`)를 보여 주며 Esc로도 닫히지 않는다(결정 0380).
    화면을 떠나는 것은 막지 않는다(선물은 서버에서 끝나고, 같은 받는 분으로 다시 보내도 `204`다, 6.15).
  - 초점: 1단계를 열거나 1단계로 돌아오면 닉네임 칸, 2단계로 가면 '이전'(되돌리기 쉬운 쪽, 결정 0380의 확인 창과 같은 생각)에 둔다. 창이 닫히면 결정 0380대로 옮긴다.
- **선물 응답별 처리**(Issue #110):
  - `204`: 내 예매(`/reservations`)로 옮기고 '{닉네임}님에게 예매를 선물했습니다.'를 보여 준다(7.4). 지금 기록을 바꿔(replace) 뒤로가기가 선물한 예매의 상세(이제 `404`)로 돌아가지 않게 한다.
  - `404 RECIPIENT_NOT_FOUND`·`400 GIFT_TO_SELF`·`409 HOLD_LIMIT_EXCEEDED`: 입력한 닉네임을 그대로 둔 1단계로 돌아가 닉네임 칸 아래(안내 글자 아래)에 문구를 보여 준다.
    앞의 둘은 7.6 문구, `HOLD_LIMIT_EXCEEDED`는 '받는 분이 이 공연에서 가질 수 있는 좌석(4석)을 넘어 선물할 수 없습니다.'(7.6 아래)다. 칸을 고치면 문구가 사라진다(회원가입의 서버 오류와 같다, 7.10).
  - `409 PERFORMANCE_STARTED`: 창을 닫고 `CLOSED`와 같이 보여 준다(두 버튼을 누를 수 없고 '시작한 공연은 취소하거나 선물할 수 없습니다.').
  - `409 REGIFT_NOT_ALLOWED`: 창을 닫고 선물받은 예매처럼 '선물하기'를 누를 수 없게 하고 '선물받은 예매는 다시 선물할 수 없습니다.'를 보여 준다. 보낸 사람을 모르므로 '…님이 보낸 선물'은 쓰지 않는다.
  - `404 NOT_FOUND`: 창을 닫고 7.6 문구와 '내 예매' 링크(`/reservations`)를 보여 준다(취소의 `404`와 같은 자리).
  - 그 밖의 오류와 응답 없음: 창의 2단계에 머물러 창 안(버튼 위)에 7.6 문구를 보여 주고 '선물하기'를 다시 누를 수 있다(이미 같은 받는 분에게 선물됐으면 `204`).
    다시 누르면 이 문구를 지운다(Issue #110 세션에서 사람이 정함).
  - `401 AUTH_REQUIRED`: 화면에서 따로 처리하지 않고 공통 처리(3.3)가 맡는다.
  - 요청 중에 화면을 떠났는데 나중에 응답이 오면 화면을 옮기지 않는다([결정 0132](decisions/0132-frontend-late-responses-and-auth-notice.md)와 같다). 선물이 됐으면 내 예매에서 빠져 있다.
- 로딩과 오류는 7.5를 따른다. 상세가 `404 NOT_FOUND`(없는 예매, 다른 사용자의 예매(선물한 예매 포함), 취소한 예매)면 7.6 문구와 '내 예매' 링크(`/reservations`)를 보여 주고, 카드와 버튼은 보여 주지 않는다.
  그 밖의 오류는 문구만 보여 준다. `401 AUTH_REQUIRED`는 공통 처리(3.3)가 맡는다.

## 8. 만들지 않는 것

- 규칙에 없어 두지 않는 것: 선점 시간 연장, 좌석 등급별 가격,
  화면에서 서버의 결제 승인 거절이나 환불 거절을 일으키는 방법(가짜 결제창의 '카드 거절'은 결제창 단계의 거절이다, 7.3), 내 선점 목록 API. 필요하면 새 Issue에서 사람이 정한다.
  - 내 선점 목록 API가 없으므로, 창을 닫았다가 5분 안에 돌아오면 내 좌석도 '선택 불가'로 보이고 보유 좌석 수에 들어간다. 5분 뒤 만료로 풀린다.
- 예매 취소(R9, 6.13, 7.12)에서 만들지 않는 것([결정 0360](decisions/0360-reservation-cancel-adopted.md)):
  - 부분 취소(좌석 일부만 취소), 취소 수수료, 현장 취소 기능. 시작 20분 전부터 시작 전까지는 화면이 현장 취소를 안내할 뿐이고, 현장 취소를 처리하는 API·화면은 없다.
  - 취소한 예매의 목록·상세(취소 내역). 취소한 예매는 내 예매에서 빠진다.
  - QR 코드: 로드맵 2까지는 입장 확인 기능이 없어 보이기만 하므로 넣지 않았다. 로드맵 3의 5단계에서 입장 처리와 함께 만든다([결정 0550](decisions/0550-roadmap3-scope-change.md)).
  - 예매 상세의 관람 등급·종료 시각·관 이름: 작품 정보는 제목·포스터·장소·가격뿐이다([결정 0330](decisions/0330-works-adopted.md)).
- 예매 선물(R10, 6.15, 7.12)에서 만들지 않는 것([결정 0400](decisions/0400-gift-adopted.md)):
  - 받는 사람의 수락·거절: 선물하면 바로 받는 사람의 예매가 된다.
  - 보낸 선물 목록: 선물한 예매는 보낸 사람의 내 예매에서 빠질 뿐이다(취소 내역을 만들지 않은 것과 같다).
  - 선물 되돌리기와 다시 선물(선물받은 예매를 또 선물하기): 여러 번 옮겨지면 지금 가진 사람과 환불받는 사람(처음 결제한 사람)이 멀어진다.
  - 좌석 일부 선물: 예매와 결제를 나누게 된다. 로드맵 3의 4단계(좌석 골라 선물하기)에서 만든다([결정 0550](decisions/0550-roadmap3-scope-change.md)). 그전까지는 예매 전체만 선물한다.
  - 선물 알림(이메일·문자)과 선물 메시지. 받는 사람은 내 예매의 '…님이 보낸 선물'로 안다.
- 토스 결제(6.7, 7.3)에서 만들지 않는 것([결정 0570](decisions/0570-toss-payment-adopted.md), [0571](decisions/0571-toss-integration-details.md)):
  - 실제 돈이 오가는 결제: 토스 운영 키(`live_…`)를 넣으면 서버가 뜨지 않는다(6.7.5).
  - 카드(간편결제 포함) 밖의 결제수단: 계좌이체, 휴대폰, 가상계좌, 상품권, 해외 결제. 가상계좌는 입금을 기다리는 동안 결제가 끝나지 않아 선점 5분(R3)과 맞지 않고,
    휴대폰 결제는 결제한 달에만 취소돼 취소 마감(R9)과 어긋난다. 결제수단을 고르는 화면도 없다(토스 카드 결제창이 카드사와 간편결제를 보여 준다).
  - 결제 내역 화면, 영수증·현금영수증, 결제수단 저장(자동결제), 할부·카드사 제한 설정. 결제 금액은 내 예매·예매 상세의 금액으로 본다.
  - 토스 웹훅: 카드는 승인 응답으로 결과가 정해지고, 결과를 모르는 주문은 조회로 정리한다(6.7.4).
  - 운영에서 모의 결제를 고르는 길, 개발자 컴퓨터에서 실제 토스 키를 쓰는 길: 스테이징·운영은 토스 테스트 모드만, 그 밖은 가짜 토스만이다(6.7.2).
  - 스테이징 부하 측정의 결제: 측정 도구는 토스 결제창에서 인증할 수 없어, 스테이징 전체 측정은 선점까지만 하고 결제 부하는 임시 환경(가짜 토스)에서 잰다.
  - 일부 취소(좌석 값만 환불): 로드맵 3의 4단계(좌석 골라 선물하기)에서 토스 일부 취소로 만든다. 그전까지 예매 취소는 전액이다.
  - 토스로 바꾸기 전에 만든 예매의 토스 환불: 토스 결제 정보가 없어 토스 없이 환불 승인으로 본다(6.7.3).
- 좌석 실시간 반영(R11, 6.16, 7.2)에서 만들지 않는 것([결정 0440](decisions/0440-realtime-seats-adopted.md)):
  - 이어 받기(`Last-Event-ID`, 이벤트 `id`): 다시 연결하면 좌석 전체(6.3)를 다시 불러온다.
  - 로그인한 사람만 받는 연결, IP별 연결 한도: 좌석 조회와 같은 공개 정보만 보낸다. 한도에 닿아도 실시간 반영만 멈추고 좌석 조회·선점·결제는 그대로다.
  - 다른 화면의 실시간 반영: 작품 화면의 남은 좌석 수(작품 화면을 열 때 불러온 값이고, 좌석 선택 화면에서 돌아오면 다시 불러온다, 7.11, Issue #127), 결제 화면, 내 예매.
  - 누가 좌석을 잡았는지 보여 주기, 알림 소리·진동·푸시.
  - 폴링: 끊긴 동안에도 6.3을 정해진 간격으로 불러오지 않는다(7.2).
  - 백엔드 여러 대에서 연결 수 한도 나누기: 알림은 백엔드마다 `LISTEN`하므로 백엔드가 여럿이어도 동작한다. 한도를 나누는 일은 무중단 배포(로드맵 8단계)에서 본다.
- 루트 `CLAUDE.md`의 범위 밖: Kafka, 실제 돈이 오가는 결제, 공연 등록, 관리자 화면(직원용 입장 처리 화면만 예외)([결정 0550](decisions/0550-roadmap3-scope-change.md), 공연 등록은 [결정 0182](decisions/0182-no-queue-no-performance-registration.md)).
  - 실제 돈이 오가는 결제: 결제는 로드맵 3의 2단계에서 토스페이먼츠 테스트 모드로 바꾸지만, 실제 돈은 나가지 않는다. 자동 검증은 실제 토스를 부르지 않고 가짜 토스를 쓴다([결정 0555](decisions/0555-toss-test-mode-scope.md), 6.7.2, 위 '토스 결제에서 만들지 않는 것').
  - 관리자 화면: 직원용 입장 처리 화면(로드맵 3의 5단계)만 예외다. 공연·작품을 만들거나 바꾸는 화면, 회원 관리 화면은 만들지 않는다.
  - 예매 안의 좌석 일부만 취소하기(부분 취소)는 로드맵 3에서도 만들지 않는다. 좌석 골라 선물하기로 예매가 나뉘어도 취소는 예매 단위다([결정 0550](decisions/0550-roadmap3-scope-change.md)).
- 로드맵 3([#140](https://github.com/Rasit-NP/curtain-call/issues/140))에서 만드는 것: 토스 결제(테스트 모드), 대기열, 좌석 골라 선물하기, 입장 QR 코드와 직원용 입장 처리.
  기능별 세부 정책은 각 단계 Issue에서 정하고 이 명세에 더한다([결정 0550](decisions/0550-roadmap3-scope-change.md)).
  - 대기열: 로드맵 2까지는 만들지 않았다. 서버 과부하 대책이지 정확성 문제가 아니고, 같은 좌석은 한 명만 잡는다는 R1은 DB 잠금으로 이미 보장하기 때문이다(2.4, [결정 0182](decisions/0182-no-queue-no-performance-registration.md)).
    로드맵 3에서 사람이 범위에 넣었다([결정 0550](decisions/0550-roadmap3-scope-change.md)). 저장소는 Redis이고, Redis는 대기열 저장소로만 쓴다([결정 0551](decisions/0551-queue-store-redis.md)).
  - 공연 등록: 관리자 역할과 권한이 필요하고, 핵심 규칙(R1~R11)과 거리가 멀다. 공연과 좌석은 시드와 공연 주기 생성으로 만든다(2.5).
    공연 주기 생성은 정해진 시연용 일정을 서버가 채우는 것이라 공연을 만들거나 바꾸는 API·화면·관리자 권한이 없다([결정 0230](decisions/0230-r7-and-performance-generation-adopted.md)).
- 작품 정보 더하기(소개, 러닝타임, 관람 연령)와 작품 등록: 작품 정보는 제목과 포스터뿐이다([결정 0330](decisions/0330-works-adopted.md)). 작품은 공연 주기 생성과 시드가 만들고, 만들거나 바꾸는 API·화면은 없다(공연 등록과 같은 이유).
- 지난 공연의 삭제·정리: 지난 공연은 지우지 않는다. R7로 목록에서 빠지고, 내 예매에는 그대로 보인다.
- 회원가입(6.11)에서 우선은 만들지 않는 것: 이메일·휴대폰 인증, 비밀번호 찾기·변경, 닉네임 변경, 회원 탈퇴, 소셜 로그인, 가입 횟수 제한과 CAPTCHA,
  아이디 중복 확인 API, 내 정보 API(`GET /api/me`). 이메일 같은 개인정보는 받지 않는다([결정 0270](decisions/0270-signup-nickname-poster-adopted.md)).

## 9. 결정 기록

Issue [#3](https://github.com/Rasit-NP/curtain-call/issues/3)에서 사람이 정했다(2026-11-26).

| 항목 | 결정 | 근거 |
|---|---|---|
| 선점 단위 | 선점 1건은 좌석 묶음(1~4석)이다. 좌석을 고른 뒤 결제 화면으로 넘어갈 때 한 번에 선점하고, 결제는 선점 1건을 받는다. | CGV 예매 방식 |
| 선점 해제 | `DELETE /api/holds/{holdId}`를 둔다. 결제가 승인되기 전에 앱 안의 다른 화면으로 가면(거절된 뒤 포함) 해제하고, 창을 닫으면 해제하지 않고 5분 뒤 만료된다. | 사람이 CGV에서 확인한 동작(다른 페이지로 이동하면 풀리고, 창을 닫으면 풀리지 않음). 다른 예매 시스템도 자동 만료와 즉시 해제를 함께 둔다([Wix Ticket Reservations](https://dev.wix.com/docs/api-reference/business-solutions/events/registration/ticketing/ticket-reservations/introduction)의 예약 취소, [seats.io](https://docs.seats.io/docs/api/hold-tokens)의 보류 토큰 즉시 만료). |
| 결제 거절 응답 | `402 PAYMENT_FAILED`. 루트 `CLAUDE.md` 오류 코드 표에 추가했다. | 다른 오류처럼 `ProblemDetail` + `code`로 처리한다. |
| 결제 거절 뒤 | 같은 키 재요청에는 같은 `402`를 돌려준다. 선점은 원래 만료 시각까지 유지하고, 다시 결제하려면 새 키를 쓴다. | R5 "같은 결과를 돌려준다" |
| 같은 키, 다른 `holdId` | `400 INVALID_INPUT`. 아무것도 처리하지 않는다. | 표에 있는 코드로 처리한다. 참고로 [IETF Idempotency-Key 초안](https://datatracker.ietf.org/doc/html/draft-ietf-httpapi-idempotency-key-header)은 422를 권하고, [Stripe](https://docs.stripe.com/api/idempotent_requests)는 `idempotency_error`로 거부한다. |
| API 형태 | 평면 자원(4장) | 공개 경로가 `GET /api/performances/**`뿐이라 인증 설정이 단순하다. |
| 401 처리 | `AUTH_REQUIRED`에만 토큰 삭제와 로그인 화면 이동을 적용한다. `frontend/CLAUDE.md`도 고쳤다. | 로그인 실패도 401(`INVALID_CREDENTIALS`)이다. |

토스 결제(Issue #145, [결정 0570](decisions/0570-toss-payment-adopted.md))로 결제 요청의 '키'는 결제 준비가 만든 주문 번호가 됐다(6.7.1). 위 표와 아래의 '키'는 그 전의 `Idempotency-Key` 헤더다.

에이전트가 정하고 PR 리뷰에서 확인받는 세부:

- 오류 검사 순서, 응답 필드 이름, 화면 경로·버튼 이름·안내 문구, 시드 최소 조건, 정렬 기준이 같을 때 `id` 순
- 좌석에 지금 잡은 선점(`holdId`)을 두고, 멱등 기록을 결제와 따로 둔다(2.1)
- `Idempotency-Key` 길이(1~100자)와 사용자별 구분. 검증을 통과한 결제 요청은 `201`·`402`·`404`·`409` 모두 응답을 저장한다.
  그래서 "같은 키, 다른 `holdId`는 400"이 이미 처리한 모든 키에 적용된다. `400`·`500`은 처리한 것이 없어 저장하지 않는다.
- 같은 키 동시 요청은 기다렸다가 같은 결과를 준다. IETF 초안은 처리 중인 같은 키에 409를 권하지만, R5의 "같은 결과"를 지키고 새 코드를 만들지 않으려고 이렇게 정했다.
- 표에 없는 오류 상황: 지원하지 않는 메서드·`Content-Type`은 `400 INVALID_INPUT`, 없는 경로는 `404 NOT_FOUND`(3.1)
- JWT 허용 오차 0과 `exp` 같은 시각 처리(3.2), 프론트엔드 API 요청의 10초 시간 제한(7.5)
