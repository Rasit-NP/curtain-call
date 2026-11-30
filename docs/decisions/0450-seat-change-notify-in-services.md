# 0450. 좌석 변경 NOTIFY는 트리거가 아니라 서비스 코드에서 트랜잭션마다 한 번 보낸다: 선점·해제·결제 승인·취소 승인이 바꾼 좌석을 모아 pg_notify, 트랜잭션 밖에서는 부를 수 없게(MANDATORY)

- 상태: 에이전트 결정
- 날짜: 2026-11-30
- 결정한 사람: 에이전트(Issue #120 '에이전트가 정하는 것': NOTIFY를 서비스 코드에서 보낼지 좌석 테이블의 트리거로 보낼지, 결정 0441이 이 Issue에 맡김)
- 관련: Issue [#120](https://github.com/Rasit-NP/curtain-call/issues/120), 결정 [0100](0100-hold-concurrency-v2.md)·[0361](0361-cancel-locking.md)(잠금 순서), [0441](0441-seat-event-server.md)(서버 구조), [0451](0451-seat-event-server-impl.md), spec 2.3, 2.4

## 결정

1. 좌석의 저장 상태나 `holdId`를 바꾸는 네 곳이 바꾼 뒤 같은 트랜잭션 안에서 `SeatChangeNotifier.seatsChanged(공연 id, 좌석 id들)`을 부른다.
   구현(`seatevent.infra.PgSeatChangeNotifier`)은 `SELECT pg_notify('seat_changes', '{"performanceId":1,"seatIds":[101,104]}')`를 JdbcTemplate으로 보낸다.

   | 요청 | 부르는 곳 | 보내는 좌석 |
   |---|---|---|
   | 선점(6.4) | `HoldService.create`, 좌석을 잡은 뒤 | 요청한 좌석 모두(만료된 선점을 덮어쓴 좌석 포함) |
   | 해제(6.6) | `HoldService.release`, 좌석을 되돌린 뒤 | 이 선점이 아직 잡고 있던 좌석만. 없으면 보내지 않는다 |
   | 결제 승인(6.7) | `PaymentService.process`, 좌석을 판 뒤·예매를 넣기 전 | 선점의 좌석 모두 |
   | 취소 승인(6.13) | `ReservationCancelService.cancel`, 좌석을 되돌린 뒤 | 예매의 좌석 모두 |

2. 한 트랜잭션은 NOTIFY 하나만 보낸다(좌석 id는 오름차순). 명세 2.4의 내용 예 `{"performanceId":1,"seatIds":[101,104]}` 그대로다.
3. 보내는 메서드는 `@Transactional(propagation = MANDATORY)`다. 트랜잭션 밖에서 부르면 바로 전해져 '커밋된 변경만'이 깨지므로 아예 부를 수 없게 한다.
   JdbcTemplate은 JPA 트랜잭션과 같은 DB 연결을 쓰므로 NOTIFY가 그 트랜잭션에 든다.
4. 거절·거부(결제 거절, 환불 거절, 선점의 409, 404 등)와 선물은 좌석을 바꾸지 않으므로 부르지 않는다. 새 마이그레이션은 없다.

## 근거

- 트리거(`AFTER UPDATE ON seats FOR EACH ROW`)는 좌석 행마다 NOTIFY를 하나씩 보낸다. Hibernate는 좌석을 한 행씩 UPDATE하므로 문장 단위 트리거도 같다.
  4석 선점이 NOTIFY 네 개로 나뉘면, 받는 쪽이 같은 순간에 받지 못했을 때(드물지만 보장되지 않는다) 첫 좌석은 바로, 나머지는 1초 뒤에 가는 식으로 한 사람의 선점이 두 알림으로 쪼개진다.
  테스트도 한 이벤트에 여러 좌석이 오는지를 안정적으로 볼 수 없다. 서비스 코드는 트랜잭션의 좌석을 모아 하나로 보내므로 이런 일이 없다.
- '좌석을 바꾸는 모든 트랜잭션'은 지금 네 곳뿐이다(좌석 엔티티를 바꾸는 메서드 `holdBy`·`release`·`sell`·`cancelSale`을 부르는 곳). 네 곳 모두 통합 테스트가 알림이 오는지 본다
  (`SeatEventNotificationTest`). 테스트 데이터를 SQL로 바꾸는 곳(시드, E2E 초기화, 테스트 도우미)은 알리지 않아도 된다.
- 결제는 좌석을 판 직후·예매를 넣기 전에 부른다. 그래서 '예매 INSERT에서 결제를 세운 동안'이 'NOTIFY를 보냈지만 커밋하지 않은 동안'이 되어,
  NOTIFY가 트랜잭션 밖으로 새면 실패하는 테스트를 만들 수 있다(`SeatEventConcurrencyTest`, 결정 [0452](0452-seat-event-tests.md)).
- 잠금 순서(2.4)는 그대로다. NOTIFY는 행 잠금을 더하지 않고, 커밋할 때 알림 대기열의 잠금을 잡는다(결정 0441 '적용과 남은 점'). k6 지연 기록은 PR 본문과 진행 기록에 적었다.

## 고려했지만 고르지 않은 것

- 좌석 테이블의 트리거: 위 근거(좌석마다 NOTIFY, 알림이 쪼개질 수 있음). 앞으로 좌석을 바꾸는 코드가 생겨도 빠지지 않는 장점은 있다.
  대신 이 결정과 `SeatChangeNotifier`의 설명, 네 곳의 통합 테스트로 지킨다.
- 트리거가 트랜잭션의 좌석을 모아 커밋 때 한 번 보내기(지연 제약 트리거와 임시 표): DB 안에 숨은 상태가 생겨 고치기 어렵고, Hibernate의 쓰기 순서와 얽힌다.
- Hibernate 이벤트(엔티티의 `@PostUpdate`)로 모아 커밋 전에 보내기: 플러시는 Spring의 커밋 전 콜백보다 늦게 일어나 모은 것을 놓칠 수 있다.

## 적용과 남은 점

- 코드: `seatevent.domain.SeatChangeNotifier`, `seatevent.infra.PgSeatChangeNotifier`·`SeatChangePayload`, `HoldService`, `PaymentService`, `ReservationCancelService`.
- 좌석을 바꾸는 새 코드를 더하면 같은 트랜잭션에서 `SeatChangeNotifier`를 불러야 한다(`backend/CLAUDE.md` '비즈니스 규칙 구현'에 적었다).
