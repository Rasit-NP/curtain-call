# 0273. 포스터 주소 저장: 공연 행의 poster_url(같은 출처 경로만 받는 CHECK), 공연 주기 생성은 작품의 경로를 함께 넣고, 이미 있는 공연은 V8이 제목으로 채운다

- 상태: 에이전트 결정
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #83 '에이전트가 정하는 것': 포스터 주소를 저장하는 곳, 공연 주기 생성과 시드가 그 값을 넣는 방법)
- 관련: Issue [#83](https://github.com/Rasit-NP/curtain-call/issues/83), [#84](https://github.com/Rasit-NP/curtain-call/issues/84), 결정 [0048](0048-venue-performance-schema.md),
  [0234](0234-performance-generation-impl.md), [0235](0235-seed-with-performance-generation.md), [0270](0270-signup-nickname-poster-adopted.md), spec 2.1, 2.5, 5장

## 결정

- **저장 곳**: 공연 테이블의 `poster_url VARCHAR(200)` 열(`V8__add_performances_poster_url.sql`). 없으면 NULL이고 응답은 `"posterUrl": null`이다(항목은 빠지지 않는다).
- **같은 출처 경로만**: CHECK `poster_url ~ '^/[A-Za-z0-9][A-Za-z0-9._/-]*$'`. `/` 다음 첫 글자가 영문·숫자라 `//host`(다른 출처)와 `/\host`(브라우저가 `//host`로 읽는다)를
  막고, `https://…`, 상대 경로, 빈 값, 공백·쿼리도 막는다.
- **공연 주기 생성**: 작품(`PerformanceSchedule.Production`)이 제목·가격과 함께 포스터 경로를 갖고, 생성기가 공연을 넣을 때 함께 넣는다.
  '작은 방의 햄릿' → `/posters/small-room-hamlet.svg`, '다락방의 갈매기' → `/posters/attic-seagull.svg`(사람이 정한 값, 결정 0270).
- **이미 있는 공연**: V8이 열을 더한 직후 제목으로 채운다(위 두 제목만, 그 밖은 NULL). 배포 서버에 포스터 없이 만들어진 앞으로의 공연과 사람의 개발 DB의 공연이 여기서 채워진다.
  공연 주기 생성은 이미 있는 공연을 건너뛰므로(결정 0234) 생성기로는 채워지지 않는다.
- **local·e2e 시드**: 새 시드 파일 `V1004__seed_performance_posters.sql`이 `V1002`의 고정 일시 공연을 제목으로 채운다. 빈 DB에서는 `V1002`가 V8보다 뒤에 돌기 때문이다.
- 엔티티 `Performance.posterUrl`은 `@Nullable`이다. 응답 `PerformanceSummaryResponse`(목록, 선점, 내 예매, 결제의 예매)와 `PerformanceDetailResponse`가 함께 준다.

## 근거

- 공연은 회차를 따로 모델링하지 않고(루트 `CLAUDE.md`) 제목·가격을 공연 행마다 가진다. 포스터도 같은 자리(공연 행)에 두면 생성기가 제목·가격과 같은 방식으로 넣고,
  응답은 엔티티 값을 그대로 쓴다. 작품 테이블을 새로 두는 것은 이 Issue의 범위(응답에 주소 하나)에 비해 크다.
- 제목으로 응답 때 계산(코드의 제목 → 경로 표)하면 마이그레이션이 없지만, 응답 값이 저장된 공연이 아니라 코드의 표에 달려 제목을 바꾸면 포스터가 조용히 사라진다.
  저장하면 공연을 만든 때의 값이 남는다.
- CHECK: 화면이 이 값을 그대로 `<img src>`에 넣는다. 정책이 '같은 출처의 경로'이므로 DB가 그 계약을 지키게 했다. 지금은 서버가 넣는 값뿐이라 비용이 없다.

## 고려했지만 고르지 않은 것

- 작품(Production) 테이블과 공연의 외래 키: 위 근거(범위). 공연 등록이 범위 밖이라 작품을 바꾸는 길도 없다.
- 코드에서 제목으로 계산: 위 근거.
- 시드 파일 `V1002` 고치기: main에 병합된 마이그레이션이라 금지.

## 적용과 남은 점

- 코드: `db/migration/V8__add_performances_poster_url.sql`, `db/seed/V1004__seed_performance_posters.sql`, `Performance`, `PerformanceSchedule`, `PerformanceGenerator`,
  `PerformanceSummaryResponse`, `PerformanceDetailResponse`.
- 테스트: `PerformanceApiTest`(목록·상세의 posterUrl, 없으면 null), `HoldApiTest`·`HoldQueryAndReleaseApiTest`·`ReservationApiTest`·`PaymentApiTest`(공연 요약의 posterUrl),
  `PerformanceSchemaTest`(CHECK), `PerformanceScheduleTest`·`PerformanceGeneratorTest`(작품별 경로), `PerformanceSeedTest`(모든 시드 공연),
  `ProdProfileTest`(운영 생성 공연), `ProdMigrationOrderTest`(이미 있는 공연).
- 결제를 같은 멱등 키로 다시 요청하면 처음 응답을 그대로 돌려준다(R5). 이 변경 전에 저장된 결제 응답에는 `posterUrl`이 없다. 화면은 없는 값을 `null`처럼 다루면 된다(4단계 화면 Issue).
- 포스터 파일(`frontend/public/posters/*.svg`)은 #84가 만든다. 파일이 없으면 이미지가 깨지므로 두 Issue가 같은 경로를 쓴다.
