# 0373. R9 구현: 판정은 Cancellation 한 곳, 취소는 ReservationCancelService, R2의 예매 몫은 자바에서 세고, 동시성은 모의 환불 래치로, k6는 같은 예매 동시 취소 라운드

- 상태: 에이전트 결정
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #104 '에이전트가 정하는 것': 클래스·패키지 구조, 테스트 방법. k6 R9 라운드의 모양은 대응표 R9의 k6 행과 `load/CLAUDE.md`를 따른다)
- 관련: Issue [#104](https://github.com/Rasit-NP/curtain-call/issues/104), 결정 [0143](0143-payment-concurrency-test-latch.md), [0233](0233-r7-impl.md), [0311](0311-load-pr-check.md),
  [0360](0360-reservation-cancel-adopted.md)~[0363](0363-r9-test-matrix.md), [0370](0370-cancel-schema-migration.md)~[0372](0372-refund-gateway.md), spec 2.2~2.4, 6.8, 6.13, 6.14

## 결정

### 구현

| 클래스 | 하는 일 |
|---|---|
| `reservation.domain.Cancellation` | `AVAILABLE`·`ON_SITE`·`CLOSED` 판정 한 곳(spec 2.2). 시작 판정은 R7의 `Performance.hasStartedAt`을 쓰고, 마감은 `startsAt − 20분`과 같거나 이후다 |
| `reservation.application.ReservationCancelService` | 취소(spec 6.13): 예매 행 잠금 → 주인 확인(404) → 이미 취소함(아무것도 바꾸지 않고 끝) → 좌석 잠금(id 오름차순) → 현재 시각 → `Cancellation`이 `CLOSED`면 409 `PERFORMANCE_STARTED`, `ON_SITE`면 409 `CANCEL_DEADLINE_PASSED` → 모의 환불(거절이면 402 `REFUND_FAILED`) → 예매 `cancel`, 좌석 `cancelSale`, 결제 `refund` |
| `reservation.application.ReservationQueryService.getDetail` | 예매 상세(spec 6.14): 취소했거나 다른 사용자의 예매는 404. 그 공연의 좌석을 한 번 읽어 `seatMap`으로 쓰고 내 좌석은 그중에서 고른다(같은 순서). 현재 시각을 한 번 읽어 `cancellation`을 정한다 |
| `Reservation`·`Seat`·`Payment` | 상태 전이(spec 2.3): `cancel(now)`(CONFIRMED → CANCELED), `cancelSale()`(SOLD → AVAILABLE), `refund()`(SUCCEEDED → REFUNDED). 다른 상태면 `IllegalStateException`(500) |
| `Reservation.confirmedSeatCount` | R2 보유 좌석 수의 예매 몫: 취소하지 않은 예매의 좌석만 센다. 선점 생성은 같은 사용자·같은 공연의 예매를 한 문장으로 읽어 이것으로 센다(전에는 SQL `count`) |

- 409·402는 `ApiException`으로 끝내 트랜잭션이 되돌려진다. 바꾼 것이 없으므로 결과는 '아무것도 바꾸지 않음'(spec 2.3)과 같다.
- 오류 응답의 `detail`: `REFUND_FAILED` "환불이 승인되지 않았습니다."(`PAYMENT_FAILED`와 같은 꼴), `CANCEL_DEADLINE_PASSED`는 명세 6.13의 예 그대로, 예매가 없을 때는
  "예매를 찾을 수 없습니다."(선점의 "선점을 찾을 수 없습니다."와 같은 꼴). 화면은 `detail`이 아니라 code별 문구(spec 7.6)를 쓴다.
- 응답 DTO는 `ReservationDetailResponse`(spec 5 `ReservationDetail`)와 `SeatPlaceResponse`(`SeatPlace`)다. `ReservationDetailResponse`는 `ReservationResponse`의 값을 그대로 옮겨 두 모양의 같은 항목이 어긋나지 않게 한다.

### 테스트

- 단위: `CancellationTest`(20분 1초 전·20분 전·시작 1초 전·시작·뒤), `ReservationTest`(취소 전이, R2 예매 몫), `SeatTest`, `PaymentTest`, `ReservationNumberTest`, `FakeRefundGatewayTest`.
- 통합: `ReservationCancelApiTest`(R9 정상·경계·실패·순서, R2, R6), `ReservationDetailApiTest`(모양·404·400·cancellation·예매번호), `StartedPerformanceApiTest`(R7 두 행),
  `PaymentIdempotencyApiTest`(R5 취소 뒤 같은 키), `ReservationApiTest`(취소한 예매 빼기), `AuthenticationTest`(새 경로 두 개), `ReservationSchemaTest`, `ProdMigrationOrderTest`.
- 동시성(`ReservationCancelConcurrencyTest`): 결제 동시성(결정 0143)과 같은 방법이다. 모의 환불을 멈춰 취소가 잠금을 쥔 채 머물게 하고, 다른 요청이 PostgreSQL에서 잠금을
  기다리기 시작한 것을 확인한 뒤 푼다. 같은 예매의 동시 취소 10건은 `CountDownLatch`로 함께 출발시키고 5번 반복한다. 요청 빌더는 스레드마다 따로 만든다(아래 '적용과 남은 점').
- 부하(k6, `load/check.js`): R9 라운드 5번. 라운드마다 계정 하나가 선점·결제로 2석 예매를 만들고 같은 예매의 취소 10건을 `http.batch`로 보낸다.
  판정은 모두 204, 5xx·연결 실패 0건, 그 예매가 내 예매에서 빠지고 좌석이 AVAILABLE이다. 계정은 setup에서 만들고, 공연은 시작까지 1시간보다 많이 남은 것만 고른다
  (검사 중에 마감이 오지 않게). 모의 환불 호출 횟수는 HTTP로 볼 수 없어 백엔드 동시성 테스트가 본다(결정 0363).

## 근거

- 판정 한 곳: 예매 상세의 `cancellation`과 취소 API의 거절이 같은 경계를 써야 한다(화면이 `AVAILABLE`을 보고 눌렀는데 API가 마감이라 하면 안 된다). R7처럼(결정 0233) 판정을
  도메인 한 곳에 두고 두 서비스가 부른다. 시작 판정까지 새로 쓰지 않고 `Performance.hasStartedAt`을 불러 R7의 경계와 어긋날 수 없게 했다.
- R2의 예매 몫을 자바로 옮긴 것: 대응표의 R2 단위 행('취소한 예매는 세지 않음')을 스프링 없이 확인할 수 있고, PIT가 그 조건을 바꿔 볼 수 있다(SQL 문자열은 바꾸지 못한다).
  같은 사용자·같은 공연의 예매는 4석 한도 때문에 많지 않다(취소한 예매가 쌓여도 사용자 한 명의 한 공연분이다). 한 문장으로 읽으므로 결정 0361의 '취소 전이나 뒤 중 하나를 본다'가 그대로다.
- 상세의 좌석을 한 번 읽는 것: `seatMap`(공연의 모든 좌석)이 내 좌석을 포함하므로 같은 행을 두 번 읽을 까닭이 없고, 순서(row, number)도 같다.
- 동시성 테스트를 래치로 하는 것은 결정 0363·0143과 같다. sleep에 기대면 잠금을 되돌렸을 때 경합을 놓친다.

## 고려했지만 고르지 않은 것

- 판정을 `Performance`에 메서드로 더하기(`cancellationAt`): 취소 가능 여부는 예매 쪽 개념(spec 2.2 '취소 가능 여부')이고 응답 값(enum)과 묶여 있다. `Performance`는 R7만 맡는다.
- R2의 예매 몫을 SQL에 `status = 'CONFIRMED'` 조건으로만 거르기: 위 근거(단위 테스트·PIT로 보지 못한다).
- 취소를 `PaymentService`에 더하기: 결제 서비스는 멱등 기록과 잠금 순서가 이미 길고, 취소는 멱등 키 없이 예매 행으로 막는 다른 흐름이다.
- k6 라운드에서 예매 상세(취소 뒤 404)도 보기: k6의 `http_req_failed`가 404를 실패로 센다(기대 상태 200·201·204·409). 이 동작은 통합 테스트가 본다.

## 적용과 남은 점

- 되돌림 확인(2026-11-29, 이 Mac): 아래를 하나씩 되돌리면 그 테스트가 실패하고, 원래대로 돌리면 통과했다.

  | 되돌린 것 | 실패한 테스트와 내용 |
  |---|---|
  | 취소의 예매 행 잠금(`lockById` → 잠그지 않는 조회) | 같은 예매 동시 취소: 반복 0에서 204 대신 500(잠그지 않고 읽은 예매가 모두 CONFIRMED라 나중 요청들도 좌석까지 가고, 이미 AVAILABLE인 좌석의 판매 취소가 `IllegalStateException`) |
  | 이미 취소함 → 204 | '이미 취소한 예매를 다시 취소' 테스트 실패 |
  | 마감 비교를 '이후'(같은 시각 제외)로 | `CancellationTest` 경계 실패, 마감 0초 뒤 취소가 409 대신 204 |
  | 현재 시각을 잠금 앞에서 읽기 | '잠금을 기다리는 동안 마감': 나중 취소(WAITING_FOR_LOCK)가 409 대신 204 |
  | 취소의 좌석 잠금(→ 잠그지 않는 조회) | '취소 중 선점': 선점이 기다리지 않고(FINISHED) 201 대신 409, 거절 경우도 기다림 단언에서 실패 |
  | R2 예매 몫의 취소 거르기 | `ReservationTest` R2(0 대신 2), 통합 R2(4석 선점이 201 대신 409) |
  | 내 예매·예매 상세의 취소 거르기 | 내 예매 2건 대신 3건, 취소한 예매 상세가 404 대신 200 |
  | V10의 부분 유니크 인덱스를 전체 유니크로 | 취소로 풀린 좌석을 다른 사용자가 결제하면 201 대신 500 |

- 동시성 테스트를 처음 쓸 때 같은 `MockHttpServletRequestBuilder` 하나를 10개 스레드가 함께 써 `ConcurrentModificationException`이 났다(테스트 코드의 결함). 요청마다 빌더를 따로 만들어 고쳤다.
  `PaymentConcurrencyTest`는 처음부터 따로 만들고 있었다.
- 뮤테이션 측정 대상에 R9 클래스를 더한 것은 [0374](0374-pit-targets-r9.md)다.
