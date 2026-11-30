# #116 E2E 예매 선물하기(R10): 화면으로 선물 → 받는 사람의 내 예매·예매 상세 꼬리표 → 받은 예매 취소, 360px 선물 창

- 기간: 2026-11-30 ~
- Issue: [#116](https://github.com/Rasit-NP/curtain-call/issues/116)
- 관련 결정: 기존 [0161](../decisions/0161-e2e-environment.md)·[0162](../decisions/0162-e2e-setup-impl.md)·[0163](../decisions/0163-e2e-test-writing.md)(E2E 환경과 작성 규칙),
  [0320](../decisions/0320-e2e-signup-scenarios.md)(먼저 있어야 하는 계정은 회원가입 API로), [0390](../decisions/0390-e2e-reservation-cancel.md)(시나리오 10과 360px 예매 상세 검사),
  [0400](../decisions/0400-gift-adopted.md)·[0402](../decisions/0402-gift-internal-and-api-details.md)·[0403](../decisions/0403-r10-test-matrix.md)(선물 정책과 E2E 범위),
  [0420](../decisions/0420-gift-screen-impl.md)(선물 화면 구현)을 따른다

## 배경

- 로드맵 2 #64의 '5단계 다음(선택): 선물하기' 마지막 항목이다. 명세(#110), 예매 선물 API(#112, PR #114), 화면(#113, PR #115)은 병합·배포됐다.
  그런데 선물 흐름은 백엔드 통합·동시성 테스트, k6, MSW로 서버를 흉내 낸 프론트 단위 테스트만 검증한다.
- 이 Issue는 실제 백엔드(임시 DB)와 화면을 함께 띄워 보낸 사람의 선물부터 받는 사람의 확인·취소까지 보고, 대응표에 `미작성`으로 남은 E2E 행 두 개(R10 정상 흐름, 360px 선물 창·꼬리표)를 쓴다.
  제품 코드는 바꾸지 않는다.
- 동시에 진행하는 Issue는 없다. Issue 본문은 2026-11-30 메인 세션에서 사람이 승인했다.

## 진행

1. Issue, 루트·`e2e/` `CLAUDE.md`, 결정 목차와 관련 결정(0320, 0390, 0400, 0402, 0403, 0420), 명세 6.14·6.15·7.4·7.6·7.12,
   대응표의 R10 절·'E2E 시나리오 대응'·360px 선물 창 행, 시나리오 5·10과 `e2e/tests/support/`, 선물 창·예매 상세·내 예매 화면을 읽었다.
   워크트리 브랜치를 `test/116-e2e-gift`로 만들었다(`origin/main` 42558d7 위).
