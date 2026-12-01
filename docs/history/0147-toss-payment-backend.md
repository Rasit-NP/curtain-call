# #147 토스 결제(백엔드): 결제 준비·승인 API, 토스 승인·결제 취소 연동, 가짜 토스, 주문 정리, 키 설정, 새 오류 코드, k6 갱신

- 기간: 2026-12-02~
- Issue: [#147](https://github.com/Rasit-NP/curtain-call/issues/147). PR은 프론트엔드 Issue [#148](https://github.com/Rasit-NP/curtain-call/issues/148)이 이 브랜치에 이어서 하나로 만든다.
- 브랜치: `feat/147-toss-payment-backend`(`origin/develop`의 `28c02b0`에서 시작)
- 관련 결정: 명세 결정 [0570](../decisions/0570-toss-payment-adopted.md)(사람), [0571](../decisions/0571-toss-integration-details.md)~[0573](../decisions/0573-fake-toss.md), [0575](../decisions/0575-toss-test-matrix-and-docs.md)

## 배경

로드맵 3([#140](https://github.com/Rasit-NP/curtain-call/issues/140))의 2단계(토스 결제, 테스트 모드)의 백엔드다. #145(PR [#146](https://github.com/Rasit-NP/curtain-call/pull/146))에서 정한 명세(2장, 6.7·6.7.1~6.7.5, 6.13)를 구현한다.
결제 요청이 한 번(`POST /api/payments` + `Idempotency-Key`)에서 두 단계(결제 준비 → 토스 결제창 → 결제 승인)로 바뀐다.
결제 화면·E2E는 예전 요청을 쓰므로, 이 Issue는 PR을 만들지 않고 브랜치를 올린다. #148이 같은 브랜치에서 화면과 E2E를 고쳐 PR 하나로 함께 병합한다(사람이 2026-12-02 정함).

## 진행

1. 브랜치를 `origin/develop` 최신에서 만들고 Issue #147·#148, 루트·백엔드·부하·프론트엔드 `CLAUDE.md`, 결정 0570~0575·0555·0453·0372·0360·0361·0362·0006,
   명세 2.1~2.4·6.7·6.7.1~6.7.5·6.13·7.6, 대응표의 토스 행, 배포 문서의 '토스페이먼츠 테스트 키' 절, 지금 결제·취소 코드와 테스트를 읽었다.
