# #96 작품별 공연 목록(백엔드): 작품 테이블과 GET /api/works, 기존 회차 옮기기

- 기간: 2026-11-29
- Issue: [#96](https://github.com/Rasit-NP/curtain-call/issues/96), PR: [#98](https://github.com/Rasit-NP/curtain-call/pull/98)
- 짝 Issue: [#97](https://github.com/Rasit-NP/curtain-call/issues/97)(작품별 공연 목록 화면, 다른 워크트리 세션에서 동시에 진행)
- 관련 결정: [0330](../decisions/0330-works-adopted.md)(사람), [0331](../decisions/0331-works-schema-migration.md)~[0333](../decisions/0333-works-seed.md)(에이전트). 기존 [0213](../decisions/0213-prod-demo-data-impl.md), [0233](../decisions/0233-r7-impl.md)~[0235](../decisions/0235-seed-with-performance-generation.md), [0273](../decisions/0273-poster-url-storage.md), [0286](../decisions/0286-poster-files-impl.md)을 따른다

## 배경

- 로드맵 2(#64)의 '4단계 다음(선택): 작품별 공연 목록' 항목이다. 서버에는 '작품'이 없고 공연(회차) 행마다 제목과 포스터 주소를 따로 가진다.
  배포 사이트의 공연 목록은 회차마다 카드 하나라 같은 두 작품이 7번씩 나온다(공연장 2곳, 내일부터 7일, 공연장마다 하루 한 회차, 카드 14장).
- 사람이 2026-11-29 메인 세션에서 정한 것(Issue '이미 정한 정책'): 작품을 서버 데이터로 두고(작품 테이블, 회차가 작품을 가리킴), 작품 정보는 제목과 포스터뿐이며
  장소와 가격은 회차에 둔다. 작품은 가장 이른 회차순이다. 배포 서버에 이미 있는 회차도 새 마이그레이션으로 옮긴다.
  `GET /api/works`의 모양(`WorkSummary`, `WorkPerformance`)과 순서가 들어간 Issue 본문 초안을 사람이 그대로 승인했다.
- #97은 이 Issue 본문의 API로 MSW를 만들어 동시에 진행하고, 이 Issue가 병합된 뒤 PR을 만든다. 포스터 파일(`frontend/public/posters/`)은 이 Issue가 맡는다.

## 진행

1. Issue #96·#97, 루트·`backend/`·`frontend/`·`e2e/`의 `CLAUDE.md`, 결정 목차와 관련 결정(0048, 0182, 0201·0236·0274, 0211·0213, 0230·0233~0235, 0270·0273, 0284·0286),
   명세 2.1·2.5·4·5·6.2, 공연 코드(`Performance`, `PerformanceRepository`, `PerformanceSchedule`, `PerformanceGenerator`, `PerformanceQueryService`), 마이그레이션 V2·V6~V8,
   시드(`db/seed`), 운영 시연 데이터(`db/demo`), 운영 마이그레이션 순서 테스트, E2E·k6가 공연을 고르는 방법을 읽었다.
   `origin/main`(`1bd292d`, #95 병합 뒤)에서 브랜치를 `feat/96-works-backend`로 바꿨다.
2. 설계에서 가장 먼저 걸린 것은 **빈 DB의 마이그레이션 순서**였다. local·e2e는 시드와 스키마 마이그레이션이 한 Flyway 이력을 쓰고 out-of-order를 켠다(결정 0013).
   빈 DB에서는 V1~V9 다음에 시드 V1000~가 돌기 때문에, main에 병합된 시드 V1002(공연을 `title`과 함께 넣음)와 V1004(공연 행의 `poster_url`을 채움)가 새 V9 **뒤에** 돈다.
   - 그래서 V9에서 공연 행의 `title`·`poster_url` 열을 지우면 두 시드가 실패하고, `work_id`에 NOT NULL을 걸면 V1002가 실패한다. 둘 다 앱이 뜨지 않는다.
   - #83의 V7(닉네임)이 같은 사정으로 NULL을 허용하고 시드 V1003으로 채웠다. 같은 방법을 골랐다: `work_id`는 NULL 허용, 시드 V1005가 V1002의 공연을 작품에 잇는다.
     공연을 넣는 길(공연 주기 생성, 시드, V9, 테스트 도우미)은 모두 `work_id`를 넣고 테스트가 작품 없는 공연이 없는지 본다(결정 [0331](../decisions/0331-works-schema-migration.md)).
   - 옛 열은 지우지 않고 값도 남겼다. 배포가 실패해 서버가 직전 판으로 되돌아가면 이전 판의 앱이 그 열을 읽는다(이전 판의 Flyway는 적용된 V9를 '미래 마이그레이션'으로 무시한다).
   - 트리거로 `work_id`를 채워 NOT NULL을 거는 방법도 검토했지만, 시드 한 파일 때문에 운영 DB에 숨은 동작이 남아 고르지 않았다.
3. 배포 서버의 회차를 옮기는 방법: 제목마다 작품 하나, 포스터는 그 제목의 회차 중 포스터가 있는 가장 최근 회차의 것, 작품 id는 첫 회차 순서.
   작품 id 순서를 정한 까닭은 `GET /api/works`가 첫 회차가 같은 시각이면 작품 id로 정렬하기 때문이다. 배포 서버는 공연장 두 곳의 회차가 매일 같은 시각이라, 첫 회차(id) 순서로 매기면 공연장 순서(햄릿 → 갈매기)와 맞는다.
4. API 구현은 공연 목록과 같은 쿼리(R7 경계 `startsAt > now`)를 작품별로 묶고 (첫 회차 시각, 작품 id)로 다시 정렬했다(결정 [0332](../decisions/0332-works-api-impl.md)).
   공개 경로는 `GET /api/works` 하나만 열었다. 뮤테이션 측정 대상은 바꾸지 않았다(바뀐 R7 코드가 이미 대상인 `PerformanceQueryService`·`Performance` 안에 있다).
5. 시드 값을 정했다(결정 [0333](../decisions/0333-works-seed.md)). 생성기는 공연장마다 작품 하나를 돌려 쓰므로 작품만 늘리면 앞의 둘만 쓰인다. 작품을 4개로, 공연장을 4곳으로 늘리고
   새 공연장과 새 작품을 목록 **뒤에** 더해 배포 서버의 이미 있는 공연장의 작품이 바뀌지 않게 했다. 새 공연장의 배치는 E2E 시나리오 5(360px 가로 스크롤, 360×640에서 스크롤해야 하는 길이)가
   공연장마다 돌므로 칸 수 8칸 이하, 격자 5줄 이상으로 잡았다.
6. **실패하는 테스트를 먼저 썼다.** `WorkApiTest`(새), `WorkSchemaTest`(새), `PosterFilesTest`(새), `ProdMigrationOrderTest`의 옮기기 테스트, 생성기·일정·시드·운영 프로필·E2E 초기화 테스트의 작품 부분.
   테스트가 컴파일될 만큼만 골격(작품 테이블과 엔티티, 작품 목록 접근자)을 두고 돌리자 23개가 기대한 이유로 실패했다(`/api/works` 없음, 회차가 작품을 가리키지 않음, 생성기가 작품을 만들지 않음, 작품이 둘뿐 등).
   - 예상 밖의 실패 하나: 작품 제목의 공백 검사를 공연 행의 `btrim(title) <> ''`에서 그대로 옮겼더니 탭만 있는 제목(`\t`)이 통과했다. `btrim`은 공백(스페이스)만 지운다.
     새 테이블이라 `title ~ '[^[:space:]]'`로 고쳤다. 공연 행의 같은 제약은 이 Issue 범위가 아니라 그대로 두었다.
7. 구현했다: V9(작품 테이블, `work_id`, 옮기기, 옛 열 주석), V1005·V1006 시드, `R__demo_venues.sql`(공연장 두 곳), `Work` 엔티티, `Performance`(작품을 가리키고 제목·포스터 게터는 작품의 값),
   공연 쿼리 세 개(작품을 함께 읽고 이름을 바꿈), 생성기(작품을 제목으로 찾거나 만들고 공연에 `work_id`), `findUpcomingWorks`, 응답 DTO와 컨트롤러, 보안 설정의 공개 경로.
   백엔드 단위·통합 테스트(통합 478개)가 모두 통과했다. 남은 실패는 포스터 파일 테스트 하나였고, 새 작품 두 개의 포스터를 그린 뒤 통과했다.
8. 포스터 두 장을 기존 양식(600×800, 위쪽 장면, 아래쪽 라틴 제목 띠)으로 그렸다. 브라우저로 보니 `THREE SISTERS`가 테두리에 너무 붙어 글자 크기를 48에서 44로 줄였다.
9. **되돌림 확인**(R7과 순서):
   - 목록 쿼리 경계 `startsAt > :now`를 `>=`로: `StartedPerformanceApiTest` 1개와 `WorkApiTest`의 R7 테스트 3개가 실패했다.
   - 작품 목록이 현재 시각 대신 1970년을 넘기게: `WorkApiTest`의 R7 테스트 3개가 실패했다.
   - 작품 정렬에서 '같은 시각이면 작품 id'를 빼: 순서 테스트 1개가 실패했다.
   - 원래대로 돌린 뒤 모두 통과했다.
10. `./scripts/verify.sh mutation`: 264개 중 248개를 죽여 93.9%(기준 93% 통과, 4분 44초). 새 변이 6개는 모두 죽었고 남은 16개는 #83 측정과 같은 분류다(`docs/mutation-testing.md`).
11. 문서: 명세 2.1(작품 엔티티)·2.5(시드와 공연 주기 생성)·4장·5장(`WorkSummary`, `WorkPerformance`)·6.12(`GET /api/works`)·8장(작품 정보·작품 등록은 만들지 않음),
    대응표, 결정 0330~0333, `backend/CLAUDE.md`(공개 경로, 공연 행의 옛 열), `frontend/CLAUDE.md`(포스터 줄), README(시연 데이터), `docs/load-testing.md`(rush 좌석 수가 110석에서 101석으로 바뀜).
    #97 세션에 넘길 내용(시드 값, `backend/` 밖에서 고친 파일)은 공유 메모 폴더에 남겼다.
12. `origin/main`에 새 커밋이 없었다(#97은 아직 PR 전). 로컬 `./scripts/verify.sh` 전체(하네스 → 백엔드 → 프론트엔드 → E2E → 부하 검사)가 통과했다.
    E2E 시나리오 5(360px 가로 스크롤, 360×640의 아래 고정 바)는 공연장마다 돌므로 새 공연장 두 곳의 배치도 이때 확인됐고, 시나리오 6(포스터)은 작품 4개의 포스터를 실제로 불러왔다.
13. PR [#98](https://github.com/Rasit-NP/curtain-call/pull/98)을 열었다. 작품 제목 검사의 결함(탭)을 `docs/agent-log.md`에 적었다.
14. `/code-review medium`: 병합을 막는 지적은 없었고 nit 3개가 나왔다.
    - '같은 시각이면 id 오름차순' 테스트가 정렬의 `p.id asc`를 빼도 잡는지: 빼고 돌려 보니 `PerformanceApiTest`·`WorkApiTest`의 순서 테스트가 **통과했다.** main의 방식(작은 id 행의 제목을 바꿔 다시 씀)으로 돌려도,
      id를 정해 큰 id를 먼저 넣어도 통과했다. 정렬 열과 같은 인덱스 `ix_performances_starts_at_id (starts_at, id)`가 있어 DB가 같은 시각을 늘 id 순서로 주는 것으로 보인다.
      데이터만으로는 이 누락을 드러낼 수 없어 테스트는 바꾸지 않았다(되돌림 확인 목록에서도 이 항목은 '확인할 수 없음'이다. #35부터 있던 테스트다).
    - 결제가 작품 없는(`work_id` NULL) 공연에서 404가 아니라 500이 되는 것, 새 공연장 시드(V1006)에 `ON CONFLICT`가 없는 것: 지금 데이터를 넣는 길로는 생기지 않아 고치지 않았다(결정 0331에 불변식을 적었다).
15. CI: 첫 실행은 Maven Central이 `429 Too Many Requests`를 돌려줘 Gradle 플러그인 의존성을 받지 못해 백엔드 단계가 설정에서 실패했다(코드와 관계없음, 로컬 전체 검증은 통과).
    실패한 잡만 다시 돌려 [실행 46235913084](https://github.com/Rasit-NP/curtain-call/actions/runs/46235913084) 시도 2가 통과했다(잡 4분 12초).

## 결과

- PR [#98](https://github.com/Rasit-NP/curtain-call/pull/98): 작품 테이블과 `GET /api/works`, 배포 서버의 회차를 작품으로 옮기는 V9, 작품 4개·공연장 4곳. 로컬 전체 검증과 CI 통과, 뮤테이션 93.9%.
- 병합 뒤에도 배포 사이트의 공연 목록 화면은 회차마다 카드 하나(28장)다. 작품별 카드는 #97이 병합돼야 보인다.
- 사람이 PR [#98](https://github.com/Rasit-NP/curtain-call/pull/98)을 PR CI `verify`가 통과한 뒤 2026-11-29 16:12(한국 시간)에 main에 병합했다(병합 커밋 `7a61817`). main CD([실행 46236905203](https://github.com/Rasit-NP/curtain-call/actions/runs/46236905203))의 `verify`가 늦게 끝나는 사이 #97 병합 커밋(`041fde1`, 이 커밋을 포함)이 먼저 배포돼, `deploy`는 순서 꼬임 확인(결정 0244)대로 건너뛰었다. 이 변경은 `041fde1` 배포로 서버에 올라갔다. 이 줄은 병합 뒤 [#136](https://github.com/Rasit-NP/curtain-call/issues/136)에서 더했다.

## 배운 점

- 시드와 스키마 마이그레이션이 한 Flyway 이력을 쓰면, main에 병합된 시드가 빈 DB에서 새 마이그레이션 **뒤에** 돈다. 열을 지우거나 NOT NULL을 거는 마이그레이션은 이 순서부터 확인해야 한다.
- 되돌림 확인은 '테스트가 있다'를 '테스트가 잡는다'로 바꾼다. 같은 시각의 id 정렬처럼, 인덱스가 결과 순서를 대신 정해 데이터로는 확인할 수 없는 보장도 있다는 것을 이번에 알았다.

