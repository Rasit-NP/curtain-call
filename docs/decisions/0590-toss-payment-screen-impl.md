# 0590. 토스 결제 화면 구현: SDK는 TOSS일 때만 동적 import, 결제창 닫기(USER_CANCEL)는 취소로, 돌아온 결과는 들어올 때의 상태와 가짜 결제창 버튼에서 처리, 가짜 결제창은 같은 화면 안의 이동

- 상태: 에이전트 결정
- 날짜: 2026-12-02
- 결정한 사람: 에이전트(Issue #148 '에이전트가 정하는 것': 화면 구조, 토스 결제창 SDK를 불러오는 방식, 가짜 결제창의 모양)
- 관련: Issue [#148](https://github.com/Rasit-NP/curtain-call/issues/148), 결정 [0570](0570-toss-payment-adopted.md)·[0574](0574-payment-screen-details-adopted.md)(사람), [0571](0571-toss-integration-details.md)의 1번, [0573](0573-fake-toss.md)의 2번,
  [0131](0131-frontend-payment-recommended.md)·[0134](0134-frontend-payment-impl.md)(결제 화면), [0380](0380-app-dialog-a11y.md)(앱 안의 창), spec 7.3

## 결정

1. **SDK를 불러오는 방식**: npm `@tosspayments/tosspayments-sdk`(v2, `^2.10.0`)를 `src/pages/payment/tossCheckout.ts`에서만 쓰고, 결제 준비 응답의 `gateway`가 `TOSS`일 때 처음 동적 import한다.
   `loadTossPayments(clientKey)` → `payment({ customerKey: ANONYMOUS })` → `requestPayment({ method: 'CARD', amount: { currency: 'KRW', value }, orderId, orderName, successUrl, failUrl, card: { flowMode: 'DEFAULT' } })`이다(결정 0571의 1번).
   `windowTarget`은 주지 않는다(PC는 화면 위 iframe, 휴대폰은 페이지 이동). 돌아올 주소는 `window.location.origin` + `/holds/{holdId}?payment=success|fail`이다.
2. **결제창을 여는 호출의 결과**
   - 오류 코드가 `USER_CANCEL` 또는 `PAY_PROCESS_CANCELED`인 거절은 구매자가 결제창을 닫은 것으로 보고 '결제를 취소했습니다.'(`role="status"`)를 보여 준다. 그 밖의 거절(스크립트를 불러오지 못함, `NETWORK_ERROR` 등)은 결제창을 열지 못한 것이라 `PAYMENT_GATEWAY_ERROR` 문구다(결정 0574의 B).
   - `TOSS`인데 `clientKey`가 `null`이면 SDK를 부르지 않고 열지 못한 것으로 본다.
   - 결제창이 열려 있는 동안(약속이 끝나지 않는 동안)은 '결제를 처리하는 중입니다.'와 막힌 버튼을 그대로 둔다(spec 7.3 '열기 전까지'). 약속이 오류 없이 끝나면 처리 중을 푼다.
3. **돌아온 결과를 처리하는 자리**
   - 결제창이 돌려보낸 주소로 화면이 처음 그려지면(토스에서 페이지 이동으로 돌아옴, 새로고침, 다시 로그인) 처음 상태를 그 결과로 정한다. 성공이면 처음부터 '승인 요청 중'이고 들어올 때 한 번 실행하는 effect가 승인을 보낸다(StrictMode에서 두 번 실행돼도 ref로 한 번). 실패면 처음부터 안내 문구가 있다.
   - 가짜 결제창의 버튼은 주소를 바꾸고 그 자리(이벤트 처리기)에서 같은 처리를 부른다.
   - 이렇게 나눈 것은 '주소의 쿼리가 바뀌면 effect에서 처리'하는 방식이 effect 안에서 상태를 바로 바꿔 린트(`react-hooks/set-state-in-effect`)에 걸리기 때문이다.
   - 성공 주소의 `amount`가 양의 정수가 아니면 값이 없는 것과 같이 승인을 보내지 않는다(결제창은 늘 숫자를 붙이므로 주소를 손으로 고친 경우뿐이다). 승인을 보내지 않는 결과는 곧바로 주소에서 지운다.
   - 결제창에서 돌아온 승인은 선점을 불러오기 전에도 보내므로, 그동안은 '결제를 처리하는 중입니다.'를 선점 정보 자리보다 먼저 보여 준다.
4. **가짜 결제창**(`src/pages/payment/FakeCheckoutDialog.tsx`)
   - 앱 안의 창(`Dialog`)이고 버튼 셋은 휴대폰 폭에서 글자가 줄지 않게 한 줄에 하나씩 '승인'(주요), '카드 거절', '결제 취소' 순서로 쌓는다. 열면 초점은 '결제 취소'(결제하지 않는 쪽)에 둔다(결정 0380의 '되돌리기 쉬운 쪽').
   - 버튼은 토스와 같은 돌아올 주소에 값을 붙여 라우터로 옮긴다. 기록을 쌓지 않고(replace) 지금 기록의 state(좌석 선택 화면에서 옴)를 넘겨, 결제창을 오간 뒤에도 '뒤로 가기'가 기록을 되돌린다. 경로가 같아 떠나는 것이 아니라 해제하지 않는다.
   - 실패 주소의 `message`는 '카드사에서 결제를 거절했습니다.', '결제를 취소했습니다.'로 둔다(화면은 읽지 않는다).
5. **안내 줄**: 화면의 안내 한 줄을 `{ 문구, 역할(alert|status), 만료에 자리를 내줌 }`으로 바꿨다. 결제창 실패 주소의 안내만 선점이 `EXPIRED`로 오면 만료 안내에 자리를 내준다(spec 7.3).
   '결제를 취소했습니다.'는 오류가 아니라 회색 바탕(`--color-surface-muted`), 오류 안내는 지금처럼 붉은 바탕이다. 두 안내 줄(5분, 테스트 결제)은 같은 클래스 `.guide`다.

## 근거

- SDK를 동적 import하면 가짜 결제창을 쓰는 개발 서버·E2E·화면 테스트는 토스 스크립트를 내려받지 않고(결정 0573), 운영 첫 화면의 번들도 커지지 않는다. npm 패키지는 토스 스크립트(`js.tosspayments.com/v2/standard`)를 불러오는 작은 로더라 타입과 로더를 함께 얻는다.
- 토스 문서는 Redirect 방식에서 구매자 취소가 실패 주소(`PAY_PROCESS_CANCELED`)로 온다고 적지만, Promise 쪽 취소 코드(`USER_CANCEL`)가 Redirect에서도 올 수 있는지는 적지 않았다(추측). 어느 쪽이든 사용자에게는 결제창을 닫은 것이라 명세의 '닫은 것은 오류가 아니다'에 맞춘다.
- 들어올 때의 상태와 버튼 처리로 나누면 effect가 상태를 바로 바꾸지 않아 다시 그리기가 겹치지 않고, StrictMode에서 승인이 두 번 가지 않는다(spec 7.3 '구현 주의').
- 가짜 결제창의 replace와 state 넘기기는 결제창을 오간 기록이 쌓여 '뒤로 가기'·브라우저 뒤로가기가 같은 화면에 머무는 일을 막는다.

## 고려했지만 고르지 않은 것

- SDK 대신 토스 스크립트를 `<script>`로 직접 넣기: 타입이 없고, 불러오기·정리를 직접 만들어야 한다.
- 주소의 쿼리가 바뀔 때마다 effect에서 처리: 위 린트 규칙. 린트를 끄는 주석은 이 저장소에서 쓰지 않았다.
- 가짜 결제창의 버튼이 페이지를 새로 여는 이동(`location.assign`): 토스 휴대폰과 같지만 화면 테스트(jsdom)가 이동을 따라가지 못하고, E2E가 개발 서버를 다시 불러와 느려진다.
- 버튼 셋을 한 줄에: 360px에서 '카드 거절'·'결제 취소'가 좁아진다.

## 적용과 남은 점

- `frontend/src/pages/payment/`(PaymentPage, FakeCheckoutDialog, checkoutReturn, tossCheckout), `frontend/src/api/payments.ts`, 대응표의 결제 화면 행.
- 실제 토스 결제창(PC iframe, 휴대폰 이동, 취소 때 오는 코드)은 자동 검증에서 부르지 않는다(결정 0555). 스테이징에 병합된 뒤 사람이 테스트 카드로 한 번 확인해 보면 2번의 추측을 확인할 수 있다.
