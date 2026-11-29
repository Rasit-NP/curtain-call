# 0332. 작품별 공연 목록 구현: 공연 목록과 같은 쿼리를 작품별로 묶고, 공개 경로는 GET /api/works 하나만, 뮤테이션 측정 대상은 그대로

- 상태: 에이전트 결정
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #96 '에이전트가 정하는 것': 클래스 구조, 쿼리. 바깥에서 보이는 동작은 [0330](0330-works-adopted.md))
- 관련: Issue [#96](https://github.com/Rasit-NP/curtain-call/issues/96), 결정 [0031](0031-security-paths-and-error-dispatch.md), [0201](0201-pit-target-classes.md), [0233](0233-r7-impl.md),
  [0236](0236-pit-targets-r7.md), [0274](0274-pit-targets-r8.md), [0331](0331-works-schema-migration.md), spec 3.1, 6.12

## 결정

- **쿼리 하나, 자바에서 묶기**: `PerformanceQueryService.findUpcomingWorks()`가 공연 목록과 같은 쿼리(`findUpcomingWithVenueAndWork(now)`: `startsAt > now`, 시작 시각·id 오름차순, 공연장·작품을 함께 읽음)로
  시작하지 않은 회차를 읽고, 그 순서 그대로 작품 id별로 나눈다. 그래서 작품마다 회차 순서가 명세대로이고 첫 회차가 가장 이른 회차다.
  작품은 (첫 회차의 시작 시각, 작품 id)로 다시 정렬한다. 결과는 `UpcomingWork(work, performances)` 목록이다.
- **응답**: `WorkController`(`GET /api/works`), `WorkSummaryResponse`, `WorkPerformanceResponse`(모두 `performance.api`). 작품 엔티티를 그대로 내보내지 않는다.
- **공개 경로**: 보안 설정에 `GET /api/works` 한 경로만 더한다(`/api/works/**`가 아님). 그 아래 경로는 없고, 토큰 없이 부르면 다른 비공개 경로처럼 401이다.
- **패키지**: 작품은 공연의 일부로 보고 `performance` 기능 안에 둔다(`performance.domain.Work`, 위 API 클래스). 새 기능 패키지(`work`)를 만들지 않는다.
- **뮤테이션 측정 대상은 그대로 19개다.** 작품별 묶기와 R7 시각 넘기기는 이미 대상인 `PerformanceQueryService`에 있고, 작품 게터는 대상인 `Performance`에 있다.
  `Work`(값만 담는 엔티티), `UpcomingWork`·응답 DTO·컨트롤러는 0201의 기준대로 뺀다.

## 근거

- **같은 쿼리**: R7의 경계(`startsAt > now`)가 공연 목록과 한 곳(JPQL)에 있다. 작품별로 따로 쿼리를 두면 경계를 두 번 지켜야 한다(결정 0233이 판정을 한 곳에 둔 이유와 같다).
  회차는 앞으로 7일·공연장 4곳이라 수십 개라서 한 번 읽어 묶어도 가볍다.
- **다시 정렬하는 까닭**: 처음 나온 순서로 묶으면 첫 회차가 같은 시각인 작품의 순서가 회차 id 순서가 된다. 명세는 작품 id 순서다. 테스트(`WorkApiTest`)는 회차 id가 작은 쪽이 작품 id가 큰 경우를 만들어 이 차이를 잡는다(정렬을 빼자 실패).
- **경로 하나만**: 공개 경로는 메서드까지 정해 필요한 만큼만 연다(결정 0031). `/api/works/**`로 열면 없는 경로가 토큰 없이 404가 되어, 인증이 필요한 경로의 없는 경로는 401이 먼저라는 명세 3.1과 어긋나는 범위가 늘어난다.
  `GET /api/performances/**`가 넓게 열린 것은 상세(`/{performanceId}`)가 있어서다.
- **측정 대상**: 0201·0236·0274의 기준('규칙의 허용·거부를 정하거나 규칙의 오류 코드를 낸다')으로 보면 바뀐 R7 코드는 이미 대상 클래스 안에 있다. 대상을 바꾸지 않아 이전 점수와 그대로 비교할 수 있다.

## 고려했지만 고르지 않은 것

- 작품 쿼리(`select w from Work w join fetch …`)에서 회차를 컬렉션으로 읽기: 작품 엔티티에 회차 목록을 두어야 하고, 컬렉션 fetch join에서 회차를 거르고 정렬하는 것이 공연 목록 쿼리와 따로 생긴다.
- SQL에서 작품 순서까지 정하기(창 함수 `min(starts_at) over (partition by work_id)`로 정렬): 한 번에 끝나지만 쿼리가 공연 목록과 달라져 R7 경계가 두 곳이 된다.
- 묶기를 순수 함수 클래스(`UpcomingWorks.group`)로 빼기: 단위 테스트하기 쉽지만, 측정 대상이 아닌 클래스로 옮겨지거나 대상을 하나 더 늘려야 한다. 지금 크기에서는 서비스에 둔다.
- `/api/works/**` 공개: 위 근거.

## 적용과 남은 점

- 코드: `PerformanceQueryService.findUpcomingWorks`, `UpcomingWork`, `WorkController`, `WorkSummaryResponse`, `WorkPerformanceResponse`, `SecurityConfig`.
- 테스트: `WorkApiTest`(모양, 묶기, 두 순서, 빈 목록, R7 경계와 회차가 모두 시작한 작품, R6 공개 경로·메서드·아래 경로·잘못된 토큰).
- 뮤테이션(2026-11-29, 로컬 `verify.sh mutation`): 264개 중 248개를 죽여 93.9%(기준 93% 통과). 새 변이 6개는 모두 죽었고 남은 16개는 #83 측정과 같다(`docs/mutation-testing.md`).
- 되돌림 확인: 목록 경계를 `>=`로(R7 테스트 4개 실패), 작품 목록이 현재 시각 대신 1970년을 넘기게(3개 실패), 작품 id 정렬을 빼(1개 실패) 확인하고 원래대로 돌렸다.
