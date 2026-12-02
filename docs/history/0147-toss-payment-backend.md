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
2. **배포 쪽은 따로 맡겼다**: `deploy/`·`.env.example`·이미지 확인·하네스는 다른 파일만 고치는 일이라 하위 에이전트에 맡기고, 결과(차이)를 읽어 확인한 뒤 따로 커밋했다.
   하네스 시험 4개를 먼저 써서 실패를 본 뒤 고쳤고, 일부러 9가지로 망가뜨려 시험이 잡는지도 봤다([결정 0586](../decisions/0586-toss-keys-deploy.md)).
   서버 준비 스크립트는 사람이 한 파일만 받아 쓰므로 나누지 않고, `.env`를 다루는 부분만 표식 사이의 함수로 두어 하네스가 그 부분만 꺼내 root·apt 없이 시험한다.
3. **새 오류 코드**: 루트 `CLAUDE.md` 표에 `502 PAYMENT_GATEWAY_ERROR`를 먼저 더하고 백엔드 `ErrorCodeTest`·프론트엔드 `errorMessages.test.ts`가 실패하는 것을 본 뒤 `ErrorCode`와 프론트엔드 목록·문구(명세 7.6)를 같은 커밋에 더했다.
4. **가짜 토스와 토스 인터페이스**: 테스트 14개를 먼저 쓰고 빈 껍데기로 모두 실패하는 것을 본 뒤 구현했다(결정 0573을 구현, [0581](../decisions/0581-toss-integration-impl.md)).
   지금 모의 결제·모의 환불의 조작을 승인·결제 취소·조회마다 옮기고, 결과 모름 두 갈래, 같은 토스 멱등 키의 되풀이, 새로 처리한 횟수, 조회 지정을 더했다.
   '우리 쪽 예외'는 토스가 처리한 뒤 나는 예외로 정했다. 그래야 '토스 승인 뒤 저장 실패 → 같은 주문으로 다시 보내면 두 번 승인되지 않음'을 볼 수 있다.
5. **스키마(V12)**: 제약 테스트를 먼저 쓰고(6개 실패) 마이그레이션을 썼다([결정 0580](../decisions/0580-toss-payment-schema.md)).
   배포가 실패하면 서버가 직전 판으로 되돌리므로, 그 백엔드가 쓰는 멱등 기록 표는 지우지 않고 새 열은 모두 비워 둘 수 있게 했다.
6. **결제 준비·승인 API**: 준비·승인·멱등 API 테스트(74개)를 먼저 쓰고 빈 서비스에 돌려 실패를 본 뒤 서비스를 구현했다. 다른 영역의 테스트 13개 파일은 결제를 `prepareAndConfirm`(준비 → 승인)으로 바꿨다.
   지금 `PaymentApiTest`·`PaymentIdempotencyApiTest`·`IdempotencyKeyHeaderTest`·멱등 기록·모의 결제·모의 환불 테스트는 기능이 없어져 지우고 같은 자리를 새 테스트로 바꿨다(결정 0575의 3번).
7. **예매 취소의 토스 결제 취소에서 설계 결함을 찾음**: 기존 테스트 'R9: 환불이 거절되면 … 다시 취소하면 승인될 수 있다'가 가짜 토스로 바꾸자 실패했다.
   토스 결제 취소의 토스 멱등 키가 결제마다 하나(`cancel-{결제 id}`)라, 가짜 토스가 토스처럼 처음 거절을 되풀이했기 때문이다. 실제 토스도 그렇다면 사용자는 15일 동안 앱에서 취소할 수 없다.
   토스 문서를 다시 확인했지만 오류 응답도 되풀이하는지는 적혀 있지 않았다(하위 에이전트에 문서를 읽게 함).
   사람이 정한 '거절되면 다시 취소할 수 있다'(결정 0360)를 지키도록, 거절 뒤에만 키를 바꾸고(`cancel-{결제 id}-2` …) 결과를 모를 때는 그대로 두었다([결정 0582](../decisions/0582-toss-cancel-key-after-decline.md)).
   사용자가 보는 동작을 바꾸지 않고 에이전트가 정한 키 세부(0571)만 바꾸는 것이라 묻지 않고 정했다. 거절 횟수를 커밋해야 해서 취소 서비스는 거절을 예외 대신 결과로 돌려준다.
8. **토스 구현(prod)**: JDK HttpClient로 썼다(새 라이브러리 없음). 요청 모양·응답 바꾸기·시간 초과·연결 실패·키가 로그에 남지 않음을 JDK HttpServer를 둔 단위 테스트로 본다.
   결정 0571의 5번에 두 가지를 보탰다(결정 0581): 같은 요청이 토스에서 아직 처리 중이라는 응답은 거절이 아니라 결과 모름(거절로 저장하면 토스가 끝내 승인한 결제를 놓친다),
   승인이 아닌 2xx와 상태가 없는 2xx도 결과 모름. 상태 없는 조회 응답을 '승인 안 됨'으로 본 첫 구현은 먼저 쓴 테스트가 잡아 고쳤다.
   키(`TossKeys`)는 값이 메시지에 찍히지 않게 직접 확인한다(스프링 검증 애노테이션은 실패 메시지에 값을 찍는다).
   이 단위 테스트는 구현 전에 썼지만, 구현 전에 돌려 실패를 보는 단계를 빠뜨렸다. 대신 구현 뒤 바꾸기 규칙 두 곳을 되돌려 테스트가 잡는 것을 확인했다(11번).
9. **주문 정리**: 테스트 7개를 먼저 쓰고 빈 껍데기로 모두 실패하는 것을 본 뒤 구현했다([결정 0584](../decisions/0584-order-cleanup-impl.md)). 승인이 결제 행을 쥔 동안 정리가 기다렸다가 건너뛰는지는 래치와 DB 잠금 대기로 본다.
10. **빠진 행 채우기**: 대응표의 미작성 행을 하나씩 대조해 결제창에 있는 동안의 R2·R3, 선물은 토스를 부르지 않음(R10), 준비·결과 모름·정리는 알리지 않음(R11), 주문 이름 경계 테스트를 더했다.
11. **규칙 되돌림 확인**: 구현을 잠시 되돌려 테스트가 실패하는지 보고 되돌렸다.

    | 되돌린 것 | 실패한 테스트 |
    |---|---|
    | 결제 승인의 만료 판정(R4) | `PaymentConfirmApiTest` 4건 |
    | 결제 준비의 만료 판정(R4) | `PaymentPrepareApiTest` 3건 |
    | 저장한 응답 돌려주기(R5) | `PaymentConcurrencyTest`·`PaymentConfirmIdempotencyApiTest` 10건 |
    | 결제 승인의 시작 판정(R7) | `StartedPerformanceApiTest` 6건 |
    | 토스 결제 취소 부르기(R9) | `ReservationCancelApiTest`·`ReservationCancelConcurrencyTest` 16건 |
    | 거절 뒤 새 토스 멱등 키 | `ReservationCancelApiTest` 3건 |
    | 토스 응답의 '처리 중' → 결과 모름, '이미 취소됨' → 취소 | `TossPaymentsClientTest` 2건, 1건 |

12. **k6**: 결제 단계를 결제 준비 → 승인으로 바꿨다([결정 0585](../decisions/0585-load-toss-payment.md)). PR 검사의 R5는 같은 주문 번호의 동시 승인 10건이다.
    스테이징 전체 측정은 결제하지 않고 선점 → 해제까지 하며 R5 임계값도 두지 않는다(검사가 없는 비율 임계값은 실패할 수 있다). 두 대상의 임계값을 `k6 inspect`로 확인했다.
    `verify.sh load` 통과, `verify.sh load-full`(임시 환경) 통과: 정합성 위반 0, 같은 주문 번호 재승인 19건 모두 같은 201, 매진 2.2초, 결제 준비 p95 6.8ms·승인 p95 13.9ms(가짜 토스).

## 새 라이브러리

없다. 토스 호출은 JDK `java.net.http.HttpClient`, 시험용 가짜 HTTP 서버는 JDK `com.sun.net.httpserver.HttpServer`다(결정 0581).

## #148에 넘길 것

- 응답 모양: 결제 준비 `POST /api/payments` `{holdId}` → `201 {orderId, orderName, amount, gateway: "TOSS"|"FAKE", clientKey}`(FAKE면 `clientKey: null`, 항목은 있음).
  결제 승인 `POST /api/payments/confirm` `{orderId, paymentKey, amount}` → `201 {paymentId, amount, reservation}`(지금 결제 응답과 같다). `Idempotency-Key` 헤더는 읽지 않는다.
- 오류: 준비는 401·400·404·409(시작)·409(만료). 승인은 401·400(형식, 같은 주문에 다른 결제 키·금액, 금액 불일치)·404·409(시작)·409(만료)·402·502 `PAYMENT_GATEWAY_ERROR`(본문에 code가 있는 502).
  같은 주문 번호로 다시 보내면 저장한 응답(201·402·404·409)을 그대로 받는다. 502·500 뒤에는 같은 값으로 다시 보내면 된다.
- 가짜 토스는 결제 키를 검사하지 않는다. 가짜 결제창의 '승인'은 `fake_<UUID>` 같은 결제 키를 붙이면 되고, 같은 주문을 다시 보낼 때는 같은 결제 키·금액을 보내야 한다(다르면 400).
- E2E 도우미(`e2e/tests/support/api.ts`)는 `POST /api/payments`(holdId) 한 번 대신 결제 준비 → 승인(돌아온 `orderId`·`amount`와 아무 결제 키)으로 바꾼다. k6 `load/lib/api.js`의 `prepareRequest`·`confirmRequest`·`fakePaymentKey`가 같은 모양이다.
- 알려진 실패: 이 브랜치만으로는 결제 화면과 E2E가 예전 요청(`Idempotency-Key` + `POST /api/payments`로 바로 결제)을 써서 `verify.sh e2e`와 전체 검증이 실패한다. #148이 고친다.
- 예매 취소의 `402 REFUND_FAILED` 뒤 다시 취소하면 서버가 새 토스 멱등 키로 보내 승인될 수 있다(결정 0582). 화면 동작은 지금 그대로다.
- 주문 정리는 local·e2e에서도 1분마다 돈다(test 제외). E2E에서 결제창을 열고 선점 만료 + 1분이 지나면 그 주문은 CLOSED가 되지만 화면에는 영향이 없다(그때의 승인은 어차피 409·404다).
