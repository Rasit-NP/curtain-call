# 0461. 좌석 선택 화면 실시간 반영의 테스트 방법: 전역 흉내 EventSource와 테스트 끝의 닫히지 않은 연결 검사, 시간 경계는 setTimeout만 가짜로 바꾸고 fireEvent·act로, 테스트 파일을 나누고 도우미를 함께 쓰기

- 상태: 에이전트 결정
- 날짜: 2026-11-30
- 결정한 사람: 에이전트(Issue #121 '에이전트가 정하는 것'이 흉내 EventSource와 MSW, 테스트 방법(가짜 타이머)을 맡김)
- 관련: Issue [#121](https://github.com/Rasit-NP/curtain-call/issues/121), 결정 [0442](0442-seat-event-screen.md), [0443](0443-r11-test-matrix.md), [0460](0460-seat-realtime-screen-impl.md)

## 결정

1. **흉내 EventSource**(`frontend/src/test/eventSource.ts`):
   - jsdom에는 EventSource가 없다. `setup.ts`가 전역 `EventSource`를 흉내로 둔다.
   - 연결은 저절로 열리지 않는다. 테스트가 서버 쪽 일을 `open()`(200), `emit(type, data)`(이벤트), `fail({ browserRetries })`(끊김·거절)로 일으킨다.
     `fail`은 브라우저처럼 끊김이면 `CONNECTING`, 거절이면 `CLOSED`로 둔다. 닫힌 연결에 보내면 테스트 실수로 보고 예외를 던진다.
   - 만든 연결을 모두 기록한다. 테스트가 끝날 때(`lifecycle.ts`) 화면을 정리한 뒤에도 닫히지 않은 연결이 있으면 테스트를 실패로 만든다.
     그래서 좌석 선택 화면을 그리는 모든 테스트가 '화면을 떠나면 연결을 닫는다'를 함께 본다.
2. **공연 상세**: MSW로 흉내 낸다. 화면을 열 때·맞추기·409 뒤의 요청을 차례로 응답하고 센다(`detailSequence`). 응답을 붙잡아 순서를 만들 때는 `gate()`를 쓴다.
3. **시간 경계**: 끊김 안내 5초(4.999초와 5초), 다시 연결 간격, 무작위의 경계는 가짜 타이머로 본다.
   - `vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })`만 쓰고, `act(() => vi.advanceTimersByTimeAsync(ms))`로 시간을 옮긴다. MSW 응답도 이때 처리된다.
   - 가짜 타이머 동안에는 user-event 대신 `fireEvent`와 동기 질의(`getBy`)를 쓴다.
   - `Math.random`은 `vi.spyOn`으로 고정한다(0, 0.5, 0.999). 탭 보임은 `document.visibilityState`를 흉내 낸다.
   - 연결 전의 일은 진짜 타이머로 하고, 경계를 볼 시점부터 가짜 타이머를 켠다. 화면을 연 때부터 세는 경우만 렌더 전에 켠다.
4. **파일**:
   - 실시간 반영 테스트는 `SeatSelectPage.realtime.test.tsx`로 나눈다.
   - 두 테스트 파일이 함께 쓰는 배치·화면 도우미(`layout`, `detail`, `seat`, `openPage`, `holdHandler` 등)는 `frontend/src/test/seatPage.ts`로 옮긴다.
     기존 테스트는 도우미를 가져다 쓰게만 바꾸고 기대값은 그대로 둔다.
5. **되돌림 확인**: 구현을 한 군데씩 38가지로 바꿔(스크립트가 바꾸고 테스트를 돌린 뒤 원래대로 돌림) 노린 테스트가 실패하는지 본다.
   실패하는 테스트가 없는 변경은 테스트를 더하거나 고친다. 바꾼 방식이 동작을 바꾸지 못했으면 바꾼 방식을 고쳐 다시 돌린다.

## 근거

- 1번: 서버 쪽 일을 테스트가 일으켜야 순서(응답 전 알림, 늦은 응답, 요청 중 알림)를 하나씩 만들 수 있다. 닫히지 않은 연결 검사는 테스트마다 따로 쓰지 않아도 모든 화면 테스트가 연결 누수를 잡는다.
- 3번: React Testing Library는 user-event 조작과 `waitFor` 뒤 `setTimeout(0)`을 기다린다. vitest의 가짜 타이머는 jest처럼 알아보지 못해 멈춘다.
  결제 화면 테스트의 `shouldAdvanceTime`은 실제 시간만큼 가짜 시계를 흘려 4.999초 경계가 흔들린다. 그래서 시간을 직접 옮기는 테스트는 동기 조작만 쓴다.
- 4번: 기존 파일은 이미 738줄이다. 실시간 반영 테스트(50여 개)를 더하면 찾기 어렵다.

## 고려했지만 고르지 않은 것

- 흉내 EventSource를 테스트마다 `vi.stubGlobal`로 두기: 좌석 선택 화면을 그리는 다른 화면 테스트(결제 화면의 뒤로가기 등)도 모두 챙겨야 한다.
- MSW로 SSE 응답(스트림)을 흉내 내기: jsdom에 EventSource가 없어 결국 흉내 클래스가 필요하고, 열기·끊기·거절을 원하는 순간에 만들기 어렵다.
- `shouldAdvanceTime`으로 user-event를 쓰기: 3번 근거.

## 적용과 남은 점

- `frontend/src/test/eventSource.ts`·`setup.ts`·`lifecycle.ts`(와 `lifecycle.test.ts`)·`seatPage.ts`, `frontend/src/pages/seat/SeatSelectPage.realtime.test.tsx`, `frontend/src/api/seatEvents.test.ts`.
- 되돌림 확인의 목록과 결과는 [진행 기록 #121](../history/0121-seat-realtime-screen.md)에 있다.
- 사람의 확인이 있으면 `채택`으로 바꾼다.
