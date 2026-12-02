# 0581. 토스 연동 구현: TossPayments 인터페이스 하나에 토스 구현(prod)과 가짜 토스(그 밖), JDK HttpClient(새 라이브러리 없음), JDK HttpServer로 요청 모양 시험, '처리 중'·예상과 다른 응답은 결과 모름, 가짜의 실패 지정은 토스가 처리한 뒤 예외

- 상태: 에이전트 결정
- 날짜: 2026-12-02
- 결정한 사람: 에이전트(Issue #147 '에이전트가 정하는 것': 클래스·패키지 구조, 토스 HTTP 클라이언트, 테스트 방법(가짜 HTTP 서버 등))
- 관련: Issue [#147](https://github.com/Rasit-NP/curtain-call/issues/147), 결정 [0204](0204-pit-survivor-classification.md), [0372](0372-refund-gateway.md), [0555](0555-toss-test-mode-scope.md),
  [0571](0571-toss-integration-details.md), [0573](0573-fake-toss.md), spec 6.7, 6.7.2, 6.7.3, 6.7.5

## 결정

1. **구조**
   - `payment.domain.TossPayments`: 승인(`confirm`), 결제 취소(`cancel`), 주문 번호로 조회(`findApproval`: 토스에서 승인돼 있고 취소되지 않은 결제면 결제 키·금액), 결제창 정보(`checkout`: `TOSS`·화면용 키 또는 `FAKE`·없음).
     결과는 승인·거절(enum), 결과를 모르면 `PaymentGatewayException`(서비스가 502로 바꾸고 되돌린다), 우리 설정 오류는 그 밖의 예외(500)다.
   - `payment.infra.TossPaymentsClient`(prod, `TossPaymentsConfig @Profile("prod")`), `payment.infra.FakeTossPayments`(`@Component @Profile("!prod")`). 지금의 `PaymentGateway`·`RefundGateway`·`FakeGateway`는 지운다.
   - 키는 `payment.infra.TossKeys`가 확인한다: 없음·빈 값·공백·접두사(`test_ck_`, `test_sk_`)가 아니면 시작하지 않는다. 메시지와 `toString()`에 시크릿 키 값을 넣지 않는다.
     application.yml prod 문서의 `curtaincall.toss.client-key: ${TOSS_CLIENT_KEY}`, `secret-key: ${TOSS_SECRET_KEY}`(기본값 없음). prod가 아닌 프로필에는 이 설정이 없다.
2. **HTTP 클라이언트**: JDK `java.net.http.HttpClient`(연결 시간 제한 3초, 리다이렉트 따르지 않음)와 요청마다 `timeout` 20초. 응답 본문은 앱의 Jackson `JsonMapper`로 읽는다.
   **새 라이브러리를 더하지 않는다.** 한 호출 안에서 다시 보내지 않는다.
3. **토스 응답 바꾸기**(결정 0571의 5번을 이렇게 구현하고 보탰다)
   - 승인: 2xx이고 `status`가 `DONE`, `orderId`·`totalAmount`가 요청과 같으면 승인. 다른 2xx(상태가 다르거나 값이 다름, 상태가 없음)는 **결과를 모름**(502)이다.
   - 4xx: `UNAUTHORIZED_KEY`·`INVALID_API_KEY`는 500(로그 error). **`IDEMPOTENT_REQUEST_PROCESSING`·`ALREADY_PROCESSING_REQUEST`(같은 요청이 토스에서 처리 중)는 결과를 모름(502)**.
     승인의 `ALREADY_PROCESSED_PAYMENT`는 조회로 같은 결제 키·금액의 DONE이면 승인, 아니면 거절. 결제 취소의 `ALREADY_CANCELED_PAYMENT`는 취소. 그 밖의 4xx는 거절. 오류 코드가 없는 4xx는 결과를 모름.
   - 조회: DONE이면 결제, 그 밖의 상태와 404는 없음, 그 밖의 4xx·5xx·읽을 수 없는 응답은 결과를 모름.
   - 5xx·시간 초과·연결 실패·읽을 수 없는 응답은 결과를 모름. 로그(warn)에는 호출 이름, HTTP 상태, 토스 오류 코드·설명만 쓴다.
4. **가짜 토스의 조작**(결정 0573을 이렇게 구현했다): 승인·결제 취소·조회마다 `Calls`(다음 호출 거절, 결과 모름 두 갈래 `unknownNext(tossProcessed)`, 우리 쪽 예외 `failNext`, 멈추기, 호출 횟수, 새로 처리한 횟수 `processedCount`, 받은 요청).
   같은 토스 멱등 키는 처음 결과(거절 포함)를 되풀이한다. **`failNext`는 토스가 처리한 뒤 우리 쪽에서 예외가 나는 경우**(되돌려 500, 같은 주문으로 다시 보내면 토스의 처음 결과)다. 조회 결과는 `setApproval`로 정한다.
5. **시험**: 토스 구현은 JDK `com.sun.net.httpserver.HttpServer`를 127.0.0.1의 빈 포트에 띄운 단위 테스트(`TossPaymentsClientTest`)로 주소·Basic 인증·본문·토스 멱등 키·응답 바꾸기·시간 초과(짧게 둔 클라이언트)·연결 실패·키가 로그에 남지 않음을 본다.
   운영 설정(주소, 3초·20초)은 `production` 팩터리의 값을 본다. prod 컨텍스트에 토스 구현 하나만 있는지는 `ProdProfileTest`가 본다.

## 근거

- 2번: 토스 API는 JSON 요청 셋이라 JDK 클라이언트로 충분하다. 라이브러리를 더하지 않으면 PR 본문에 적을 이유도, 판 고정·보안 갱신 거리도 생기지 않는다.
- 3번 '처리 중은 결과 모름': 앞 요청이 우리 쪽 시간 제한(20초)을 넘겨 끊긴 뒤 같은 주문으로 다시 보내면, 토스는 아직 처리 중이라고 답할 수 있다. 이것을 거절(402)로 저장하면
  토스가 끝내 승인한 결제가 FAILED로 남고, 주문 정리는 READY만 보므로 그 돈을 돌려주지 못한다. 결과 모름이면 READY로 남아 다시 보내거나 정리가 맞춘다.
- 3번 '예상과 다른 2xx는 결과 모름': 승인을 거절로 보면 위와 같이 돈이 남을 수 있고, 승인으로 보면 금액이 다른 결제로 예매가 생긴다. 모름이면 정리가 조회해 승인돼 있으면 취소한다.
  상태가 없는 조회 응답을 '승인 안 됨'으로 보면 정리가 승인된 결제를 닫아 버릴 수 있어 이것도 결과 모름이다(테스트가 찾아 고쳤다).
- 4번 `failNext`: '토스 승인 뒤 우리 쪽 저장이 실패'(결정 0572의 4번)를 시험하려면 토스는 처리돼 있어야 한다. 그래야 같은 주문으로 다시 보낼 때 토스가 처음 결과를 주는지(두 번 승인되지 않는지) 볼 수 있다.

## 고려했지만 고르지 않은 것

- Spring `RestClient`: 오류 응답을 예외로 바꾸는 기본 동작을 걷어 내야 하고, 시간 제한을 요청 팩터리로 따로 맞춰야 한다. 직접 읽는 JDK 클라이언트가 짧다.
- `HttpURLConnection`: 연결이 끊기면 POST를 한 번 다시 보내는 JDK 기본 동작(`sun.net.http.retryPost`)이 있어 '다시 부르지 않는다'와 어긋날 수 있다.
- MockWebServer(OkHttp) 같은 시험용 서버 라이브러리: JDK HttpServer로 충분하다.
- 키를 `@ConfigurationProperties` + 검증 애노테이션으로 받기: 검증 실패 메시지(스프링 실패 분석기)에 받은 값이 찍힌다. 시크릿 키가 로그에 남을 수 있다.

## 적용과 남은 점

- 코드: `TossPayments`, `PaymentGatewayException`, `TossPaymentsClient`, `TossKeys`, `TossPaymentsConfig`, `FakeTossPayments`. 테스트: `TossPaymentsClientTest`, `TossKeysTest`, `FakeTossPaymentsTest`, `ProdProfileTest`, `ApplicationProfilesTest`.
- 실제 토스와는 자동 검증에서 이어 보지 않는다(결정 0555). 스테이징에 배포된 뒤 사람이 결제창으로 확인한다(`docs/deploy.md` '토스페이먼츠 테스트 키' 5번).
- 토스 문서에 없는 것: 오류 응답도 같은 토스 멱등 키로 되풀이되는지, 이미 전액 취소된 결제를 다시 전액 취소할 때의 코드(지금은 `ALREADY_CANCELED_PAYMENT`로 본다). 스테이징에서 확인되면 이 결정을 고친다.
