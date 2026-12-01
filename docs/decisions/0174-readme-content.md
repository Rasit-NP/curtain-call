# 0174. README 내용 구성: 바로 써 보기 → 로컬 실행 → 검증. 준비물은 JDK 17 이상(앱은 Java 21 툴체인), Node.js 24.16.0, Docker로 적는다

- 상태: 대체됨(→0512)
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #60 '에이전트가 정하는 것': 문단 구성과 문장, 명령 예시, 사전 준비 도구와 버전 표기)
- 관련: Issue [#60](https://github.com/Rasit-NP/curtain-call/issues/60), 결정 [0017](0017-java21-toolchain.md), [0022](0022-nvmrc-exact.md), [0036](0036-seed-accounts.md),
  [0161](0161-e2e-environment.md), [0170](0170-readme-korean-only.md), [0172](0172-readme-scope-run-first.md)(범위), [0211](0211-prod-demo-data.md)

## 결정

- **순서**: 제목과 한 줄 소개 → 스크린샷 표 → '바로 써 보기'(배포 주소, 시연 계정) → '로컬에서 실행'(준비물, 1. 내려받고 DB 띄우기, 2. 백엔드, 3. 프론트엔드, 4. 접속, 끄기) → '검증'.
  심사자가 가장 먼저 할 일(배포된 사이트에서 써 보기)을 위에 두고, 로컬 실행은 그 아래에 순서대로 둔다.
- **바로 써 보기**: 주소 `https://curtain-call.cloud`(GitHub 환경 `production`의 변수 `DEPLOY_DOMAIN`), 시연 계정 `demo1`~`demo5` / `demo1234`.
  두 줄을 더한다: 결제는 모의 결제라 돈이 나가지 않는다(명세 6.7.2), 같은 계정을 여러 사람이 함께 쓸 수 있고 한 계정은 공연 하나에 4석까지라(R2) 막히면 다른 계정·공연을 고른다.
- **준비물과 버전**:
  - JDK는 'JDK 17 이상(Gradle 실행용), 앱은 Java 21로 빌드하고 없으면 Gradle이 내려받는다'로 적는다. Gradle 래퍼 9.9.2는 JDK 17 이상에서 돌고,
    빌드는 툴체인 Java 21(`backend/build.gradle`)이며, `backend/settings.gradle`의 foojay 플러그인이 없는 JDK를 내려받는다.
  - Node.js는 루트 `.nvmrc`의 `24.16.0`과 npm, nvm을 쓰면 루트에서 `nvm use`.
  - Docker는 Compose 포함(개발 DB, 통합 테스트, E2E). 쓰는 포트 5432·8080·5173을 한 줄로 적는다.
- **명령**: `docker compose up -d --wait db`(`compose.yaml` 머리말과 같다), `backend/`에서 `./gradlew bootRun`(프로필을 주지 않으면 `local`), `frontend/`에서 `npm ci` → `npm run dev`.
  로컬 시연 계정은 `demo` / `demo1234`(결정 0036). 끄는 법은 `Ctrl+C`와 `docker compose down`이고, `-v`(데이터 삭제)는 적지 않는다.
- **검증**: `verify.sh quick`·전체·`e2e` 세 명령에 한 줄 설명을 붙이고, E2E가 실행마다 임시 환경을 띄워 로컬 앱을 꺼 두지 않아도 된다는 것과 로그 위치만 적는다.
- **적지 않는 것**: E2E 계정(Issue '이미 정한 정책'), 실제 비밀값, 배포 절차(`docs/deploy.md`가 맡는다), CI·CD 설명, `docs/` 안내(0172의 '지금 넣지 않는 것').

## 근거

- 적은 버전·명령·주소·계정은 이 Issue의 워크트리에서 코드로 확인했다(`.nvmrc`, `backend/build.gradle`·`settings.gradle`·`gradle-wrapper.properties`, `compose.yaml`,
  `application.yml`, `frontend/vite.config.ts`, `db/seed/V1000__seed_users.sql`, `db/demo/R__demo_users.sql`, `scripts/verify.sh` 사용법).
- 'JDK 21'로만 적으면 JDK 17·25가 있는 사람도 따로 설치해야 하는 것처럼 읽힌다. 실제로는 Gradle을 돌릴 JDK만 있으면 툴체인이 21을 찾거나 내려받는다.
- 공유 계정 안내: 배포 서버는 초기화하지 않으므로(결정 0211) 앞사람이 한 계정으로 한 공연에 4석을 예매해 두면 다음 사람은 `HOLD_LIMIT_EXCEEDED` 안내를 보게 된다. 처음 보는 사람이 결함으로 오해하지 않게 한 줄로 적는다.

## 고려했지만 고르지 않은 것

- 준비물을 'JDK 21'로만 적기: 위 근거.
- 시작 전에 포트가 비어 있는지 확인하는 명령(`lsof` 등)까지 적기: 꼭 필요한 내용만 쓴다는 범위(0172)에 맞지 않아 쓰는 포트만 한 줄로 적었다.

## 적용과 남은 점

- Java 21이 없을 때 Gradle이 내려받는 경로는 이 기계에서 실행해 보지 않았다(이 기계에는 JDK 21이 설치돼 있어 그것을 썼다). 설정(foojay 플러그인, 툴체인)으로 확인했다.
- 새 검증 명령이 생기면(예: #91의 부하 테스트) README '검증'에 더한다.
