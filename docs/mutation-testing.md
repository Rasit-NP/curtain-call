# 뮤테이션 테스트(PIT) 보고서

규칙 코드(R1~R6, 뒤에 R7~R11을 더함)의 테스트가 결과를 제대로 검증하는지 PIT로 잰 기록이다. Issue [#69](https://github.com/Rasit-NP/curtain-call/issues/69)에서 기준선을 재고,
살아남은 변이를 분류해 테스트를 보강한 뒤 다시 쟀다. 로드맵 7단계에서 같은 명령·설정으로 다시 재고 이 문서에 이어 적는다.

뮤테이션 테스트는 운영 코드를 조금씩 바꾼 변이(예: `<=`를 `<`로, 조건을 늘 참으로, 반환값을 null로)를 만들고 테스트를 돌린다.
테스트가 실패하면 변이가 '죽었다', 모두 통과하면 '살아남았다'고 한다. 살아남은 변이는 테스트가 그 변화를 확인하지 않는다는 뜻이다.

- 점수(mutation score): 죽인 변이 / 전체 변이. 어떤 테스트도 그 줄을 돌지 않은 '덮이지 않은' 변이도 분모에 들어간다.
- 테스트 강도(test strength): 죽인 변이 / 덮인 변이. 테스트가 돈 코드에서 변화를 얼마나 잡는지 본다.

## 측정 방법

- 명령: `./scripts/verify.sh mutation`(Docker 확인 뒤 `backend/`에서 `./gradlew pitest`). CI에서는 수동 실행 워크플로 `Mutation`(`.github/workflows/mutation.yml`).
- 리포트: `backend/build/reports/pitest/index.html`(HTML), `mutations.xml`(XML, 변이마다 상태와 죽인 테스트). 워크플로는 산출물 `mutation-report-<시도>`로 30일 남긴다.
- 도구와 설정([결정 0200](decisions/0200-pit-setup.md)): Gradle 플러그인 `info.solidsoft.pitest` 1.19.0, PIT 1.30.2, `pitest-junit5-plugin` 1.2.3.
  연산자 `STRONGER`, 스레드 4, 시간 제한 기본값, 증분 분석 없음. 단위 테스트와 통합 테스트(Testcontainers PostgreSQL)를 모두 쓴다.
- 대상([결정 0453](decisions/0453-pit-targets-r11.md)·[0583](decisions/0583-pit-targets-toss.md)·[0623](decisions/0623-pit-targets-queue.md)·[0712](decisions/0712-check-in-tests-and-pit-targets.md)): R1~R15를 판정하거나 규칙의 오류 코드를 내는 35개 클래스. 처음(#69)은 R1~R6의 15개 클래스였고([결정 0201](decisions/0201-pit-target-classes.md)),
  규칙이 늘 때마다 0236(R7)·0274(R8)·0374(R9)·0413(R10)·0453(R11)·0623(R12·R13)·0712(R6·R14·R15의 입장 처리)으로 더했다. 뺀 클래스와 이유도 그 결정들에 있다.
- 실행 시점([결정 0202](decisions/0202-pit-when-to-run.md)): 로컬 수동 명령과 수동 실행 워크플로. 전체 검증·quick·PR CI에는 없다.
  측정 대상 클래스를 바꾸는 PR은 돌려서 결과를 PR 본문에 적는다.
- 점수 기준([결정 0203](decisions/0203-pit-threshold.md)): 93% 미만이면 실패(`mutationThreshold`). PIT는 점수를 정수로 반올림해 비교한다.
- 분류 기준([결정 0204](decisions/0204-pit-survivor-classification.md)): 테스트 빈틈, 동등 변이, 죽은 코드, 검증할 가치가 낮음, PIT 측정 한계. 설정으로 뺀 변이는 없다.

## 결과 요약

측정 환경: macOS(10코어), Docker Desktop, JDK 21(Gradle 툴체인), PIT 스레드 4. 2026-11-28.

| | 기준선 | 재측정(보강 후) |
|---|---|---|
| 변이 | 209 | 209 |
| 죽음 | 180 | 195 |
| 살아남음 | 27 | 12 |
| 덮이지 않음 | 2 | 2 |
| 시간 초과·메모리 오류 | 0 | 0 |
| 점수 | 86%(86.1) | 93%(93.3) |
| 테스트 강도 | 87%(87.0) | 94%(94.2) |
| 줄 커버리지(대상 클래스) | 95%(276/292) | 96%(280/292) |
| 살펴본 테스트 클래스 | 135 | 137 |
| PIT가 돌린 테스트 수 | 1,376(변이당 6.6) | 1,041(변이당 5.0) |
| 실행 시간(`./gradlew pitest`) | 3분 30초, 3분 29초(두 번) | 3분 22초 |

- CI 표준 러너(ubuntu-24.04, 4코어)에서 같은 명령으로 잰 재측정(실행 [46076896926](https://github.com/Rasit-NP/curtain-call/actions/runs/46076896926), 수동 실행 워크플로를 임시 트리거로 돌림)도 195개를 죽였다(93%, 강도 94%). PIT 6분 32초, 단계 7분 21초.
- 기준선은 같은 설정으로 두 번 쟀고, 209개 변이의 판정이 하나하나 같았다. 동시성 테스트도 시간 초과 없이 돌았다.
- 재측정은 운영 코드를 바꾸지 않고 테스트만 더한 뒤 같은 명령·설정으로 쟀다. 바뀐 15개는 모두 '살아남음 → 죽음'이고, 죽인 테스트가 모두 이번에 더한 테스트다(아래 '더한 테스트').
  기준값을 넣은 뒤 `verify.sh mutation`으로 한 번 더 돌린 실행도 195개를 죽였다(3분 23초).
- 커버리지 계산은 30~31초였다. 나머지가 변이 분석이다. PIT는 커버리지 단계에서 잰 시간이 짧은 테스트부터 돌리고 처음 죽인 테스트에서 멈춘다.
  그래서 돌린 테스트 수는 실행마다 조금 다르고(재측정 1,041, 그 뒤 실행 1,100), 새 단위 테스트가 통합 테스트보다 먼저 변이를 죽여 재측정이 빨라졌다.

### 클래스별

| 클래스 | 변이 | 살아남음(전→후) | 덮이지 않음(전→후) | 점수(전→후) | 테스트 강도(전→후) |
|---|---|---|---|---|---|
| `auth.api.CurrentUserIds` | 5 | 1 → 1 | 0 → 0 | 80% → 80% | 80% → 80% |
| `auth.infra.AuthRequiredEntryPoint` | 3 | 2 → 0 | 0 → 0 | 33% → 100% | 33% → 100% |
| `auth.infra.JwtConfig` | 21 | 9 → 0 | 0 → 0 | 57% → 100% | 57% → 100% |
| `auth.infra.SecurityConfig` | 4 | 4 → 4 | 0 → 0 | 0% → 0% | 0% → 0% |
| `hold.application.HoldService` | 23 | 0 → 0 | 0 → 0 | 100% → 100% | 100% → 100% |
| `hold.domain.Hold` | 33 | 1 → 0 | 0 → 0 | 97% → 100% | 97% → 100% |
| `hold.domain.HoldLimit` | 11 | 0 → 0 | 0 → 0 | 100% → 100% | 100% → 100% |
| `hold.domain.HoldRepository` | 3 | 1 → 1 | 0 → 0 | 67% → 67% | 67% → 67% |
| `hold.domain.SeatAvailability` | 17 | 1 → 0 | 0 → 0 | 94% → 100% | 94% → 100% |
| `payment.api.IdempotencyKeyHeader` | 21 | 2 → 2 | 0 → 0 | 90% → 90% | 90% → 90% |
| `payment.api.StoredPaymentResponses` | 7 | 1 → 0 | 0 → 0 | 86% → 100% | 86% → 100% |
| `payment.application.PaymentService` | 25 | 0 → 0 | 1 → 1 | 96% → 96% | 100% → 100% |
| `payment.domain.IdempotencyRecord` | 10 | 3 → 2 | 0 → 0 | 70% → 80% | 70% → 80% |
| `performance.domain.Seat` | 16 | 2 → 2 | 1 → 1 | 81% → 81% | 87% → 87% |
| `reservation.domain.Reservation` | 10 | 0 → 0 | 0 → 0 | 100% → 100% | 100% → 100% |
| 합계 | 209 | 27 → 12 | 2 → 2 | 86.1% → 93.3% | 87.0% → 94.2% |

연산자별 변이 수: 조건 지우기(같음 비교) 늘 거짓 48·늘 참 48, null 반환 33, true 반환 15, 기본형 0 반환 14, void 호출 지우기 12, 빈 값 반환 10, false 반환 7,
경계 바꾸기 6, 조건 지우기(크기 비교) 늘 거짓 6·늘 참 6, 산술 바꾸기 3, switch 1.

## 살아남은·덮이지 않은 변이 분류(기준선 29개)

줄 번호는 이 측정 때의 운영 코드다. '늘 참'·'늘 거짓'은 PIT가 바꾼 바이트코드 분기를 뜻한다. 각 분기는 `javap`로 확인했다.

### 테스트 빈틈: 15개, 모두 테스트를 더해 죽였다

| # | 위치 | 변이 | 무엇이 빠졌나 | 죽인 테스트 |
|---|---|---|---|---|
| 1 | `AuthRequiredEntryPoint.commence:40` | `instanceof OAuth2AuthenticationException` 분기를 늘 거짓 | 잘못된 토큰에도 `WWW-Authenticate: Bearer`만 보냄. 테스트는 `startsWith("Bearer")`만 봤다(결정 0034가 정한 값) | R6 `wwwAuthenticateTellsMissingFromInvalidToken`(통합) |
| 2 | 같은 줄 | 같은 분기를 늘 참 | 토큰이 없어도 `error="invalid_token"`을 보냄 | 같음 |
| 3 | `JwtConfig.isUserId:76` | `sub instanceof String` 검사를 지움 | sub가 없으면(null) false 대신 NPE | R6 `rejectsNonUserIdSubject`(단위, null) |
| 4 | 같은 줄 | 정규식 `[1-9][0-9]*` 검사를 지움 | `0`·`-1`·`+1`·`01`이 `Long.parseLong`을 통과해 사용자 id로 받아짐. 테스트에 이 값이 없었다 | 같음(`"0"`) |
| 5 | `JwtConfig.signingKey:88` | `isBlank()` 검사를 지움 | 공백뿐인 32바이트 키를 받음. 테스트의 공백 키는 3바이트라 길이 검사에 먼저 걸렸다 | `rejectsBlankSecretOfAnyLength`(단위) |
| 6 | `JwtConfig.jwtDecoder:58` | `setJwtValidator` 호출 지움 | 기본 검증기(시스템 시계, sub 검사 없음)를 씀. **PIT 측정 한계**이기도 하다(아래) | R6 `decoderAppliesValidator`(단위) |
| 7 | `JwtConfig.jwtDecoder:59` | null 반환 | 디코더 빈이 없음. PIT 측정 한계 | 같음 |
| 8 | `JwtConfig.jwtEncoder:52` | null 반환 | 인코더 빈이 없음(로그인 불가). PIT 측정 한계 | 같음 |
| 9 | `JwtConfig.validator:68` | `setClock` 호출 지움 | 만료를 주입한 시계가 아닌 시스템 시계로 판정. PIT 측정 한계 | R6 `validatorJudgesExpiryWithInjectedClock`(단위) |
| 10 | `JwtConfig.validator:69` | `setAllowEmptyExpiryClaim(false)` 호출 지움 | exp 없는 토큰을 받음. PIT 측정 한계 | R6 `validatorRejectsMissingExpiryAndNonUserIdSubject`(단위) |
| 11 | `JwtConfig.validator:71` | null 반환 | 검증기가 없음. PIT 측정 한계 | R6 `validatorJudgesExpiryWithInjectedClock`(단위) |
| 12 | `Hold.<init>:76` | null 좌석 id 검사를 늘 거짓 | null이 든 좌석 묶음으로 선점을 만듦. 0석·5석·중복은 테스트가 있었고 null은 없었다 | `holdRejectsNullSeatId`(단위) |
| 13 | `SeatAvailability.apiStatus:36` | 'HELD인데 선점이 없음' 검사를 늘 거짓 | 메서드 설명이 약속한 `IllegalArgumentException` 대신 NPE. 이 검사를 부르는 테스트가 없었다 | R1 `heldSeatWithoutHolderIsNotJudged`(단위) |
| 14 | `StoredPaymentResponses.respond:54` | 저장한 상태와 code의 일치 검사를 늘 거짓 | 상태 409에 code PAYMENT_FAILED처럼 어긋난 저장값으로 다른 응답(402)을 만듦. 처음 응답과 '같은 결과'(R5)가 깨진다 | R5 `storedStatusMustMatchCode`(단위) |
| 15 | `IdempotencyRecord.complete:64` | '이미 채운 응답' 검사를 늘 거짓 | 같은 기록의 응답을 두 번 채워 처음 응답을 덮어씀 | R5 `responseIsCompletedOnce`(단위) |

6~11은 '테스트 빈틈'이자 'PIT 측정 한계'다. 이 동작은 원래 통합 테스트(`AuthenticationTest`)가 지키고 있었다(아래 손으로 넣은 변이 J1~J6).
빈 생성 메서드를 스프링 없이 직접 불러 확인하는 단위 테스트를 더해, PIT가 재고 `verify.sh quick`에서도 토큰 검증 규칙을 확인하게 했다.

### 동등 변이: 6개

| # | 위치 | 변이 | 같은 이유 |
|---|---|---|---|
| 16 | `CurrentUserIds.from:20` | `jwt.getSubject() != null` 검사를 지움 | sub가 null이면 `Long.parseLong(null)`이 `NumberFormatException`을 던지고, 바로 아래에서 같은 401 AUTH_REQUIRED로 바꾼다. sub가 없는 토큰은 그 전에 토큰 검증에서 거부된다 |
| 17 | `HoldRepository.findHoldersOf:49` | 'holdId가 없으면 빈 맵' 분기를 늘 거짓 | `findAllById(빈 집합)`이 빈 목록을 돌려줘 결과가 같은 빈 맵이다. 쿼리 하나를 아끼는 분기다 |
| 18 | `IdempotencyRecord.response:56` | `responseStatus == null` 검사를 지움 | 상태가 없으면 본문도 없다(`complete`가 둘을 함께 채우고, DB `ck_idempotency_records_response_together`가 막는다). 그래서 다음 검사(본문 null)가 같은 예외를 던진다 |
| 19 | 같은 줄 | `responseBody == null` 검사를 지움 | 같은 불변식. 상태가 있는데 본문이 없는 기록은 만들 수 없다(`StoredResponse`가 본문 null을 거부) |
| 20 | `Seat.sell:90` | `status != HELD` 검사를 지움 | HELD가 아니면 holdId가 없다(DB `ck_seats_hold_id_only_when_held`, `Seat`의 전이 메서드). 다음 검사(holdId null)가 같은 예외를 던진다 |
| 21 | 같은 줄 | `holdId == null` 검사를 지움 | HELD면 holdId가 있다(같은 제약). HELD가 아니면 앞 검사가 먼저 막는다. 남는 경우는 불변식이 막는 상태(HELD인데 holdId 없음)뿐이다 |

### 죽은 코드: 2개(덮이지 않음)

| # | 위치 | 변이 | 이유 |
|---|---|---|---|
| 22 | `PaymentService.pay:101`(람다) | `orElseThrow`의 예외 생성을 null 반환 | 방금 잡은(또는 이미 있던) 멱등 기록을 같은 트랜잭션에서 다시 읽지 못하는 경우다. `claim`이 넣었거나 커밋된 기록과 부딪혔을 때만 이 줄에 오므로 정상 흐름에서 도달할 수 없다 |
| 23 | `Seat.getPerformance:102` | null 반환 | 운영 코드와 테스트 어디에서도 부르지 않는다. 지우는 것은 운영 코드 변경이라 이 Issue 범위 밖이다 |

### 검증할 가치가 낮음: 2개

| # | 위치 | 변이 | 이유 |
|---|---|---|---|
| 24 | `IdempotencyKeyHeader.parse:56` | 헤더 개수 오류의 `detail` 문구 고르기를 늘 거짓 | 헤더가 없을 때와 두 개일 때의 `detail` 문구만 바뀐다. 상태(400)와 code(INVALID_INPUT)는 같다. 명세는 `detail`을 '바뀔 수 있는 설명'으로 두고 화면 문구는 `code`로 고른다(spec 3장) |
| 25 | 같은 줄 | 같은 분기를 늘 참 | 같음 |

### PIT 측정 한계: 스프링 시작 코드 4개(+ 위 6~11)

| # | 위치 | 변이 |
|---|---|---|
| 26 | `SecurityConfig.securityFilterChain:51`(람다) | e2e 프로필 분기를 늘 거짓(e2e에서도 초기화 경로를 막음) |
| 27 | 같은 줄 | 같은 분기를 늘 참(e2e가 아니어도 초기화 경로를 엶) |
| 28 | `SecurityConfig.securityFilterChain:60` | 필터 체인 빈을 null로 |
| 29 | `SecurityConfig.passwordEncoder:65` | 비밀번호 인코더 빈을 null로 |

스프링 테스트 컨텍스트는 한 번 만들면 다시 쓴다. 그래서 빈을 만드는 코드의 줄은 컨텍스트를 처음 만든 테스트만 덮은 것으로 잡히고, PIT는 그 테스트만 돌린다.
대상을 `JwtConfig`·`SecurityConfig`로 좁히고 모든 테스트 결과를 남기게(`fullMutationMatrix`) 잠시 바꿔 보니, 이 변이들에 돈 테스트는 컨텍스트 5종을 처음 만든
`HealthCheckTest`, `ErrorResponseTest`, `ErrorPageTest`, `CurrentUserIdTest`, `E2eProfileAuthTest`의 첫 테스트 5개뿐이었다. 모두 토큰 검증이나 경로 보호를 확인하지 않는다.

같은 변이를 손으로 넣고 인증 통합 테스트(`AuthenticationTest`, `E2eProfileAuthTest`, `TestDataReset*`, `LoginApiTest`)를 돌렸다. 10개 모두 테스트가 실패했다(운영 코드는 매번 되돌렸다).

| | 손으로 넣은 변이 | 실패한 테스트(일부) |
|---|---|---|
| S1 | e2e 분기를 늘 참 | `AuthenticationTest` 'e2e가 아닌 프로필에서 POST /api/test-support/reset은 토큰 없이 401' |
| S2 | e2e 분기를 늘 거짓 | `E2eProfileAuthTest` 'e2e 프로필에서는 reset을 토큰 없이 부를 수 있다', `TestDataResetApiTest` 여러 개 |
| S3 | `securityFilterChain`이 null | `E2eProfileAuthTest` 시드 계정 로그인 3개 등 |
| S4 | `passwordEncoder`가 null | `AuthenticationTest` R6 로그인 흐름, 잘못된 토큰 등 |
| J1 | `setJwtValidator` 호출 삭제 | `AuthenticationTest` R6 'exp 없음' 등 |
| J2 | `jwtDecoder`가 null | `AuthenticationTest` R6 여러 개 |
| J3 | `jwtEncoder`가 null | `AuthenticationTest` R6 여러 개 |
| J4 | `setClock` 호출 삭제 | `AuthenticationTest` R6 'exp 1초 전과 같은 시각은 허용, 1초 뒤는 401' 등 |
| J5 | `setAllowEmptyExpiryClaim` 호출 삭제 | `AuthenticationTest` R6 'exp 없음' |
| J6 | `validator`가 null | `AuthenticationTest` R6 여러 개 |

`SecurityConfig`는 `HttpSecurity`가 스프링 컨텍스트 안에서만 만들어져 단위 테스트로 확인할 수 없어, 4개를 살아남은 채로 둔다. PIT로는 이 클래스의 퇴보를 잡지 못하므로
R6 통합 테스트와 규칙 코드 되돌림 확인이 지킨다. 재측정 뒤 남은 14개는 #16~#29다.

## 더한 테스트

| 테스트(파일) | 계층 | 죽인 변이 | 잡는 결함 |
|---|---|---|---|
| R6: 401의 WWW-Authenticate는 토큰이 없으면 Bearer이고, 토큰이 잘못됐으면 Bearer error="invalid_token"이다(`AuthenticationTest`) | 통합 | #1, #2 | 토큰이 없을 때와 잘못됐을 때의 `WWW-Authenticate` 값이 뒤바뀌거나 하나로 합쳐짐 |
| R6: sub가 1 이상의 long을 부호·앞자리 0 없이 쓴 값이면 사용자 id로 받는다(`JwtConfigTest`) | 단위 | - | 정상 sub(1, 42, long 최댓값)를 거부 |
| R6: sub가 없거나 0·음수·부호·앞자리 0·공백·소수·문자·long 범위 밖이면 사용자 id로 받지 않는다(`JwtConfigTest`) | 단위 | #3, #4 | 정규식 검사가 빠져 `0`·`-1`·`+1`·`01`을 사용자 id로 받음, sub가 없으면 NPE |
| 공백뿐인 서명 키는 32바이트 이상이어도 키를 만들지 않는다(`JwtConfigTest`) | 단위 | #5 | 공백 검사가 빠져 공백 32바이트 키로 서명 |
| R6: 토큰 검증기는 주입한 시계로 만료를 판정한다(`JwtConfigTest`) | 단위 | #9, #11 | 검증기가 시스템 시계를 씀, 검증기가 없음 |
| R6: 토큰 검증기는 exp가 없는 토큰과 sub가 사용자 id가 아닌 토큰을 거부한다(`JwtConfigTest`) | 단위 | #10 | exp 없는 토큰을 받음 |
| R6: 같은 키로 만든 인코더·디코더에서 정상 토큰은 통과하고, 서명이 맞아도 검증 규칙에 걸리면 거부한다(`JwtConfigTest`) | 단위 | #6, #7, #8 | 디코더에 검증기를 붙이지 않음, 인코더·디코더 빈이 없음 |
| 좌석 id에 null이 있으면 선점을 만들지 않는다(`HoldTest`) | 단위 | #12 | null 좌석 id 검사가 빠짐 |
| R1: HELD 좌석을 좌석을 잡은 선점 없이 판정하면 선점할 수 있다고 보지 않고 IllegalArgumentException을 던진다(`SeatAvailabilityTest`) | 단위 | #13 | 선점 없이 HELD 좌석을 판정하는 실수를 알리는 검사가 빠짐 |
| R5: 저장한 응답의 상태 코드와 code가 맞지 않으면 다른 응답을 만들지 않고 IllegalStateException을 던진다(`StoredPaymentResponsesTest`, 새 파일) | 단위 | #14 | 어긋난 저장값으로 처음과 다른 응답을 돌려줌 |
| R5: 멱등 기록의 응답은 한 번만 채운다(`IdempotencyRecordTest`, 새 파일) | 단위 | #15 | 같은 키의 응답을 덮어씀 |

새 테스트는 모두 지금 코드에서 통과하고, 재측정에서 PIT가 기록한 '죽인 테스트'가 위 표의 테스트다(변이마다 `mutations.xml`의 `killingTest`로 확인).
운영 코드 결함은 없었다. 살아남은 변이는 모두 테스트 빈틈이거나 위 분류의 것이었다.

## PIT가 바꾸지 못하는 보장과 그것을 지키는 테스트

PIT는 컴파일된 바이트코드만 바꾼다. 다음은 바이트코드 밖(애노테이션, JPQL·SQL 문자열, DB 제약·마이그레이션)에 있거나, 고른 연산자 묶음(`STRONGER`)이 바꾸지 않는 곳이다.
이 보장은 동시성 테스트, 스키마 테스트, 규칙 코드 되돌림 확인(진행 기록에 남은 것)이 지킨다.

| 보장 | 있는 곳 | PIT가 못 바꾸는 이유 | 지키는 테스트 | 되돌림 확인 |
|---|---|---|---|---|
| R1 같은 좌석은 한 명만: 좌석 행 잠금 | `SeatRepository.lockByPerformanceIdAndIdInOrderById`의 `@Lock(PESSIMISTIC_WRITE)` | 애노테이션 | `HoldConcurrencyTest` R1 3개(같은 좌석 10개, 겹치는 묶음, 반대 순서 묶음 50회) | #41: `@Lock`을 지우자 같은 좌석 10개 중 201이 5개 |
| R1 교착 상태 없음: id 오름차순 잠금 | 같은 쿼리의 `order by s.id asc` | JPQL 문자열 | `HoldConcurrencyTest` '반대 순서 묶음 50회', `PaymentConcurrencyTest` '결제와 다른 사용자의 같은 좌석 선점(반대 순서)' | #41: 요청 순서대로 한 좌석씩 잠그자 1회째에 500(`deadlock detected`). #55: id 내림차순으로 바꾸자 500 |
| R2 같은 사용자 요청을 한 줄로: 사용자 행 잠금 | `UserRepository.lockById`의 `FOR NO KEY UPDATE`와 그 호출 | SQL 문자열. 호출은 반환값이 있어(`Optional`) `STRONGER`의 void 호출 지우기 대상이 아니다 | `HoldConcurrencyTest` R2 '같은 사용자 3석 묶음 두 개 동시', `PaymentConcurrencyTest` R2 '결제가 만료 시각을 넘겨 끝나는 동안 4석 선점' | #41: 지우자 1회째에 `[201, 201]`(6석). #55: 결제 쪽을 지우자 R2·R4 동시성 실패 |
| R4 결제 중 만료돼도 좌석을 뺏기지 않음, 결제·해제 한 줄로: 선점 행·좌석 잠금 | `HoldRepository.lockById`의 `@Lock`, 좌석 잠금 쿼리 | 애노테이션 | `PaymentConcurrencyTest` R4 2개, '같은 선점에 결제와 해제가 동시에', '같은 선점을 다른 키로 동시에 결제' | #55: 선점 행·좌석 잠금을 일반 조회로 바꾸자 각각 실패 |
| R5 같은 키는 하나만: 멱등 기록 유니크 제약과 `ON CONFLICT DO NOTHING` | `V5` `uk_idempotency_records_user_key`, `IdempotencyRecordRepository.claim`의 SQL | 마이그레이션, SQL 문자열 | `PaymentConcurrencyTest` R5 2개(같은 키 5개 동시, 먼저 요청이 500), `IdempotencyRecordSchemaTest` R5 유니크 | #56: (사용자, 키) 유니크 제약을 지우자 `ON CONFLICT`가 맞는 제약을 찾지 못해 R5 API 테스트 11개와 스키마 테스트가 실패. 사용자 행 잠금을 지우고 기록을 처리 끝에 저장하자 같은 키 동시 5개가 `[201, 500, 500, 500, 500]` |
| 한 선점에 예매 하나, 한 좌석에 예매 하나 | `V4` `uk_reservations_hold`, `uk_reservation_seats_seat` | 마이그레이션 | `ReservationSchemaTest` 2개, `PaymentConcurrencyTest` '같은 선점을 다른 키로 동시에 결제하면 예매는 하나' | 스키마 테스트가 제약을 직접 확인 |
| HELD일 때만 holdId, 응답 상태·본문은 함께 | `V3` `ck_seats_hold_id_only_when_held`, `V5` `ck_idempotency_records_response_together` | 마이그레이션 | `SeatSchemaTest`, `IdempotencyRecordSchemaTest` | 스키마 테스트가 제약을 직접 확인. 위 동등 변이 #18~#21의 근거 |
| 선점은 한 트랜잭션: 전부 잡거나 하나도 잡지 않음 | `HoldService`·`PaymentService`의 `@Transactional` | 애노테이션 | `HoldApiTest` R1 '묶음 중 한 좌석이라도 이미 선점됐으면 409이고 나머지 좌석도 선점되지 않는다', `PaymentIdempotencyApiTest` R5 '500은 저장하지 않음(되돌려짐)' | |
| R2 한도 4석, R3 유효 5분 | `HoldLimit.MAX_SEATS_PER_PERFORMANCE = 4`, `Hold.VALIDITY = Duration.ofMinutes(5)` | 4는 컴파일할 때 쓰는 곳에 박히는 상수이고, 5분은 정적 초기화다. `STRONGER`에는 상수 바꾸기 연산자가 없고 PIT는 정적 초기화 변이를 만들지 않는다 | `HoldLimitTest` R2 경계, `HoldTest` R3 '만료 시각은 만든 시각 + 5분', `HoldApiTest` R2·R3 경계 | #41: 한도를 5석으로 바꾸자 R2 4개 실패. #67: CI에서 4→5로 바꾸자 백엔드·프론트엔드 R2 테스트 실패 |
| R6 인증이 필요한 경로 | `SecurityConfig`의 경로 문자열(`requestMatchers`), `@CurrentUserId`의 SpEL | 문자열, 애노테이션 | `AuthenticationTest` R6(토큰 없이 선점·결제 401, 공개 경로, 메서드), `CurrentUserIdTest` | 위 S1~S4, #27 |
| R7 시작한 공연은 목록에서 뺌: 시작 시각과 같으면 뺀다 | `PerformanceRepository.findUpcomingWithVenue`의 `where p.startsAt > :now` | JPQL 문자열 | `StartedPerformanceApiTest` R7 목록 3개(시작 1초 전에는 나옴, 시작 시각과 같으면 빠짐, 모두 시작하면 빈 목록) | #73: `>=`로 바꾸자 1개, 조건을 빼자 2개 실패 |
| R8 같은 아이디·닉네임은 한 명만: 유니크 제약과 `ON CONFLICT DO NOTHING` | `V1` `uk_users_username`, `V7` `uk_users_nickname_lower`(`lower(nickname)`), `UserRepository.insertIfAbsent`의 SQL | 마이그레이션, SQL 문자열 | `SignupConcurrencyTest` R8 8개(10건 동시 5회 반복 4개, 모두 다른 계정, 커밋하지 않은 같은 행 기다리기 3개), `UserSchemaTest`, `SignupApiTest` R8 | 미리 조회한 뒤 그냥 넣기: 동시성 6개 실패(500). 인덱스와 조회를 대소문자 구분으로: 8개 실패(#83) |
| R8 같은 닉네임은 대소문자 무시: 조회 | `UserRepository.existsByNicknameIgnoringCase`의 `lower(u.nickname) = lower(:nickname)` | JPQL 문자열 | `SignupApiTest` R8 대소문자 3개, `SignupConcurrencyTest` 대소문자 2개 | 위와 함께 확인 |
| 회원가입 입력 규칙의 경계(4·20자, 8·64자, 2·10자, 허용 문자) | `NewAccount`의 정규식 | 문자열 | `NewAccountTest`(79개), `SignupApiTest`의 경계값·400 테스트 | 규칙 밖 명세 동작(뼈대로 25개 실패를 먼저 봄) |
| R8 같은 닉네임은 NFC로 판정 | `NewAccount.parse`의 `Normalizer.normalize` 호출 | 반환값이 있는 호출이라 `STRONGER`의 void 호출 지우기 대상이 아니다 | `NewAccountTest` NFC 2개, `SignupApiTest`·`SignupConcurrencyTest`의 NFC 테스트 | NFC 바꾸기 빼기: 4개 실패(#83) |
| R9 같은 예매의 취소는 환불 한 번: 예매 행 잠금 | `ReservationRepository.lockById`의 `@Lock(PESSIMISTIC_WRITE)` | 애노테이션 | `ReservationCancelConcurrencyTest` R9 '같은 예매 취소 10개 동시(5회)', '앞 취소의 환불 거절 뒤 나중 취소' | #104: 잠그지 않는 조회로 바꾸자 동시 취소 10건 중 9건이 500 |
| R9 취소 중에는 그 좌석을 선점하지 못함: 좌석 잠금 | 취소가 부르는 `SeatRepository.lockByPerformanceIdAndIdInOrderById` | 애노테이션. 호출은 반환값이 있어 `STRONGER`의 void 호출 지우기 대상이 아니다 | `ReservationCancelConcurrencyTest` R9 '취소 중 선점'(환불 승인·거절) | #104: `findAllById`로 바꾸자 두 경우 모두 실패(선점이 기다리지 않음) |
| R9 취소한 예매는 내 예매에서 뺌 | `ReservationRepository.findWithSeatIdsByUserIdLatestFirst`의 `r.status = CONFIRMED` | JPQL 문자열 | `ReservationApiTest` '취소한 예매는 내 예매에서 빠지고' | #104: 조건을 빼자 2건 대신 3건 |
| R9 좌석 하나는 취소하지 않은 예매 하나에만, 취소한 좌석은 다시 판매 | `V10` `reservation_seats.reservation_status`의 `ON UPDATE CASCADE` 복합 외래 키와 `uk_reservation_seats_seat_confirmed`(부분 유니크) | 마이그레이션 | `ReservationSchemaTest` '좌석 하나는 취소하지 않은 예매 하나에만', `ReservationCancelApiTest` R9 '취소로 풀린 좌석은 곧바로' | #104: 부분 인덱스를 전체 유니크로 바꾸자 풀린 좌석의 결제가 201 대신 500 |
| R9 마감은 시작 20분 전 | `Cancellation.DEADLINE_BEFORE_START = Duration.ofMinutes(20)` | 정적 초기화(위 R3의 5분과 같다) | `CancellationTest` R9 경계 2개, `ReservationCancelApiTest` 마감 경계 | 마감 비교를 '이후'로 바꾸자 경계 테스트 실패(#104) |
| 요청 검증(400) | `CreateHoldRequest`·`PayRequest`의 `@Positive`, `@NotEmpty`, `@UniqueElements` | 애노테이션 | `HoldApiTest`·`PaymentApiTest`의 400 테스트 | 규칙 밖 명세 동작 |

## R7 대상 추가(#73, 2026-11-28)

지난 공연 규칙 R7을 만들며 측정 대상에 `performance.domain.Performance`(시작 판정 `hasStartedAt`)와
`performance.application.PerformanceQueryService`(목록에서 빼기, 공연 상세 거절)를 더했다([결정 0236](decisions/0236-pit-targets-r7.md)). 연산자·스레드·기준(93%)은 그대로다.
선점·결제의 R7 판정은 이미 대상인 `HoldService`·`PaymentService`에 들어갔다.

| | 재측정(#69) | R7 대상 추가(#73) |
|---|---|---|
| 대상 클래스 | 15 | 17 |
| 변이 | 209 | 228 |
| 죽음 | 195 | 214 |
| 살아남음 | 12 | 12 |
| 덮이지 않음 | 2 | 2 |
| 점수 | 93%(93.3) | 93%(93.9) |
| 테스트 강도 | 94%(94.2) | 95% |
| 줄 커버리지(대상 클래스) | 96%(280/292) | 96%(315/327) |
| PIT가 돌린 테스트 수 | 1,041 | 990(변이당 4.3) |
| 실행 시간(`verify.sh mutation`의 `./gradlew pitest`) | 3분 22초 | 4분 3초(같은 때 이미지 확인 스크립트를 함께 돌림) |

- 새 변이 19개(`Performance` 8, `PerformanceQueryService` 6, `HoldService` +2, `PaymentService` +3)는 모두 죽었다. 살아남거나 덮이지 않은 14개는 위 #16~#29와 같다.
- R7 판정의 경계(`!now.isBefore(startsAt)`)를 바꾸는 변이는 단위 테스트(`PerformanceTest`)와 통합 테스트(`StartedPerformanceApiTest`)가 함께 죽였다.
- 공연 목록의 경계는 JPQL 문자열(`where p.startsAt > :now`)이라 PIT가 바꾸지 못한다. 손으로 `>=`로 바꾸거나 조건을 빼 보았고 `StartedPerformanceApiTest`의 목록 경계 테스트가 실패했다(아래 표에 더함).

## R8 대상 추가(#83, 2026-11-29)

회원가입 동시성 규칙 R8을 만들며 측정 대상에 `auth.application.SignupService`(409 `USERNAME_TAKEN`·`NICKNAME_TAKEN`과 그 순서)와
`auth.domain.NewAccount`(같은 닉네임 판정의 NFC, 가입 입력 규칙)를 더했다([결정 0274](decisions/0274-pit-targets-r8.md)). 연산자·스레드·기준(93%)은 그대로다.

| | R7 대상 추가(#73) | R8 대상 추가(#83) |
|---|---|---|
| 대상 클래스 | 17 | 19 |
| 변이 | 228 | 258 |
| 죽음 | 214 | 242 |
| 살아남음 | 12 | 13 |
| 덮이지 않음 | 2 | 3 |
| 점수 | 93%(93.9) | 94%(93.8) |
| 테스트 강도 | 95% | 95%(242/255) |
| 줄 커버리지(대상 클래스) | 96%(315/327) | 96%(353/366) |
| PIT가 돌린 테스트 수 | 990(변이당 4.3) | 1,490(변이당 5.8) |
| 실행 시간(`verify.sh mutation`의 `./gradlew pitest`) | 4분 3초 | 4분 39초 |

- 새 변이 30개(`NewAccount` 18, `SignupService` 11, `Performance` +1(`getPosterUrl`))중 28개가 죽었다. 기존에 살아남거나 덮이지 않은 14개는 위 #16~#29와 같다.
- 새로 남은 2개(결정 0274에서 분류):

| # | 클래스·메서드 | 변이 | 분류 | 까닭 |
|---|---|---|---|---|
| 30 | `SignupService.conflictOf` | 닉네임이 있는지 보는 조건을 늘 참으로(살아남음) | 동등 변이 | 넣지 못했는데 아이디가 없으면 닉네임이 겹친 것이다(유니크 제약이 둘뿐이고 id는 DB가 만든다). 조건이 거짓인 상태는 겹친 행이 그 사이에 지워질 때뿐인데 계정을 지우는 기능이 없다 |
| 31 | `SignupService.signup`의 람다 | 넣은 계정을 다시 찾지 못할 때의 예외를 null로(덮이지 않음) | 죽은 코드 | 같은 요청이 방금 커밋한 행이라 늘 찾는다 |

- `NewAccount`의 변이 18개(null 검사, 정규식 `matches()`와 비밀번호·아이디 비교의 조건, 반환값)는 모두 죽었다. 정규식 자체(4·20자 등의 경계, 허용 문자)는 문자열이라
  PIT가 바꾸지 못하고, NFC 호출은 반환값이 있어 `STRONGER`가 지우지 않는다. 둘 다 `NewAccountTest`가 지킨다. NFC 호출은 손으로 빼 보았고 4개가 실패했다(아래 표에 더함).
- R8의 동시성 보장(유니크 제약, `ON CONFLICT DO NOTHING`, 대소문자를 무시하는 인덱스와 조회)은 SQL·마이그레이션이라 PIT가 바꾸지 못한다. 손으로 되돌려 확인했다(아래 표, `docs/history/0083-signup-nickname-poster.md` '되돌림 확인').

## 작품별 공연 목록(#96, 2026-11-29)

측정 대상 클래스는 바꾸지 않았다(19개). 대상인 `Performance`(제목·포스터를 작품에서 가져오는 게터)와 `PerformanceQueryService`(작품별로 묶고 첫 회차·작품 id로 정렬)를 고쳐 다시 쟀다.

| | R8 대상 추가(#83) | 작품별 공연 목록(#96) |
|---|---|---|
| 대상 클래스 | 19 | 19 |
| 변이 | 258 | 264 |
| 죽음 | 242 | 248 |
| 살아남음 | 13 | 13 |
| 덮이지 않음 | 3 | 3 |
| 점수 | 94%(93.8) | 94%(93.9) |
| 테스트 강도 | 95%(242/255) | 95%(248/261) |
| 줄 커버리지(대상 클래스) | 96%(353/366) | 97%(363/376) |
| PIT가 돌린 테스트 수 | 1,490(변이당 5.8) | 1,517(변이당 5.75) |
| 실행 시간(`verify.sh mutation`의 `./gradlew pitest`) | 4분 39초 | 4분 44초 |

- 새 변이 6개(`PerformanceQueryService`의 작품별 묶기·정렬, `Performance`의 작품 게터)는 모두 죽었다. `Performance` 10개, `PerformanceQueryService` 11개가 모두 죽었다.
- 살아남거나 덮이지 않은 16개는 위 #16~#31과 같은 클래스·분류다. 새로 남은 변이는 없다.
- 작품별 목록의 R7 경계(`startsAt > :now`)는 공연 목록과 같은 JPQL 문자열이라 PIT가 바꾸지 못한다. 손으로 `>=`로 바꿔 보니 R7 테스트 4개가, 현재 시각 대신 1970년을 넘기게 바꾸니 3개가 실패했다(`docs/history/0096-works-backend.md`).

## R9 대상 추가(#104, 2026-11-29)

예매 취소 규칙 R9를 만들며 측정 대상에 `reservation.domain.Cancellation`(취소 마감 판정)과 `reservation.application.ReservationCancelService`
(취소의 오류 코드와 순서, 잠금, 상태 전이)를 더했다([결정 0374](decisions/0374-pit-targets-r9.md)). 연산자·스레드·기준(93%)은 그대로다.
이미 대상인 `Reservation`(취소 전이, R2 예매 몫에서 취소한 예매 빼기), `Seat`(판매 취소), `HoldService`(그 예매 몫), `PaymentService`(예매번호)도 바뀌었다.

| | 작품별 공연 목록(#96) | R9 대상 추가(#104) |
|---|---|---|
| 대상 클래스 | 19 | 21 |
| 변이 | 264 | 297 |
| 죽음 | 248 | 278(+시간 초과 2, 감지 280) |
| 살아남음 | 13 | 13 |
| 덮이지 않음 | 3 | 4 |
| 점수 | 94%(93.9) | 94%(94.3) |
| 테스트 강도 | 95%(248/261) | 96%(280/293) |
| 줄 커버리지(대상 클래스) | 97%(363/376) | 97%(422/435) |
| PIT가 돌린 테스트 수 | 1,517(변이당 5.75) | 1,683(변이당 5.67) |
| 실행 시간(`./gradlew pitest`) | 4분 44초 | 6분 0초(`--rerun`, 커버리지 47초) |

- 새 대상 두 클래스의 변이 18개(`Cancellation` 6, `ReservationCancelService` 12) 중 17개가 죽었다. 기존 대상 클래스에서 늘어난 변이 15개도 모두 감지됐다.
- 시간 초과 2개는 `PaymentService.process`의 시작 판정·만료 판정을 늘 참으로 바꾼 변이다(#96에서는 죽음). 결제가 늘 409가 되므로 모의 결제를 기다리는 동시성 테스트가
  대기 시간까지 기다린 것으로 보인다. PIT는 감지로 센다.
- 새로 남은 1개(결정 0374에서 분류):

| # | 클래스·메서드 | 변이 | 분류 | 까닭 |
|---|---|---|---|---|
| 32 | `ReservationCancelService.cancel`의 람다 | 예매의 승인된 결제를 찾지 못할 때의 예외를 null로(덮이지 않음) | 죽은 코드 | 결제가 승인될 때 예매와 승인된 결제를 한 트랜잭션에서 함께 만들고, 결제 행을 지우는 기능이 없다 |

- R9의 동시성·DB 보장(예매 행·좌석 잠금, 내 예매의 상태 거르기, 좌석 제약, 마감 20분)은 애노테이션·JPQL·마이그레이션·정적 초기화라 PIT가 바꾸지 못한다.
  손으로 되돌려 확인했다(위 'PIT가 바꾸지 못하는 보장' 표, 결정 [0373](decisions/0373-r9-cancel-impl.md)).
- 첫 측정은 도는 동안 같은 체크아웃에서 되돌림 확인 하나를 함께 돌려 `build/classes`가 바뀌어 버렸다. 그 결과는 쓰지 않고 `--rerun`으로 다시 쟀다(위 표의 값).

## R10 대상 추가(#112, 2026-11-30)

예매 선물 규칙 R10을 만들며 측정 대상에 `reservation.application.ReservationGiftService`(선물의 오류 코드와 순서, 잠금, 상태 전이)를 더하고,
대상 클래스에서 옮겨 온 `hold.application.OwnedSeats`(보유 좌석 수 읽기, `HoldService`에서)와 `auth.domain.Nickname`(닉네임 규칙, `NewAccount`에서)을 더했다
([결정 0413](decisions/0413-pit-targets-r10.md)). 연산자·스레드·기준(93%)은 그대로다. 이미 대상인 `Reservation`(선물 전이), `ReservationCancelService`(환불을 결제의 사용자로)도 바뀌었다.

| | R9 대상 추가(#104) | R10 대상 추가(#112) |
|---|---|---|
| 대상 클래스 | 21 | 24 |
| 변이 | 297 | 344 |
| 죽음 | 278(+시간 초과 2, 감지 280) | 327 |
| 살아남음 | 13 | 13 |
| 덮이지 않음 | 4 | 4 |
| 점수 | 94%(94.3) | 95%(95.1) |
| 테스트 강도 | 96%(280/293) | 96%(327/340) |
| 줄 커버리지(대상 클래스) | 97%(422/435) | 97%(475/490) |
| PIT가 돌린 테스트 수 | 1,683(변이당 5.67) | 2,243(변이당 6.52) |
| 실행 시간(`./gradlew pitest`) | 6분 0초(`--rerun`, 커버리지 47초) | 8분 6초(PIT 486초) |

- 새 대상 세 클래스의 변이 38개(`ReservationGiftService` 33, `Nickname` 4, `OwnedSeats` 1)가 모두 죽었다. #104의 시간 초과 2개는 이번에는 죽음이었다.
- 첫 측정(94.2%, 326/346)에서 새로 남은 변이가 셋 있었고, 고친 뒤 다시 쟀다(위 표의 값).
  - `ReservationGiftService.gift`의 람다(받는 사람이 나인지 보는 조건) 2개: '받는 사람이 나면 사용자 행을 잠그지 않는다'(spec 2.4)를 늘 잠그게 바꿔도 결과(400 `GIFT_TO_SELF`)는 같아 살아남았다.
    잠금은 기다림으로만 드러나므로, 내 결제가 모의 결제에서 멈춰 내 사용자 행을 쥔 동안 나에게 선물하면 기다리지 않는지 보는 래치 테스트를 더해 죽였다.
  - `NewAccount.parse`의 `nickname == null` 검사: 닉네임 규칙을 `Nickname`으로 옮기면서 `Nickname.parse`가 null을 빈 값으로 처리해 중복 검사가 됐다(동등 변이). 중복 검사를 지웠다.
- 남은 17개(#16~#32)는 위 표와 같은 클래스·분류다. 새로 남은 변이는 없다.
- R10의 동시성·DB 보장(받는 사람 사용자 행·예매 행 잠금, 같은 닉네임 판정의 JPQL, 스키마 제약)은 애노테이션·JPQL·마이그레이션이라 PIT가 바꾸지 못한다.
  손으로 되돌려 확인했다(결정 [0411](decisions/0411-r10-gift-impl.md)).

## R11 대상 추가(#120, 2026-11-30)

좌석 실시간 반영 규칙 R11을 만들며 측정 대상에 `seatevent.domain.SeatEventTiming`(1초·새 연결 15초 경계), `seatevent.application.SeatEventHub`
(공연별 모아 보내기·마지막으로 알린 상태와 비교·새 연결·만료·시작·주석 줄·한도 503, 안쪽 클래스 포함), `seatevent.application.SeatEventService`(연결 전 404·409)를 더했다
([결정 0453](decisions/0453-pit-targets-r11.md)). 연산자·스레드·기준(93%)은 그대로다. 이미 대상인 `HoldService`·`PaymentService`·`ReservationCancelService`가 좌석을 바꾼 뒤 NOTIFY를 부른다.

| | R10 대상 추가(#112) | R11 첫 측정 | R11 대상 추가(#120, 보강 후) |
|---|---|---|---|
| 대상 클래스 | 24 | 27 | 27 |
| 변이 | 344 | 472 | 460 |
| 감지(시간 초과·실행 오류 포함) | 327 | 436 | 443(시간 초과 4, 실행 오류 1) |
| 살아남음 | 13 | 30 | 13 |
| 덮이지 않음 | 4 | 6 | 4 |
| 점수 | 95%(95.1) | 92%(92.4, 기준 미달) | 96%(96.1) |
| 테스트 강도 | 96%(327/340) | 94% | 97% |
| 줄 커버리지(대상 클래스) | 97%(475/490) | 97%(664/684) | 97%(648/665) |
| PIT가 돌린 테스트 수 | 2,243(변이당 6.52) | 3,115(변이당 6.6) | 2,632(변이당 5.72) |
| 실행 시간(PIT) | 486초 | 776초(커버리지 78초) | 738초(커버리지 78초) |

- 첫 측정에서 새 대상의 변이 19개(살아남음 17, 덮이지 않음 2)가 남아 기준에 못 미쳤다. 하나씩 분류해 고쳤다(결정 0453 '적용과 남은 점').
  - 테스트 빈틈 11개: 연결하자마자 `: connected` 쓰기 실패, 처음 연결하는 공연의 한도, 시작 시각이 지났지만 started를 보내기 전에 받은 변경과 다시 맞추기, started를 기다리는 동안의 만료,
    끊긴 공연의 만료가 DB를 읽지 않음, 읽기 실패 뒤 1초 안의 변경, 그 공연에 없는 좌석(읽은 좌석이 없음), 다음 할 일 시각의 순서, 연결 종료 콜백(서비스가 돌려준 일). 테스트를 더해 죽였다.
  - 죽은 코드 3개: 시작 알림 뒤 연결 목록 비우기, 시작 대기 중 모은 좌석 비우기, 쓰지 않는 접근자. 지웠다.
  - 동등 변이 5개: 허브가 요청 스레드와 같은 409를 다시 보던 검사(어느 쪽이 거절해도 결과가 같음), 다시 읽을 시각과 1초 규칙을 한 값(`flushAt`)에 섞어 비교하던 조건,
    'HELD이고 만료 시각이 있으면'의 두 조건(읽는 쪽이 HELD일 때만 만료 시각을 준다). 코드를 다듬어 같은 일을 하는 다른 길을 없앴다.
- 다시 잰 결과 새 대상의 변이 112개(`SeatEventHub` 85, 안쪽 `Feed` 13, `SeatEventTiming` 10, `SeatEventService` 4)가 모두 죽었다.
  - 시간 초과 4개: 세 서비스의 NOTIFY 호출을 지운 변이. 통합 테스트가 오지 않는 알림을 기다리다 PIT의 시간 제한에 걸렸다(감지로 센다).
  - 실행 오류 1개: 만료 예약 조건(`만료 시각이 있으면`)을 늘 참으로 바꿔 만료 시각 없는 좌석에서 예외가 난 변이(감지로 센다).
- 남은 17개(#16~#32)는 R10 때와 같은 클래스·분류다. 새로 남은 변이는 없다.
- R11의 보장 중 NOTIFY가 트랜잭션 안에 있는지(`@Transactional(MANDATORY)`, JdbcTemplate이 같은 연결), LISTEN 다시 붙기, 시간 제한 없음(`SseEmitter(0)`), async dispatch 보안은
  애노테이션·스레드·설정이라 PIT가 바꾸지 않거나 대상 밖이다. 손으로 되돌려 확인했다(진행 기록 #120의 되돌림 확인 표).

## 7단계 재측정(#130, 2026-12-01)

로드맵 7단계에서 main 최신 커밋 `0cde540`(#127 병합 뒤)을 아래 '다시 잴 때(7단계)' 절차대로 다시 쟀다([결정 0500](decisions/0500-final-remeasure.md)).
측정 대상(27개 클래스, 결정 0453)·연산자(`STRONGER`)·스레드(4)·기준(93%)은 그대로다. #120 뒤 대상 클래스 가운데 바뀐 것은 #126의 `PerformanceQueryService` 하나다(결정 0481).

| | 이 Mac | CI 표준 러너 |
|---|---|---|
| 명령 | `./scripts/verify.sh mutation` | 수동 실행 워크플로 `Mutation`(`gh workflow run mutation.yml --ref main`), [실행 46594138414](https://github.com/Rasit-NP/curtain-call/actions/runs/46594138414) |
| 환경 | macOS, Apple Silicon 10코어, Docker Desktop, JDK 21(Gradle 툴체인) | ubuntu-24.04, 4코어 |
| 변이 | 465 | 465 |
| 감지(시간 초과 포함) | 448(죽음 444, 시간 초과 4) | 448(죽음 444, 시간 초과 4) |
| 살아남음 / 덮이지 않음 | 13 / 4 | 13 / 4 |
| 점수 | 96%(96.3) | 96%(96.3) |
| 테스트 강도 | 97%(448/461) | 97%(448/461) |
| 줄 커버리지(대상 클래스) | 98%(664/681) | 98%(664/681) |
| PIT가 돌린 테스트 수 | 2,757(변이당 5.93) | 2,760(변이당 5.94) |
| 실행 시간 | PIT 913초(커버리지 81초, 변이 분석 13분 51초), `verify.sh mutation` 15분 17초 | PIT 1,167초(커버리지 104초, 변이 분석 17분 42초), 단계 `verify.sh mutation` 19분 50초 |

두 곳의 판정이 클래스별 변이 수, 살아남음·덮이지 않음 17개, 시간 초과 4개까지 같다. CI는 4코어라 PIT가 254초 더 걸렸다.

### #120 측정과 비교

| | R11 대상 추가(#120) | 남은 좌석 수(#126) | 7단계 재측정(#130, 이 Mac) |
|---|---|---|---|
| 대상 클래스 | 27 | 27 | 27 |
| 변이 | 460 | 465 | 465 |
| 감지 | 443(시간 초과 4, 실행 오류 1) | 448 | 448(시간 초과 4) |
| 살아남음 / 덮이지 않음 | 13 / 4 | 13 / 4 | 13 / 4 |
| 점수 | 96%(96.1) | 96%(96.3) | 96%(96.3) |
| 테스트 강도 | 97% | 97% | 97%(448/461) |
| 줄 커버리지(대상 클래스) | 97%(648/665) | - | 98%(664/681) |
| PIT가 돌린 테스트 수 | 2,632(변이당 5.72) | - | 2,757(변이당 5.93) |
| 실행 시간(PIT) | 738초(커버리지 78초) | - | 913초(커버리지 81초) |

- 늘어난 변이 5개는 모두 `PerformanceQueryService`다(11 → 16, #126의 남은 좌석 세기). 모두 죽었다. 다른 26개 클래스는 #120 뒤 코드가 바뀌지 않았고 변이 수도 같다.
- 남은 17개는 #16~#32와 하나하나 같다(같은 메서드·연산자. 운영 코드에 줄이 더해져 줄 번호만 옮겨졌다: `PaymentService.pay` 람다 101 → 108, `Seat.getPerformance` 102 → 116,
  `SecurityConfig` 51·60·65 → 52·61·66). 새로 살아남거나 덮이지 않은 변이가 없어 다섯 갈래로 새로 나눌 것도, 더할 테스트도 없었다.
- 시간 초과 4개는 #120과 같은 변이다: `HoldService.create`·`HoldService.release`·`PaymentService.process`·`ReservationCancelService.cancel`의 NOTIFY 호출(`SeatChangeNotifier.seatsChanged`)을 지운 것.
  좌석 알림 통합 테스트가 오지 않는 알림을 기다리다 PIT의 시간 제한에 걸렸다(감지로 센다).
- #120의 실행 오류 1개(만료 예약 조건을 늘 참으로)는 이번에는 죽음으로 잡혔다(실행 오류 0). 어느 쪽이든 감지로 세므로 감지 수는 같다.
- 실행 시간이 #120보다 175초 길다. 변이당 돌린 테스트가 늘었고(5.72 → 5.93), 같은 Mac에서 다른 Issue 세션이 함께 돌 수 있어 시간은 흔들린다. 판정에는 영향이 없다.

### 클래스별(7단계 재측정, 이 Mac)

'#120'은 #120 측정 때의 변이 수다. #120 뒤 바뀐 대상 클래스는 `PerformanceQueryService`뿐이라, 그 밖의 클래스는 그때와 변이·판정이 같다(#126 진행 기록의 측정도 같은 17개).

| 클래스 | 변이(#120 → 지금) | 살아남음 | 덮이지 않음 | 점수 | 남은 변이 |
|---|---|---|---|---|---|
| `auth.api.CurrentUserIds` | 5 | 1 | 0 | 80% | #16 |
| `auth.application.SignupService` | 11 | 1 | 1 | 82% | #30, #31 |
| `auth.domain.NewAccount` | 16 | 0 | 0 | 100% | |
| `auth.domain.Nickname` | 4 | 0 | 0 | 100% | |
| `auth.infra.AuthRequiredEntryPoint` | 3 | 0 | 0 | 100% | |
| `auth.infra.JwtConfig` | 21 | 0 | 0 | 100% | |
| `auth.infra.SecurityConfig` | 4 | 4 | 0 | 0% | #26~#29(PIT 측정 한계) |
| `hold.application.HoldService` | 27 | 0 | 0 | 100% | (시간 초과 2) |
| `hold.application.OwnedSeats` | 1 | 0 | 0 | 100% | |
| `hold.domain.Hold` | 33 | 0 | 0 | 100% | |
| `hold.domain.HoldLimit` | 11 | 0 | 0 | 100% | |
| `hold.domain.HoldRepository` | 3 | 1 | 0 | 67% | #17 |
| `hold.domain.SeatAvailability` | 17 | 0 | 0 | 100% | |
| `payment.api.IdempotencyKeyHeader` | 21 | 2 | 0 | 90% | #24, #25 |
| `payment.api.StoredPaymentResponses` | 7 | 0 | 0 | 100% | |
| `payment.application.PaymentService` | 29 | 0 | 1 | 97% | #22(시간 초과 1) |
| `payment.domain.IdempotencyRecord` | 10 | 2 | 0 | 80% | #18, #19 |
| `performance.application.PerformanceQueryService` | 11 → 16 | 0 | 0 | 100% | |
| `performance.domain.Performance` | 10 | 0 | 0 | 100% | |
| `performance.domain.Seat` | 18 | 2 | 1 | 83% | #20, #21, #23 |
| `reservation.application.ReservationCancelService` | 13 | 0 | 1 | 92% | #32(시간 초과 1) |
| `reservation.application.ReservationGiftService` | 33 | 0 | 0 | 100% | |
| `reservation.domain.Cancellation` | 6 | 0 | 0 | 100% | |
| `reservation.domain.Reservation` | 34 | 0 | 0 | 100% | |
| `seatevent.application.SeatEventHub`(안쪽 클래스 포함) | 98 | 0 | 0 | 100% | |
| `seatevent.application.SeatEventService` | 4 | 0 | 0 | 100% | |
| `seatevent.domain.SeatEventTiming` | 10 | 0 | 0 | 100% | |
| 합계 | 460 → 465 | 13 | 4 | 96.3% | 17개(#16~#32) |

남은 17개의 갈래(결정 0204): 동등 변이 7개(#16~#21, #30), 죽은 코드 4개(#22, #23, #31, #32), 검증할 가치가 낮음 2개(#24, #25), PIT 측정 한계 4개(#26~#29).

### 스프링 시작 코드의 손 변이(S1~S4, J1~J6)

위 'PIT 측정 한계'의 10개를 같은 자리에 하나씩 손으로 넣고, 인증 통합 테스트(`AuthenticationTest`, `E2eProfileAuthTest`, `TestDataReset*`, `LoginApiTest`)와
`JwtConfigTest`(단위)를 돌린 뒤 되돌렸다. 10개 모두 통합 테스트가 실패했다. J1~J6은 #69에서 더한 단위 테스트도 실패했다. 끝난 뒤 운영 코드에 남은 변경은 없다.

| | 손으로 넣은 변이 | 실패한 통합 테스트 | 실패한 `JwtConfigTest` | 실패한 테스트(일부) |
|---|---|---|---|---|
| S1 | e2e 분기를 늘 참 | 1 | 0 | `AuthenticationTest` 'e2e가 아닌 프로필에서 POST /api/test-support/reset은 토큰 없이 401' |
| S2 | e2e 분기를 늘 거짓 | 11 | 0 | `TestDataResetApiTest` '초기화를 두 번 연달아 불러도 같은 상태다' 등 |
| S3 | `securityFilterChain`이 null | 57 | 0 | `AuthenticationTest` R6 로그인 흐름, 서명 변조 등 |
| S4 | `passwordEncoder`가 null | 60 | 0 | `AuthenticationTest` R6 로그인 흐름 등 |
| J1 | `setJwtValidator` 호출 삭제 | 9 | 1 | `AuthenticationTest` R6 'exp 없음', 'sub 없음' 등 |
| J2 | `jwtDecoder`가 null | 60 | 1 | `AuthenticationTest` R6 여러 개 |
| J3 | `jwtEncoder`가 null | 60 | 1 | `AuthenticationTest` R6 여러 개 |
| J4 | `setClock` 호출 삭제 | 3 | 2 | `AuthenticationTest` R6 'exp 1초 전과 exp와 같은 시각의 토큰은 허용하고, exp 1초 뒤 토큰은 401' 등 |
| J5 | `setAllowEmptyExpiryClaim` 호출 삭제 | 1 | 1 | `AuthenticationTest` 'exp 없음' |
| J6 | `validator`가 null | 60 | 3 | `AuthenticationTest` R6 여러 개 |

컨텍스트를 만들지 못하는 변이(S3, S4, J2, J3, J6)는 그 컨텍스트를 쓰는 테스트가 모두 실패해 수가 크다.

## 토스 결제(#147, 2026-12-02)

결제를 토스페이먼츠 테스트 모드(결제 준비 → 결제창 → 결제 승인)로 바꾸며 측정 대상을 고쳤다([결정 0583](decisions/0583-pit-targets-toss.md)).
없어진 `payment.domain.IdempotencyRecord`·`payment.api.IdempotencyKeyHeader`를 빼고, 결제(주문) 행 `payment.domain.Payment`와 토스 응답을 나누는 `payment.infra.TossPaymentsClient`를 더해 27개다.
`PaymentService`(준비·승인)와 `ReservationCancelService`(토스 결제 취소)는 그대로 대상이다. 연산자·스레드·기준(93%)은 그대로다. 이 Mac에서 `./scripts/verify.sh mutation`으로 쟀다.

| | 7단계 재측정(#130) | 토스 첫 측정 | 토스(보강 후) |
|---|---|---|---|
| 대상 클래스 | 27 | 27 | 27 |
| 변이 | 465 | 579 | 573 |
| 감지(시간 초과 포함) | 448 | 549(시간 초과 4) | 560(시간 초과 4) |
| 살아남음 | 13 | 26 | 10 |
| 덮이지 않음 | 4 | 4 | 3 |
| 점수 | 96%(96.3) | 95%(94.8) | 98%(97.7) |
| 테스트 강도 | 97% | 95% | 98% |
| 줄 커버리지(대상 클래스) | 97% | 97%(825/847) | 98%(831/845) |
| PIT가 돌린 테스트 수 | - | 3,839(변이당 6.63) | 3,381(변이당 5.9) |
| 실행 시간(PIT 전체) | - | - | 14분(분석 12분 31초) |

- 첫 측정은 기준을 넘었지만, 이 Issue가 바꾼 클래스에 새로 남은 변이가 18개였다. 하나씩 분류해 고쳤다(결정 0204의 갈래).
  - 테스트 빈틈 12개(`TossPaymentsClient`): '이미 처리된 결제'의 조회 결과가 다른 결제 키, 결제 키·금액이 없는 DONE 조회, 없음(404) 밖의 4xx 조회, 3xx 응답(리다이렉트는 따르지 않는다),
    오류 코드 없는 JSON 4xx, 본문이 JSON `null`, 기다리던 스레드의 중단(중단 표시를 되살린다), `toString`. 단위 테스트를 더해 죽였다(`TossPaymentsClientTest`).
  - 겹친 검사 6개: 함께 저장하는 두 값의 null을 둘 다 보던 검사(`Payment.storedResponse`·`isSameConfirm`), READY 결제의 주문 번호 null 검사(`PaymentService`, DB 제약이 막는다),
    취소 결과를 `== REFUND_DECLINED`로만 보던 컨트롤러(취소 결과를 null로 바꿔도 204가 됐다). 한 값만 보거나 `requireNonNull`·모든 경우를 다루는 `switch`로 바꿨다.
- 보강 뒤 새로 남은 변이는 1개다: `TossPaymentsClient`의 '2xx인지'에서 `status >= 200`을 늘 참으로 바꾼 변이. JDK HttpClient는 1xx를 최종 응답으로 주지 않으므로 동등 변이다.
- 그 밖에 남은 12개는 7단계와 같은 자리다(#16, #17, #20, #21, #23, #26~#32). `ReservationCancelService`의 덮이지 않음 1개는 #32(결제 없는 예매의 예외, 죽은 코드)다.
  #18·#19(`IdempotencyRecord`), #22(`PaymentService`의 예전 코드), #24·#25(`IdempotencyKeyHeader`)는 코드가 없어져 빠졌다.
- 시간 초과 4개는 `PaymentService`·`ReservationCancelService`의 좌석 알림(NOTIFY) 호출을 지운 변이 등으로, 통합 테스트가 오지 않는 알림을 기다린다(#120과 같다).

## 대기열(#155, 2026-12-03)

대기열(R12·R13)을 더하며 `queue.application.QueueService`·`queue.infra.RedisQueueStore`·`queue.domain.QueueScope`를 측정 대상에 더해 30개다([결정 0623](decisions/0623-pit-targets-queue.md)).
선점의 입장 확인 위치와 결제 뒤 반납은 이미 대상인 `HoldService`·`PaymentService`에 든다. 연산자·스레드·기준(93%)은 그대로다. 이 Mac에서 `./scripts/verify.sh mutation`으로 쟀다(첫 측정은 커밋 `72d1e12`, 보강 후 전체 재측정은 `e87db5f`).

| | 토스(보강 후, #147) | 대기열 첫 측정(#155) | 대기열(보강 후, #155) |
|---|---|---|---|
| 대상 클래스 | 27 | 30 | 30 |
| 변이 | 573 | 620 | 618 |
| 감지(시간 초과 포함) | 560(시간 초과 4) | 604(시간 초과 9) | 604(시간 초과 4) |
| 살아남음 | 10 | 11 | 11 |
| 덮이지 않음 | 3 | 5 | 3 |
| 점수 | 98%(97.7) | 97%(97.4) | 98%(97.7) |
| 테스트 강도 | 98% | 98% | 98% |
| 줄 커버리지(대상 클래스) | 98%(831/845) | 98%(934/956) | 98%(937/955) |
| PIT가 돌린 테스트 수 | 3,381(변이당 5.9) | 3,874(변이당 6.25) | 4,376(변이당 7.08) |
| 실행 시간(PIT 전체) | 14분(분석 12분 31초) | 37분 19초(분석 34분 44초) | 21분 14초(분석 18분 44초) |

- 새 대상의 변이 41개 중 `QueueService` 18개, `QueueScope` 4개(시간 초과 1)는 모두 감지했다. 선점(`HoldService`) 30개·결제(`PaymentService`) 47개도 모두 감지했다.
- 새로 남은 변이는 `RedisQueueStore`의 4개다. 하나씩 분류해 고쳤다(결정 0204의 갈래).
  - 테스트 빈틈 3개: 스크립트 결과의 개수 검사(늘 맞는 개수만 와서 검사를 지워도 통과), 줄 서기 뒤 자리가 없을 때와 모르는 상태의 예외(있을 수 없는 상태라 덮이지 않음).
    스크립트를 흉내 낸 단위 테스트 `RedisQueueStoreTest`(결과 바꾸기, 맞지 않는 결과 6가지, Redis 오류 3가지)를 더했다.
  - 겹친 검사 1개: 대기열 키를 지울 때 빈 목록을 거르는 검사(`RedisTemplate.delete`가 빈 목록을 그대로 받는다). 지웠다.
  - 그 클래스만 대상으로 다시 재어(대기열·초기화 테스트) 변이 18개를 모두 죽이는 것을 확인했고, 전체를 다시 재어 98%(604/618)를 얻었다.
- 보강 후 재측정에서 살아남은 변이 중 둘은 첫 측정과 자리가 다르다.
  - `QueueScope.timeToCleanup:24`의 경계 변이(`< 1ms` → `<= 1ms`): 남은 시간이 꼭 1ms일 때 두 쪽 모두 1ms를 돌려주는 동등 변이다. 첫 측정에서는 시간 초과로 감지에 들었다.
  - `CurrentUserIds.from:20`: 위 #16과 같은 동등 변이다. 첫 측정에서는 감지됐다(측정마다 흔들림).
- 그 밖에 남은 변이는 두 측정 모두 #147과 같은 자리다(`TossPaymentsClient` 1개, `Seat`·`SignupService`·`SecurityConfig`·`HoldRepository`, 덮이지 않음 `ReservationCancelService`·`Seat`·`SignupService`).
- 첫 측정의 시간 초과 9개는 좌석 알림(NOTIFY) 호출을 지운 변이와, 대기열 동작이 Redis 1초 시간 제한·잠금 대기에 걸리는 변이다. 통합 테스트가 오지 않는 응답을 기다린다(#120과 같은 성격).
- 실행 시간이 14분에서 37분(첫 측정), 21분(재측정)으로 늘었다. 대기열 통합 테스트(Redis 멈춤·다시 시작, 20번 되풀이하는 동시성)가 선점·결제 경로를 덮어 그 클래스의 변이마다 함께 돌기 때문이다.
  두 측정의 차이는 시간 초과 수(9 → 4)로 보이며, 정확한 원인은 확인하지 않았다.
- Lua 스크립트 안의 판정은 PIT가 바꾸지 못한다. 손으로 바꾼 6가지(정리 순서, 입장 인원 비교, 무응답·입장 만료 비교, 끝난 입장 기록, 줄 서기의 이미 있는지)를 통합 테스트가 모두 잡았다(history #155 '되돌림 확인').
- 리뷰 뒤 고침(#156, 2026-12-03): 선점의 공연 시작을 잠근 뒤 한 번 더 보고(`HoldService`), 결제 뒤 반납의 모든 예외를 기록만 하게(`QueueService`) 바꾼 뒤 전체를 다시 쟀다(커밋 `d36dd90`, 백엔드 고침은 `23bb00d`, 결정 0632).
  변이 620개 중 608개 감지(시간 초과 6), **98%(98.1)**, 테스트 강도 99%, 줄 커버리지 98%(942/960), 테스트 3,887개. 두 클래스의 새 변이(R7 다시 보기, 예외 잡기)는 모두 감지했다.
  살아남은 9개와 덮이지 않은 3개는 모두 #147과 같은 자리이고, 위 재측정에서 남았던 `QueueScope.timeToCleanup`·`CurrentUserIds.from`의 동등 변이는 이번에는 감지됐다(측정마다 흔들림).
- 다시 리뷰 뒤 고침(#156): 결제 뒤 반납의 범위 만들기를 예외 잡기 안으로 옮긴 뒤(`da926e8`, 결정 0633) 다시 쟀다. 변이 620개 중 606개 감지(시간 초과 4), **98%(97.7)**, 줄 커버리지 98%(941/959), 테스트 4,603개.
  `QueueService`·`HoldService`의 변이는 모두 감지했고 새로 살아남은 변이는 없다. 살아남은 11개는 #147과 같은 자리와 위의 두 동등 변이(`QueueScope.timeToCleanup:24`, `CurrentUserIds.from:20`, 이번에는 살아남음)다.

## 좌석 골라 선물하기(#166, 2026-12-05)

나눠 선물·일부 취소는 이미 대상인 `Reservation`·`ReservationCancelService`·`ReservationGiftService`·`Payment`·`PaymentService`·`TossPaymentsClient`에 들어가 새 대상 클래스는 없다(30개 그대로, [결정 0673](decisions/0673-gift-seats-backend-test-methods.md)).
연산자·스레드·기준(93%)은 그대로다. 이 Mac에서 `./scripts/verify.sh mutation`으로 쟀다(첫 측정은 커밋 `a8be29a`, 보강 후는 `ae33fa5`, 리뷰 반영 후는 `c9bd2e6`).

| | 대기열(마지막, #156) | 첫 측정(#166) | 보강 후(#166) | 리뷰 반영 후(#166) |
|---|---|---|---|---|
| 변이 | 620 | 731 | 726 | 734 |
| 감지(시간 초과·실행 오류 포함) | 606(시간 초과 4) | 708(시간 초과 4) | 712(시간 초과 4, 실행 오류 19) | 720(시간 초과 4) |
| 살아남음 | 11 | 15 | 12 | 12 |
| 덮이지 않음 | 3 | 8 | 2 | 2 |
| 점수 | 98%(97.7) | 97%(96.9) | 98%(98.1) | 98%(98.1) |
| 테스트 강도 | 98% | - | 98% | 98%(720/732) |
| 줄 커버리지(대상 클래스) | 98%(941/959) | - | 98%(1036/1054) | 98%(1039/1057) |
| PIT가 돌린 테스트 수 | 4,603 | - | 5,411(변이당 7.45) | - |
| 실행 시간(PIT 전체) | - | - | 23분 45초(분석 20분 58초) | - |

- 첫 측정에서 이 Issue가 바꾼 클래스에 새로 남은 변이를 분류해 고쳤다(결정 0204의 갈래).
  - 테스트 빈틈 2개: 통째 선물(좌석 목록에 모든 좌석)을 같은 좌석으로 다시 보내는 분기(`ReservationGiftService.isAlreadyGiftedTo`, 덮이지 않음 3개·살아남음 1개),
    직전 판 예매를 취소할 때 결제를 잇는 호출(`ReservationCancelService`의 `linkPayment`, 지워도 결제는 COALESCE로 찾아져 통과). `ReservationSplitGiftApiTest`에 테스트와 확인을 더했다.
  - 겹친 검사 1개: `Reservation.unitPrice`의 '좌석이 비었는지'(`splitOff`가 먼저 둘 이상임을 확인한다). 지웠다.
  - 일어날 수 없는 상태의 예외 3개(덮이지 않음): 예매의 결제가 없을 때 메시지를 만드는 람다(FK가 막는다). `orElseThrow()`로 바꿨다(#147의 정리와 같다). 위 #32도 이것으로 없어졌다.
- 보강 후 새로 남은 변이는 1개다: `ReservationCancelService.cancel:97`의 `isCanceled() ? List.of() : 좌석 잠금`을 늘 잠그게 바꾼 변이.
  취소한 예매는 그 줄 뒤 늘 409(시작함 또는 좌석 바뀜)로 끝나 결과가 같은 동등 변이다. 다른 사람이 산 좌석의 잠금을 기다리지 않으려고 남긴다.
- 보강 후 측정의 실행 오류(RUN_ERROR) 19개는 모두 `ReservationCancelService`이고, 같은 때 시간 초과로 끝난 PIT 작업 프로세스(minion)와 함께 돌던 변이다. 첫 측정에서는 모두 죽었다.
  그 클래스만 대상으로 다시 재어(대상 목록을 잠시 바꿔 `./gradlew pitest`, 커밋하지 않음) 변이 43개 중 42개를 감지했고(시간 초과 1), 실행 오류는 없었으며 남은 것은 위 동등 변이 하나다.
- 그 밖에 남은 변이는 대기열(#156)과 같은 자리다(`TossPaymentsClient` 1개, `Seat` 2개, `SignupService`, `CurrentUserIds`, `QueueScope`, `SecurityConfig` 4개, `HoldRepository`, 덮이지 않음 `Seat`·`SignupService`).
- 시간 초과 4개는 좌석 알림(NOTIFY) 호출을 지운 변이 등으로 통합 테스트가 오지 않는 알림을 기다린다(#120과 같다).
- 리뷰 반영 후(결정 [0674](decisions/0674-gift-seats-review-fixes.md)): 이미 REFUNDED인 결제 분기, 결제를 찾을 수 없는 예매의 404·500 분기, '이미 처리된 결제'의 일부 취소 가능 여부, `balanceAmount` 0 판정이 더한 변이는 모두 죽었다.
  새로 남은 변이는 없다. 살아남은 12개는 보강 후와 같은 자리다(`ReservationCancelService`의 동등 변이는 줄이 97에서 101로 옮겨졌다). 실행 오류는 없었다.

## 입장 QR 코드와 입장 처리(#175, 2026-12-07)

입장 처리를 더하며 `checkin.domain.CheckInWindow`·`checkin.domain.TicketCheck`·`checkin.application.CheckInService`·`staff.infra.StaffAuthorization`·`staff.infra.StaffForbiddenHandler`를
측정 대상에 더해 35개다([결정 0712](decisions/0712-check-in-tests-and-pit-targets.md)). 입장 코드 바꾸기·입장한 예매의 거절은 이미 대상인 `ReservationGiftService`·`ReservationCancelService`·`Reservation`에 든다.
입장 코드를 만들고 바꾸는 일은 SQL(열 기본값, CTE)이라 PIT가 바꾸지 못하고 통합 테스트와 되돌림 확인이 맡는다. 연산자·스레드·기준(93%)은 그대로다. 이 Mac에서 `./scripts/verify.sh mutation`으로 쟀다(커밋 `0e057be`).

| | 리뷰 반영 후(#166) | 첫 측정(#175) |
|---|---|---|
| 대상 클래스 | 30 | 35 |
| 변이 | 734 | 821 |
| 감지(시간 초과 포함) | 720(시간 초과 4) | 804(시간 초과 4) |
| 살아남음 | 12 | 15 |
| 덮이지 않음 | 2 | 2 |
| 점수 | 98%(98.1) | 98%(97.9) |
| 테스트 강도 | 98% | 98% |
| 줄 커버리지(대상 클래스) | 98%(1039/1057) | 98%(1132/1155) |
| PIT가 돌린 테스트 수 | - | 7,483(변이당 9.11) |
| 실행 시간(PIT 전체) | - | 31분 58초(분석 28분 52초) |

- 새 대상의 변이 66개 중 `CheckInWindow` 4개, `TicketCheck` 15개는 모두 감지했다. 바꾼 기존 클래스(`Reservation` 87개, `ReservationGiftService` 69개, `ReservationCancelService` 49개 중 48개)의 새 변이도 모두 감지했다.
- 새로 남은 변이는 3개다. 하나씩 분류해 고쳤다(결정 0204의 갈래).
  - 겹친 검사 2개(`StaffAuthorization.userIdOf`): 익명인지(`isAnonymous`) 검사와 sub가 비었는지 검사. 익명의 주체는 JWT가 아니라 다음 검사가 거르고, sub가 없으면 `Long.parseLong`이 예외를 던져 결과가 같다. 지웠다.
  - 테스트 빈틈 1개(`CheckInService.performancesToday`): 직원 행이 없을 때의 빈 목록. 보안 설정이 먼저 막아 API로는 닿지 않는다(보안 설정을 지난 뒤 직원 행이 지워진 경우). 서비스를 바로 부르는 테스트를 `CheckInApiTest`에 더했다.
  - 고친 뒤 두 클래스만 대상으로 다시 재어(대상 목록을 잠시 바꿔 `./gradlew pitest`, 커밋하지 않음) `CheckInService` 24개, `StaffAuthorization` 19개를 모두 감지했다.
- `StaffForbiddenHandler`·`SecurityConfig`의 새 줄(직원 경로 규칙)은 스프링이 시작할 때만 돌아 PIT가 통합 테스트로 재지 못한다(#130의 S1~S4와 같은 성격). `SecurityConfig`의 살아남은 4개는 #166과 같은 자리다.
- 그 밖에 남은 변이는 #166과 같은 자리다(`TossPaymentsClient` 1개, `Seat` 2개, `SignupService`, `CurrentUserIds`, `QueueScope`, `HoldRepository`, `ReservationCancelService.cancel:101`의 동등 변이, 덮이지 않음 `Seat`·`SignupService`).
- 시간 초과 4개는 좌석 알림(NOTIFY) 호출을 지운 변이 등으로 통합 테스트가 오지 않는 알림을 기다린다(#120과 같다).
- 실행 시간이 늘었다(#155의 21분 → 32분). 입장 처리 통합 테스트가 예매·선물·취소 경로를 덮어 그 클래스의 변이마다 함께 돌기 때문이다(변이당 테스트 7.45 → 9.11).
  수동 실행 워크플로 `Mutation`의 verify 단계 시간 제한(40분)은 #130의 러너 측정(로컬 15분 → 러너 20분, 약 1.3배)에 맞춘 값이라, 같은 비율이면 넘을 수 있다.
  사람이 단계 60분·잡 65분으로 늘리기로 정해 이 Issue에서 바꿨다(결정 [0714](decisions/0714-mutation-workflow-timeout.md)). 러너 측정은 아래에 적는다.

### 러너에서 다시 잼(#175 리뷰 1차 뒤)

리뷰 1차의 고침(입장 시각을 마이크로초로 자름, 입장 코드를 가리는 `toString`)과 새 시간 제한을 푸시한 뒤 이 브랜치에서 수동 실행 워크플로 `Mutation`을 돌렸다
([실행 47695571132](https://github.com/Rasit-NP/curtain-call/actions/runs/47695571132), 커밋 `4e0214b`).
처음 두 시도는 Gradle 캐시가 없어(이 브랜치가 `build.gradle`을 바꿔 캐시 키가 다름) 의존성을 받다가 Maven Central의 429(요청 과다)로 15초 만에 실패했고, 세 번째 시도가 통과했다.

| | 첫 측정(#175, 이 Mac) | 러너(#175 리뷰 1차 뒤) |
|---|---|---|
| 커밋 | `0e057be` | `4e0214b` |
| 변이 | 821 | 817(`StaffAuthorization.userIdOf`의 겹친 검사 2개를 지워 줄어듦) |
| 감지(시간 초과 포함) | 804(시간 초과 4) | 803(시간 초과 4) |
| 살아남음 | 15 | 12 |
| 덮이지 않음 | 2 | 2 |
| 점수 | 98%(97.9) | 98%(98.3) |
| 테스트 강도 | 98% | 99% |
| 줄 커버리지(대상 클래스) | 98%(1132/1155) | 98%(1131/1153) |
| PIT가 돌린 테스트 수 | 7,483(변이당 9.11) | 6,543(변이당 8.01) |
| 실행 시간 | PIT 31분 58초 | PIT 42분 22초, verify.sh mutation 단계 43분 13초(제한 60분), 잡 43분 22초 |

- 새로 남은 변이는 없다. 살아남은 12개와 덮이지 않은 2개는 모두 #166과 같은 자리다(`SecurityConfig` 4개, `Seat` 2개, `TossPaymentsClient`, `ReservationCancelService.cancel:101`의 동등 변이,
  `SignupService`, `CurrentUserIds`, `QueueScope`, `HoldRepository`, 덮이지 않음 `Seat`·`SignupService`). 시간 초과 4개도 같다.
- 새 대상의 변이는 모두 감지했다(`CheckInService` 24개, `StaffAuthorization` 19개, `TicketCheck` 15개, `CheckInWindow` 4개). 입장 시각 자르기는 기본 연산자가 바꾸지 않는 호출이라 변이가 늘지 않았다.
  `EntryCodeMask`는 측정 대상이 아니다(로그 가리기라 규칙의 판정이 아니고, `EntryCodeMaskTest`·`EntryCodeLoggingTest`가 본다).
- 러너가 로컬의 약 1.33배(42분 22초 / 31분 58초)로 #130의 비율(1.3배)과 같았다. 예전 단계 제한 40분이었다면 시간 초과로 실패했다.

## 다시 잴 때(7단계)

1. `main`에서 수동 실행 워크플로 `Mutation`을 돌린다(Actions 화면, 또는 `gh workflow run mutation.yml --ref main`). 로컬에서는 `./scripts/verify.sh mutation`.
2. 산출물 `mutation-report-<시도>`의 `mutations.xml`로 위 '결과 요약'·'클래스별' 표를 다시 만들고, 이 문서에 날짜와 함께 이어 적는다.
3. 남은 17개(#16~#32)와 같은지 비교한다. 새로 살아남은 변이는 위 다섯 갈래로 다시 나눈다.
4. 스프링 시작 코드는 손으로 넣은 변이 S1~S4, J1~J6을 다시 넣어 확인한다.
5. 측정 대상·연산자·스레드를 바꿨다면 점수를 그대로 비교하지 않는다(결정 0200, 0201).
