# #167 프론트엔드: 좌석 골라 선물하기 — 선물 창 1단계의 좌석 고르기, 나눠 선물한 뒤 상세에 머물기, 취소 확인 창의 좌석 보내기, 새 거절 처리, 바뀐 안내 문구, 기존 E2E 맞추기

- 기간: 2026-12-05 ~
- Issue: [#167](https://github.com/Rasit-NP/curtain-call/issues/167)
- 관련 결정: 명세 [0660](../decisions/0660-gift-seats-adopted.md)(채택), [0664](../decisions/0664-gift-seats-api-and-screen-details.md)의 9~12번, [0665](../decisions/0665-gift-seats-test-matrix-and-docs.md),
  이 Issue의 [0680](../decisions/0680-gift-seats-screen-gaps-adopted.md)(채택)

## 배경

로드맵 3([#140](https://github.com/Rasit-NP/curtain-call/issues/140)) 4단계의 프론트엔드 Issue다. 백엔드 #166(PR #168)이 develop에 병합된 뒤(`13bf19d`) 시작했다.
명세 7.4·7.6·7.12대로 예매 상세의 선물 창에서 좌석을 고르고, 나눠 선물한 뒤 상세에 머물며, 취소·선물 요청에 좌석 목록을 담는다.

## 진행

1. 워크트리 브랜치 `feat/167-gift-seats-frontend`가 `origin/develop` 최신(`13bf19d`)에서 시작했는지 확인했다.
2. 루트·프론트엔드·E2E `CLAUDE.md`, 명세 5장·6.8·6.13~6.15·7.4·7.6·7.12, 결정 0660·0664·0665, 지금의 선물 창·예매 상세·API 코드를 읽었다.
3. **구현 전 질문**(결정 [0680](../decisions/0680-gift-seats-screen-gaps-adopted.md)): Issue의 질문 1(나눠 선물할 수 없다는 거절 뒤 같은 문장이 두 번 보임)과,
   코드를 읽다가 명세에 없는 화면 동작 두 가지(다시 불러오는 동안 무엇을 보일지, 다시 불러온 예매가 1석이 되어 좌석 자리가 없을 때 '예매 내용이 바뀌었습니다' 문구의 자리)를 함께 물었다.
   사람이 세 가지 모두 추천대로 답했다: 좌석 자리의 안내 한 번만, '불러오는 중입니다.'를 보이고 지난 좌석은 보이지 않음, 문구는 닉네임 칸 위.
