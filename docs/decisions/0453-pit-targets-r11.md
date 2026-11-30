# 0453. 뮤테이션 측정 대상(개정): R1~R11을 판정하거나 규칙의 오류 코드를 내는 27개 클래스. R11의 SeatEventTiming·SeatEventHub(안쪽 클래스 포함)·SeatEventService를 더하고 기준 93%는 그대로

- 상태: 에이전트 결정
- 날짜: 2026-11-30
- 결정한 사람: 에이전트(Issue #120 '에이전트가 정하는 것': R11 클래스를 뮤테이션 측정 대상(결정 0413)에 넣을지. 규칙 코드이므로 넣는 것을 기본으로 한다)
- 관련: Issue [#120](https://github.com/Rasit-NP/curtain-call/issues/120), 결정 [0200](0200-pit-setup.md), [0201](0201-pit-target-classes.md), [0203](0203-pit-threshold.md),
  [0204](0204-pit-survivor-classification.md), [0413](0413-pit-targets-r10.md)(대체), [0451](0451-seat-event-server-impl.md), `docs/mutation-testing.md` 'R11 대상 추가'

## 결정

- 측정 대상 기준은 0201·0413과 같다: '이 클래스의 코드가 규칙(이제 R1~R11)의 허용·거부를 정하거나, 규칙의 오류 코드를 낸다'.
- 0413의 24개 클래스에 셋을 더해 27개다(`backend/build.gradle`의 `pitest.targetClasses`).

| 규칙 | 클래스 | 하는 일 |
|---|---|---|
| R11 | `seatevent.domain.SeatEventTiming` | 1초 규칙(1초와 같으면 보냄), 새 연결 15초(14.999초까지), 주석 줄 15초 |
| R11·R3·R7 | `seatevent.application.SeatEventHub`(안쪽 클래스 `Feed`·`Connection` 포함, `SeatEventHub$*`) | 공연별 모아 보내기, 마지막으로 알린 상태와 비교, 새 연결에 모든 좌석, 만료·시작 예약, 주석 줄, 쓰기 실패, 503 CONNECTION_LIMIT_EXCEEDED |
| R7·R11 | `seatevent.application.SeatEventService` | 연결 전 404 → 409 PERFORMANCE_STARTED |

- 이미 대상인 `HoldService`·`PaymentService`·`ReservationCancelService`가 좌석을 바꾼 뒤 NOTIFY를 부른다(결정 0450). 그 호출을 지운 변이도 잰다.
- 뺀 것(0201과 같은 이유): `SeatEventController`·`EmitterSink`(웹 계층), `SeatEventFrames`(글자 만들기. 허용·거부가 아니고 단위 테스트가 글자를 그대로 본다),
  `SeatEventLoop`·`SeatChangeListener`(스레드·DB 연결. 변이가 무한 대기·끊긴 LISTEN이 되어 시간 초과만 늘린다), `JpaSeatStateReader`(조회. 판정은 대상인 `SeatAvailability`),
  `PgSeatChangeNotifier`·`SeatChangePayload`(NOTIFY 보내기·글자. 트랜잭션 안인지는 애노테이션이라 PIT가 바꾸지 못한다).
- 기준(`mutationThreshold`)은 93%로 둔다(결정 0203).

## 근거

- `SeatEventHub`는 R11이 약속하는 것(언제·무엇을 보내는지)과 R7의 started, R3의 만료 알림, 새 오류 코드 503을 모두 정한다. 스프링·스레드·DB를 모르게 만들어(결정 0451) 단위 테스트가 대부분의 변이를 빨리 죽인다.
- 안쪽 클래스 `Feed`에 기억하기(만료 예약)와 다음 할 일 시각이 있어, 빼면 그만큼 R3·R11의 측정이 빠진다.
- 스레드·DB 연결 클래스를 넣으면 변이가 대기·끊김이 되어 시간 초과로만 죽고 실행 시간만 는다. 그 동작은 통합 테스트와 되돌림 확인으로 본다(진행 기록 #120).

## 고려했지만 고르지 않은 것

- `SeatEventFrames`도 넣기: 변이가 글자를 바꾸면 단위·통합 테스트가 모두 잡지만, 규칙의 허용·거부가 아니라 0201의 기준 밖이다.
- `SeatEventLoop`도 넣기: 위 근거. 예약을 다시 거는 계산(1ms~1분)은 허브의 다음 할 일 시각 테스트와 통합 테스트가 본다.

## 적용과 남은 점

- 코드: `backend/build.gradle`(`targetClasses` 네 줄), `backend/CLAUDE.md`(27개 클래스). 결과: `docs/mutation-testing.md` 'R11 대상 추가'.
- 첫 측정(2026-11-30, 로컬 `./scripts/verify.sh mutation`): 472개 중 436개 감지 92.4%로 기준(93%)에 못 미쳤다. 새 대상의 살아남은·덮이지 않은 변이 19개를 고친 뒤 다시 쟀다.
  - 테스트 빈틈(테스트를 더함): 연결하자마자 `: connected` 쓰기 실패, 처음 연결하는 공연의 한도, 시작 시각이 지났지만 started를 보내기 전에 받은 변경·다시 맞추기,
    started를 기다리는 동안의 만료, 끊긴 공연의 만료가 DB를 읽지 않음, 읽기 실패 뒤 1초 안의 변경, 그 공연에 없는 좌석, 다음 할 일 시각의 순서, 연결 종료 콜백.
  - 죽은 코드(지움): 시작 알림 뒤 연결 목록 비우기(공연 상태째 지운다), 쓰지 않는 접근자, 시작 대기 중 모은 좌석 비우기.
  - 동등 변이를 없애려고 다듬음: 허브가 요청 스레드와 같은 409를 다시 보던 것을 빼고(그 사이 시작하면 연결 뒤 곧바로 started), 읽기 실패의 다시 읽을 시각을 따로 두고(`retryAt`),
    만료 예약 조건을 '만료 시각이 있으면' 하나로 줄였다(읽는 쪽이 HELD일 때만 만료 시각을 준다).
- 다시 잰 결과: 460개 중 443개 감지 96.1%(시간 초과 4·실행 오류 1 포함), 테스트 강도 97%. 새 대상의 변이 112개가 모두 죽었고 새로 남은 변이는 없다.
  시간 초과 4개는 서비스의 NOTIFY 호출을 지운 변이(통합 테스트가 오지 않는 알림을 기다림), 실행 오류 1개는 만료 예약 조건을 늘 참으로 바꿔 만료 시각 없는 좌석에서 예외가 난 변이다.
