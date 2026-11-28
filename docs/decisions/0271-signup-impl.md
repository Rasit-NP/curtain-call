# 0271. 회원가입 구현: 입력 규칙은 NewAccount 한곳, 중복은 DB 유니크 제약(아이디, lower(닉네임))과 INSERT … ON CONFLICT DO NOTHING으로 판정하고 막혔을 때만 어느 쪽인지 조회한다

- 상태: 에이전트 결정
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #83 '에이전트가 정하는 것': DB에서 닉네임 중복을 막는 방법과 R8의 동시성 처리)
- 관련: Issue [#83](https://github.com/Rasit-NP/curtain-call/issues/83), 결정 [0034](0034-login-and-auth-errors.md), [0151](0151-idempotency-impl.md)(같은 꼴의 ON CONFLICT),
  [0270](0270-signup-nickname-poster-adopted.md)(정책), [0272](0272-seed-nicknames.md), spec 2.2, 2.4, 6.11

## 결정

- **입력 규칙**: `auth.domain.NewAccount.parse(username, password, nickname)` 한곳에서 검사한다. 맞으면 값(닉네임은 NFC로 바꾼 것), 아니면 빈 값이고
  서비스가 `400 INVALID_INPUT`으로 바꾼다. 요청 DTO(`SignupRequest`)에는 Bean Validation을 붙이지 않는다. 문자열이 아닌 값·깨진 JSON은 지금처럼 본문을 읽지 못해 400이다.
  - 정규식: 아이디 `[a-z][a-z0-9_-]{3,19}`, 비밀번호 `[\x21-\x7E]{8,64}`, 닉네임(NFC 뒤) `[가-힣A-Za-z0-9]{2,10}`. `matches()`로 문자열 전체를 본다.
  - '아이디와 같은 비밀번호'는 문자열이 똑같을 때다(대소문자를 바꾼 것은 다른 문자열이다). 정책 문구 그대로 읽었다.
  - 글자 수는 NFC로 바꾼 뒤 센다. 자음이나 모음만 있는 글자(호환용 자모 `ㄱ`, `ㅏ`)는 NFC로 합쳐지지 않아 거절된다.
- **스키마**(`V7__add_users_nickname.sql`): `users.nickname VARCHAR(10)`, 유니크 인덱스 `uk_users_nickname_lower ON users (lower(nickname))`.
  허용 문자가 ASCII 영문·숫자와 완성형 한글뿐이라 `lower()`는 DB 로캘과 상관없이 영문만 바꾼다. 저장은 NFC 값을 입력한 대소문자 그대로다.
  - **NOT NULL은 걸지 않는다.** local·e2e 시드 `V1000__seed_users.sql`은 main에 병합돼 고칠 수 없고, 닉네임 없이 계정을 넣으며, 빈 DB에서는 V7 뒤에 돈다.
    NOT NULL이면 빈 DB에서 앱이 뜨지 않는다. 그래서 계정을 만드는 길(가입, 시드 `V1003`, 운영 `R__demo_users.sql`)이 모두 닉네임을 넣고, 이미 있던 행은 V7이 채운다(결정 0272).
- **중복 판정(R8)**: `UserRepository.insertIfAbsent`가 `INSERT INTO users … ON CONFLICT DO NOTHING`(대상 없음 = 모든 유니크 제약)을 자기 트랜잭션에서 실행하고 바로 커밋한다.
  - 1이면 가입이다. 0이면 그때만 `existsByUsername` → `existsByNicknameIgnoringCase`(`lower(nickname) = lower(?)`, 인덱스와 같은 식) 순서로 조회해
    `USERNAME_TAKEN`·`NICKNAME_TAKEN`을 정한다. 아이디를 먼저 보므로 둘 다 겹치면 `USERNAME_TAKEN`이다. 둘 다 없으면(지우는 기능이 없어 일어나지 않는다) 500이다.
  - 같은 아이디·닉네임을 넣은 다른 트랜잭션이 아직 커밋하지 않았으면 PostgreSQL이 그쪽이 끝날 때까지 기다린다. 커밋하면 0(→ 409), 되돌려지면 이 요청이 넣는다(→ 201).
  - 미리 조회하지 않는다. JVM 안의 락도 쓰지 않는다.
- **해시는 트랜잭션 밖에서**: 서비스에는 `@Transactional`을 두지 않는다. BCrypt 해시(수십 ms)를 만드는 동안 DB 연결을 잡지 않는다.
  넣기만 저장소 메서드의 트랜잭션이고, 뒤의 조회는 각자 읽는다.
- **응답**: 로그인과 가입이 같은 `LoginResponse(accessToken, expiresIn, nickname)`을 쓴다. 서비스는 `SignedIn(AccessToken, nickname)`을 돌려준다.
  가입은 `201`이고 `Location` 헤더는 두지 않는다(가리킬 자원 API가 없다).
- **공개 경로**: `SecurityConfig`의 공개 경로에 `POST /api/auth/signup`을 더한다(메서드까지 정한다, 결정 0031).
- **72바이트가 넘는 로그인 비밀번호**: 지금 판(Spring Security)의 `BCryptPasswordEncoder.matches`는 500이 아니라 false라 `401 INVALID_CREDENTIALS`다.
  기존 테스트(ASCII 100자 넘음)에 한글 30자(90바이트) 경우를 더해 확인했고, 고칠 것은 없었다(결정 0034의 확인과 같다).
- **명세 절 번호**: 회원가입 엔드포인트는 6.11에 새로 둔다. 6.2 뒤에 끼우면 다른 문서와 결정이 가리키는 6.x 번호가 모두 밀린다.

## 근거

- 조회한 뒤 넣으면 그 사이에 같은 아이디가 들어올 수 있다(정책의 '중복 확인 API를 두지 않는 까닭'과 같은 이유). DB 유니크 제약이 유일한 판정이어야 동시 요청에서도 한 명만 성공한다.
- `ON CONFLICT DO NOTHING`은 유니크 위반 예외 없이 0을 돌려주므로, 위반 예외를 잡아 code를 고르는 방법보다 단순하다. 예외를 쓰면 JPA 트랜잭션이 되돌려지기만 하도록
  표시돼 같은 트랜잭션에서 다시 조회할 수 없고, 어느 제약이 걸렸는지 예외 메시지(제약 이름)를 읽어야 한다. 또 두 제약이 모두 걸릴 때 PostgreSQL이 어느 인덱스를 먼저
  검사하는지(인덱스 OID 순서)에 기대게 된다. 막힌 뒤 아이디부터 조회하면 우선순위가 코드에 드러난다. 같은 꼴을 멱등 기록(결정 0151)에 이미 쓴다.
- 대소문자를 무시한 유일성은 식 인덱스(`lower(nickname)`)로 DB가 지킨다. 비교용 열(`nickname_key`)을 따로 두면 두 열을 늘 맞춰야 한다.
- NFC는 자바(`java.text.Normalizer`)에서 바꾼다. DB의 `normalize()`도 있지만 검사(글자 수)와 저장이 같은 값을 써야 하므로 검사하는 곳에서 바꾼다.

## 고려했지만 고르지 않은 것

- 존재 여부를 먼저 조회하고 넣기: 위 근거(동시 요청). R8 테스트(커밋하지 않은 같은 행을 기다리게 하는 테스트)에서 이렇게 바꾸면 유니크 위반 예외로 500이 난다.
- 유니크 위반 예외(`DataIntegrityViolationException`)를 잡아 제약 이름으로 code 고르기: 위 근거.
- Bean Validation(`@Pattern`, `@Size`)으로 검사: NFC로 바꾼 뒤 검사해야 하고 '비밀번호가 아이디와 같음'은 두 필드를 함께 봐야 해서, 규칙이 애노테이션과 코드로 나뉜다.
- 닉네임 열에 NOT NULL·기본값: 위 결정(V1000). 기본값은 상수라 유니크 인덱스와 부딪히고, 트리거로 채우면 숨은 동작이 생긴다.
- 사용자 행 잠금: 가입은 아직 없는 행을 만드는 일이라 잠글 행이 없다. 유니크 제약이 같은 일을 한다.

## 적용과 남은 점

- 코드: `auth.domain.NewAccount`, `User`(nickname), `UserRepository`(`insertIfAbsent`, `existsByUsername`, `existsByNicknameIgnoringCase`),
  `auth.application.SignupService`·`SignedIn`·`LoginService`, `auth.api.AuthController`·`SignupRequest`·`LoginResponse`, `SecurityConfig`, `V7__add_users_nickname.sql`.
- 테스트: `NewAccountTest`(경계값, 단위), `SignupApiTest`, `SignupConcurrencyTest`(R8, 10건 동시 5회 반복과 커밋하지 않은 행을 기다리는 경우), `UserSchemaTest`,
  `LoginApiTest`(nickname, 72바이트), `AuthenticationTest`(공개 경로).
- 가입 횟수 제한이 없어 BCrypt 해시로 서버 CPU를 쓰게 하는 요청을 막지 않는다. 정책상 우선 만들지 않는 것(결정 0270)이다.
