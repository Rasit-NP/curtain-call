# #113 예매 선물하기 화면(R10): 두 단계 선물 창, 받은 선물 꼬리표, 받은 예매의 취소 안내

- 기간: 2026-11-30 ~
- Issue: [#113](https://github.com/Rasit-NP/curtain-call/issues/113), PR: (작성 중)
- 관련 결정: 사람이 정한 [0400](../decisions/0400-gift-adopted.md)(선물 정책·문구, #110 세션의 10·11번 포함), #110의 에이전트 결정 [0402](../decisions/0402-gift-internal-and-api-details.md)(화면 배치·초점)·[0403](../decisions/0403-r10-test-matrix.md)(대응표),
  기존 [0132](../decisions/0132-frontend-late-responses-and-auth-notice.md)(늦게 온 응답), [0280](../decisions/0280-ui-direction-adopted.md)(UI 방향), [0380](../decisions/0380-app-dialog-a11y.md)(앱 안의 창), [0381](../decisions/0381-ticket-card-layout.md)(티켓 카드), [0382](../decisions/0382-reservation-detail-impl.md)(예매 상세 구현)

## 배경

- 로드맵 2 #64 '5단계 다음(선택): 선물하기'의 프론트엔드 항목이다. 명세 Issue #110(PR #111)이 화면을 정했다(명세 7.4·7.6·7.12).
- 지금은 예매 상세의 '선물하기'를 누르면 '선물하기는 준비 중입니다.'만 나온다. 이 Issue는 두 단계 선물 창으로 선물하게 하고, 받은 예매에 꼬리표와 안내를 보여 준다.
- 백엔드 #112(선물 API, 새 오류 코드 세 개)와 별도 워크트리 세션에서 동시에 진행한다. 개발하는 동안에는 MSW로 명세 6.8·6.14·6.15를 흉내 낸다.
  새 오류 코드(`REGIFT_NOT_ALLOWED`, `RECIPIENT_NOT_FOUND`, `GIFT_TO_SELF`)는 #112가 오류 코드 표·`errors.ts`·`errorMessages.ts`에 더하므로, 세 코드에 기대는 처리와 테스트는 #112가 병합된 뒤 main을 받아 쓴다.

## 진행

1. Issue #113, 루트·`frontend/`·`e2e/` `CLAUDE.md`, 관련 결정(0132, 0380~0382, 0400, 0402, 0403), 명세 5장·6.8·6.14·6.15·7.4·7.6·7.10·7.12, 대응표의 R6·R7·R9·R10 절과 규칙 밖 명세 동작의 프론트 행,
   바로 앞의 같은 종류 작업(#105, PR #107)을 읽었다. 워크트리 브랜치를 `feat/113-gift-screen`으로 바꿨다(`origin/main` ff42596 위). 이때 #112는 PR이 없었다.
