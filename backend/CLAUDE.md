# 백엔드 규칙

## 기술 구성

- Java 21, Spring Boot(start.spring.io에서 선택 가능한 최신 안정 버전), Gradle 래퍼(`./gradlew`)
- Spring Web, Spring Data JPA, Spring Security, OAuth2 Resource Server(JWT), Validation, Flyway, Actuator, PostgreSQL 17,
  Spring Data Redis(Lettuce, 대기열 저장소 Redis 8.10, Issue #155)
- 테스트: JUnit, AssertJ, Spring Boot Test, Testcontainers(PostgreSQL, Redis), JaCoCo
- 로컬 개발 DB·Redis는 루트 `compose.yaml`의 `db`·`redis` 서비스로 띄운다. E2E DB·Redis는 실행마다 Testcontainers로 새로 띄운다(`bootE2eRun`, 결정 0161·0162·0612).
  통합 테스트와 E2E에는 Docker가 필요하다.

## 명령 (`backend/`에서 실행)

- 단위 테스트: `./gradlew test` (`@Tag("integration")` 테스트 제외)
- 통합 테스트: `./gradlew integrationTest` (`@Tag("integration")` 테스트만)
- 클래스 하나: `./gradlew test --tests '*HoldLimitTest'` / 메서드 하나: `--tests '*HoldLimitTest.methodName'`
- 빌드와 커버리지: `./gradlew assemble jacocoTestReport`
- 뮤테이션 테스트: `./gradlew pitest`(보통은 루트에서 `./scripts/verify.sh mutation`). 규칙 코드 35개 클래스(R11의 `SeatEventHub`는 안쪽 클래스 포함, 결정 0453. 토스 결제는 결정 0583. 대기열은 결정 0623. 입장 처리는 결정 0712)에 단위·통합 테스트를 모두 돌린다. Docker가 필요하고 이 Mac에서 15분 남짓 걸린다(7단계 재측정).
- 로컬 실행: 루트에서 `docker compose up -d --wait db redis` 후 `./gradlew bootRun`
- E2E용 실행: `./gradlew bootE2eRun --args='--server.address=127.0.0.1 --server.port=<포트>'`(e2e 프로필, 실행마다 새 PostgreSQL·Redis 컨테이너).
  보통은 E2E(`e2e/playwright.config.ts`)가 띄운다.
- 컨테이너 이미지 확인: `scripts/check-image.sh`(아래 '컨테이너 이미지'). 이미지를 만들어 prod 프로필로 PostgreSQL 17에 붙여 띄우고 확인한 뒤 지운다.
- 리포트: `build/reports/tests/test/`, `build/reports/tests/integrationTest/`, `build/reports/jacoco/test/html/`, `build/reports/pitest/`(`index.html`, `mutations.xml`)

## 빌드 설정 (첫 설정 Issue에서 만든다)

- `test` 작업은 `integration` 태그를 제외하고, `integrationTest` 작업을 따로 등록해 그 태그만 실행한다. `check`는 둘 다 실행한다.
- `jacocoTestReport`는 단위·통합 테스트 결과를 합쳐서 만든다.
- `spring.jpa.open-in-view=false`, `spring.jpa.hibernate.ddl-auto=validate`
- `pitest` 블록: 측정 대상 클래스를 `targetClasses`에 하나씩 적고, 점수 기준은 `mutationThreshold`다(결정 0200, 0201, 0203). 대상이나 설정을 바꾸면 기준선을 다시 잰다.

## 패키지 구조

- 기능 단위로 나눈다. 예: `performance`, `hold`, `reservation`, `payment`, `auth`, `common`
- 기능 안은 `api`(컨트롤러, 요청·응답 DTO), `application`(서비스), `domain`(엔티티, 규칙), `infra`(외부 연동 구현)로 나눈다.
- 컨트롤러는 엔티티를 그대로 반환하지 않는다. 요청과 응답은 record DTO로 만든다.

## 비즈니스 규칙 구현

- R1, R2의 동시성은 DB로 보장한다(조건부 UPDATE, 행 잠금 등). `synchronized` 같은 JVM 안의 락은 쓰지 않는다. 서버가 여러 대면 깨진다.
- 조건부 UPDATE는 영향받은 행 수로 성공 여부를 판단한다.
- 잠금 조회 전에 같은 엔티티를 일반 조회로 불러오지 않는다. 영속성 컨텍스트에 남은 이전 값이 그대로 쓰일 수 있다.
- 현재 시각은 주입한 `Clock`으로 얻고 `Instant`로 다룬다. `Instant.now()`, `LocalDateTime.now()`를 직접 부르지 않는다.
- 결제는 토스페이먼츠 테스트 모드다(spec 6.7). 토스 호출(승인, 결제 취소, 주문 번호로 조회)은 `payment.domain.TossPayments` 뒤에 둔다. prod는 `payment.infra.TossPaymentsClient`(테스트 키만, `TossKeys`),
  그 밖의 프로필은 `payment.infra.FakeTossPayments`(가짜 토스)이고 바꾸는 설정은 없다. 가짜 토스는 승인·취소·조회마다 거절, 결과 모름(토스에서 처리됨·안 됨), 우리 쪽 예외, 멈추기, 호출 횟수,
  받은 요청, 조회 결과를 테스트에서 지정할 수 있고, 같은 토스 멱등 키에는 처음 결과를 되풀이한다(결정 0573, 0581).
  가짜 토스는 결제마다 남은 금액·일부 취소 가능 여부를 두어 일부 취소를 토스 문서대로 판정하고, 통합 테스트(`IntegrationTest`)는 엄격 모드라 가짜가 승인하지 않은 토스 결제의 취소는 500이다.
  테스트 중간에는 `toss.reset()`(결제 장부까지 지움) 대신 `toss.clearCalls()`(호출 기록만)를 쓴다(결정 0670·0673). 실제 토스는 자동 검증에서 부르지 않는다. 토스 구현의 요청 모양은 JDK HttpServer를 둔 단위 테스트로 본다.
  결과를 모르면(`PaymentGatewayException`) 502 PAYMENT_GATEWAY_ERROR로 되돌리고 아무것도 저장하지 않는다. 시크릿 키는 로그·예외 메시지에 남기지 않는다.
- R5는 결제 준비가 만든 주문 번호로 보장한다: 결제(주문) 행을 잠그고(사용자 행 → 결제 행 → 선점 행 → 좌석) 처리한 승인의 응답을 그 행에 저장한다(결정 0572, 0580). 주문 번호는 유니크 제약이다.
  토스에는 주문·결제에서 만든 토스 멱등 키(`confirm-{주문 번호}`, `cancel-{결제 id}`, 거절 뒤에는 `cancel-{결제 id}-{n}`, 결정 0582. 나눠 선물로 생긴 예매는 `cancel-{결제 id}-r{예매 id}[-{n}]`, 결정 0662)를 붙인다. 토스로 바꾸기 전의 멱등 기록 표는 되돌리기 호환으로만 남아 있고 코드는 쓰지 않는다.
- R8은 아이디와 `lower(nickname)`의 DB 유니크 제약으로 보장한다. 미리 조회하지 않고 `INSERT … ON CONFLICT DO NOTHING`으로 넣은 뒤,
  넣지 못했을 때만 어느 쪽이 겹쳤는지 조회한다(아이디 먼저). 닉네임은 NFC로 바꿔 저장하고 비교한다(결정 0271). 닉네임 규칙은 `auth.domain.Nickname` 한 곳이다(가입과 선물의 받는 사람).
- R10(선물)은 받는 사람의 사용자 행 → 예매 행을 잠그고, 보낸 사람의 사용자 행·선점·좌석은 잠그지 않는다(결정 0401). 나눠 선물(좌석 일부를 고름)도 같고 결제 행은 잠그지 않는다.
  R9(취소)는 결제 행 → 예매 행 → 좌석을 잠가 같은 결제에서 나뉜 예매들의 취소(토스 일부 취소)가 한 줄로 선다(결정 0663).
  예매는 결제를 가리키고(`payment_id`, 결제 하나에 예매 여럿) 직전 판 백엔드가 넣은 예매는 비어 있을 수 있어, 결제는 `COALESCE(payment_id, 결제의 reservation_id)`로 찾는다(V14, 결정 0671). 보유 좌석 수(R2)는 선점과 선물이 `hold.application.OwnedSeats` 한 곳에서 센다.
  예매의 `user_id`는 지금 가진 사용자이고(선물하면 받는 사람), 결제한 사용자는 결제에 남아 취소의 환불은 결제의 사용자로 한다(결정 0402).
- R11(좌석 알림): 좌석의 저장 상태나 `holdId`를 바꾸는 트랜잭션(선점, 결제 승인, 해제, 취소 승인)은 바꾼 뒤 같은 트랜잭션 안에서 `seatevent.domain.SeatChangeNotifier`를 부른다
  (PostgreSQL NOTIFY, 트랜잭션 밖에서는 부를 수 없다, 결정 0450). 좌석을 바꾸는 코드를 새로 만들어도 마찬가지다.
  공연별 상태와 판정(모아 보내기, 새 연결 15초, 만료·시작 알림, 연결 수 한도)은 `seatevent.application.SeatEventHub` 한 곳이고, 스레드 하나(`SeatEventLoop`)에서만 돈다(결정 0451).
  이 상태는 백엔드 한 대의 알림용 메모리 상태라 JVM 안에 두며, 좌석의 동시성은 여전히 DB가 보장한다. LISTEN은 연결 풀 밖의 DB 연결 하나(`SeatChangeListener`)다.
- R12·R13(대기열, spec 2.6): 판정은 Redis의 Lua 스크립트 하나(`src/main/resources/queue/queue.lua`)에 있고, 동작(줄 서기·순서 확인·나가기·선점의 입장 확인·결제 뒤 반납)마다
  `EVALSHA` 한 번이다. 정리(입장 끝남 → 2분 무응답) → 채우기 → 그 동작이 한 번에 끝나 입장 인원을 넘지 않는다. 현재 시각은 주입한 `Clock`의 값을 인자로 넘기고 Redis의 `TIME`은 쓰지 않는다.
  키는 `queue:{공연 id}:seq|waiting|seen|admitted|ended`이고(`queue.infra.QueueKeys`), 청소용 수명은 주입한 시계로 센 '공연 시작 + 1시간까지 남은 시간'이다(결정 0611·0620).
  Redis는 대기열에만 쓴다(`queue.domain.QueueStore` 뒤). 연결·명령 시간 제한 1초, 끊긴 동안의 명령은 바로 거절하고 자동으로 다시 보내지 않으며, 응답이 없으면 `503 QUEUE_UNAVAILABLE`이다.
  상태 확인(`/actuator/health`)에는 Redis를 넣지 않는다(`management.health.redis.enabled: false`).
  선점(`HoldService.create`)은 트랜잭션 밖에서 404 → R7 → 입장(R13)을 현재 시각 한 번으로 판정한 뒤 트랜잭션을 연다. DB 잠금을 쥔 채 Redis를 기다리지 않는다.
  R7은 사용자 행을 잠근 뒤 다시 읽은 시각으로 한 번 더 본다(대기열 전과 같음, 결정 0632). 그 뒤 좌석 잠금을 기다리는 사이 시작하면 선점이 저장될 수 있고 결제가 R7로 막는다(결정 0636). 입장은 다시 보지 않는다.
  결제 승인은 예매를 만든 그 트랜잭션이 커밋된 뒤(`afterCommit`) 입장을 반납하고, 반납이 실행 오류(`RuntimeException`, 대기열 응답 없음 포함)로 끝나면 기록만 하고 응답은 그대로다. JVM 오류(`Error`)는 잡지 않는다(결정 0632·0641). 입장 인원은 작품의 `admission_capacity`다(결정 0613·0620).

## API

- 경로는 `/api`로 시작하고, 요청과 응답은 JSON이다.
- 오류 응답은 `ProblemDetail`(RFC 9457) 형식에 `code` 속성을 더한다.
  예: `{"status": 409, "code": "SEAT_ALREADY_HELD", "detail": "이미 선점된 좌석입니다."}`
- 오류 코드는 루트 CLAUDE.md의 'API 오류 코드' 표에 있는 것만 쓴다. 예외 처리는 `@RestControllerAdvice` 한곳에 모은다.
  - 예외: 요청이 앱에 닿기 전에 Tomcat이 거부한 오류는 공통 처리기를 부를 수 없어 `ProblemDetailErrorReportValve`가 공통 처리기와 같은 필드로 쓴다(결정 0037). 공통 처리기 밖에서 오류 본문을 만드는 곳은 이 밸브 하나뿐이고, 더 만들지 않는다.
- 처리하지 못한 예외는 `500 INTERNAL_ERROR`로 응답하고, 스택 트레이스를 응답 본문에 넣지 않는다.
- 요청 본문의 문자열 항목에 숫자·불리언이 오면 Jackson이 `"123"`·`"true"`로 바꿔 받는다(`allow-coercion-of-scalars: false`는 반대 방향만 막는다).
  요청 본문의 모든 문자열 항목에 `common.api.StrictStringDeserializer`를 붙여 '문자열이 아니면 400 INVALID_INPUT'으로 둔다(로그인·회원가입·예매 선물, 결정 0540·0541).
  새 요청 DTO에 문자열 항목을 더할 때 붙이지 않으면 `RequestBodyStringFieldsTest`가 실패한다.

## 프로필

- `local`: 로컬 개발. `compose.yaml`의 DB·Redis(`localhost:6379`)와 시드 데이터를 쓴다.
- `e2e`: 시드를 넣고 E2E 지원 엔드포인트가 켜진다. DB·Redis 주소를 정하지 않는다(초기화가 개발 DB·Redis를 지우지 않게).
  E2E 실행기(`src/e2eRun`, `bootE2eRun`)가 실행마다 새 PostgreSQL·Redis 컨테이너를 붙여 띄운다(결정 0161, 0162, 0612).
- `test`: 통합 테스트. Testcontainers DB·Redis를 쓰고 시드 데이터를 넣지 않는다.
- `prod`: 배포용. DB 접속 정보와 `JWT_SECRET`은 환경변수로만 받는다. Redis는 운영 Compose의 `redis:6379`(비밀번호 없음, 결정 0610의 10번)다. 시드(`db/seed`) 대신 운영 시연 데이터(`db/demo`)를 넣는다.
  컨테이너 이미지(`Dockerfile`)는 이 프로필로 고정돼 있다. 배포 서버의 DB는 초기화하지 않는다(결정 0211).
- 공연 주기 생성(`performance.infra.PerformanceGenerationScheduler`, 결정 0234)은 `test`가 아닌 프로필에서 설정 없이 켜진다. 서버가 뜰 때(요청을 받기 전)와
  매일 한국 시간 00:05에 앞으로 7일의 공연을 채운다. `test`에서는 꺼져 있으므로 통합 테스트는 공연을 직접 만들거나 `PerformanceGenerator`를 직접 부른다.
- 주문 정리(`payment.infra.OrderCleanupScheduler`, spec 6.7.4, 결정 0584)도 `test`가 아닌 프로필에서 설정 없이 켜져, 앞 정리가 끝나고 1분 뒤마다 READY 주문을 정리한다. 통합 테스트는 `OrderCleanup.run()`을 직접 부른다.
- 토스: `prod`만 토스 테스트 모드이고 환경변수 `TOSS_CLIENT_KEY`(`test_ck_…`)·`TOSS_SECRET_KEY`(`test_sk_…`)로만 받는다. 없거나 테스트 키가 아니면 시작하지 않는다(spec 6.7.5). 그 밖의 프로필은 가짜 토스라 키가 없다.

## 인증 (JWT)

- 액세스 토큰만 쓴다. HS256 서명, 유효 시간 1시간, 갱신 토큰은 만들지 않는다.
- 인증 필터를 직접 만들지 않는다. Spring Security OAuth2 Resource Server의 JWT 지원을 쓰고,
  검증은 `NimbusJwtDecoder.withSecretKey(...)`, 발급은 `NimbusJwtEncoder`로 한다.
- `POST /api/auth/login`: 아이디와 비밀번호를 받아 `{accessToken, expiresIn, nickname, staff}`를 돌려준다(`staff`는 직원 계정이면 참, spec 6.11). 실패하면 `401 INVALID_CREDENTIALS`.
- `POST /api/auth/signup`: 아이디·비밀번호·닉네임을 받아 계정을 만들고 로그인 응답과 같은 모양을 `201`로 돌려준다(spec 6.11, R8).
  입력 규칙은 `auth.domain.NewAccount` 한곳에서 검사하고, 비밀번호 해시는 DB 트랜잭션 밖에서 만든다.
- 토큰이 없거나 잘못되면 `401 AUTH_REQUIRED`를 `ProblemDetail`로 돌려준다(인증 진입점을 바꿔 JSON으로 응답).
- 세션을 만들지 않고(`STATELESS`) CSRF 보호는 끈다. 쿠키로 인증하지 않기 때문이다.
- 인증 없이 열리는 경로: `POST /api/auth/login`, `POST /api/auth/signup`, `GET /api/performances/**`, `GET /api/works`(목록 경로 하나만), `GET /actuator/health`. 나머지는 인증이 필요하다.
  대기열 `/api/performances/{id}/queue`는 `GET`도 인증이 필요하다(R6, spec 6.17). 보안 설정에서 공개 경로보다 앞에 둔다.
  좌석 알림(SSE) `GET /api/performances/{id}/seat-events`도 `GET /api/performances/**`에 들고, 비동기로 이어지는 응답(async dispatch)도 이 규칙으로 지난다.
- 직원(R6·R15, spec 3.4): `staff_members`에 행이 있는 사용자다. 역할을 토큰에 담지 않고 요청마다 토큰의 사용자 id로 직원 표를 읽는다(`staff.infra.StaffAuthorization`, 결정 0710).
  `/api/staff/**`는 직원만, 대기열 경로와 `POST /api/holds`·`/api/payments`·`/api/payments/confirm`은 직원이 아닌 회원만 지나고, 로그인한 사용자의 거절은 `403 FORBIDDEN`(`StaffForbiddenHandler`)이다.
  보안 설정에서 끝나므로 순서는 401 → 403 → 400이고 직원의 요청은 Redis·토스를 부르지 않는다. 직원은 시드(`V1008`)와 운영 시연 데이터(`db/demo/V15.1__demo_staff.sql`)로만 만든다.
- 서명 키: `local`, `e2e`, `test`는 저장소에 둔 개발 전용 키(이름에 `dev` 포함, 32바이트 이상)를 쓴다.
  `prod`는 환경변수 `JWT_SECRET`만 쓰고, 값이 없으면 애플리케이션이 시작되지 않게 한다.
- 비밀번호는 `PasswordEncoderFactories.createDelegatingPasswordEncoder()`로 해시해서 저장한다.
- 테스트 계정은 시드 데이터로 넣는다. 시연용(README 안내)과 E2E용 계정을 따로 둔다. 모든 계정에 닉네임이 있다(시드 `V1003`, 결정 0272).
  운영(prod)에는 시연 계정 `demo1`~`demo5`(비밀번호 `demo1234`)만 넣고 E2E 계정은 넣지 않는다(결정 0211).
- 인증이 필요한 API 테스트는 `spring-security-test`의 `jwt()`로 요청을 만든다.
  로그인부터 토큰 사용까지의 실제 흐름은 별도 통합 테스트로 검증한다.

## E2E 지원

- `e2e` 프로필에서만 `POST /api/test-support/reset` 컨트롤러를 등록한다(`@Profile("e2e")`).
  데이터를 비우고 시드를 다시 넣으며, 인증 없이 호출할 수 있다.
  Flyway 이력을 뺀 모든 테이블을 한 트랜잭션에서 비우고 `db/seed`를 버전 순서로 다시 실행한 뒤 공연 주기 생성을 부르고, Redis의 대기열 키(`queue:*`)를 모두 지운다(결정 0160, 0235, 0611).
- `e2e` 프로필에서만 `POST /api/test-support/check-in-performance`(입장 처리 시험 회차, spec 6.9)도 인증 없이 열린다. 오늘 한국 23:59의 회차(첫 작품, 첫 공연장)를 만들거나 이미 있으면 그 회차를 돌려준다
  (`PerformanceGenerator.ensureCheckInTrial`). E2E·k6가 입장 가능 시간(공연 당일)의 회차를 얻는 데 쓴다.
- 이 컨트롤러들이 `e2e`가 아닌 프로필에서는 등록되지 않는 것을 테스트로 확인한다.
- E2E 실행기는 테스트 소스와 따로 `src/e2eRun`에 둔다. 테스트 클래스(`@TestConfiguration`, 시험용 컨트롤러)가 클래스패스에 있으면
  컴포넌트 스캔에 걸려 E2E 서버에 들어간다. 그래서 `bootTestRun`(테스트 클래스패스로 띄우기)은 쓰지 않는다.

## 마이그레이션과 데이터

- 스키마는 Flyway 마이그레이션(`src/main/resources/db/migration/V{번호}__{설명}.sql`)으로만 바꾼다.
- 시드 데이터(공연, 좌석, 테스트 계정)는 `src/main/resources/db/seed/`에 두고, 테스트 프로필의 Flyway 위치에서는 뺀다.
- 공연은 작품(`works`)을 가리키고, 응답의 제목·포스터는 작품의 것이다(결정 0331). 공연 행의 `title`·`poster_url` 열은 main에 병합된 시드(V1002, V1004)가 쓰므로 남겼을 뿐 앱은 읽지도 쓰지도 않는다.
  공연을 넣는 코드(공연 주기 생성, 시드, 테스트의 `TestPerformances`)는 `work_id`를 넣는다. 빈 DB에서 V1002가 V9 뒤에 돌아 `work_id`에 NOT NULL을 걸 수 없다.
- 시드 파일은 스키마 마이그레이션과 버전 번호가 겹치지 않게 `V1000__`부터 쓴다.
- 작품의 입장 인원(R12, `works.admission_capacity`)은 V13이 이미 있는 작품에, 시드 V1007이 local·e2e의 작품에, 공연 주기 생성이 새 작품에 같은 값(인기 공연 하나만 2, 나머지 50)을 넣는다(결정 0613·0620).
  빈 DB에서는 V13이 작품 시드(V1005)보다 먼저 돌기 때문에 시드에도 둔다.
- local·e2e의 공연은 시드 파일과 공연 주기 생성을 합친 것이다(결정 0235). 시드 파일의 공연은 일시가 고정이라 날짜가 지나면 시작한 공연(R7)이 된다.
  운영(prod)의 공연은 공연 주기 생성만 만든다. 같은 공연장에 같은 시작 시각의 공연은 하나뿐이다(유니크 제약).
- 운영 시연 데이터(시연 계정, 공연장·배치)는 `src/main/resources/db/demo/`에 반복 마이그레이션(`R__`)으로 두고 prod의 Flyway 위치에서만 읽는다(결정 0213).
  - 새 시연 데이터는 반복 마이그레이션으로 더하지 않는다. 그 배포가 실패해 직전 판으로 되돌리면 직전 판이 'DB에 적용됐지만 자기에게 없는 반복 마이그레이션'으로 검증에 실패해 뜨지 못한다.
    그때의 가장 큰 스키마 버전 바로 뒤의 점이 든 버전(예: 직원 계정 `V15.1__demo_staff.sql`)으로 더한다. 직전 판에게는 미래 버전이라 무시된다(결정 0713, `ProdMigrationOrderTest`가 직전 판의 Flyway를 돌려 본다).
  - 스키마보다 큰 버전(`V1000__` 등)으로 두지 않는다. 초기화하지 않는 운영 DB에서 그 뒤에 더한 스키마 마이그레이션(`V6__` 등)이 out-of-order 검증에 걸려 앱이 뜨지 않는다.
  - 파일이 바뀌면 다음 배포에서 다시 돌므로 모든 `INSERT`에 `ON CONFLICT DO NOTHING`을 붙여 없는 행만 넣는다. 있는 행을 바꾸거나 지우려면 버전 마이그레이션으로 한다.
- 테스트는 필요한 데이터를 직접 만든다.

## 컨테이너 이미지

- `Dockerfile`(빌드 맥락은 `backend/`, 결정 0214): JDK 단계에서 `bootJar`를 만들어 Spring Boot 층으로 풀고, JRE 이미지에 층으로 복사한다.
  기반 이미지는 다이제스트로 고정, 비루트 사용자(uid 10001), `SPRING_PROFILES_ACTIVE=prod` 고정, `JDK_JAVA_OPTIONS`로 힙 512MiB·Serial GC, `HEALTHCHECK`가 health를 본다.
- 실행에는 루트 `.env.example`의 환경변수(`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `TOSS_CLIENT_KEY`, `TOSS_SECRET_KEY`)가 필요하다. 없으면 시작하지 않는다.
- 빌드: 저장소 루트에서 `docker build --tag curtain-call-backend backend`
- 확인(결정 0215): 저장소 루트에서 `backend/scripts/check-image.sh`. Dockerfile이나 기반 이미지를 바꾸면 돌린다. `verify.sh`에는 없다.
  - 이미지를 만든 뒤 이 실행만 쓰는 Docker 네트워크에 PostgreSQL 17과 띄우고, 비루트 사용자, `GET /actuator/health`의 `{"status":"UP"}`, HEALTHCHECK healthy,
    시연 계정 `demo1` 로그인 200, 토큰 없는 초기화 401, `docker stop`의 SIGTERM 종료를 확인한다. 끝나면 컨테이너와 네트워크를 지운다(이미지는 남긴다). 토스 키는 이 실행만의 가짜 `test_` 값이다.
  - 앱은 127.0.0.1의 빈 포트에만 열어 사람의 8080·5432를 쓰지 않는다. 이미 만든 이미지는 `SKIP_BUILD=1 CHECK_IMAGE=<이미지>`로 확인한다.

## 테스트 작성

- 단위 테스트: 도메인 규칙과 서비스 로직. 스프링 컨텍스트 없이 돌리고, 시간은 `Clock.fixed(...)`로 고정한다.
- 통합 테스트: `@Tag("integration")`을 붙이고 `@SpringBootTest`와 MockMvc로 API부터 DB까지 검증한다.
- 통합 테스트에서 시간을 바꿔야 하면, 테스트용으로 시각을 옮길 수 있는 `Clock` 빈을 쓴다.
- PostgreSQL 컨테이너는 모든 통합 테스트가 하나를 공유하고 `@ServiceConnection`으로 연결한다. Redis 컨테이너(`support.TestRedis`, 운영과 같은 판·설정, 호스트 포트 고정)도 하나를 공유하고
  테스트마다 대기열 키를 지운다. Redis 멈춤·다시 시작은 `TestRedis.pause`·`restart`로 만들고 테스트가 끝나면 되살린다(결정 0621).
- 선점은 입장한 사용자만 할 수 있다(R13). 선점 요청 도우미 `HoldRequests.hold`는 보내기 직전에 그 사용자를 그 시각으로 입장시킨다(`TestQueues.admit`, 입장 인원은 보지 않음).
  입장을 보는 테스트(R12·R13)는 `HoldRequests.holdWithoutAdmission`과 줄 서기 API(`QueueRequests`)를 쓴다. 입장 확인을 멈추려면 `queueStore.pauseNextAdmission()`(`ControllableQueueStore`)이다.
  Redis 이미지 판은 운영·로컬 Compose·E2E 실행기와 같아야 한다(`RedisImageTest`).
  - 예외: prod 프로필 테스트(`ProdProfileTest`)는 같은 컨테이너에 새 DB(`support.FreshDatabases`)를 만들어 운영과 같은 환경변수 이름(`DB_URL` 등)으로 넘긴다(결정 0215).
- 통합 테스트에 `@Transactional` 롤백을 쓰지 않는다. 다른 스레드의 트랜잭션과 실제 커밋 동작을 가리기 때문이다.
  대신 각 테스트 전에 테이블을 비운다(Flyway 이력 테이블 제외).
- 동시성 테스트(R1, R2)는 `CountDownLatch`로 여러 스레드를 동시에 출발시키고, 성공 개수와 DB 최종 상태를 모두 검증한다.
- 좌석 알림(SSE) 통합 테스트는 `support.SeatEventIntegrationTest`를 상속한다(실제 서버에 `support.SseClient`로 연결, 요청은 MockMvc, 결정 0452).
  시계를 옮긴 뒤 `SeatEventLoop.runDue()`로 모은 알림·만료·시작·주석 줄을 돌리고, 알림이 '오지 않음'은 뒤에 일으킨 변경(표지)의 알림으로 본다.
- Docker가 꺼져 있어 통합 테스트를 실행할 수 없으면 코드를 고치지 말고 사람에게 알린다.
- 스프링이 시작할 때만 도는 코드(빈 생성, 보안 설정)는 PIT가 통합 테스트로 재지 못한다. 빈 생성 메서드를 스프링 없이 부를 수 있으면 단위 테스트로도 확인한다(결정 0204).