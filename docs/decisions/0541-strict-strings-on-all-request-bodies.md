# 0541. 요청 본문의 모든 문자열 항목에 StrictStringDeserializer를 항목마다 붙이고(전역 설정은 바꾸지 않음), 빠진 항목은 RequestBodyStringFieldsTest가 찾는다(0412 대체)

- 상태: 에이전트 결정
- 날짜: 2026-12-01
- 결정한 사람: 에이전트(Issue #137 '에이전트가 정하는 것': 항목마다 붙일지 전역으로 바꿀지, 클래스 구조, 테스트 방법)
- 관련: Issue [#137](https://github.com/Rasit-NP/curtain-call/issues/137), 결정 [0412](0412-strict-string-body-field.md)(대체), [0540](0540-auth-non-string-input-adopted.md), [0072](0072-json-numbers-strict.md)

## 결정

- `common.api.StrictStringDeserializer`(0412에서 만듦)를 요청 본문의 모든 문자열 항목에 `@JsonDeserialize(using = StrictStringDeserializer.class)`로 붙인다.
  지금은 `LoginRequest`의 `username`·`password`, `SignupRequest`의 `username`·`password`·`nickname`, `GiftRequest`의 `recipientNickname`이다.
- Jackson 전역 설정(문자열 대상의 바꿔 받기 끄기)은 바꾸지 않는다.
- 단위 테스트 `RequestBodyStringFieldsTest`가 본 코드의 `@RestController`에서 `@RequestBody` 매개변수의 record를 모두 찾아, `String` 항목에 이 역직렬화기가 없으면 실패한다.
  찾은 항목에 지금의 여섯 항목이 모두 있는지도 본다(아무것도 찾지 못해 통과하지 않게).

## 근거

- 0412가 고르지 않은 전역 설정의 이유는 '범위 밖 API의 응답이 바뀐다'였다. 이제 문자열 항목이 있는 요청 본문은 셋뿐이고 셋 다 '문자열이 아니면 400'이라 전역이어도 응답은 같다.
  그래도 항목마다 붙이는 쪽을 골랐다.
  - 전역 바꿔 받기 설정은 앱의 ObjectMapper 전체(요청 본문 밖에서 JSON을 읽는 곳 포함)에 걸려, 이 Issue가 바꾸지 않아야 할 곳의 동작을 따로 확인해야 한다. 항목에 붙이면 바뀌는 곳이 다섯 항목뿐이다.
  - 이미 선물에서 같은 방식으로 검증했다(0412). 한 가지 방식을 쓴다.
- 항목마다 붙이는 방식의 약점(새 항목에 빠뜨림)은 `RequestBodyStringFieldsTest`가 막는다. #112가 선물에만 붙이고 회원가입·로그인을 남긴 것이 바로 이 빠뜨림이었다.
- 클래스 구조는 바꾸지 않는다. 요청 record 두 개에 애노테이션만 더한다.

## 고려했지만 고르지 않은 것

- 전역 설정(`coercionConfigFor(String)`로 정수·실수·불리언에서 바꿔 받기를 실패로): 위 근거.
- 요청 항목을 `JsonNode`로 받아 서비스에서 보기: 0412와 같은 이유(DTO가 모양을 잃는다).
- 빠짐 검사 없이 붙이기만: 같은 빠뜨림이 다시 생겨도 알 수 없다.

## 적용과 남은 점

- 코드: `SignupRequest`, `LoginRequest`(애노테이션), `StrictStringDeserializer`(설명). 테스트: `SignupApiTest`·`LoginApiTest`의 문자열이 아닌 값, `RequestBodyStringFieldsTest`.
- 되돌림 확인: 두 요청의 애노테이션을 빼면 새 통합 테스트 10개와 `RequestBodyStringFieldsTest`가 실패하고, 되돌리면 통과했다(진행 기록 #137).
- 요청 record 안의 `List<String>` 같은 문자열 묶음은 지금 없어 검사하지 않는다. 생기면 이 테스트를 넓힌다.
- 이 파일들은 뮤테이션 측정 대상(결정 0453)이 아니다.
