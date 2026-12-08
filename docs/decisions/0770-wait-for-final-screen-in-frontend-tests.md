# 0770. 프론트엔드 테스트는 effect가 만드는 상태(초점·전체 선택)를 그 상태가 될 때까지 기다리고, 기다리는 조건은 최종 화면에서만 참이게 쓴다. 간헐 실패는 React Scheduler를 늦춰 확정적으로 재현하고 전체를 그 조건으로 훑는다

- 상태: 에이전트 결정
- 날짜: 2026-12-08
- 결정한 사람: 에이전트(Issue #192 '에이전트가 정하는 것'이 재현 방법, 고치는 방법, 같은 형태를 점검할 범위, `frontend/CLAUDE.md` 문장을 맡김)
- 관련: Issue [#192](https://github.com/Rasit-NP/curtain-call/issues/192), 결정 [0065](0065-frontend-load-hook-and-screen-tests.md), [0520](0520-wait-for-seat-events-close-in-tests.md)(같은 종류의 첫 두 사례), [0683](0683-gift-dialog-review-focus-fixes.md)(선물 창의 미룬 초점), [0650](0650-design-check-before-new-tools-adopted.md)

## 결정

1. **고치는 방법**: 단언은 그대로 두고 무엇을 기다릴지만 고친다. 화면 코드는 바꾸지 않는다.
   - (가) 응답(`act` 밖) 뒤 effect가 만드는 상태를 `findBy…`·`waitFor` 바로 뒤에 동기로 단언하던 곳은 `await waitFor(() => expect(…).toHaveFocus())`처럼 그 상태가 될 때까지 기다린다.
     기다리는 상태가 effect 전에도 참이면(번호를 치던 칸은 이미 초점이 있음) effect만 만드는 것(칸 전체 선택)을 기다린다.
   - (나) 기다리는 조건이 중간 상태에서도 참이던 곳은 최종 화면에서만 참인 조건으로 바꾼다.
     '불러오는 중입니다.'도 `role="status"`라 status 개수·처음 보이는 status를 기다리지 않고 받은 뒤의 문구를 기다린다.
     다시 불러온 티켓은 글자에 'A1, A2'가 들었는지(지난 4석 티켓 'A1, A2, A3, A4'에도 참)가 아니라 좌석 칸 글자 전체가 'A1, A2'인 요소를 기다린다.
     불러오기 전에도 있는 제목(작품 화면의 '회차 선택')을 기다린 뒤 받은 데이터(작품 제목)를 바로 찾지 않고 그것을 기다린다.
   - 응답을 '화면을 떠난 뒤'로 보내는 테스트는 화면이 바뀐 것뿐 아니라 떠난 화면의 정리(알림 연결 닫힘)를 기다린 뒤 응답을 보낸다(0520과 같다).
   - 새 기다림 도우미는 만들지 않는다. 각 자리에서 `waitFor`·`findBy…`로 쓰고 이유를 주석으로 단다.
2. **재현 방법**(커밋하지 않는 도구):
   - React(react-dom 19.3.1)의 Scheduler(0.28.0)는 Node에서 `setImmediate`로 다음 작업을 돌리고, `act` 밖 커밋의 effect는 그 작업으로 미룬다.
     테스트 실행 전에 Scheduler가 부르는 `setImmediate`만 늦추는 미리 불러오기 스크립트를 `NODE_OPTIONS=--require`로 넣는다(가짜 타이머에 걸리지 않게 진짜 `setTimeout`을 먼저 잡아 둔다).
     ```js
     const ms = Number(process.env.DELAY_IMMEDIATE_MS || 5);
     const origImmediate = globalThis.setImmediate, realTimeout = globalThis.setTimeout;
     globalThis.setImmediate = function (fn, ...args) {
       if (new Error().stack.includes('/scheduler/')) return realTimeout(() => origImmediate(fn, ...args), ms);
       return origImmediate(fn, ...args);
     };
     ```
   - 실제와 가까운 조건은 `DELAY_IMMEDIATE_MS=0`(1ms 타이머 한 번 뒤: 커밋과 effect 사이에 그동안 만료된 타이머가 먼저 돈다, CI의 바쁜 CPU에서 생기는 순서)이고,
     5ms는 그보다 넓게 훑는 조건이다. 응답이 user-event의 `act`가 끝난 뒤 오는 경우는 `src/test/setup.ts`에 임시로 모든 `fetch` 응답을 5ms 늦추는 줄을 넣어 본다(커밋하지 않음).
   - 반복 실행(`--repeats 300`, 바쁜 루프 14개와 커버리지)도 함께 본다.
3. **점검 범위**: 프론트엔드 테스트 전체(1,039개)를 위 세 조건으로 돌려 실패한 곳을 모두 보고, 정적 검색(`toContain('A1, A2')`, `findByRole('status')`, status·alert 개수 기다림)으로 더 본다.
   고친 곳과 고치지 않은 곳, 그 이유는 [진행 기록 #192](../history/0192-flaky-frontend-waits.md)의 '같은 형태 점검'에 적는다.
4. **`frontend/CLAUDE.md`**: '테스트 작성'의 기다림 규칙에 위 (가)·(나)를 더하고, 의심되면 이 결정의 재현 방법으로 전체를 훑으라고 적는다(같은 종류 세 번째, 루트 `CLAUDE.md` '환경 개선').

## 근거

- 원인(두 실패 모두 테스트의 기다림이고 화면 결함이 아니다):
  - 선물 창: `findByText(RESERVATION_CHANGED)`는 다시 불러온 좌석 자리가 DOM에 들어가면 끝나는데, 첫 좌석 버튼으로 초점을 옮기는 `GiftDialog`의 effect는 그 커밋 뒤 Scheduler 작업으로 돈다(결정 0683의 미룬 'first' 요청).
    Testing Library는 끝에 `setTimeout(0)`을 한 번 기다릴 뿐이라 그 타이머가 먼저 돌면 다음 줄이 effect 전(닉네임 칸 초점)을 읽는다. 늦춘 조건에서 `waitFor`로 기다리면 매번 첫 좌석 버튼으로 옮겨져, 초점이 칸에 남는 화면 경로는 없다.
  - 내 예매: `waitFor(() => getAllByRole('status') 길이 2)`가 취소 안내와 '불러오는 중입니다.'(이것도 `status`) 둘일 때 바로 참이 된다. CI 로그도 받은 글자가 '불러오는 중입니다.'였다.
- 반복만으로는 재현되지 않았지만(각 300번, 부하·커버리지 포함 0번), Scheduler를 늦추면 두 실패가 같은 줄·같은 받은 값으로 10번 중 10번 났다. 원인 가설이 순서 문제임을 확정한다.
- 늦춘 조건은 '실패를 만드는 도구'라 판정을 스스로 하지 않는다. 그래도 거짓 실패(실제로 일어날 수 없는 순서)를 고치지 않게, 실패마다 그 순서가 실제로 생길 수 있는지 따졌다(아래 '고치지 않은 것').
- (가)를 `waitFor`로 바꿔도 결함을 잡는다: 화면의 초점 옮기기·안내·전체 선택을 되돌리면 새 기다림 줄에서 1초 뒤 실패한다(진행 기록 '되돌림 확인').

## 고려했지만 고르지 않은 것

- 화면에서 초점을 `useLayoutEffect`로 옮기기: 테스트에 맞추려고 화면 코드를 바꾸는 것이고(0520과 같은 이유), 같은 형태의 다른 곳(취소 응답 뒤 초점, 결과 뒤 전체 선택)은 고치지 못한다.
- 기다림 도우미(`expectFocusSoon` 등) 만들기: 한 줄 `waitFor`와 다르지 않고, 0650대로 설계 메모와 점검이 늘 뿐이다.
- 실패하면 다시 돌리기(`retry`): 원인을 가린다.
- 미리 불러오기 스크립트를 저장소에 두기: 판정하지 않는 도구지만 `verify.sh`에 넣지 않으면 쓰이지 않고, 넣으면 일부 테스트가 도구 탓으로 실패한다(아래). 결정에 코드를 적어 두는 것으로 충분하다.

## 고치지 않은 것(도구의 부작용으로 본 것)

- 가짜 타이머를 쓰는 좌석 선택 테스트(대기열·실시간 반영)는 응답 5ms 지연 조건에서 실패한다. 가짜 시간으로 응답을 기다리는데 도구가 진짜 5ms를 끼워 넣은 것이라 실제 실행에서는 생기지 않는다.
- `SeatSelectPage.realtime.test.tsx`의 맞추기 응답 404·409 두 곳은 5ms에서만 실패한다. `connect()`는 `act` 안에서 요청이 끝날 때까지 `setTimeout(0)`을 되풀이하므로
  실제 Scheduler 작업(이벤트 루프 한 바퀴 안)은 그 사이에 돈다. 5ms는 그 한 바퀴보다 늦게 미룬 것이다.

## 적용과 남은 점

- 테스트 6개 파일 34곳과 `frontend/CLAUDE.md`. 테스트 이름과 대응표는 그대로다.
- 점검 중 화면 쪽 경쟁 하나를 찾았다(고치지 않음): 좌석 선택 화면에서 선점 요청 중에 로그아웃하면, 공연 목록이 그려진 뒤 좌석 선택 화면의 정리(`mounted`를 끄는 effect)가 돌기 전에 201이 오는 아주 짧은 틈에서
  화면이 결제 화면으로 옮기고, 토큰이 없어 공연 목록 대신 로그인 화면으로 간다(선점은 틈이 없을 때와 같이 토큰이 없어 해제하지 못하고 5분 뒤 만료된다). 사용자가 겪는 동작이 바뀌는 화면 코드라 이 Issue에서 고치지 않고 사람에게 알린다.
  테스트는 0520대로 정리(알림 연결 닫힘)를 기다린 뒤 응답을 보내게 고쳤다.
