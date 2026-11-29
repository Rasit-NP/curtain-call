# 0331. 작품 스키마와 옮기기: works(제목 유일), performances.work_id(NULL 허용), V9가 이미 있는 회차를 제목별로 옮기고 공연 행의 제목·포스터 열은 남긴다

- 상태: 에이전트 결정
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #96 '에이전트가 정하는 것': 스키마(작품 제목의 유일성 등), 마이그레이션 방식, 클래스 구조, 쿼리)
- 관련: Issue [#96](https://github.com/Rasit-NP/curtain-call/issues/96), 결정 [0013](0013-flyway-out-of-order-local.md), [0048](0048-venue-performance-schema.md), [0211](0211-prod-demo-data.md),
  [0213](0213-prod-demo-data-impl.md), [0234](0234-performance-generation-impl.md), [0272](0272-seed-nicknames.md), [0273](0273-poster-url-storage.md), [0330](0330-works-adopted.md)(정책), spec 2.1, 2.5

## 결정

- **작품 테이블** `works`(`V9__create_works.sql`): `id`, `title VARCHAR(200) NOT NULL`, `poster_url VARCHAR(200)`.
  - 제목은 유일하다(`uk_works_title`). 공백 문자만으로 된 제목은 막는다(`title ~ '[^[:space:]]'`).
  - 포스터 주소는 같은 출처의 경로이거나 NULL이다. CHECK는 공연 행의 것(V8, 결정 0273)과 같다.
- **공연이 작품을 가리킨다**: `performances.work_id BIGINT REFERENCES works (id)`와 인덱스. **NOT NULL을 걸지 않는다.**
  빈 DB(local·e2e)에서는 Flyway가 V9 뒤에 시드 `V1002`(main에 병합돼 고칠 수 없음)를 돌리는데, 이 시드는 작품 없이 공연을 넣는다.
  공연을 넣는 길(공연 주기 생성, 시드, V9)은 모두 `work_id`를 넣고, 시드·운영 프로필·생성기 테스트가 작품 없는 공연이 없는지 본다(V7의 닉네임과 같은 사정, 결정 0272).
- **이미 있는 회차 옮기기(V9)**: 제목마다 작품 하나를 만들고 공연을 제목으로 잇는다.
  - 작품의 포스터는 그 제목의 회차 중 포스터가 있는 가장 최근(id가 가장 큰) 회차의 것이다.
  - 작품 id는 그 제목의 첫 회차(id) 순서로 매긴다. 공연 주기 생성이 공연장 순서대로 만든 순서와 같아, 첫 회차가 같은 시각인 작품의 순서(작품 id)가 공연장 순서와 맞는다.
- **공연 행의 `title`·`poster_url` 열은 지우지 않고, 값도 지우지 않는다.** `title`의 NOT NULL만 풀고, 두 열에 '쓰지 않는다'는 주석(`COMMENT ON COLUMN`)을 단다. 앱은 두 열을 읽지도 쓰지도 않는다.
- **시드 `V1005__seed_performance_works.sql`**(local·e2e): `work_id`가 없는 공연을 V9와 같은 방법으로 작품에 잇는다. 빈 DB에서 V1002·V1004 뒤에 돈다.
  사람의 개발 DB처럼 V9가 이미 옮긴 DB에서는 할 일이 없다.
- **공연 주기 생성**: 작품을 제목으로 찾고, 없으면 제목·포스터로 만든다(`INSERT ... ON CONFLICT (title) DO NOTHING` 뒤에 따로 `SELECT`). 있는 작품은 건드리지 않는다.
  공연은 `work_id`와 가격만 넣는다.
- **엔티티**: `Work`(`performance.domain`). `Performance`는 `work`(LAZY, `optional = false`)를 가지고, `getTitle()`·`getPosterUrl()`은 작품의 값을 돌려준다.
  공연을 읽는 쿼리 세 개는 공연장과 함께 작품도 읽고, 이름을 `findUpcomingWithVenueAndWork`·`findWithVenueAndWorkById`·`findAllWithVenueAndWorkByIdIn`으로 바꿨다.
- **테스트 도우미** `TestPerformances`: `createPerformance(제목, …)`는 그 제목의 작품을 찾거나 만들어 잇는다(같은 제목인데 포스터가 다르면 실패). 작품을 직접 만드는 `createWork`, `createPerformanceOfWork`를 더했다.

## 근거

- **제목 유일**: 공연 주기 생성과 V9가 작품을 제목으로 찾는다. 같은 제목의 작품이 둘이면 목록에 같은 제목의 카드가 둘 나오고, 생성기가 어느 작품을 쓸지 정할 수 없다. 작품 등록 기능이 없어(결정 0182) 제약이 막을 정상 사례가 없다.
- **공백 검사**: 처음에는 공연 행의 `btrim(title) <> ''`를 그대로 옮겼는데, 스키마 테스트의 탭(`\t`) 사례가 통과하지 못했다. `btrim`은 공백(스페이스)만 지운다. 새 테이블이라 바로 고쳤다. 공연 행의 제약은 이 Issue 범위가 아니라 그대로다.
- **NOT NULL을 걸지 못하는 까닭**: local·e2e는 out-of-order를 켜고(결정 0013) 시드와 스키마 마이그레이션이 한 이력을 쓴다. 빈 DB에서는 버전 순서대로 V9 → V1000~V1006이 돈다.
  V1002를 고칠 수 없으므로 V9 시점에 NOT NULL을 걸면 V1002가 실패하고 앱이 뜨지 않는다. 트리거로 채우는 방법은 숨은 동작이 되어 고르지 않았다.
- **옛 열을 남기는 까닭**: 빈 DB에서 V1002는 `performances.title`에, V1004는 `performances.poster_url`에 쓴다. 열을 지우면 두 시드가 실패한다.
  값을 남기면, 배포가 실패해 서버가 직전 판으로 되돌아가도(서버의 `rollback`, docs/deploy.md) 이전 판의 앱이 이미 있던 회차의 제목·포스터를 그대로 읽는다.
  이전 판의 Flyway는 적용된 V9를 '미래 마이그레이션'으로 무시하고, 엔티티가 읽는 열도 그대로 있다.
- **포스터를 고르는 방법**: 배포 서버의 회차는 생성기가 작품마다 같은 경로를 넣어(결정 0273) 실제로는 갈리지 않는다. 포스터가 없는 회차가 섞여도 작품이 포스터를 잃지 않고,
  여러 경로가 섞이면 가장 최근 코드가 넣은 값을 따르게 했다.
- **넣기와 읽기를 나눔**: `WITH ins AS (INSERT … RETURNING id) SELECT … UNION SELECT id FROM works …` 한 문장은, 같은 제목을 넣는 다른 실행이 먼저 커밋하면 그 행을 기다린 뒤 넣지 않지만
  같은 문장의 읽기는 시작할 때의 스냅샷이라 그 행을 보지 못해 id를 얻지 못한다. 다음 문장(READ COMMITTED)은 커밋된 행을 본다.
- **위임 게터**: 공연 요약·상세·선점·결제·내 예매 응답이 `performance.getTitle()`·`getPosterUrl()`을 쓴다. 작품에서 오게 하면 응답 코드를 고치지 않고 모양을 그대로 둔다(Issue: `PerformanceSummary` 모양 그대로).
- **쿼리 이름**: 작품을 함께 읽지 않으면 open-in-view를 끈 상태에서 트랜잭션 밖의 응답 변환이 지연 로딩 예외를 낸다. 이름이 읽는 것을 그대로 말하게 했다.

## 고려했지만 고르지 않은 것

- `work_id NOT NULL` + `V1002`를 위한 BEFORE INSERT 트리거(제목으로 작품을 찾거나 만듦): DB 무결성은 강해지지만 시드 한 파일 때문에 운영 DB에 숨은 동작이 영원히 남는다.
- 공연 행의 `title`·`poster_url` 열 지우기: 위 근거(시드 실패).
- 공연 주기 생성이 공연 행의 `title`·`poster_url`도 계속 쓰기(되돌리기 대비): 같은 값을 두 곳에 두게 되고, 옛 열을 읽는 코드가 없어 쓸 까닭이 약하다.
- 공연 행의 제목을 작품 제목에 거는 외래 키(`performances.title REFERENCES works (title)`): V1002가 그대로 돌지만, 작품 id가 아니라 제목으로 잇는 낯선 구조가 되고 공연 행에 제목이 계속 남는다.
- 작품을 생성기가 아니라 시드·운영 시연 데이터(`R__`)로 넣기: 작품 정의가 SQL 두 곳과 코드(가격, 일정)로 나뉜다.

## 적용과 남은 점

- 코드: `db/migration/V9__create_works.sql`, `db/seed/V1005__seed_performance_works.sql`, `Work`, `Performance`, `PerformanceRepository`, `PerformanceGenerator`,
  `HoldService`·`PaymentService`·`ReservationQueryService`(쿼리 이름만).
- 테스트: `WorkSchemaTest`, `ProdMigrationOrderTest`('배포 서버에 이미 있는 회차는 … 옮겨지고'), `PerformanceGeneratorTest`, `PerformanceSeedTest`, `ProdProfileTest`, `TestDataResetApiTest`.
- 옛 열은 V1002·V1004가 시드에 있는 한 지울 수 없다. 시드를 정리하는 일(예: 새 시드 체계)은 이 Issue 범위 밖이다.
