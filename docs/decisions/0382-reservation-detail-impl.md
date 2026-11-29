# 0382. 예매 상세 구현: 배치도는 공통 SeatMap으로 나눠 함께 쓰기, 좌석 보기의 좌석은 이름 있는 그림(img), 취소 안내는 라우터 기록 state로 넘기고 보여 준 뒤 지우기, 응답별 처리와 테스트 방법

- 상태: 에이전트 결정
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #105 '에이전트가 정하는 것': 좌석 보기 배치도에 좌석 선택 화면의 배치도 컴포넌트를 다시 쓸지, 컴포넌트 구조, MSW 응답, 테스트 방법)
- 관련: Issue [#105](https://github.com/Rasit-NP/curtain-call/issues/105), 결정 [0132](0132-frontend-late-responses-and-auth-notice.md), [0285](0285-responsive-impl.md), [0360](0360-reservation-cancel-adopted.md), [0362](0362-cancel-internal-states.md),
  [0380](0380-app-dialog-a11y.md), [0381](0381-ticket-card-layout.md), spec 6.13, 6.14, 7.4, 7.12

## 결정

- **배치도 공통 컴포넌트**: 좌석 선택 화면의 '무대'·좌석 격자(이름 '좌석'인 group)·범례를 `src/components/SeatMap.tsx`로 옮기고, 좌석 선택과 좌석 보기가 함께 쓴다.
  칸 크기 규칙(배치도 폭과 칸 수로 줄임, 최대 44px·최소 28px, 결정 0285)이 한 곳에 있다. 좌석 요소는 화면이 그린다(`renderSeat`): 좌석 선택은 버튼, 좌석 보기는 그림.
  칸의 상태별 색은 화면의 CSS가 정하므로, 공통 칸 모양은 `border` 축약형 대신 두께·모양만 정한다(CSS 순서와 상관없이 화면의 테두리 색이 남는다).
  좌석 선택 화면의 동작·접근성 이름은 그대로이고 기존 테스트가 모두 통과한다.
- **좌석 보기의 좌석**: 누를 수 없는 표시라 버튼이 아니라 `role="img"`이고, 접근성 이름은 내 좌석 `{표시 이름} 내 좌석`, 다른 좌석 `{표시 이름}`이다. 좌석 안 글자는 표시 이름이다.
  `seatMap`이 비면 배치도 없이 '닫기'만 둔다(명세에 빈 배치는 없지만 `Math.max`가 무한대가 되지 않게).
- **API 함수**(`src/api/reservations.ts`): `getReservation(id: string)`은 주소의 값을 그대로 받아 경로 한 칸으로 인코딩한다(`getHold`와 같다). `cancelReservation(id: number)`은 본문 없는 POST이고 204면 `undefined`로 끝난다.
- **예매 상세 화면**(`src/pages/reservations/ReservationDetailPage.tsx`): `ReservationDetailRoute`가 예매마다 화면을 새로 만든다(`key`).
  - '예매 취소'를 누를 수 있는지는 응답의 `cancellation`과, 취소 응답 `409`로 알게 된 값(`closedBy`)만 본다. 기기 시계를 읽지 않는다.
  - 취소: 요청 중 두 번째 클릭은 `ref`로 막는다(버튼이 막히기 전에 들어온 클릭). `204`면 화면이 아직 떠 있을 때만 `navigate(RESERVATIONS_PATH, { replace: true, state })`.
    떠난 뒤 온 응답은 무엇이든 버린다(결정 0132). 그 밖의 응답은 창을 닫고, `409 PERFORMANCE_STARTED`는 CLOSED로, 나머지는 code별 문구(`AUTH_REQUIRED`는 그리지 않음)로 보여 준다.
    `404` 문구 아래에는 '내 예매' 링크를 둔다. '예매 취소'를 다시 누르면 문구를 지운다.
  - 화면을 떠나는 것은 막지 않는다(`useBlocker` 없음). 다시 보내도 204이기 때문이다(spec 6.13).
- **내 예매의 취소 안내**: 예매 상세가 라우터 기록 state(`canceledReservationState(amount)`, `src/paths.ts`)로 금액을 넘긴다.
  내 예매는 처음 그릴 때 그 값을 화면 상태로 옮기고, 지금 기록의 state를 지운다(같은 주소로 `replace`). 그래서 다른 화면에 갔다가 메뉴로 오든 뒤로가기로 오든, 새로 고쳐도 다시 보이지 않는다.
- **새 오류 코드 두 개에 기대는 처리**(`402 REFUND_FAILED`, `409 CANCEL_DEADLINE_PASSED`)와 그 테스트는 백엔드 #104가 `errors.ts`·`errorMessages.ts`에 코드를 더해 병합된 뒤 main을 받아 썼다.
  `409 CANCEL_DEADLINE_PASSED`는 ON_SITE로(`closedBy`), `402`는 다른 오류처럼 문구만 보여 주고 다시 취소할 수 있게 둔다.
  ON_SITE 안내는 7.6의 `CANCEL_DEADLINE_PASSED` 문구(`errorMessage`)를 그대로 쓰고, CLOSED 안내('시작한 공연은 취소할 수 없습니다.')만 화면 파일에 둔다(7.6 표에 없는 취소 화면 전용 문구).
- **테스트**: MSW 핸들러 `reservationDetailHandler`(토큰 없으면 401, 다른 번호 404), `cancelHandler`(토큰 없으면 401, 받은 요청의 번호·인증 헤더·본문을 쌓음), 데이터 `aReservationDetail`·`aSeatPlace`.
  - 늦게 온 응답은 응답을 붙잡아 둔 채(`gate`) `router.navigate(-1)`로 떠난 뒤 풀고 `settleRequests`로 기다린다.
  - 같은 순간의 두 클릭은 한 `act` 안에서 `click()`을 두 번 불러 흉내 낸다. user-event의 `dblClick`은 첫 클릭 뒤 버튼이 이미 막혀 가드까지 닿지 않는다.
  - 기기 시계는 `vi.useFakeTimers({ toFake: ['Date'] })`와 `vi.setSystemTime`으로 옮긴다.

## 근거

- 배치도를 나누면 좌석 보기 창이 좌석 선택과 같은 크기 규칙을 따른다는 것이 코드로 보장된다(명세 7.12 '좌석 선택과 같은 규칙'). 복사하면 한쪽만 고칠 위험이 있다.
- 좌석 보기의 좌석을 막힌 버튼으로 두면 화면 읽기 프로그램이 '누를 수 없는 버튼'으로 읽어 누를 수 있는 것처럼 들린다. 그림 역할에 이름을 주면 테스트와 화면 읽기 프로그램이 이름으로 찾는다.
- 기록 state를 지우지 않으면 뒤로가기로 내 예매에 돌아올 때 그 기록의 state가 남아 안내가 다시 보인다(명세 7.4 '다른 화면으로 갔다가 다시 오면 보이지 않는다' 위반). 되돌림 확인에서 이 경우를 테스트가 잡는다.

## 고려했지만 고르지 않은 것

- 배치도 CSS를 좌석 보기에 복사: 칸 크기 규칙이 두 곳이 된다.
- 좌석 보기의 좌석을 목록(`ul`/`li`): 목록 항목은 글자에서 이름을 만들지 않아 `내 좌석`을 이름에 넣기 어렵다.
- 취소 안내를 전역 상태나 `sessionStorage`로 넘기기: 상태 관리 라이브러리를 쓰지 않고(frontend/CLAUDE.md), 라우터 이동에 붙는 값이 '이동할 때 넘긴 값'(명세 7.4)과 그대로 맞는다.

## 적용과 남은 점

- 되돌림 확인 스물세 가지(PR 본문과 history)에서 모두 노린 테스트가 실패했다. 처음에는 '두 번째 클릭 막기'를 빼도 실패하는 테스트가 없어 같은 순간의 두 클릭 테스트를 더했다.
- 새 E2E 시나리오(취소 흐름, 360px 예매 상세·좌석 보기)는 5단계 E2E Issue가 쓴다.
