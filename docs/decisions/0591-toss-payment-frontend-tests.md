# 0591. 토스 결제 화면·E2E 테스트 방법: SDK는 vi.mock, 돌아온 주소는 라우터 기록으로, 기존 E2E는 가짜 결제창 '승인' 도우미, API 예매는 준비 → 아무 결제 키로 승인

- 상태: 에이전트 결정
- 날짜: 2026-12-02
- 결정한 사람: 에이전트(Issue #148 '에이전트가 정하는 것': 테스트 방법(SDK 흉내 등))
- 관련: Issue [#148](https://github.com/Rasit-NP/curtain-call/issues/148), 결정 [0573](0573-fake-toss.md), [0575](0575-toss-test-matrix-and-docs.md), [0590](0590-toss-payment-screen-impl.md), spec 6.7.2, 7.3

## 결정

1. **SDK 흉내**: 결제 화면 테스트는 `vi.mock('@tosspayments/tosspayments-sdk')`로 `loadTossPayments`·`payment`·`requestPayment`를 흉내 내고, 부른 값(화면용 키, `customerKey: ANONYMOUS`, `requestPayment`의 값 전체)을 그대로 비교한다.
   열린 결제창은 끝나지 않는 약속으로 흉내 내고(Redirect 방식은 페이지를 옮긴다), 열지 못함·구매자 취소는 거절하는 약속으로 만든다. 실제 토스 스크립트는 불러오지 않는다.
2. **돌아온 주소**: 토스 결제창에서 돌아오는 것은 결과가 붙은 주소로 화면을 처음 그려 흉내 낸다. 가짜 결제창의 버튼이 붙인 값은 처리 뒤 주소에서 곧바로 지워지므로, 라우터 상태를 구독해 지나간 주소를 쌓아 본다(`trackLocations`).
3. **MSW 핸들러**: 결제 준비(`preparePaymentHandler`)와 승인(`confirmPaymentHandler`)을 따로 두고, 받은 요청마다 `Idempotency-Key` 헤더(없어야 한다)와 본문을 쌓는다. 토큰이 없으면 서버처럼 401이다.
4. **기존 E2E**: 결제하는 시나리오(1·5·7·10·11)는 '결제하기' 뒤 `approveFakeCheckout`(가짜 결제창의 '승인')를 한 줄 더한다. 기대값과 다른 단계는 바꾸지 않았다.
   시나리오 5(360px)는 가짜 결제창도 다른 창처럼 재서(창이 화면 폭 안, 창 안 가로 스크롤 없음, 넘친 버튼 없음, 초점은 '결제 취소') '승인'한다.
5. **API로 예매를 만드는 도우미**(`e2e/tests/support/api.ts`의 `reserveSeats`): 결제 준비 → 준비 응답의 `orderId`·`amount`와 `fake_<UUID>` 결제 키로 승인한다. E2E의 백엔드는 가짜 토스라 결제 키를 검사하지 않는다(spec 6.7.2). k6 `load/lib/api.js`와 같은 모양이다.

## 근거

- SDK 함수의 경계에서 흉내 내면 화면이 SDK에 넘기는 값(토스 문서의 모양)을 그대로 본다. 래퍼(`tossCheckout.ts`)를 흉내 내면 그 값이 테스트에서 빠진다.
- 기존 E2E는 화면 흐름이 '결제창 한 번'만큼 길어졌을 뿐이라 한 줄로 맞추는 것이 바뀐 흐름에 맞춘 최소 변경이다(Issue #148 '기존 E2E'). 결제창 취소·카드 거절 흐름은 새 시나리오 13(그 뒤 E2E Issue)이 맡는다.

## 고려했지만 고르지 않은 것

- 가짜 결제창의 버튼 이동을 `window.location`으로 흉내 내 보기: jsdom은 페이지 이동을 하지 않는다(0590의 4번과 같은 이유).
- E2E에서 가짜 결제창 대신 API로 결제하기: 화면의 돌아온 뒤 처리(승인 요청)를 E2E가 지나지 않게 된다.

## 적용과 남은 점

- `frontend/src/pages/payment/PaymentPage.test.tsx`, `frontend/src/api/payments.test.ts`, `frontend/src/test/handlers.ts`·`data.ts`, `e2e/tests/support/ui.ts`·`api.ts`와 결제하는 E2E 다섯 파일.
- 새 시나리오 13과 그 대응표 행은 그 뒤 E2E Issue가 쓴다.
