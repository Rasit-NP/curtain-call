# 0620. 대기열 백엔드 구현: queue 패키지, 동작을 인자로 받는 Lua 스크립트 하나, 키 청소는 주입한 시계로 센 남은 시간, 선점은 트랜잭션 전에 404·R7·입장을 한 시각으로 확인, 결제 반납은 커밋 뒤, 끊긴 동안 명령 거절, Redis 8.10.3, 입장 인원 V13·시드 V1007

- 상태: 에이전트 결정
- 날짜: 2026-12-03
- 결정한 사람: 에이전트(Issue #155 '에이전트가 정하는 것': 클래스·패키지 구조, Lua 스크립트 나누기와 키 이름, Redis 이미지 판과 연결 설정, 마이그레이션 구성)
- 관련: Issue [#155](https://github.com/Rasit-NP/curtain-call/issues/155), 결정 [0610](0610-queue-adopted.md)(사람), [0611](0611-queue-server-design.md)·[0612](0612-redis-environments.md)·[0613](0613-queue-capacity-seed.md)(이 결정이 다듬는다),
  [0231](0231-r7-error-order.md), [0204](0204-pit-survivor-classification.md), spec 2.4, 2.6, 6.4, 6.7, 6.9, 6.17

## 결정

1. **패키지**: `queue`(`api`: 컨트롤러·`QueueStatusResponse`, `application`: `QueueService`, `domain`: `QueueStore`·`QueueScope`·`QueuePosition`·`QueueState`·`Admission`·`QueueUnavailableException`,
   `infra`: `RedisQueueStore`·`QueueKeys`·`RedisConfig`). 판정은 `QueueStore`(Redis) 뒤에 있고, `QueueService`는 공연 확인(404, R7)과 오류 코드(503·409)를 맡는다.
   선점(`HoldService`)과 결제(`PaymentService`)는 `QueueService`만 부른다.
2. **Lua 스크립트 하나에 동작 인자**(0611의 2번을 다듬음): 스크립트는 `src/main/resources/queue/queue.lua` 하나이고 첫 인자로 동작(`enter`·`check`·`leave`·`admission`·`release`)을 받는다.
   요청 하나는 여전히 EVALSHA 한 번이라 정리 → 채우기 → 판정 사이에 다른 요청이 끼지 않는다. 공통 정리(입장 끝남 → 무응답 → 채우기)를 다섯 벌 두지 않으려는 것이다.
   키 이름은 0611 그대로다(`queue:{공연 id}:seq|waiting|seen|admitted|ended`). 끝난 입장의 점수는 입장 만료 시각(끝난 시각)이다.
3. **키 청소**(0611의 3번을 바꿈): 공연 시작 + 1시간에 지우는 것은 같지만, Redis 시계의 절대 시각(`EXPIREAT`)이 아니라 주입한 시계로 센 남은 시간(`PEXPIRE`, 1ms 이상)을 건다.
   테스트의 시계(2026-12-01)가 실제 시각과 달라 절대 시각을 걸면 키가 바로 지워지고, 실제 날짜가 테스트 공연 일시를 지나면 통합 테스트가 깨지기 때문이다. 판정은 지금처럼 저장한 시각과 인자로 넘긴 현재 시각으로만 한다.
4. **선점의 확인 순서**(0611의 6번을 구현): `HoldService.create`는 트랜잭션 밖에서 공연·좌석의 404 → 공연 시작(R7) → 입장(R13, Redis)을 현재 시각 한 번으로 판정하고, 통과하면
   `TransactionTemplate`으로 사용자 행 잠금 → 다시 읽은 현재 시각으로 4석 한도(R2) → 좌석 잠금·판정(R1, R3) → 저장을 한다. 트랜잭션 안에서는 404·R7을 다시 보지 않는다.
   그래서 공연 시작도 입장처럼 '확인할 때 한 번'이다(확인을 통과한 선점이 잠금을 기다리는 사이 공연이 시작해도 저장한다. 그 선점은 결제가 R7로 막는다).
   전에는 R7을 잠근 뒤의 시각으로 봤다. 같은 시각으로 R7과 입장을 함께 판정해야 '시작 1ms 전에 확인을 통과한 선점'과 '입장 만료 1ms 전에 통과한 선점'이 같은 원칙이 된다.
5. **결제 승인 뒤 반납**: `PaymentService`가 승인(201)을 만든 그 트랜잭션에 `afterCommit` 동기화를 걸어 `QueueService.releaseAfterPayment`를 부른다. 저장한 응답을 다시 주는 길에는 걸지 않는다.
   커밋 뒤라 DB 잠금을 쥔 채 Redis를 기다리지 않는다. Redis가 응답하지 않으면 기록(warn)만 남긴다.
6. **시작한 공연의 순서 확인**: 그 사용자를 나가기와 같은 스크립트로 빼고 409다. 나가기처럼 빈 자리를 채우지만(시작한 공연의 입장은 선점에 쓸 수 없다) 키는 곧 청소된다.
   Redis가 응답하지 않아도 409다(오류 순서상 503보다 먼저). 빼지 못한 자리는 청소로 사라진다.
7. **Redis 연결**: Spring Data Redis(`spring-boot-starter-data-redis`, Lettuce). 연결·명령 시간 제한 1초(`spring.data.redis.connect-timeout`·`timeout`).
   끊긴 동안의 명령은 Lettuce 기본값(쌓아 두었다 다시 연결되면 보냄) 대신 바로 거절한다(`DisconnectedBehavior.REJECT_COMMANDS`, `RedisConfig`). 503을 받은 줄 서기가 나중에 실행되지 않게 하려는 것이다.
   다만 연결이 열린 채 Redis가 답하지 않는 경우(멈춤)에는 이미 보낸 명령을 Redis가 받아 두었다가 되살아난 뒤 실행할 수 있다. 클라이언트가 다시 보내는 것이 아니라 결과를 모르는 것이고,
   통합 테스트(`QueueRedisOutageTest`)가 이것을 확인했다. 대기열 동작은 다시 보내도 같은 결과(줄 서기는 자리 하나, 나가기·반납은 없음)라 화면의 다음 순서 확인이 실제 상태를 읽는다.
   상태 확인(`/actuator/health`)에서는 Redis를 뺀다(`management.health.redis.enabled: false`).
8. **Redis 판**: 공식 `redis:8.10.3-alpine`을 다이제스트(`sha256:7958cfbb…35c3`)로 고정한다. 2026-12-03 기준 최신 판(8.12.0)은 나온 지 일주일이라 패치가 세 번 나온 8.10을 골랐다.
   운영 Compose·로컬 Compose·통합 테스트·E2E 실행기가 같은 값을 쓰고, 백엔드 `RedisImageTest`가 네 곳이 같은지 본다.
9. **입장 인원 마이그레이션**(0613을 구현): 스키마 `V13__add_works_admission_capacity.sql`(열 `admission_capacity INTEGER NOT NULL DEFAULT 50`, 1 이상 제약, '다락방의 갈매기'를 2로),
   local·e2e 시드 `V1007__seed_work_admission_capacity.sql`(같은 UPDATE). 빈 DB에서는 V13이 작품 시드(V1005)보다 먼저 돌아 V13의 UPDATE가 바꿀 행이 없기 때문이다(E2E 초기화도 시드를 다시 돌린다).
   공연 주기 생성은 일정표(`PerformanceSchedule.Production`)의 입장 인원으로 작품을 만든다. 이미 있는 작품의 값은 바꾸지 않는다.
10. **보안 설정**: `SecurityConfig`에 `/api/performances/*/queue`를 인증 필요로 두고 공개 경로 `GET /api/performances/**`보다 앞에 둔다(R6, spec 6.17).

## 근거

- 2: 다섯 스크립트로 나누면 같은 정리·채우기 코드가 다섯 벌이 되고, 하나만 고치면 판정이 어긋난다. 동작 인자는 한 번의 실행 안에서 갈라지므로 원자성은 같다.
- 3: 주입한 시계만으로 판정한다는 원칙(루트 `CLAUDE.md` '테스트 원칙')을 청소에도 맞춘다. 운영에서는 주입한 시계가 실제 시각이라 결과가 같다.
- 4: DB 잠금을 쥔 채 Redis를 기다리지 않으려면 입장 확인이 트랜잭션 밖이어야 하고, 명세의 오류 순서(404 → R7 → 입장)를 지키려면 404·R7도 그 앞에서 봐야 한다.
  트랜잭션 안에서 404·R7을 다시 보면 뮤테이션 테스트가 죽일 수 없는 중복 코드가 된다.
- 5: 응답을 만들기 전, 커밋이 끝난 뒤가 '커밋된 뒤 반납'(spec 2.3)에 맞는다. 컨트롤러에서 하면 저장한 응답을 다시 줄 때와 가를 수 없다.
- 7: 503을 받은 사용자의 화면은 3초 뒤 다시 확인하므로, 늦게 실행된 줄 서기는 다음 확인에서 드러난다. 다시 보내지 않는다는 정책(0611의 10번)은 클라이언트의 재전송을 막는 것으로 지킨다.

## 고려했지만 고르지 않은 것

- 동작마다 스크립트 파일 하나(0611의 글자 그대로): 2의 중복.
- `EXPIREAT`(Redis 시계의 절대 시각): 3.
- 입장 확인만 트랜잭션 밖, 404·R7은 지금처럼 잠근 뒤: 오류 순서가 바뀌어(잠근 뒤 404·R7이 입장 확인보다 뒤) 명세 6.4와 어긋난다.
- Lettuce 기본(끊긴 동안 쌓기): 7.
- Redis 8.12.0: 8.

## 적용과 남은 점

- 0611은 3번(청소의 시각)과 2번(스크립트 나누기)이 이 결정으로 바뀌었고 나머지는 그대로라 상태를 두었다(결정 0557의 방식). 0613은 이 결정의 9번으로 구현했다.
- 대기 화면(#156)은 줄 서기·나가기가 503이어도 실제로는 됐을 수 있다는 점(7번)을 안다: 다음 순서 확인이 실제 상태를 읽는다.
