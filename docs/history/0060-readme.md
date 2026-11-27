# #60 README: 실행 방법, 시연 계정

- 기간: 2026-11-28 ~
- Issue: [#60](https://github.com/Rasit-NP/curtain-call/issues/60), PR: 아직 없음
- 관련 결정: 정책 답을 받은 뒤 `0170`부터 더한다. 기존 [0011](../decisions/0011-dev-db-credentials.md), [0017](../decisions/0017-java21-toolchain.md),
  [0022](../decisions/0022-nvmrc-exact.md), [0036](../decisions/0036-seed-accounts.md), [0161](../decisions/0161-e2e-environment.md),
  [0162](../decisions/0162-e2e-setup-impl.md)를 따른다

## 배경

로드맵 [#13](https://github.com/Rasit-NP/curtain-call/issues/13)의 6단계(마무리) 두 번째 항목이다. 루트 `README.md`는 제목 한 줄(`# curtain-call`)뿐이다.
공모전 제출물을 처음 보는 사람이 README만 보고 앱을 띄워 시연 계정으로 예매해 볼 수 있게 한다.

- 선행인 #59(E2E 첫 설정, PR [#63](https://github.com/Rasit-NP/curtain-call/pull/63))가 병합돼, E2E는 실행마다 임시 DB와 빈 포트로 백엔드·프론트엔드를 새로 띄운다.
  `compose.yaml`에는 `name: curtain-call`이 생겼고, `verify.sh e2e`는 개발 DB를 띄우지 않는다.
- 이미 정한 정책: 시연용 계정(demo)의 아이디와 비밀번호를 README에 적는다(명세 2.5, 결정 0036). 실제 비밀값과 배포 주소는 쓰지 않는다.
- 아직 정하지 않은 정책: README에 담을 범위와 언어(1번), 화면 스크린샷(2번). README 본문을 쓰기 전에 이 세션에서 묻는다.

## 진행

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
