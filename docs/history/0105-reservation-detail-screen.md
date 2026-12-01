# #105 예매 상세 화면과 예매 취소(R9): 내 예매 → 티켓 모양 상세, 취소 확인 창, 좌석 보기, 선물하기 안내

- 기간: 2026-11-29 ~ 2026-11-30
- Issue: [#105](https://github.com/Rasit-NP/curtain-call/issues/105), PR: [#107](https://github.com/Rasit-NP/curtain-call/pull/107)
- 관련 결정: 이 Issue의 에이전트 결정 [0380](../decisions/0380-app-dialog-a11y.md)(앱 안의 창 접근성), [0381](../decisions/0381-ticket-card-layout.md)(티켓 카드 모양), [0382](../decisions/0382-reservation-detail-impl.md)(구현).
  사람이 정한 [0360](../decisions/0360-reservation-cancel-adopted.md), #102의 화면 세부 [0362](../decisions/0362-cancel-internal-states.md),
  기존 [0132](../decisions/0132-frontend-late-responses-and-auth-notice.md)(늦게 온 응답), [0280](../decisions/0280-ui-direction-adopted.md)(UI 방향), [0285](../decisions/0285-responsive-impl.md)(좌석 칸 줄이기), [0300](../decisions/0300-screen-redesign-adopted.md)(꾸밈 포스터)

## 배경

- 로드맵 2 #64의 5단계(예매 취소) 중 프론트엔드 항목이다. 명세 Issue #102(PR #103)가 화면을 정했다(명세 7.4·7.12, 결정 0360).
- 지금 내 예매 화면은 목록만 있고 예매를 누를 곳이 없다. 이 Issue는 예매마다 티켓 모양의 예매 상세 화면을 만들고, 그 화면에서 예매 취소·좌석 보기·선물하기(준비 중 안내)를 할 수 있게 한다.
- 백엔드 #104(취소·예매 상세 API, 새 오류 코드 두 개)와 별도 워크트리 세션에서 동시에 진행한다. 개발하는 동안에는 MSW로 명세 6.13·6.14를 흉내 낸다.
  새 오류 코드(`REFUND_FAILED`, `CANCEL_DEADLINE_PASSED`)는 #104가 오류 코드 표·`errors.ts`·`errorMessages.ts`에 더하므로, 두 코드에 기대는 처리와 테스트는 #104가 병합된 뒤 main을 받아 쓴다.

## 진행

1. Issue #105, 루트·`frontend/` `CLAUDE.md`, 결정 목차와 관련 결정(0132, 0280, 0360, 0362), 명세 5장·6.13·6.14·7.1·7.4·7.5·7.6·7.12, 대응표의 프론트 행,
   #102 세션의 인계 메모를 읽었다. 워크트리 브랜치를 `feat/105-reservation-detail`로 바꿨다(`origin/main` 812dfae 위). 이때 #104는 PR이 없었다.
2. #104와 결정 번호가 겹치지 않게, 이 Issue는 0380번대를 쓴다고 세션 묶음의 공유 메모에 남겼다(#102는 0360번대를 썼다).
3. 완료 조건마다 실패하는 테스트를 먼저 썼다. 타입 `ReservationDetail`·`SeatPlace`·`Cancellation`, 테스트 데이터 `aReservationDetail`·`aSeatPlace`, MSW 핸들러 `reservationDetailHandler`·`cancelHandler`를 더하고
   API 함수 테스트(5개), 예매 상세 화면 테스트(`ReservationDetailPage.test.tsx`, 35개), 내 예매의 카드 링크·취소 안내 테스트(5개)를 썼다. 돌려 보니 새 테스트 45개가 모두 실패했다
   (`getReservation`·`cancelReservation`이 없음, `/reservations/:id` 화면이 없음, 카드가 링크가 아님).
4. 구현: API 함수, 경로(`RESERVATION_PATH`, `reservationPath`, 취소 안내를 넘기는 기록 state), 라우트, 예매 상세 화면, 앱 안의 창(`Dialog`), 내 예매의 카드 링크와 취소 안내.
   좌석 보기 창이 좌석 선택과 같은 규칙으로 칸을 줄이게 배치도(무대·격자·범례)를 공통 `SeatMap`으로 나눠 좌석 선택 화면도 그것을 쓰게 했다(결정 0382). 좌석 선택 테스트는 그대로 통과했다.
   - `<dialog>.showModal()`은 jsdom 31에 없어 쓰지 않고 `role="dialog"`를 직접 만들었다(초점, Esc, Tab 가두기, 결정 0380).
   - 톱니 가장자리를 CSS 마스크로 만들었더니 같은 요소의 그림자까지 잘려, 그림자는 카드를 감싼 요소에 `drop-shadow`로 옮겼다.
5. 내가 쓴 테스트의 잘못 두 가지를 고쳤다. 기대하는 내용은 그대로다.
   - 티켓 카드 테스트가 `getByText('예매번호 2026-…')`로 찾았는데, 번호를 굵게 하려고 `<span>`으로 나눠 글자가 두 요소에 걸쳐 찾지 못했다. 카드의 글자에서 항목을 차례로 찾게 바꿨다.
   - 내 예매 취소 안내 테스트 둘이 전체 실행에서만 가끔 실패했다(`Found multiple elements with the role "status"`). 목록을 불러오는 중의 '불러오는 중입니다.'와 겹친 것이라, 목록이 그려진 뒤에 안내를 보게 했다. 다섯 번 연달아 통과했다.
6. `./scripts/verify.sh frontend`(타입·린트·전체 테스트·빌드)가 통과했다. 두 커밋(배치도 나누기 `refactor`, 화면 `feat`)으로 남겼다.
7. 스크린샷: 명세 6.8·6.13·6.14 모양으로 응답하는 작은 Node 흉내 API(예매 셋: AVAILABLE·ON_SITE·CLOSED, 공연장 세 가지 배치)를 빈 포트에 띄우고 개발 서버를 그쪽으로 돌려,
   Playwright로 1280px·360px 스크린샷 20장(예매 상세 셋, 확인 창, 요청 중, 좌석 보기 두 공연장, 선물하기, 내 예매, 좌석 선택)을 찍었다. 모든 화면의 가로 넘침은 0px,
   360px 좌석 보기 창의 9칸 배치도는 칸 폭 28.4px로 배치도 안 스크롤 없이 들어간다(창 둘레 여백을 휴대폰에서 8px로 둔 까닭, 결정 0380).
8. 되돌림 확인: 구현을 한 부분씩 되돌려 노린 테스트가 실패하는지 보고, 매번 원래대로 돌렸다.

   | 되돌린 것 | 실패한 테스트 |
   |---|---|
   | A. cancellation을 무시하고 늘 누를 수 있게 | ON_SITE, CLOSED, 409 PERFORMANCE_STARTED |
   | B. 기기 시계로 마감을 판단 | 기기 시계로 시작했어도 AVAILABLE이면 열림 |
   | C. 204 뒤 기록에 쌓기(push) | 204면 replace 이동(뒤로가기가 앞 화면으로) |
   | D. 떠난 뒤 온 204에도 이동 | 떠난 뒤 204면 옮기지 않음 |
   | E. 두 번째 클릭 막기(ref) 없음 | (처음에는 없음 → 9번) 같은 순간의 두 클릭 |
   | F. 409 PERFORMANCE_STARTED를 7.6 문구로 | 409 PERFORMANCE_STARTED |
   | G. 404 뒤 '내 예매' 링크 없음 | 취소 응답 404 |
   | H. 다시 누를 때 문구를 지우지 않음 | 그 밖의 오류 다섯 가지 |
   | I. 내 좌석 이름에서 '내 좌석' 빠짐 | 좌석 보기 |
   | J. 오류 응답 뒤 창을 닫지 않음 | 409, 404, 그 밖의 오류 다섯 가지 |
   | K. 요청 중에도 Esc로 닫힘 | 요청 중 막기 |
   | L. 닫힐 때 막힌 버튼 대신 줄 곳 없음 | 409 PERFORMANCE_STARTED(초점) |
   | M. Tab 가두기 없음 | Esc·Tab |
   | N. 확인 창의 첫 초점을 창 자체로 | 확인 창 내용(초점), Esc·Tab |
   | O. 내 예매가 기록의 취소 안내를 지우지 않음 | 다른 화면에 갔다 오면 보이지 않음 |
   | P. 카드 링크가 내 예매로 감 | 카드 링크 |
   | Q. 취소 안내에 고정 금액 | 취소한 예매의 금액(90,000원) |
   | R. 취소 요청에 토큰을 붙이지 않음 | API R6, 화면 R6, 취소를 보내는 화면 테스트 14개 |
   | S. 취소 요청에 본문 | API(본문 없음) |
   | T. 예매 번호를 인코딩하지 않음 | API(경로 한 칸) |

9. E(두 번째 클릭 막기)를 되돌려도 실패하는 테스트가 없었다. user-event의 `dblClick`은 첫 클릭 뒤 React가 다시 그려 버튼이 막힌 다음 두 번째 클릭을 보내, 가드까지 닿지 않는다.
   한 `act` 안에서 `click()`을 두 번 부르는 테스트(버튼이 막히기 전의 같은 순간)를 더했고, 같은 변형에서 그 테스트가 실패하는 것을 확인했다.
10. 대응표의 프론트 행(R6 둘, R6 API, R7 둘, R9 아홉, 규칙 밖 여덟)을 `작성`으로 바꾸고 앱 안의 창 행을 더했다. 새 오류 코드에 기대는 R9 두 행(402, 409 CANCEL_DEADLINE_PASSED)은 #104 병합 뒤 쓴다.
    `frontend/CLAUDE.md`(구조, 인증 화면, 예매 카드 링크, 여섯 화면의 포스터, 예매 상세·창·좌석 보기 규칙), 결정 0380~0382를 썼다.
11. 스크린샷 12장(1280px·360px의 AVAILABLE·ON_SITE·CLOSED, 확인 창, 좌석 보기 창, 360px 내 예매와 요청 중)을 사람에게 보냈고, 사람은 "이대로 진행"이라고 답했다.
    이때 #104는 PR #106으로 병합돼 있었다.
12. `origin/main`(521061c, #104 병합)으로 다시 쌓았다. 충돌은 문서 넷이었다. 기록·결정 목차와 `docs/agent-log.md`는 두 쪽 줄을 모두 남기고,
    대응표는 R9 절의 백엔드 행은 #104 쪽, 프론트 행은 이 Issue 쪽을 골랐다(현황 문장은 #104 쪽 뒤에 이 Issue의 문장을 붙임).
    #104의 예매 상세 응답(`ReservationDetailResponse`)이 이 Issue의 타입과 같은 모양인지 확인했다.
13. 새 오류 코드에 기대는 테스트 둘을 먼저 썼다. `409 CANCEL_DEADLINE_PASSED`는 실패했고(버튼이 막히지 않음), `402 REFUND_FAILED`는 처음부터 통과했다.
    402는 '그 밖의 오류'와 같은 처리(문구, 다시 취소 가능)이고 #104가 문구를 더해, 이 Issue가 더할 코드가 없기 때문이다.
    `CANCEL_DEADLINE_PASSED`를 ON_SITE로 바꾸고, ON_SITE 안내를 7.6 문구 파일(`errorMessage('CANCEL_DEADLINE_PASSED')`)에서 읽게 했다.
    되돌림 확인 셋을 더했다: U(409 CANCEL_DEADLINE_PASSED를 문구로) → 그 테스트, V(402 뒤 다시 취소할 수 없게) → 402 테스트, W(ON_SITE 안내를 다른 문구로) → ON_SITE·409 테스트.
14. `./scripts/verify.sh` 전체(하네스, 백엔드 단위·통합·빌드, 프론트엔드 521개·빌드, E2E 14개, k6 정확성 검사)가 로컬에서 통과했다. 기존 E2E는 고칠 곳이 없었다.
    PR [#107](https://github.com/Rasit-NP/curtain-call/pull/107)을 만들었다. 리뷰 강도는 규칙 코드(R9 취소, R6)라 `high`다.

## 결과

사람이 PR [#107](https://github.com/Rasit-NP/curtain-call/pull/107)을 PR CI `verify`가 통과한 뒤 2026-11-30 00:10(한국 시간)에 main에 병합했다(병합 커밋 `19e6525`). main CD([실행 46276906317](https://github.com/Rasit-NP/curtain-call/actions/runs/46276906317))의 `verify`가 통과하고 `deploy`가 배포했다(백엔드·웹 이미지를 새로 올림).
병합한 내용: feat: 예매 상세 화면과 예매 취소(R9) — 티켓 카드, 취소 확인 창, 좌석 보기, 선물하기 안내, 내 예매 카드 링크.

이 절은 처음에 없었다. 병합 뒤 [#136](https://github.com/Rasit-NP/curtain-call/issues/136)에서 더했다.
