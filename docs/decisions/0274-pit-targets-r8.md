# 0274. 뮤테이션 측정 대상(개정): R1~R8을 판정하거나 규칙의 오류 코드를 내는 19개 클래스. R8의 SignupService와 NewAccount를 더하고 기준 93%는 그대로

- 상태: 대체됨(→0374)
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #83 '에이전트가 정하는 것': R8 판정 클래스를 뮤테이션 측정 대상에 더할지(결정 0236의 기준))
- 관련: Issue [#83](https://github.com/Rasit-NP/curtain-call/issues/83), 결정 [0200](0200-pit-setup.md), [0201](0201-pit-target-classes.md), [0202](0202-pit-when-to-run.md),
  [0203](0203-pit-threshold.md), [0204](0204-pit-survivor-classification.md), [0236](0236-pit-targets-r7.md)(대체), [0271](0271-signup-impl.md), `docs/mutation-testing.md` 'R8 대상 추가'

## 결정

- 측정 대상 기준은 0201·0236과 같다: '이 클래스의 코드가 규칙(이제 R1~R8)의 허용·거부를 정하거나, 규칙의 오류 코드를 낸다'.
- 0236의 17개 클래스에 둘을 더해 19개다(`backend/build.gradle`의 `pitest.targetClasses`).

| 규칙 | 클래스 | 하는 일 |
|---|---|---|
| R8 | `auth.application.SignupService` | 넣지 못했을 때 `409 USERNAME_TAKEN`·`409 NICKNAME_TAKEN`과 그 순서(아이디 먼저), 입력 규칙 위반의 `400` |
| R8 | `auth.domain.NewAccount` | 같은 닉네임 판정의 기준인 NFC 바꾸기, 가입 입력 규칙(아이디·비밀번호·닉네임) |

- 뺀 것: `UserRepository`(인터페이스, 중복 판정은 SQL과 DB 제약이라 PIT가 바꾸지 못한다), `AuthController`·`SignupRequest`·`LoginResponse`(컨트롤러·DTO, 0201과 같은 이유),
  `LoginService`(로그인, 0201에서 뺐다. 응답에 닉네임을 더했을 뿐 규칙이 아니다).
- 기준(`mutationThreshold`)은 93%로 둔다(결정 0203).

## 근거

- `SignupService`는 R8의 오류 코드를 내는 곳이다. 0236이 `PerformanceQueryService`를 더한 이유(규칙의 오류 코드를 냄)와 같다.
- `NewAccount`의 NFC 바꾸기는 '같은 닉네임'(R8)을 정한다. 입력 규칙은 R 번호가 붙은 규칙은 아니지만 사람이 정한 계정·보안 정책이고 경계값이 많아,
  경계 변이를 테스트가 잡는지 잴 가치가 있다. 같은 클래스에 있어 나눠 잴 수도 없다.
- 측정 결과(2026-11-29, 로컬 `verify.sh mutation`): 258개 중 242개를 죽여 93.8%(기준 93% 통과). 새 변이 30개(`NewAccount` 18, `SignupService` 11, `Performance` +1) 중
  28개가 죽었다. 남은 2개는 `SignupService`의 방어 코드라 테스트로 만들 수 없는 상태에서만 다르다(아래 '적용과 남은 점', `docs/mutation-testing.md`).

## 고려했지만 고르지 않은 것

- `SignupService`만 더하기: NFC를 빼는 변이(같은 닉네임 판정이 깨짐)를 재지 못한다.
- 살아남은 방어 코드를 지우기(넣지 못했는데 겹치는 것이 없을 때의 500, 넣은 계정을 다시 찾지 못할 때의 500): 지우면 그 상태에서 조용히 틀린 code(`NICKNAME_TAKEN`)를 내거나
  예외 종류만 바뀐다. 나중에 유니크 제약이 늘면 조용히 틀리는 쪽이 더 나쁘다고 봤다. 0204대로 설정으로 빼지 않고 분류한다.
- 기준을 다시 정하기(93.8%의 버림 93%): 0203의 계산과 같은 값이라 바꾸지 않는다.

## 적용과 남은 점

- 코드: `backend/build.gradle`(`targetClasses`에 두 줄), `backend/CLAUDE.md`(19개 클래스). 결과: `docs/mutation-testing.md` 'R8 대상 추가'.
- 새로 살아남거나 덮이지 않은 변이 2개의 분류:
  - `SignupService.conflictOf`의 닉네임 조건을 늘 참으로(살아남음): **동등 변이**. 넣지 못했는데 아이디가 없으면 닉네임이 겹친 것이다(유니크 제약이 둘뿐이고 id는 DB가 만든다).
    조건이 거짓인 상태는 겹치는 행이 그 사이에 지워질 때뿐인데 계정을 지우는 기능이 없다.
  - 넣은 계정을 다시 찾지 못할 때의 예외를 만드는 람다(덮이지 않음): **죽은 코드**. 같은 요청이 방금 커밋한 행이라 늘 찾는다.
- 0236의 표와 뺀 클래스 설명 중 바뀐 것은 위 두 클래스뿐이다. 나머지는 0201·0236을 그대로 읽는다.
