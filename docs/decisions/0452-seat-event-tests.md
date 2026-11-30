# 0452. 좌석 알림 테스트 방법: 판정은 흉내 DB·연결로 단위 테스트, 통합은 실제 서버에 SSE로 연결하고 요청은 MockMvc로, 시각은 Clock을 옮긴 뒤 runDue, '오지 않음'은 표지 알림, 커밋 전은 래치와 예매 테이블 잠금

- 상태: 에이전트 결정
- 날짜: 2026-11-30
- 결정한 사람: 에이전트(Issue #120 '에이전트가 정하는 것': 테스트에서 Clock을 옮긴 뒤 예약을 돌리는 방법, 동시성 테스트 방법(결정 0143·0443의 래치와 반복))
- 관련: Issue [#120](https://github.com/Rasit-NP/curtain-call/issues/120), 결정 [0143](0143-payment-concurrency-test-latch.md), [0443](0443-r11-test-matrix.md)(대응표 구성), [0450](0450-seat-change-notify-in-services.md), [0451](0451-seat-event-server-impl.md), `docs/test-matrix.md` R3·R6·R7·R11 절

## 결정

1. **단위(`SeatEventHubTest`, `SeatEventTimingTest`, `SeatEventFramesTest`)**: 허브에 흉내 DB(좌석의 저장 상태와 선점 만료 시각을 두고 읽는 시각으로 API 상태를 판정)와
   흉내 연결(쓴 덩어리를 기억하고 쓰기 실패를 흉내 냄)을 넣고, `MutableClock`으로 시각을 옮긴 뒤 `runDue()`를 부른다.
   1초(0.999초와 1초), 새 연결 15초(14.999초와 15초를 연결 두 개로 한 번에), 만료(1ms 전과 만료 시각), 시작(1ms 전, 1초 규칙), 주석 줄, 쓰기 실패, 한도, 읽기 실패를 본다.
2. **통합의 연결**: 실제 서버(빈 포트의 Tomcat)에 `java.net.http.HttpClient`로 연결하는 시험용 클라이언트(`support.SseClient`)를 쓴다. 받은 줄을 빈 줄까지 모아 SSE 덩어리로 읽고,
   모르는 필드(`id:`, `retry:`)가 오면 실패한다. 선점·결제 같은 요청은 같은 컨텍스트의 MockMvc로 보낸다.
   MockMvc는 비동기 응답을 서블릿 컨테이너처럼 흘려보내지 않고, 시간 제한·쓰기 실패·연결 끊김을 흉내 내지 못하기 때문이다.
   비동기로 이어지는 응답(async dispatch)이 보안 필터를 지나는지만 MockMvc의 `asyncDispatch`로 본다.
3. **통합 컨텍스트(`support.SeatEventIntegrationTest`)**: MVC 비동기 시간 제한 500ms, DB 연결 풀 4개, 좌석 알림 연결 한도 5개로 한 컨텍스트를 둔다.
   시간 제한·DB 연결·한도 테스트가 같은 설정을 쓴다. 테스트마다 시작 전에 모든 알림 연결과 상태를 지운다(`SeatEventLoop.closeAll`).
4. **시각**: 테스트가 `MutableClock`을 옮긴 뒤 `SeatEventLoop.runDue()`로 할 일을 돌린다. 같은 1초 안의 두 번째 변경은 모였다가 1초 뒤 가므로, 차례로 일으키는 변경 사이에는 시계를 1초 옮긴다.
   앞 단계의 알림이 늦게 도착했을 수 있는 확인(시각에 기대지 않는 표지 알림)에는 0.3초 안에 오지 않으면 시계를 1초 옮겨 보는 도우미(`nextSeatsAdvancing`)를 쓴다.
5. **'오지 않음'**: 기다려 보지 않고, 뒤에 일으킨 다른 변경(표지)의 알림이 먼저 오고 그 안에 그 좌석이 없는지로 본다(결정 0443). 같은 연결의 알림은 순서대로 오고, NOTIFY는 커밋 순서로 온다.
6. **커밋 전에는 알림 없음**:
   - 래치(결정 0143): 모의 결제·모의 환불을 멈춘 동안 표지만 오고, 풀어 커밋되면 SOLD·AVAILABLE이 온다.
   - 트랜잭션 안의 NOTIFY: 테스트가 연결 풀 밖의 연결로 `LOCK TABLE reservations IN SHARE MODE`를 쥐어, 좌석을 팔고 NOTIFY를 보낸 결제를 예매 INSERT에서 세운다
     (`pg_stat_activity`로 잠금 대기를 확인, `DatabaseLocks`). 그동안의 표지 알림에 그 좌석이 없고, 잠금을 풀어 커밋되면 SOLD가 온다.
     NOTIFY가 트랜잭션 밖에서 바로 나가면 서버가 아직 HELD인 좌석을 읽고 끝내 커밋 뒤의 SOLD가 오지 않아 실패한다.
7. **동시 변경 뒤 일치(8회 반복)**: 반복마다 새 공연·사용자로 미리 잡은 선점의 해제·결제와 겹치는 선점 다섯을 래치로 함께 출발시킨다(반복마다 몇 요청을 0~4ms 늦춘다).
   끝난 뒤 표지 선점의 알림까지 받아 차례로 반영한 상태가 공연 상세(6.3)와 같은지 본다.
8. **LISTEN 다시 붙기**: NOTIFY 없이 SQL로 좌석을 바꿔(끊긴 동안 받지 못한 변경과 같다) 이름이 `curtain-call-seat-events`인 DB 연결을 `pg_terminate_backend`로 끊으면,
   다시 붙은 뒤 그 좌석이 온다. 같은 DB를 쓰는 다른 테스트 컨텍스트의 LISTEN 연결도 끊기지만 각자 다시 붙는다.
9. **쓰기 실패**: 클라이언트가 연결을 끊은 뒤 시계를 15초씩 옮겨 주석 줄을 쓰게 하고, 연결 수가 줄 때까지(최대 10초) 본다. 끊긴 소켓에는 첫 쓰기가 성공할 수 있어 여러 번 쓴다.

## 근거

- 경계(1초, 15초, 만료, 시작)는 시각에 달려 있어 단위 테스트가 싸고 정확하다. NOTIFY가 커밋 뒤에만 오는지, LISTEN이 다시 붙는지, 연결이 DB를 잡지 않는지는 실제 PostgreSQL과 서버로만 볼 수 있다.
- 래치만으로는 NOTIFY의 위치를 볼 수 없다: 결제는 모의 결제가 끝난 뒤에야 좌석을 바꾸고 NOTIFY를 보낸다. 그래서 'NOTIFY를 보냈지만 커밋 전'을 테이블 잠금으로 만든다.
  서버가 보낼 때 DB를 다시 읽으므로, 커밋 전에 새어 나간 NOTIFY는 '알림이 일찍 옴'이 아니라 '알림이 영영 오지 않음'으로 드러난다.
- 컨텍스트를 하나로 모아 Spring 컨텍스트와 DB 연결 풀이 늘어나는 것을 줄인다(통합 테스트 전체가 PostgreSQL 컨테이너 하나를 쓴다).

## 고려했지만 고르지 않은 것

- MockMvc만으로 SSE 보기: 비동기 응답의 본문을 끝날 때까지 모으고, 시간 제한·쓰기 실패를 흉내 내지 못한다.
- 알림이 오지 않음을 일정 시간 기다려 보기: 느린 기계에서 늦게 온 알림을 놓쳐 거짓으로 통과한다(결정 0443).
- 좌석 테이블의 트리거로 NOTIFY를 막고(session_replication_role) 다시 붙기 보기: 서비스 코드에서 NOTIFY를 보내므로(결정 0450) SQL로 바꾸면 처음부터 NOTIFY가 없다.

## 적용과 남은 점

- 코드: `backend/src/test/java/com/curtaincall/seatevent/`, `support/SseClient.java`, `support/SeatEventIntegrationTest.java`, `support/IntegrationTest.openDirectConnection`.
- 되돌림 확인과 결과는 `docs/history/0120-seat-events-api.md`와 PR 본문에 있다.
