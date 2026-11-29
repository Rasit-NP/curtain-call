# #105 예매 상세 화면과 예매 취소(R9): 내 예매 → 티켓 모양 상세, 취소 확인 창, 좌석 보기, 선물하기 안내

- 기간: 2026-11-29 ~
- Issue: [#105](https://github.com/Rasit-NP/curtain-call/issues/105), PR: (만들기 전)
- 관련 결정: 사람이 정한 [0360](../decisions/0360-reservation-cancel-adopted.md), #102의 화면 세부 [0362](../decisions/0362-cancel-internal-states.md),
  기존 [0132](../decisions/0132-frontend-late-responses-and-auth-notice.md)(늦게 온 응답), [0280](../decisions/0280-ui-direction-adopted.md)(UI 방향), [0285](../decisions/0285-responsive-impl.md)(좌석 칸 줄이기), [0300](../decisions/0300-screen-redesign-adopted.md)(꾸밈 포스터)

## 배경

- 로드맵 2 #64의 5단계(예매 취소) 중 프론트엔드 항목이다. 명세 Issue #102(PR #103)가 화면을 정했다(명세 7.4·7.12, 결정 0360).
- 지금 내 예매 화면은 목록만 있고 예매를 누를 곳이 없다. 이 Issue는 예매마다 티켓 모양의 예매 상세 화면을 만들고, 그 화면에서 예매 취소·좌석 보기·선물하기(준비 중 안내)를 할 수 있게 한다.
- 백엔드 #104(취소·예매 상세 API, 새 오류 코드 두 개)와 별도 워크트리 세션에서 동시에 진행한다. 개발하는 동안에는 MSW로 명세 6.13·6.14를 흉내 낸다.
  새 오류 코드(`REFUND_FAILED`, `CANCEL_DEADLINE_PASSED`)는 #104가 오류 코드 표·`errors.ts`·`errorMessages.ts`에 더하므로, 두 코드에 기대는 처리와 테스트는 #104가 병합된 뒤 main을 받아 쓴다.

## 진행

1. Issue #105, 루트·`frontend/` `CLAUDE.md`, 결정 목차와 관련 결정(0132, 0280, 0360, 0362), 명세 5장·6.13·6.14·7.1·7.4·7.5·7.6·7.12, 대응표의 프론트 행,
   #102 세션의 인계 메모를 읽었다. 워크트리 브랜치를 `feat/105-reservation-detail`로 바꿨다(`origin/main` 812dfae 위). 이때 #104는 PR이 없었다.
