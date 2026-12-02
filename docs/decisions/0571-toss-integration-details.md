# 0571. 토스 연동 세부: 결제창 SDK v2(카드 통합결제창, 비회원), 서버가 만드는 UUID 주문 번호, 승인·취소·조회 API, 토스 멱등 키는 주문·결제에서 만든 값, 시간 제한과 다시 시도, 테스트 키만 받기

- 상태: 에이전트 결정
- 날짜: 2026-12-02
- 결정한 사람: 에이전트(Issue #145 '에이전트가 정하는 것': 결제창 SDK 버전, 승인·취소 API 호출, 토스 멱등 키를 만드는 방식, 시간 제한과 다시 시도, 키를 넣는 방식)
- 관련: Issue [#145](https://github.com/Rasit-NP/curtain-call/issues/145), 결정 [0555](0555-toss-test-mode-scope.md), [0570](0570-toss-payment-adopted.md), spec 6.7, 6.7.2, 6.7.3, 6.13, 7.3

## 토스 문서에서 확인한 것(2026-12-02, docs.tosspayments.com)

문서에 적힌 것만 적는다. 추측은 아래 '판단'에 '추측'으로 적었다.

- 결제창 SDK v2: `tossPayments.payment({ customerKey }).requestPayment({ method, amount: { currency, value }, orderId, orderName, successUrl, failUrl, ... })`
  ([sdk/v2/js/payment](https://docs.tosspayments.com/sdk/v2/js/payment), [guides/v2/payment-window/integration](https://docs.tosspayments.com/guides/v2/payment-window/integration)).
  - `orderId`는 영문 대소문자·숫자·`-`·`_`·`=`로 된 6~64자, `orderName`은 최대 100자. 비회원은 `customerKey`에 `TossPayments.ANONYMOUS`([resources/faq](https://docs.tosspayments.com/resources/faq)).
  - `method: "CARD"`의 `card.flowMode`가 `DEFAULT`면 카드·간편결제 통합결제창이 열린다. `windowTarget` 기본값은 PC `iframe`, 모바일 `self`(리다이렉트)이고 모바일에서는 `iframe`을 쓸 수 없다.
  - 성공하면 `successUrl`에 `paymentKey`, `orderId`, `amount`가 붙는다. 실패하면 `failUrl`에 `code`, `message`(와 `orderId`)가 붙는다.
    구매자가 결제를 취소하거나 결제창을 닫으면 `PAY_PROCESS_CANCELED`이고 `orderId`가 붙지 않는다. 그 밖의 실패 예: `PAY_PROCESS_ABORTED`, `REJECT_CARD_COMPANY`.
  - 성공 주소의 `amount`가 요청한 금액과 같은지 가맹점 서버가 확인해야 한다.
- 승인 `POST /v1/payments/confirm`(본문 `paymentKey`, `orderId`, `amount`), 인증은 `base64(시크릿 키 + ":")`의 Basic. 성공 응답은 Payment 객체(`status: DONE`, `totalAmount`, `method`, `approvedAt` 등)
  ([reference](https://docs.tosspayments.com/reference), [reference/using-api/authorization](https://docs.tosspayments.com/reference/using-api/authorization)).
  인증한 뒤 10분 안에 승인하지 않으면 만료되고 돈은 나가지 않는다(`NOT_FOUND_PAYMENT_SESSION`).
- 승인 오류 예([reference/error-codes](https://docs.tosspayments.com/reference/error-codes)): 400 `ALREADY_PROCESSED_PAYMENT`·`PROVIDER_ERROR`·`INVALID_REQUEST`·`INVALID_API_KEY`·`INVALID_REJECT_CARD`·`ALREADY_PROCESSING_REQUEST`,
  401 `UNAUTHORIZED_KEY`, 403 `REJECT_CARD_PAYMENT`·`REJECT_CARD_COMPANY`·`FORBIDDEN_REQUEST`, 404 `NOT_FOUND_PAYMENT`·`NOT_FOUND_PAYMENT_SESSION`,
  500 `FAILED_PAYMENT_INTERNAL_SYSTEM_PROCESSING`·`FAILED_CARD_COMPANY_RESPONSE`·`UNKNOWN_PAYMENT_ERROR`. 금액 불일치 전용 코드는 찾지 못했다(금액 확인은 가맹점 몫).
- 취소 `POST /v1/payments/{paymentKey}/cancel`(본문 `cancelReason` 필수, `cancelAmount`를 빼면 전액). 응답은 Payment 객체이고 `cancels` 배열에 취소 이력, 상태는 `CANCELED`·`PARTIAL_CANCELED`
  ([guides/v2/cancel-payment](https://docs.tosspayments.com/guides/v2/cancel-payment)). 오류 예: `ALREADY_CANCELED_PAYMENT`, `NOT_CANCELABLE_PAYMENT`, `NOT_CANCELABLE_AMOUNT`, `NOT_ALLOWED_PARTIAL_REFUND`, `FORBIDDEN_CONSECUTIVE_REQUEST`.
- 조회 `GET /v1/payments/orders/{orderId}`(API 개별 연동 시크릿 키 `test_sk`·`live_sk`로).
- 멱등 키: 모든 POST API에 `Idempotency-Key` 헤더(최대 300자)를 붙일 수 있고, 처음 요청한 날부터 15일 동안 같은 키·주소·메서드면 처리하지 않고 처음 응답을 준다.
  처리 중인 같은 키는 `409 IDEMPOTENT_REQUEST_PROCESSING`. 오류가 난 요청을 키만 바꿔 다시 보내는 것은 위험하다고 한다.
- 키: API 개별 연동 키는 `test_ck`(화면용)·`test_sk`(서버용), 운영은 `live_ck`·`live_sk`. 결제위젯 키(`test_gck`·`test_gsk`)는 다르다. 화면용 키와 서버용 키는 한 쌍이어야 한다.
  이메일로 가입하면 테스트 키를 볼 수 있고 계약 전에도 테스트 결제를 할 수 있다. 테스트 키로는 실제 카드 정보를 넣어도 돈이 나가지 않는다([reference/using-api/api-keys](https://docs.tosspayments.com/reference/using-api/api-keys)).
- 일부 취소: 카드는 된다. 가상계좌는 입금 전에는 안 되고, 휴대폰은 결제한 달에만 취소된다. '현금 카드 결제'와 에스크로는 부분 환불이 안 되고, 그 밖의 수단에서 안 되면 문의하라고 한다.
  간편결제·계좌이체의 일부 취소 여부는 문서에 적혀 있지 않다.
- 웹훅 `PAYMENT_STATUS_CHANGED`는 모든 결제수단에 쓸 수 있다([guides/v2/webhook](https://docs.tosspayments.com/guides/v2/webhook)).
- npm 패키지 `@tosspayments/tosspayments-sdk`(2026-12-02에 `npm view`로 본 최신 2.10.0).
- 확인하지 못한 것: 테스트 키를 공개 사이트에서 계속 써도 되는지, 권장 시간 제한, 카드 통합결제창에서 간편결제만 숨기는 설정, 테스트 결제에서 아무 카드 번호나 되는지.

## 결정

1. **결제창**: 토스 결제창 SDK v2(`@tosspayments/tosspayments-sdk`)의 `payment().requestPayment()`. 결제위젯은 쓰지 않는다. 키는 API 개별 연동 키(`test_ck`·`test_sk`)다.
   - `method: "CARD"`, `card.flowMode: "DEFAULT"`(카드·간편결제 통합결제창, 결정 0570의 1번), `customerKey: ANONYMOUS`(토스에 회원 정보를 보내지 않는다).
   - `windowTarget`은 지정하지 않는다(PC는 결제 화면 위 iframe, 모바일은 결제창으로 이동). `orderId`·`orderName`·`amount`는 결제 준비 응답 값 그대로 쓴다.
   - `successUrl`은 `<사이트>/holds/{holdId}?payment=success`, `failUrl`은 `<사이트>/holds/{holdId}?payment=fail`이다(결정 0570의 3번 '같은 결제 화면으로'). 토스가 그 뒤에 값을 붙인다.
2. **주문 번호(`orderId`)**: 서버가 결제 준비 때 UUID v4 문자열(36자, `0-9a-f`와 `-`)로 만든다. 토스 규칙(6~64자, 영문·숫자·`-_=`) 안에 있고, 추측할 수 없어 남의 주문 번호를 맞히기 어렵다.
   승인 요청의 `orderId`는 토스 규칙대로 검사하고(어긋나면 `400 INVALID_INPUT`), 없는 주문은 `404 NOT_FOUND`다.
3. **주문 이름(`orderName`)**: `{작품 제목} {좌석 수}석`(예: `작은 방의 햄릿 2석`). 100자를 넘으면 제목을 잘라 100자에 맞춘다.
4. **토스 호출**
   - 승인: `POST /v1/payments/confirm`에 결제 준비 때 저장한 주문 번호·금액과 받은 `paymentKey`를 보낸다. 토스 멱등 키는 `confirm-{orderId}`다.
     응답이 `DONE`이고 `totalAmount`·`orderId`가 저장한 값과 같으면 승인이다.
   - 결제 취소(예매 취소의 환불): `POST /v1/payments/{paymentKey}/cancel`에 `cancelReason: "예매 취소"`, `cancelAmount`는 넣지 않는다(전액). 토스 멱등 키는 `cancel-{결제 id}`다.
     결제 하나는 예매 취소로 한 번만 전액 취소되므로 이 값이 '그 취소'를 가리킨다. 4단계의 일부 취소는 금액이 달라지므로 그 단계가 키를 다시 정한다.
   - 조회: `GET /v1/payments/orders/{orderId}`. 결과를 모르는 주문을 정리할 때(0572) 쓴다.
   - 토스 멱등 키를 주문·결제에서 만드는 이유: 우리 쪽 요청을 같은 주문으로 다시 보내면 토스 요청도 같은 키가 되어, 결과를 모를 때 다시 보내도 승인·취소가 두 번 되지 않는다.
     무작위 키를 요청마다 만들면 이 보장이 없다(토스 문서의 '키만 바꿔 다시 보내지 말라').
5. **토스 응답을 우리 응답으로**
   - 승인: `DONE` → 승인(`201`). 토스 4xx 중 키 문제(`UNAUTHORIZED_KEY`, `INVALID_API_KEY`)는 우리 설정 오류라 `500 INTERNAL_ERROR`이고 로그를 남긴다.
     그 밖의 토스 4xx(카드 거절, 인증 만료 `NOT_FOUND_PAYMENT_SESSION` 등)는 `402 PAYMENT_FAILED`다.
     `ALREADY_PROCESSED_PAYMENT`가 오면 조회로 그 주문이 같은 `paymentKey`·금액으로 `DONE`인지 보고, 그렇다면 승인, 아니면 `402`다(추측: 같은 토스 멱등 키면 처음 응답이 와서 이 코드는 거의 오지 않는다).
     토스 5xx, 시간 초과, 연결 실패, 읽을 수 없는 응답은 결과를 모르므로 `502 PAYMENT_GATEWAY_ERROR`(결정 0570의 7번)다.
   - 취소: `CANCELED` → 환불 승인. `ALREADY_CANCELED_PAYMENT`도 환불 승인으로 본다(앞선 취소가 토스에서 끝났는데 우리 쪽 저장이 되돌려진 경우).
     키 문제는 `500`, 그 밖의 토스 4xx는 `402 REFUND_FAILED`, 토스 5xx·시간 초과·연결 실패는 `502 PAYMENT_GATEWAY_ERROR`다.
6. **시간 제한과 다시 시도**: 연결 3초, 응답 20초. 한 요청 안에서 토스를 자동으로 다시 부르지 않는다. 다시 시도는 화면이 같은 주문 번호로 다시 보내는 것뿐이고(결정 0570의 7번),
   그때도 토스 멱등 키가 같아 안전하다. 응답 20초는 화면의 10초 시간 제한(7.5)보다 길다. 화면이 먼저 끊어도 서버는 끝까지 처리해 결과를 저장하고,
   화면이 같은 주문 번호로 다시 보내면 그 결과를 받는다(6.7.1). 추측: 카드사 응답이 수 초 걸릴 수 있어 화면 제한과 같은 10초로 두면 정상 승인을 결과 모름으로 끊을 수 있다.
7. **키를 넣는 방식**
   - 환경변수 `TOSS_CLIENT_KEY`(화면용 키), `TOSS_SECRET_KEY`(서버용 키). 서버마다 `/opt/curtain-call/.env`에 두고 Compose가 백엔드에만 넘긴다. GitHub 환경에는 두지 않는다(결정 0555).
     운영과 스테이징은 같은 이미지에 다른 `.env`를 쓴다. 화면용 키는 결제 준비 응답의 `clientKey`로 화면에 간다(빌드에 넣지 않는다).
   - `prod` 프로필(운영·스테이징 서버)은 토스 테스트 모드만 쓴다. 두 값이 없거나, 화면용 키가 `test_ck_`, 서버용 키가 `test_sk_`로 시작하지 않으면 백엔드가 뜨지 않는다.
     `live_` 키를 넣어도 실제 돈이 오가는 결제가 되지 않게 하려는 것이다(범위 밖, spec 8장).
   - `prod`가 아닌 프로필(`local`, `e2e`, `test`)은 늘 가짜 토스다. 바꾸는 설정은 두지 않는다(결정 0570의 2번: 개발자 컴퓨터에서 실제 토스 키를 쓰는 길은 두지 않는다).
8. **웹훅은 쓰지 않는다**: 카드는 승인 API 응답으로 결과가 정해지고, 결과를 모르는 경우는 조회로 정리한다(0572). 웹훅을 받으려면 공개 경로와 서명 검증이 더 필요하다.

## 근거

- 결제위젯이 아니라 결제창: 결제수단이 카드 하나라 결제위젯의 수단 고르기 화면이 필요 없고, 결제 화면은 지금처럼 버튼 하나다(결정 0570의 5번 '결제하기' 그대로).
- 시크릿 키가 서버 `.env`에만 있으면 GitHub·이미지·로그에 남지 않는다. 화면용 키는 공개 값이지만 서버마다 다른 키 쌍이어야 해서(토스: 한 쌍) 서버가 응답으로 준다.

## 고려했지만 고르지 않은 것

- 결제위젯 SDK: 위 근거.
- 화면용 키를 프론트엔드 빌드 변수로 넣기: 운영과 스테이징이 같은 이미지를 쓰므로(결정 0563) 서버마다 다른 값을 넣을 수 없다. 웹 서버가 `index.html`에 채우는 방법(결정 0564)도 있지만
  서버용 키와 한 쌍인 값을 두 곳에서 관리하게 된다.
- 토스 멱등 키를 요청마다 무작위로: 위 4번.
- 한 요청 안에서 토스 자동 재시도: 잠금을 잡은 채 기다리는 시간이 길어지고, 화면의 다시 시도와 겹친다.
- 웹훅: 위 8번.

## 적용과 남은 점

- spec 6.7, 6.7.2, 6.7.3, 6.13, 7.3에 적었다. 백엔드·프론트엔드 Issue가 구현한다.
- 서버 `.env`에 키 이름을 더하는 일(서버 준비 스크립트, `.env.example`, `compose.prod.yaml`)은 백엔드 Issue다(Issue #145 '범위 밖'). 사람이 넣을 값은 `docs/deploy.md` '토스페이먼츠 테스트 키'.
- 간편결제의 일부 취소 여부는 4단계 명세에서 테스트 모드로 확인한다(결정 0570의 1번 근거).
