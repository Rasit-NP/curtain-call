# #60 README: 배포 주소, 시연 계정, 실행 방법, 스크린샷

- 기간: 2026-11-28 ~ 2026-11-29 (2026-11-28 프론트엔드 UI 개선 뒤로 보류, 2026-11-29 다시 시작)
- Issue: [#60](https://github.com/Rasit-NP/curtain-call/issues/60), PR: [#94](https://github.com/Rasit-NP/curtain-call/pull/94)
- 관련 결정: [0170](../decisions/0170-readme-korean-only.md)·[0171](../decisions/0171-readme-after-ui-improvement.md)(1차, 사람),
  [0172](../decisions/0172-readme-scope-run-first.md)·[0173](../decisions/0173-readme-screenshots.md)(2차, 사람),
  [0174](../decisions/0174-readme-content.md)·[0175](../decisions/0175-readme-screenshot-method.md)(2차, 에이전트).
  기존 [0011](../decisions/0011-dev-db-credentials.md), [0017](../decisions/0017-java21-toolchain.md),
  [0022](../decisions/0022-nvmrc-exact.md), [0036](../decisions/0036-seed-accounts.md), [0161](../decisions/0161-e2e-environment.md),
  [0162](../decisions/0162-e2e-setup-impl.md), [0211](../decisions/0211-prod-demo-data.md), [0235](../decisions/0235-seed-with-performance-generation.md)를 따른다

## 배경

로드맵 [#13](https://github.com/Rasit-NP/curtain-call/issues/13)의 6단계(마무리) 두 번째 항목이다. 루트 `README.md`는 제목 한 줄(`# curtain-call`)뿐이다.
공모전 제출물을 처음 보는 사람이 README만 보고 앱을 띄워 시연 계정으로 예매해 볼 수 있게 한다.

- 선행인 #59(E2E 첫 설정, PR [#63](https://github.com/Rasit-NP/curtain-call/pull/63))가 병합돼, E2E는 실행마다 임시 DB와 빈 포트로 백엔드·프론트엔드를 새로 띄운다.
  `compose.yaml`에는 `name: curtain-call`이 생겼고, `verify.sh e2e`는 개발 DB를 띄우지 않는다.
- 이미 정한 정책: 시연용 계정(demo)의 아이디와 비밀번호를 README에 적는다(명세 2.5, 결정 0036). 실제 비밀값과 배포 주소는 쓰지 않는다.
- 아직 정하지 않은 정책: README에 담을 범위와 언어(1번), 화면 스크린샷(2번). README 본문을 쓰기 전에 이 세션에서 묻는다.

2026-11-29 다시 시작할 때의 상황:

- 로드맵 1(#13)은 닫혔고, 이 Issue는 로드맵 2 [#64](https://github.com/Rasit-NP/curtain-call/issues/64)의 4단계 항목이 됐다. 화면 개편(#89, PR #90)까지 병합·배포돼,
  메인 세션에서 사람이 승인한 새 본문으로 Issue를 다시 열었다. 같은 4단계의 k6 부하 테스트(#91), E2E 회원가입 시나리오(#92)와 별도 워크트리 세션에서 동시에 진행한다.
- 그사이 배포 서버(AWS Lightsail, Caddy, 같은 출처 `/api`)가 생겨 main 병합마다 CD가 배포한다. 새 본문의 '이미 정한 정책': 한국어만(0170), 배포 주소와 스크린샷을 넣는다,
  시연 계정은 배포 서버 `demo1`~`demo5` / `demo1234`(0211)와 로컬 `demo` / `demo1234`(0036), E2E 계정과 실제 비밀값은 적지 않는다.
- 아직 정하지 않은 정책은 그대로 1번(범위)과 2번(스크린샷: 어떤 화면을 어느 기기로 몇 장, 어디에)이다.

## 진행

### 1차(2026-11-28): 정책 질문과 보류

1. Issue #60, 루트·영역별 `CLAUDE.md`, 두 목차, 결정 0036·0161·0162, PR #63을 읽었다.
   워크트리 브랜치는 `origin/main`(`fcb751f`)과 같아 이름만 `docs/60-readme`로 바꿨다.
2. README에 적을 사실을 코드에서 확인했다(정책 답에 기대지 않는 것만).
   - Java: Gradle 툴체인이 21(`backend/build.gradle`), JDK 21이 없으면 foojay 플러그인이 내려받는다(`backend/settings.gradle`). Gradle 래퍼는 9.9.2.
   - Node: `.nvmrc`의 24.16.0. 프론트엔드·E2E 모두 npm(`package-lock.json`).
   - DB: `compose.yaml`의 `db`(PostgreSQL 17, `127.0.0.1:5432`, 개발 전용 접속 정보). 띄우는 명령은 파일 머리말대로 `docker compose up -d --wait db`.
   - 백엔드: 프로필을 주지 않으면 `local`(`application.yml`)이고 개발 DB에 붙어 마이그레이션·시드를 넣는다. 포트는 기본값 8080.
   - 프론트엔드: Vite 개발 서버(기본 5173)가 `/api`를 `http://localhost:8080`으로 넘긴다(`CURTAINCALL_API_TARGET`으로 바꿀 수 있음).
   - 시연 계정: `demo` / `demo1234`(`db/seed/V1000__seed_users.sql`). 시드 공연은 3개, 공연장 2곳.
   - 검증: `./scripts/verify.sh quick`·전체·`e2e`. E2E는 Docker만 있으면 의존성과 Chromium을 스스로 설치한다.
3. 이 기계의 상태: 사람의 개발 DB 컨테이너(`curtain-call-db-1`)가 `127.0.0.1:5432`에 떠 있고, 확인할 때 8080·5173에는 아무것도 없었다.
   사람이 언제든 IntelliJ로 8080에 백엔드를 띄울 수 있으므로, README 따라 하기 확인은 다른 포트와 임시 DB로 한다.
4. README 본문을 쓰기 전에 '아직 정하지 않은 정책' 1번(범위와 언어)과 2번(스크린샷)을 선택지·추천·근거와 함께 한 번에 물었다(아래 '정책 결정(사람)').
5. 사람이 언어는 '한국어만'을 골랐고, 범위 질문에는 "아직 프론트엔드가 기능만 작동하는 수준 아닌가, 기능만 작동하는 프론트엔드는 원하지 않는다"고 답했다.
   스크린샷은 지금 화면 모양으로는 넣지 않겠다고 하고, UI 개선 뒤에 이 Issue를 하는 게 나은지 물었다.
6. 에이전트는 지금 진행하고 스크린샷만 UI 개선 Issue로 넘기는 것을 추천했다. 실행 명령·포트·계정·검증 명령은 화면 모양과 상관없고,
   두 작업은 고치는 파일이 달라 동시에 진행할 수 있기 때문이다. 순서(지금 진행 / UI 개선 뒤로 미룸)와, 지금 진행할 때의 범위를 다시 물었다.
7. 사람이 'UI 개선 뒤로 미룸'을 골랐다. 범위 답은 '실행 방법만'이었지만, 미룬다면 아무거나 골라도 되고 다시 시작할 때 다시 묻겠다고 한 질문이라 확정으로 보지 않았다.
8. 여기서 멈췄다. README 본문, 따라 하기 확인, `verify.sh` 전체, PR은 하지 않았다. 받은 답을 결정 0170·0171과 이 기록에 남기고 `verify.sh harness`로 목차를 확인했다.
   UI 개선 Issue 등록과 로드맵 #13의 순서 변경은 메인 세션이 맡으므로 이 세션에서 하지 않았다. 브랜치는 푸시하지 않았다.

### 2차(2026-11-29): 다시 시작

9. 새 본문의 Issue, 루트·영역별 `CLAUDE.md`, 결정 목차와 0036·0161·0162·0211·0213·0240, 명세 2.5, `docs/deploy.md`를 읽었다.
   새 워크트리의 브랜치를 `origin/main`(`7d2c8f8`) 위에서 `docs/60-readme-guide`로 바꾸고, `docs/60-readme`(다른 워크트리에 체크아웃돼 있어 건드리지 않음)의 1차 커밋 둘을 cherry-pick했다.
   결정 목차에서 그사이 생긴 0180~0302 행과 충돌해, 0170·0171 두 줄을 번호 순서 자리(0163과 0180 사이)에 넣어 풀었다.
10. 1차 '진행' 2번의 사실을 지금 코드에서 다시 확인했다.
    - 그대로인 것: Gradle 툴체인 Java 21과 foojay 플러그인, Gradle 래퍼 9.9.2, `.nvmrc` 24.16.0, `compose.yaml`의 `db`(PostgreSQL 17, `127.0.0.1:5432`, `docker compose up -d --wait db`),
      기본 프로필 `local`과 포트 8080, Vite 개발 서버의 `/api` 프록시(기본 `http://localhost:8080`, `CURTAINCALL_API_TARGET`), 로컬 시연 계정 `demo` / `demo1234`, `verify.sh`의 quick·전체·`e2e`.
    - 바뀐 것: 시드 파일의 공연 3개는 일시가 지나 목록에서 빠지고, 서버가 뜰 때 공연 주기 생성이 공연장 2곳에 내일부터 7일치 공연을 만든다(결정 0235). 계정에 닉네임이 생겼다(`demo`는 '시연관객').
      운영 시연 계정 `demo1`~`demo5`가 `db/demo/R__demo_users.sql`에 있다. 배포 주소는 GitHub 환경 `production`의 변수 `DEPLOY_DOMAIN`(`curtain-call.cloud`)이다. `verify.sh`에 `mutation`이 생겼다.
    - 이 기계: JDK 25(Microsoft)와 JBR 21이 있어 툴체인은 JBR 21을 썼다. 사람의 개발 DB 컨테이너가 5432에 떠 있었고 8080·5173은 비어 있었다. 다른 세션의 Testcontainers 컨테이너도 돌고 있었다.
11. 배포 서버를 확인했다: `https://curtain-call.cloud/` 200(text/html), `/api/performances` 200, `demo1` / `demo1234` 로그인 200(닉네임 '시연관객1'). 예매·선점은 만들지 않았다.
12. README 본문을 쓰기 전에 1번(범위)과 2번(스크린샷)을 상황·선택지·추천·근거와 함께 한 번에 물었다(아래 '정책 결정(사람)'의 세 번째 표).
    범위는 "우선은 실행 방법을 위주로, 마감 전까지 새 기능과 기술 개선이 있을 예정이니 꼭 필요한 내용만"([0172](../decisions/0172-readme-scope-run-first.md)),
    스크린샷은 '핵심 3장(데스크톱만)'([0173](../decisions/0173-readme-screenshots.md))이었다.
13. README 명령을 이 워크트리에서 순서대로 따라 했다. 사람의 8080 백엔드와 개발 DB(5432)를 쓰지 않으려고 포트와 DB만 바꿨다([0175](../decisions/0175-readme-screenshot-method.md)).
    - DB: 같은 `compose.yaml`을 프로젝트 이름 `curtain-call-readme60`으로, 포트만 `127.0.0.1:50704`로 덮어써 `up -d --wait db`. 건강 확인까지 약 3초.
    - 백엔드: `./gradlew bootRun --args='--server.port=50705 --spring.datasource.url=jdbc:postgresql://localhost:50704/curtaincall'`. `local` 프로필, Java 21.0.11,
      마이그레이션·시드 13개를 넣고 공연 14개를 만든 뒤 약 2초 만에 떴다.
    - 프론트엔드: `npm ci` 뒤 `CURTAINCALL_API_TARGET=http://localhost:50705 npm run dev -- --port 50706 --strictPort`. `/`와 `/api/performances` 모두 응답했다.
    - 브라우저에서 `demo` / `demo1234` 로그인(헤더 '시연관객님') → '작은 방의 햄릿' 첫 회차의 B5·B6 선택 → '좌석 선택 완료'(선점) → '결제하기' → '예매 완료' → 내 예매에 그 예매가 보이는 것까지 확인했다.
      README의 실행 방법에서 결함은 나오지 않았다.
14. 스크린샷 세 장을 Playwright로 1280×800(2배율)에 찍어 `docs/images/`에 두었다(0175). 첫 번째 시도에서 마지막에 누른 좌석이 옅게 찍혀 다시 찍었다(아래 '실패와 수정').
    다시 찍을 때마다 임시 DB를 `down -v`로 지우고 새로 띄웠다.
15. 받은 답과 에이전트 결정으로 README를 쓰고, 결정 0172~0175와 두 목차, 이 기록을 고쳤다.
16. PR 전에 `origin/main`을 받았다. 같은 4단계의 #92(E2E 회원가입, PR #93)가 병합돼 있어 그 위로 rebase했다. 두 목차는 충돌 없이 합쳐졌고 검증 명령은 바뀌지 않았다.
    #91(k6)은 아직 병합 전이라 README '검증'은 세 명령 그대로 두고, #91이 나중에 병합되면 README에 명령을 더하도록 공유 메모를 남겼다.
    `./scripts/verify.sh` 전체가 통과했다(E2E 12개).
17. PR [#94](https://github.com/Rasit-NP/curtain-call/pull/94)를 만들고 `/code-review low`로 리뷰했다. 지적은 없었다. CI 결과는 PR에서 확인한다.

## 정책 결정(사람)

Issue의 '아직 정하지 않은 정책'을 README 본문을 쓰기 전에 물었다. 처음 물은 것과 답:

| 질문 | 선택지(처음이 추천) | 답 |
|---|---|---|
| 1번 범위 | 제출물 첫 화면(소개·예매 흐름·R1~R6 요약·기술 스택·에이전트 개발 방식, 자세한 것은 `docs/` 링크) / 실행 방법만 / 자세히(API 목록·화면 설명·구성 그림까지) | 답 대신 프론트엔드 수준을 문제로 들었다 |
| 1번 언어 | 한국어만 / 한국어 + 영어 요약 / 한국어·영어 전체 | 한국어만([0170](../decisions/0170-readme-korean-only.md)) |
| 2번 스크린샷 | 핵심 3장(좌석 선택·예매 완료·내 예매, `docs/images/`) / 흐름 4장(공연 목록 포함) / 넣지 않음 | 지금 화면으로는 넣지 않는다. UI 개선 뒤에 이 Issue를 하는 게 나은지 물었다 |

두 번째로 물은 것과 답:

| 질문 | 선택지(처음이 추천) | 답 |
|---|---|---|
| 순서 | 지금 진행(스크린샷은 UI 개선 Issue로) / UI 개선 뒤로 미룸 | UI 개선 뒤로 미룸([0171](../decisions/0171-readme-after-ui-improvement.md)) |
| 지금 진행할 때의 범위 | 제출물 첫 화면 / 실행 방법만 | 실행 방법만(미루는 경우라 확정 아님. 다시 시작할 때 묻는다) |

2차(2026-11-29)에 물은 것과 답:

| 질문 | 선택지(처음이 추천) | 답 |
|---|---|---|
| 1번 범위 | 제출물 첫 화면(소개·스크린샷·바로 써 보기·예매 흐름·R1~R8 요약·기술 스택·로컬 실행·검증·에이전트 개발 방식과 `docs/` 링크, 약 150~200줄) / 실행 방법·시연 계정 중심(약 80줄) / 더 자세히(API 목록·구성 그림까지, 약 300줄) | "우선은 실행 방법 위주로, 꼭 필요한 내용만"([0172](../decisions/0172-readme-scope-run-first.md)). 마감 전에 새 기능과 기술 개선이 이어지기 때문 |
| 2번 스크린샷 | 흐름 4장(데스크톱 공연 목록·좌석 선택·예매 완료·내 예매) + 휴대폰 2장 / 핵심 3장(데스크톱 좌석 선택·예매 완료·내 예매) / 대표 2장(데스크톱·휴대폰 좌석 선택). 모두 `docs/images/`에 PNG | 핵심 3장(데스크톱만)([0173](../decisions/0173-readme-screenshots.md)) |

## 다시 시작할 때(1차에서 남긴 메모)

- 프론트엔드 UI 개선이 병합된 `origin/main` 위로 이 브랜치(`docs/60-readme`)를 옮기고, '진행' 2번의 사실(도구 버전, 명령, 포트, 시연 계정)을 다시 확인한다.
- 범위(1번)와 스크린샷(2번)을 다시 묻는다. 언어는 한국어만으로 정했다(0170).
- 남은 완료 조건: README 작성, README 명령 따라 하기 확인(사람의 8080·5432와 다른 포트와 임시 DB), `./scripts/verify.sh` 전체, PR, `/code-review low`.

2차에서 이 메모대로 했다. 브랜치는 옮기는 대신 새 워크트리의 `docs/60-readme-guide`에 두 커밋을 cherry-pick했다(진행 9번).

## 판단과 근거

- 사람이 정한 것: 한국어만(0170), UI 개선 뒤에 진행(0171), 범위는 우선 실행 방법 위주·꼭 필요한 것만(0172), 스크린샷은 데스크톱 3장(0173).
  Issue 새 본문의 '이미 정한 정책'(배포 주소, 두 가지 시연 계정, E2E 계정과 비밀값은 적지 않음)도 사람이 정했다.
- 에이전트가 정한 것(Issue '에이전트가 정하는 것'):
  - 내용 구성([0174](../decisions/0174-readme-content.md)): 바로 써 보기 → 로컬 실행 → 검증 순서. 준비물은 'JDK 17 이상(Gradle 실행), 앱은 Java 21로 빌드하고 없으면 Gradle이 내려받는다'로 적었다.
    'JDK 21'로만 적으면 다른 판의 JDK가 있는 사람도 따로 설치해야 하는 것처럼 읽히기 때문이다. 같은 계정을 여러 사람이 쓰다 4석 한도(R2)에 막힐 수 있어 한 줄로 안내했다.
  - 따라 하기와 스크린샷 방법([0175](../decisions/0175-readme-screenshot-method.md)): README가 안내하는 `local` 프로필의 `bootRun`을 그대로 쓰려고 `bootE2eRun` 대신
    다른 이름의 compose 프로젝트로 임시 DB를 띄웠다. 배치도에 '선택 불가'와 빈자리·가로 통로가 보이게, 다른 관객의 좌석을 E2E 계정으로 미리 잡고 '혜화 다락극장' 회차를 골랐다.

## 실패와 수정

- 스크린샷의 좌석 색: 첫 번째로 찍은 좌석 선택 그림에서 고른 두 좌석 중 마지막에 누른 C5가 C4보다 옅었다.
  처음에는 버튼에 남은 초점 표시로 보고 찍기 전에 초점을 지웠지만, 새로 찍은 파일이 바이트까지 같아 원인이 아니었다.
  스타일을 읽어 보니 좌석 버튼에 배경색 전환(transition)이 있어, 누른 직후에 찍으면 색이 바뀌는 도중이었다. Playwright의 `animations: 'disabled'`로 전환을 끝낸 상태로 찍자 두 좌석의 색이 같아졌다.
  앱의 결함이 아니라 찍는 시점의 문제라 코드는 고치지 않았고 `docs/agent-log.md`에도 적지 않았다.

## 결과

사람이 PR [#94](https://github.com/Rasit-NP/curtain-call/pull/94)를 PR CI `verify`가 통과한 뒤 2026-11-29 07:40(한국 시간)에 main에 병합했다(병합 커밋 `c915c62`). main CD([실행 46197819279](https://github.com/Rasit-NP/curtain-call/actions/runs/46197819279))의 `verify`가 통과하고 `deploy`가 배포했다(바뀐 이미지가 없어 다시 띄운 컨테이너는 없음).
병합한 내용: docs: README — 배포 주소·시연 계정, 로컬 실행, 검증 명령, 화면 스크린샷.

이 절은 처음에 없었다. 병합 뒤 [#136](https://github.com/Rasit-NP/curtain-call/issues/136)에서 더했다.
