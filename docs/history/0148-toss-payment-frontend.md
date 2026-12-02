# #148 토스 결제(프론트엔드): 결제 준비 → 토스 결제창·가짜 결제창, 돌아온 뒤 승인·실패 처리, 다시 시도, 테스트 결제 안내, 기존 E2E 맞추기

- 기간: 2026-12-02~
- Issue: [#148](https://github.com/Rasit-NP/curtain-call/issues/148). 백엔드 [#147](https://github.com/Rasit-NP/curtain-call/issues/147)과 PR 하나로 함께 닫는다.
- 브랜치: `feat/148-toss-payment-frontend`(`origin/feat/147-toss-payment-backend`의 `0500233`에서 시작)
- 관련 결정: 명세 결정 [0570](../decisions/0570-toss-payment-adopted.md)·[0574](../decisions/0574-payment-screen-details-adopted.md)(사람), [0571](../decisions/0571-toss-integration-details.md)·[0573](../decisions/0573-fake-toss.md)·[0575](../decisions/0575-toss-test-matrix-and-docs.md)

## 배경

로드맵 3([#140](https://github.com/Rasit-NP/curtain-call/issues/140))의 2단계(토스 결제, 테스트 모드)의 화면이다. 백엔드 #147이 결제를 결제 준비(`POST /api/payments`) → 결제 승인(`POST /api/payments/confirm`)의 두 단계로 바꿨고,
결제 화면과 E2E는 아직 예전 요청(`Idempotency-Key` + `POST /api/payments`로 바로 결제)을 써서 #147 브랜치만으로는 E2E와 전체 검증이 실패한다.
결제 요청 형식이 바뀌어 따로 병합할 수 없으므로, 사람이 #147 → #148을 한 브랜치에 이어서 하고 PR 하나로 병합하기로 정했다(2026-12-02).

## 진행

1. 시작: #147 브랜치에서 `feat/148-toss-payment-frontend`를 만들고 Issue, #147 진행 기록의 '#148에 넘길 것', 명세 6.7·7.1·7.3·7.5·7.6, 결정 0570·0571·0573·0574·0575·0130·0131·0134·0380을 읽었다.
   명세 7.3이 돌아온 주소의 새로고침, 결과를 모를 때의 주소, 401 뒤 다시 로그인한 경우까지 정해 두어, 사람에게 새로 물을 화면 정책은 찾지 못했다.
