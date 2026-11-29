# 0330. 작품별 공연 목록: 작품을 서버 데이터로 두고(제목·포스터, 장소·가격은 회차), GET /api/works는 작품을 첫 회차순으로, 배포 서버의 회차도 옮긴다

- 상태: 채택
- 날짜: 2026-11-29
- 결정한 사람: 사람(2026-11-29 메인 세션. Issue #96 '이미 정한 정책'과 'API' 초안을 그대로 승인)
- 관련: Issue [#96](https://github.com/Rasit-NP/curtain-call/issues/96), [#97](https://github.com/Rasit-NP/curtain-call/issues/97), 로드맵 2 [#64](https://github.com/Rasit-NP/curtain-call/issues/64),
  결정 [0182](0182-no-queue-no-performance-registration.md), [0211](0211-prod-demo-data.md), [0230](0230-r7-and-performance-generation-adopted.md), [0270](0270-signup-nickname-poster-adopted.md),
  [0331](0331-works-schema-migration.md)~[0333](0333-works-seed.md), spec 2.1, 2.5, 4장, 5장, 6.12

## 결정

- 작품을 서버 데이터로 둔다. 작품 테이블(제목, 포스터)을 두고 회차(공연)가 작품을 가리킨다.
- 작품 정보는 제목과 포스터뿐이다. 소개, 러닝타임, 관람 연령은 더하지 않는다. 장소와 가격은 지금처럼 회차에 둔다.
- 배포 서버에 이미 있는 회차도 새 마이그레이션으로 옮긴다(배포 서버의 DB는 초기화하지 않는다, 결정 0211).
- 작품은 가장 이른 회차순이다.
- API `GET /api/works`(공개): `200 OK`, `WorkSummary[]`.

  ```text
  WorkSummary     { id, title, posterUrl, performances: WorkPerformance[] }
  WorkPerformance { id, startsAt, venue, price }
  ```

  - `performances`는 시작하지 않은 회차(R7, 현재 시각 < `startsAt`)만, `startsAt` 오름차순(같으면 `id` 오름차순)이다.
  - 작품은 첫 회차의 `startsAt` 오름차순(같으면 작품 `id` 오름차순)이다. 시작하지 않은 회차가 없는 작품은 넣지 않는다. 없으면 `[]`.
  - `posterUrl` 규칙은 지금과 같다(같은 출처 경로이거나 `null`).
- `GET /api/performances`와 `PerformanceSummary`의 모양은 그대로다. `title`·`posterUrl` 값은 작품에서 온다.
- 화면(작품 카드 안의 회차 버튼)은 #97이 맡는다. 작품 화면(`/works/:id`)과 달력은 우선 만들지 않는다.

## 근거

메인 세션에서 사람이 정했다. 배포 사이트의 공연 목록이 회차마다 카드 하나라 같은 두 작품이 7번씩 나왔다(카드 14장).

## 고려했지만 고르지 않은 것

메인 세션에서 다뤘다(작품 정보 더하기, 작품 화면과 달력 등). 이 Issue 세션에서는 다시 고르지 않았다.

## 적용과 남은 점

- 스키마·마이그레이션은 [0331](0331-works-schema-migration.md), API 구현은 [0332](0332-works-api-impl.md), 시드(작품 4개, 공연장 4곳)는 [0333](0333-works-seed.md)(모두 에이전트 결정).
- 작품 등록과 작품 정보 더하기는 명세 8장 '만들지 않는 것'에 적었다.
