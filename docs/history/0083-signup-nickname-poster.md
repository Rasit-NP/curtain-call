# #83 회원가입 API와 닉네임(R8), 공연 포스터 주소(posterUrl)

- 기간: 2026-11-29
- Issue: [#83](https://github.com/Rasit-NP/curtain-call/issues/83), PR: [#85](https://github.com/Rasit-NP/curtain-call/pull/85)
- 관련 결정: [0270](../decisions/0270-signup-nickname-poster-adopted.md)(사람), [0271](../decisions/0271-signup-impl.md), [0272](../decisions/0272-seed-nicknames.md),
  [0273](../decisions/0273-poster-url-storage.md), [0274](../decisions/0274-pit-targets-r8.md)(에이전트).
  기존 [0013](../decisions/0013-flyway-out-of-order-local.md), [0034](../decisions/0034-login-and-auth-errors.md), [0151](../decisions/0151-idempotency-impl.md),
  [0181](../decisions/0181-signup-in-scope.md), [0213](../decisions/0213-prod-demo-data-impl.md), [0234](../decisions/0234-performance-generation-impl.md),
  [0236](../decisions/0236-pit-targets-r7.md)(→0274로 대체)을 따른다

## 배경

로드맵 2 [#64](https://github.com/Rasit-NP/curtain-call/issues/64)의 3단계(회원가입과 UI 기반) 중 백엔드 항목이다. 지금까지 사용자 계정은 시드로만 만들었다(명세 2.1).
회원가입은 결정 [0181](../decisions/0181-signup-in-scope.md)로 범위에 넣었지만 세부 정책이 없었고, 2026-11-29 메인 세션에서 사람이 정했다.
공연 목록을 예매 서비스답게 보이도록 작품 포스터도 넣기로 해서, 공연 응답에 포스터 주소(`posterUrl`)를 더한다.

- 프론트엔드 UI 기반 [#84](https://github.com/Rasit-NP/curtain-call/issues/84)가 같은 때 다른 워크트리에서 진행한다. 포스터 SVG 파일은 #84가 `frontend/public/posters/`에 만든다.
  이 Issue가 고치는 프론트엔드 파일은 오류 코드 목록과 문구뿐이다(`errors.ts`의 코드 목록, `errorMessages.ts`와 그 테스트).
- 회원가입 화면과 헤더의 닉네임 표시는 4단계 Issue 몫이다.

## 판단과 근거

### 사람이 정한 것

메인 세션에서 정한 것(Issue '이미 정한 정책', 결정 0270): 받는 항목(아이디·비밀번호·닉네임), 세 항목의 규칙, `POST /api/auth/signup`과 `201` 응답 모양,
로그인 응답의 `nickname`, 오류 검사 순서와 새 코드 `409 USERNAME_TAKEN`·`409 NICKNAME_TAKEN`과 문구, 새 규칙 R8, 중복 확인 API와 내 정보 API를 두지 않음,
화면 흐름, 우선 만들지 않는 것, 공연 포스터(`posterUrl`, 작품별 경로). 이 Issue 세션에서는 새로 물을 정책이 없었다.

구현하며 정책인지 살펴본 것:

- '아이디와 같은 비밀번호'를 대소문자까지 같을 때로 읽을지: 정책 문구 그대로 문자열이 같을 때로 읽었다(결정 0271). 문구가 분명해 묻지 않았다.
- 가입 `201`에 `Location` 헤더: 정책이 응답 본문만 정했고, 가리킬 자원 API가 없어 두지 않았다. 바깥에 보이는 계약이 늘지 않는 쪽이다.
- 공개 API에 잘못된 토큰을 붙이면 401: 명세 3.1이 모든 공개 API에 정한 동작을 그대로 따른다.

### 에이전트가 정한 것

**R8을 어떻게 보장할지(결정 0271).** 먼저 떠올린 것은 '아이디·닉네임이 있는지 조회하고 없으면 넣기'였다. 그런데 이것은 정책이 아이디 중복 확인 API를 두지 않기로 한
이유(확인한 뒤 가입하기 전에 다른 사람이 가져갈 수 있다)와 같은 틈이 있다. 그래서 DB 유니크 제약을 유일한 판정으로 두고, `INSERT … ON CONFLICT DO NOTHING`으로 넣은 뒤
넣지 못했을 때만 아이디 → 닉네임 순서로 조회해 code를 정했다. 멱등 기록(결정 0151)에 이미 쓰는 꼴이다.

- 유니크 위반 예외를 잡는 방법도 생각했다. 그러면 두 제약이 모두 걸릴 때 PostgreSQL이 어느 인덱스를 먼저 검사하는지에 기대게 되고, '둘 다 겹치면 USERNAME_TAKEN'이 코드에 드러나지 않는다.
- 대소문자를 무시한 닉네임 유일성은 식 인덱스 `lower(nickname)`으로 DB가 지킨다. NFC는 글자 수 검사와 저장이 같은 값을 써야 해서 자바에서 바꾼다.
- 서비스에는 트랜잭션을 두지 않았다. BCrypt 해시를 만드는 동안 DB 연결을 잡지 않으려는 것이다. 넣기만 저장소 메서드의 트랜잭션이다.
- 닉네임 열에 NOT NULL을 걸지 못했다. main에 병합된 시드 `V1000`이 닉네임 없이 계정을 넣고 빈 DB에서는 V7 뒤에 돌기 때문이다. 계정을 만드는 길이 모두 닉네임을 넣는 것으로 대신했다.

**배포 서버의 기존 행(결정 0272, 0273).** 배포 서버에는 닉네임 없는 시연 계정 `demo1`~`demo5`와 포스터 없는 앞으로 7일의 공연이 있다.
반복 마이그레이션 `R__demo_users.sql`은 없는 행만 넣고(결정 0213), 공연 주기 생성은 이미 있는 공연을 건너뛴다(결정 0234). 그래서 열을 더하는 스키마 마이그레이션(V7, V8)이
그 자리에서 이미 있는 행을 채우게 했다. 빈 DB에서는 `R__demo_users.sql`과 생성기가 같은 값을 넣는다. 두 길의 결과가 같은지는 지금 배포 서버의 DB를 흉내 낸 테스트로 비교했다.

**포스터를 어디에 둘지(결정 0273).** 응답할 때 제목으로 계산하면 마이그레이션이 필요 없지만, 응답이 저장된 공연이 아니라 코드의 표에 달린다. 공연이 제목·가격을 행마다 갖는 지금 모델에 맞춰
공연 행에 저장했다. 화면이 값을 그대로 `<img src>`에 넣으므로 같은 출처의 경로만 받는 CHECK를 걸었다(`//host`, `/\host`도 막는다).

**시드 값.** 시드 계정의 닉네임(`시연관객`, `E2E관객1`, `E2E관객2`, 운영 `시연관객1`~`5`)은 사람이 '시드 값은 묻지 말라'고 정해 둔 대로 묻지 않았다.

## 진행

1. 브랜치 `feat/83-signup-nickname-poster`를 최신 `origin/main`(e47150f)에서 시작했다.
2. 루트 `CLAUDE.md`에 R8과 두 오류 코드를 먼저 더하고, 오류 코드 표를 읽는 백엔드 `ErrorCodeTest`와 프론트엔드 `errorMessages.test.ts`가 실패하는 것을 본 뒤 양쪽 목록과 문구를 더했다.
3. 입력 규칙 단위 테스트(`NewAccountTest`, 79개)를 쓰고, 모두 거절하는 뼈대로 받아야 할 25개가 실패하는 것을 본 뒤 구현했다.
4. 회원가입 API·R8 동시성·사용자 스키마 테스트와 로그인·공개 경로 테스트 변경을 쓰고(닉네임 열만 먼저 만든 상태에서 54개 실패), 저장소·서비스·컨트롤러·보안 설정을 구현했다.
5. 포스터·시드·운영 데이터 테스트를 쓰고, 생성 일정에 포스터 자리만 둔 뼈대로 실패를 본 뒤 V8, 엔티티, 응답, 생성기, 시드 `V1003`·`V1004`, `R__demo_users.sql`을 구현했다.
6. R8 구현을 네 가지로 되돌려 테스트가 잡는지 확인했다(아래 '되돌림 확인').
7. 명세(2.1, 2.2, 2.4, 2.5, 4장, 5장, 6.1~6.7 예시, 6.11 새 절, 7.6, 8장), 대응표, `backend/CLAUDE.md`, 결정 0270~0273을 고쳤다.
8. 뮤테이션 측정 대상에 `SignupService`·`NewAccount`를 더해(결정 0274) `verify.sh mutation`을 돌렸다. 258개 중 242개를 죽여 93.8%(기준 93% 통과).
   새 변이 30개 중 남은 2개는 `SignupService`의 방어 코드(동등 변이 1, 죽은 코드 1)라 분류만 했다(`docs/mutation-testing.md` 'R8 대상 추가').

## 되돌림 확인

R8 구현을 하나씩 되돌려 R8 테스트를 돌리고 원래대로 돌려놓았다.

| 되돌린 것 | 실패한 테스트 |
|---|---|
| 미리 조회한 뒤 그냥 `INSERT`(`ON CONFLICT` 없음) | 동시성 6개. 동시 요청 중 일부가 유니크 위반으로 500, 커밋하지 않은 행을 기다린 요청이 409가 아니라 500 |
| 닉네임 유니크 인덱스와 조회를 대소문자 구분으로 | 8개(API 대소문자 3, 스키마 3, 동시성 2) |
| 닉네임 NFC 바꾸기 빼기 | 4개(단위 2, API 1, 동시성 1) |
| 막혔을 때 닉네임을 먼저 보기 | 2개(둘 다 겹칠 때 API 1, 동시성 1) |

## 실패와 수정

- 회원가입 API 테스트에서 두 번째 사용자를 `bob`으로 만들어 8개가 400으로 실패했다. 아이디는 4자 이상이라 `bob`은 규칙 위반이었다. 테스트 값을 `bobby`로 고쳤다(구현은 그대로).
- 명세 예시를 한꺼번에 고치는 스크립트가, 선점 예시의 `"performance"` 줄(2칸 들여쓰기)이 결제 예시의 같은 줄(4칸)의 일부여서 결제 예시를 먼저 바꿔 버리고 다음 치환에서 멈췄다.
  파일은 쓰기 전에 멈춰 바뀌지 않았고, 긴 줄부터 바꾸도록 순서를 고쳐 다시 돌렸다.

## 결과

- PR [#85](https://github.com/Rasit-NP/curtain-call/pull/85). 로컬 `./scripts/verify.sh` 전체(하네스·백엔드·프론트엔드·E2E) 통과. PR CI `verify`도 통과했다.
- 뮤테이션: 대상 19개, 258개 중 242개를 죽여 93.8%(기준 93%). 새로 남은 2개는 방어 코드(동등 변이 1, 죽은 코드 1).
- Issue의 완료 조건마다 테스트가 있다: 경계값(`NewAccountTest`, `SignupApiTest`), NFC·대소문자(`SignupApiTest`, `UserSchemaTest`), 가입 토큰과 로그인 닉네임(`SignupApiTest`),
  R8 동시성(`SignupConcurrencyTest`), 72바이트 로그인(`LoginApiTest`), 모든 공연 응답의 `posterUrl`과 시드·생성·배포 서버의 포스터(공연 API 테스트들, `PerformanceSeedTest`,
  `PerformanceGeneratorTest`, `ProdProfileTest`, `ProdMigrationOrderTest`).
- 남은 일: 프론트엔드의 로그인 응답 타입(`nickname`)·공연 타입(`posterUrl`)과 화면(4단계), 포스터 파일(#84).
- 사람이 PR [#85](https://github.com/Rasit-NP/curtain-call/pull/85)를 PR CI `verify`가 통과한 뒤 2026-11-29 04:52(한국 시간)에 main에 병합했다(병합 커밋 `da49919`). main CD([실행 46183397470](https://github.com/Rasit-NP/curtain-call/actions/runs/46183397470))의 `verify`가 통과하고 `deploy`가 배포했다(백엔드·웹 이미지를 새로 올림). 이 줄은 병합 뒤 [#136](https://github.com/Rasit-NP/curtain-call/issues/136)에서 더했다.

## 배운 점

- 정책이 '중복 확인 API를 두지 않는다'고 정한 근거(확인과 가입 사이의 틈)는 서버 구현에도 그대로 적용된다. 정책의 근거를 읽으면 구현의 함정이 먼저 보인다.
- main에 병합된 시드를 고칠 수 없다는 제약이 스키마 제약(NOT NULL)까지 막을 수 있다. 빈 DB와 이미 있는 DB에서 마이그레이션이 도는 순서를 따로 그려 봐야 한다.
