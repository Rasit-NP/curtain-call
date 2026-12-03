# 0631. 대기열 화면 구현: useQueue 훅과 QueueDisplay, 응답 뒤 3초 타이머, 떠날 때는 막았다 바로 보내는 useBlocker와 keepalive 나가기, 줄을 선 화면만 나가기, 좌석 없는 공연은 줄을 서지 않음, 테스트 방법

- 상태: 에이전트 결정
- 날짜: 2026-12-03
- 결정한 사람: 에이전트(Issue #156 '에이전트가 정하는 것': 컴포넌트·훅 구조, 순서 확인 타이머, 페이지를 떠나도 끝나는 요청을 보내는 방법, 대기 표시의 모양, 테스트 방법)
- 관련: Issue [#156](https://github.com/Rasit-NP/curtain-call/issues/156), 결정 [0610](0610-queue-adopted.md)·[0630](0630-queue-screen-gaps-adopted.md)(사람), [0614](0614-queue-test-matrix-and-docs.md), [0442](0442-seat-event-screen.md)·[0460](0460-seat-realtime-screen-impl.md)(좌석 알림),
  [0131](0131-frontend-payment-recommended.md)(결제 화면의 떠날 때 해제), [0461](0461-seat-realtime-screen-tests.md)(가짜 타이머), spec 7.2, 7.3, 7.8, 7.13

## 결정

1. **구조**: 대기열 자리와 순서 확인은 `src/pages/seat/useQueue.ts`(상태 `joining`·`waiting`·`dropped`·`admitted`·`closed`), 대기 표시는 `QueueDisplay.tsx`다.
   좌석 선택 화면은 공연 상세를 받으면 훅을 켜고, `admitted`일 때만 배치도를 그리고 좌석 알림을 켠다. 입장이 끝난 거절(`ADMISSION_EXPIRED`·`ADMISSION_REQUIRED`)은
   좌석 상태 reducer(`seatScreen.ts`)의 `admissionEnded`이고, '다시 줄 서기'는 reducer의 `rejoined`(고른 좌석·안내 비움)와 훅의 다시 줄 서기를 함께 부른다.
   API는 `src/api/queue.ts`(`joinQueue`·`checkQueue`·`leaveQueueOnLeave`)다.
2. **순서 확인 타이머**: 앞 요청이 끝난 뒤(응답 또는 시간 제한 10초) `setTimeout` 3초다. 확인 중에는 다음을 예약하지 않아 겹치지 않는다. 탭이 다시 보이면(`visibilitychange`의 `visible`) 예약을 지우고 바로 확인하고, 확인 중이면 그대로 둔다.
   줄 서기의 실패 뒤 다시 보내기도 같은 3초 타이머다. 화면을 떠나거나 '다시 줄 서기'를 하면 effect 정리가 타이머와 늦은 응답을 버린다.
3. **떠날 때의 나가기**: 좌석 선택 화면은 `useBlocker`로 '경로가 바뀌고, 결제 화면(`/holds/:holdId`)이 아니고, 토큰이 있고, 줄을 선 적이 있는' 이동을 막은 뒤
   곧바로 나가기를 보내고 `proceed()`한다(응답을 기다리지 않는다). 로그아웃은 `registerLeaveGuard`로 토큰을 지우기 전에 보낸다.
   나가기는 `fetch`의 `keepalive`로 보내 페이지를 떠나도 끝까지 간다(`sendBeacon`은 DELETE와 헤더를 보낼 수 없다). 결제 화면은 해제(`DELETE /api/holds`)를 기다린 뒤,
   가는 곳이 그 공연의 좌석 선택 화면이 아니면 나가기를 보낸다(공연은 불러온 선점의 공연).
4. **줄을 서지 않은 화면은 나가지 않는다**: 공연 상세가 404·409·그 밖의 오류라 줄을 서지 않았으면 떠날 때 나가기를 보내지 않는다. 좌석이 하나도 없는 공연은 고를 것이 없어 줄을 서지 않는다(입장 자리를 차지하지 않게).
5. **'대기 취소'·'나가기'가 가는 곳**: 작품 화면의 시간 링크가 기록 state에 `FROM_WORK_STATE`를 담고, 있으면 `navigate(-1)`, 없으면 공연 목록이다. 나가기 요청은 3번의 이동 확인이 보낸다.
   로그인 가드(`RequireAuth`)가 로그인 화면으로 보낼 때 이 표시를 `fromWork`로 넘기고(`guardRedirectState`), 로그인 화면이 돌아갈 때 다시 넣는다(`returnStateOf`, 0630의 4번).
   401 공통 처리와 회원가입은 기록이 하나 더 쌓여 넘기지 않는다.
6. **입장이 끝났을 때의 안내 자리**: 그 code의 문구를 요약의 안내 상자(`role="alert"`) 맨 위 줄에 두고, 다른 안내(5번째 좌석, 잡힘 안내)는 그 아래 줄에 쌓는다. 상자 아래에 '다시 줄 서기'(secondary, 넓게)를 둔다.
   시작한 공연(started)으로 막히면 이 안내와 '다시 줄 서기'를 지운다(다시 줄을 서도 거절된다).
7. **대기 표시의 모양**: 배치도 자리에 테두리 상자 하나(가운데 정렬). 제목 '입장을 기다리고 있습니다'(700), 내 앞 사람 수·'다음 차례입니다'(900, 강조색), 설명(400, 흐린 글씨). 긴 글은 줄을 바꾼다(`overflow-wrap: anywhere`).
   '대기 취소'는 상자 아래 가운데, 줄에서 빠진 화면의 두 버튼은 한 줄(좁으면 줄 바꿈)이다. 넓은 화면은 본문 폭(`--layout-content-width`) 안에 둔다.
8. **좌석 알림의 끊김 안내 5초**: 연결을 시작한 때(입장한 때)부터 센다. 전에는 화면을 연 때와 연결을 시작한 때가 같았다.
9. **테스트 방법**
   - MSW 핸들러 `queueHandlers`(메서드별 응답을 차례로, 받은 요청 기록)와 `seatPage.ts`의 `queueServer`. 좌석 선택·작품·결제 화면 테스트 파일은 `beforeEach`에서 바로 입장으로 두고, 대기열을 보는 테스트가 다시 덮는다.
   - 3초 간격·겹침·탭 보임은 결정 0461처럼 `setTimeout`만 가짜로 하고 `fireEvent`를 쓴다.
   - 좌석 알림 테스트 두 개('화면을 열 때의 공연 상세 응답 전에 받은 알림')는 이제 연결이 입장 뒤에만 열려 그 상황이 생기지 않는다. 같은 단언을 두고, 요청이 겹칠 수 있는
     '409 뒤 다시 불러오기와 다시 연결한 맞추기'로 준비 단계만 바꿨다. 끊김 안내 5초를 보는 테스트 하나도 입장(배치도가 그려짐)을 기다린 뒤 5초를 센다.

## 근거

- 1: 좌석 알림(`useSeatEvents`)과 같은 모양(훅이 타이머와 연결을 쥐고 화면은 결과만 그림)이라 읽기 쉽다. 입장 끝남은 고른 좌석과 함께 움직여 reducer에 둔다.
- 2: '앞 응답 뒤 3초'는 명세 그대로이고 `setInterval`은 느린 응답이 겹친다.
- 3: 결제 화면의 해제와 같은 `useBlocker` 방식이라 StrictMode에서 들어오자마자 나가지 않고, 정리 함수로 판단하지 않는다(spec 7.2 '구현 주의'). 결제 화면은 해제 뒤 보내 명세의 순서('해제 요청 뒤에')를 지킨다.
- 4: 줄을 서지 않은 사용자의 나가기는 할 일이 없고 공연 없음이면 404를 받는다.
- 5: 공연 상세에 작품 id가 없어(0614) 기록으로 판단한다. 로그인 가드와 로그인 화면은 기록을 바꾸므로(replace) 이어 줘도 앞 기록이 작품 화면이다.
- 6: 명세의 '요약의 안내 자리'를 지키면서 좌석을 고쳐도 남는 줄을 맨 위에 고정한다.

## 고려했지만 고르지 않은 것

- 순서 확인을 `setInterval`로: 2.
- `navigator.sendBeacon`: DELETE·`Authorization` 헤더를 보낼 수 없다.
- 컴포넌트 정리 함수에서 나가기: StrictMode에서 들어오자마자 나간다.
- `useBlocker`의 판단 함수 안에서 바로 나가기를 보내고 막지 않기: 판단 함수에 부수 효과를 두면 라우터가 판단을 다시 부를 때 두 번 보낼 수 있다.
- 좌석 알림 테스트 두 개를 지우기: 늦게 온 응답이 새 상태를 덮지 않는다는 판정은 여전히 필요하다.

## 적용과 남은 점

- 프론트엔드 `src/pages/seat/`(`useQueue.ts`, `QueueDisplay.tsx`, `SeatSelectPage.tsx`, `seatScreen.ts`), `src/pages/payment/PaymentPage.tsx`, `src/api/queue.ts`·`client.ts`(`keepalive`), `src/auth/loginRedirect.ts`·`RequireAuth.tsx`, `src/pages/login/LoginPage.tsx`, `src/pages/works/WorkPage.tsx`.
- 새로고침·창 닫기에 나가기를 보내지 않는 것은 라우터 이동이 아니라 단위 테스트로 흉내 낼 수 없다. 나가기를 라우터 이동으로만 보내는 구조가 보장한다.
- 대기 표시 360px은 손으로 확인했다(진행 기록). 자동 검사는 E2E 시나리오 5에 더할 그 뒤 E2E Issue의 일이다.
