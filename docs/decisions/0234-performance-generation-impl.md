# 0234. 공연 주기 생성 구현: 백엔드 안의 스케줄러가 시작할 때와 매일 00:05(한국 시간)에 내일부터 7일의 공연을 채운다. 공연장·시작 시각 유니크 제약으로 건너뛴다

- 상태: 에이전트 결정
- 날짜: 2026-11-28
- 결정한 사람: 에이전트(Issue #73 '에이전트가 정하는 것': 공연 생성 방식, 스케줄러를 켜는 프로필, 며칠 앞까지·하루 회차 수·제목·가격. 시드 값이라 묻지 않았다)
- 관련: Issue [#73](https://github.com/Rasit-NP/curtain-call/issues/73), 결정 [0048](0048-venue-performance-schema.md), [0182](0182-no-queue-no-performance-registration.md),
  [0211](0211-prod-demo-data.md), [0213](0213-prod-demo-data-impl.md), [0230](0230-r7-and-performance-generation-adopted.md), [0235](0235-seed-with-performance-generation.md), spec 2.1, 2.5

## 결정

- **방식**: 메인 세션의 추천대로 백엔드 안의 스케줄러다(`performance.infra.PerformanceGenerationScheduler`).
  - 시작할 때 한 번: 모든 싱글턴 빈을 만든 뒤(`SmartInitializingSingleton`) 웹 서버가 요청을 받기 전에 돈다. 실패하면 앱이 뜨지 않는다.
  - 매일 한국 시간 00:05(`@Scheduled(cron = "0 5 0 * * *", zone = "Asia/Seoul")`).
- **켜는 프로필**: `@Profile("!test")`. local·e2e·prod·프로필 없음(local)에서 따로 설정하지 않아도 켜진다. 새 환경변수가 없다(운영 Compose #74가 더할 것이 없다).
  통합 테스트(test)는 데이터를 직접 만들므로 끈다. 생성기 서비스(`PerformanceGenerator`) 자체는 모든 프로필에 있고, 테스트와 E2E 초기화가 직접 부른다.
- **일정**(`performance.domain.PerformanceSchedule`, 순수 함수): 한국 시간으로 내일부터 7일, 공연장마다 하루 한 회차. 오늘 공연은 만들지 않는다.
  - 시각: 평일 19:30, 토·일 15:00(한국 시간). 같은 날이면 언제 정해도 같은 시각이다.
  - 작품: 공연장 id 오름차순으로 '작은 방의 햄릿'(30,000원), '다락방의 갈매기'(25,000원)를 돌려 쓴다. 공연장 이름이나 id를 가정하지 않는다(결정 0213의 남은 점).
- **중복 방지**: 스키마 마이그레이션 `V6__add_performances_venue_starts_at_unique.sql`로 (venue_id, starts_at) 유니크 제약을 더하고,
  `INSERT ... ON CONFLICT (venue_id, starts_at) DO NOTHING RETURNING id`로 넣는다. 이미 있는 공연(제목, 좌석 상태)은 건드리지 않는다.
- **좌석**: 새로 넣은 공연에만 `INSERT INTO seats ... SELECT ... FROM venue_seats WHERE venue_id = ?`로 공연장 배치를 복사한다(모두 AVAILABLE, 결정 0048).
- **트랜잭션·시계**: 한 번 실행이 한 트랜잭션이다(E2E 초기화가 부르면 그 트랜잭션에 들어간다). 현재 시각은 주입한 `Clock`으로만 얻는다. 지난 공연은 지우지 않는다.
- **로그**: 실행마다 공연장 수와 새로 만든 공연 수를 INFO로 남긴다.

## 근거

- **스케줄러를 백엔드 안에**: 배포 서버는 VM 한 대의 Docker Compose다(결정 0210). 밖의 cron이나 별도 컨테이너를 두면 #74의 배포 구성과 엮인다. 앱 안에 두면 이미지 하나로 끝난다.
- **시작할 때 요청을 받기 전에**: `ApplicationReadyEvent`는 웹 서버가 열린 뒤라 E2E가 상태 확인 직후 부르는 초기화와 겹칠 수 있다. 싱글턴을 다 만든 뒤·서버 시작 전에 돌면
  상태 확인이 UP이 되기 전에 공연이 채워진다. 운영에서 첫 배포·재시작 직후에도 목록이 빈 순간이 없다.
- **오늘 공연을 만들지 않음**: 만들자마자 곧 시작하는 공연이 목록 맨 앞에 오면, E2E가 그 공연을 고른 사이에 공연이 시작해 테스트가 날짜·시각에 따라 깨질 수 있다.
  내일부터 만들면 가장 이른 공연도 적어도 15시간 뒤(평일 19:30, 주말 15:00 기준)다.
- **7일, 하루 한 회차**: 시연에서 목록이 한 화면을 넘지 않을 만큼(공연장 2곳이면 14개)이면서 며칠을 둘러볼 수 있다. 매일 돌므로 늘 7일이 채워진다.
- **00:05**: 한국 시간 날짜가 바뀐 직후라 새로 들어온 마지막 날을 바로 채운다. 서버가 며칠 꺼져 있었어도 시작할 때 채운다.
- **유니크 제약과 ON CONFLICT**: 다시 돌거나, 시작할 때와 매일 실행이 겹치거나, 서버가 여러 대여도 DB가 중복을 막는다(JVM 안의 락을 쓰지 않는다, `backend/CLAUDE.md`).
  유니크 제약은 스키마 마이그레이션이라 초기화하지 않는 운영 DB에도 다음 배포에서 적용된다(`ProdMigrationOrderTest`, 결정 0213).
- **시드의 고정 일시와 겹치지 않는 시각**: local·e2e 시드 파일의 공연(19:00, 14:00, 20:00)과 시각이 달라, 같은 날이어도 서로를 건너뛰지 않는다.

## 고려했지만 고르지 않은 것

- 배포 서버의 cron이나 별도 컨테이너가 API·SQL을 부르기: 배포 구성(#74)과 엮이고, 공연을 만드는 API를 열면 공연 등록(범위 밖, 0182)에 가까워진다.
- `ApplicationReadyEvent`·`ApplicationRunner`로 시작할 때 실행: 위 근거(웹 서버가 이미 요청을 받는다).
- 설정값(`curtaincall.performance-generation.enabled`)으로 켜고 끄기: test만 끄면 되므로 프로필로 충분하고, 운영에 환경변수를 더하지 않는다.
- 오늘 남은 회차까지 만들기: 위 E2E 근거.
- JPA 엔티티로 저장하고 자바에서 중복 검사: 실행이 겹치면 검사와 저장 사이에 중복이 생긴다. 유니크 제약이 있으면 어차피 예외 처리가 필요하다.

## 적용과 남은 점

- 코드: `db/migration/V6__add_performances_venue_starts_at_unique.sql`, `performance.domain.PerformanceSchedule`, `performance.application.PerformanceGenerator`,
  `performance.infra.PerformanceGenerationScheduler`. 테스트: `PerformanceScheduleTest`(단위), `PerformanceGeneratorTest`(통합), `PerformanceSchemaTest`(통합),
  `PerformanceGenerationSchedulerTest`(등록 조건과 실행 시점, DB 없이), `ProdProfileTest`(prod에서 시작할 때 생성).
- 유니크 제약 때문에 같은 테스트 안에서 같은 공연장·시작 시각의 공연을 여러 개 만들던 동시성 테스트(`HoldConcurrencyTest`, `PaymentConcurrencyTest`)의
  준비 데이터를 반복마다 1초씩 다른 시각으로 바꿨다. 기대값은 바꾸지 않았다.
- `ProdProfileTest`의 '운영 DB에 공연이 없다'는 이제 맞지 않아(시작할 때 생성기가 돈다) '시연 데이터 스크립트가 공연을 넣지 않는다'로 바꾸고, 공연이 생기는지 보는 테스트를 더했다.
- 지난 공연은 쌓인다(공연장 2곳이면 1년에 약 730개). 목록은 쿼리로 거르므로 지금 규모에서는 문제가 없다. 정리는 범위 밖이다(Issue '범위 밖').
- 서버가 여러 대면 매일 실행이 대마다 돌지만 유니크 제약으로 결과는 같다.
