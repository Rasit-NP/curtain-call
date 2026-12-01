# 0412. 요청 본문의 문자열 항목은 JSON 문자열만 받는다(StrictStringDeserializer): 예매 선물의 recipientNickname에 적용, 회원가입·로그인은 바꾸지 않음

- 상태: 대체됨(→0541)
- 날짜: 2026-11-30
- 결정한 사람: 에이전트(내부 구현. 명세 6.15가 이미 '문자열이 아니면 400 INVALID_INPUT'으로 정했고, 그것을 지키는 방법을 정했다)
- 관련: Issue [#112](https://github.com/Rasit-NP/curtain-call/issues/112), 결정 [0072](0072-json-numbers-strict.md), spec 3.1, 6.11, 6.15

## 결정

- `common.api.StrictStringDeserializer`: 문자열 항목에 JSON 문자열이 아닌 값(숫자, 불리언, 배열, 객체)이 오면 본문을 읽지 못한 것으로 끝낸다(→ 400 `INVALID_INPUT`). JSON `null`은 거치지 않고 null이 된다.
- 예매 선물 요청 `GiftRequest.recipientNickname`에만 `@JsonDeserialize(using = StrictStringDeserializer.class)`로 붙인다.
- 전역 설정(모든 문자열 항목)으로 바꾸지 않는다. 회원가입·로그인의 같은 동작은 이 Issue에서 바꾸지 않고 후속으로 남긴다(아래 '적용과 남은 점').

## 근거

- 통합 테스트 `{"recipientNickname":123}`·`true`가 400이 아니라 404 `RECIPIENT_NOT_FOUND`로 끝났다. Jackson은 `allow-coercion-of-scalars: false`(결정 0072)여도 숫자·불리언을
  문자열 항목에 `"123"`·`"true"`로 바꿔 넣는다(그 설정은 문자열을 숫자·불리언으로 바꾸는 쪽만 막는다). 바뀐 값이 닉네임 규칙(영문·숫자 2~10자)에 맞아 받는 사람을 찾는 단계까지 갔다.
- 명세 6.15는 '`recipientNickname`이 없거나(`null` 포함) 문자열이 아니거나 닉네임 규칙에 맞지 않음'을 400으로 정했다. 항목 하나에 붙이면 이 Issue의 API만 바뀐다.
- 전역으로 바꾸면 회원가입(`"password": 12345678`이 지금은 가입된다)과 로그인(숫자 비밀번호가 지금은 401 `INVALID_CREDENTIALS`, 바꾸면 400)의 응답도 바뀐다.
  회원가입은 명세 6.11도 '문자열이 아니면 400'이라 명세 쪽으로 고치는 것이지만 이 Issue의 범위 밖이고, 로그인은 명세(6.1)가 문자열이 아닌 값을 따로 정하지 않아 정책 판단이 필요할 수 있다.

## 고려했지만 고르지 않은 것

- 전역 강제 설정(Jackson의 문자열 바꿔 받기 끄기): 위 근거대로 범위 밖의 API 응답이 바뀐다.
- 요청 항목을 `Object`나 `JsonNode`로 받고 서비스에서 문자열인지 보기: DTO가 모양을 잃고, 같은 검사를 다른 요청에 다시 쓰기 어렵다.

## 적용과 남은 점

- 코드: `StrictStringDeserializer`, `GiftRequest`. 테스트: `ReservationGiftApiTest`의 400 본문 표(`123`, `true`, `["Bob"]`, `null`, 빈 값 등).
- 후속(이 PR 밖): 회원가입 요청(`SignupRequest`)의 세 항목은 지금 숫자를 문자열로 받아 `{"username":"alice","password":12345678,"nickname":1234}`가 가입될 것으로 보인다(명세 6.11 위반 가능성).
  같은 역직렬화기를 붙일지, 로그인까지 포함해 전역으로 바꿀지 따로 정한다(로그인은 정책 확인이 필요할 수 있다).
