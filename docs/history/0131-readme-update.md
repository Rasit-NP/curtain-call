# #131 README 갱신: 새 기능, 측정 결과, 개발 과정, 스크린샷

- 기간: 2026-12-01
- Issue: [#131](https://github.com/Rasit-NP/curtain-call/issues/131), PR: [#135](https://github.com/Rasit-NP/curtain-call/pull/135)
- 관련 결정: [0510](../decisions/0510-readme-development-process-adopted.md)(사람), [0511](../decisions/0511-readme-screenshots-131.md)·[0512](../decisions/0512-readme-content-131.md)(에이전트).
  대체한 결정: [0172](../decisions/0172-readme-scope-run-first.md)(→0510), [0173](../decisions/0173-readme-screenshots.md)·[0175](../decisions/0175-readme-screenshot-method.md)(→0511), [0174](../decisions/0174-readme-content.md)(→0512).
  기존 [0170](../decisions/0170-readme-korean-only.md), [0211](../decisions/0211-prod-demo-data.md)를 따른다

## 배경

로드맵 [#64](https://github.com/Rasit-NP/curtain-call/issues/64) 7단계(최종 측정과 제출 준비)의 항목이다. README는 #60(PR [#94](https://github.com/Rasit-NP/curtain-call/pull/94), 2026-11-29)에서
'우선 실행 방법 위주로, 꼭 필요한 내용만'(0172) 썼고, 그 뒤 만든 작품 화면·남은 좌석 수, 예매 취소·예매 상세(R9), 선물하기(R10), 좌석 실시간 반영(R11)이 없었다.
스크린샷 세 장은 작품 화면이 생기기 전의 화면이었고, 공모전이 평가하는 개발 과정의 문서로 가는 입구도 없었다.

- 이미 정한 정책(사람, Issue 초안 승인): 한국어만(0170), 배포 주소와 시연 계정 안내는 그대로, '개발 과정' 절(검증 하네스, 결함 사례 2~3개, 측정 결과 요약 표, 문서 안내, 자세한 것은 링크).
- 에이전트가 정하는 것: 절 순서와 문구, 사례, 혼자 확인하는 방법의 문구, 스크린샷의 화면·크기·방법.
- 같은 7단계의 #130(PIT·k6 재측정, 먼저 병합)과 #132(프론트엔드 간헐 실패 테스트)와 동시에 시작했다. 측정값은 #130 보고서의 값을 옮기고, 이 Issue의 PR은 #130이 병합된 뒤 만든다.

## 진행

1. Issue, 루트 `CLAUDE.md`, 결정 0170~0175, 진행 기록 [0060](0060-readme.md), 지금 README, 영역별 `CLAUDE.md`(`backend/`, `frontend/`, `e2e/`)를 읽었다.
   워크트리 브랜치는 `origin/main`(`0cde540`)과 같아 이름만 `docs/131-readme-update`로 바꿨다.
2. 정책 질문: Issue의 '아직 정하지 않은 정책'은 없었고, 쓰는 중에도 새 정책 결정은 나오지 않았다. 혼자 확인하는 방법(다른 시연 계정의 닉네임으로 선물하기)은 Issue가 예로 든 것이고 문구는 에이전트가 정하는 것이라 묻지 않았다.
3. 적을 값을 코드에서 확인했다. 운영 시연 계정 `demo1`~`demo5`의 닉네임은 `시연관객1`~`시연관객5`(`db/demo/R__demo_users.sql`), 로컬 시드 계정은 `demo`(닉네임 '시연관객')와 E2E 계정 둘뿐이다.
   새 기능의 설명은 루트 `CLAUDE.md` '비즈니스 규칙'과 명세 1장·7.11·7.12·7.2 '실시간 반영'에 맞췄다.
4. README의 로컬 실행 명령을 따라 하며 스크린샷을 찍었다([0511](../decisions/0511-readme-screenshots-131.md)). 사람의 8080·5432를 쓰지 않으려고 포트와 DB만 바꿨다.
   - DB: `docker compose -p curtain-call-readme131 -f compose.yaml -f <덮어쓰기> up -d --wait db`(포트 50731). 건강 확인까지 몇 초.
   - 백엔드: `./gradlew bootRun --args='--server.port=50732 --spring.datasource.url=…:50731/curtaincall'`. `local` 프로필, 공연장 4곳에 공연 28개를 만들고 약 2.3초 만에 떴다(README의 '공연장 4곳, 작품 4개, 내일부터 7일'과 같다).
   - 프론트엔드: `npm ci` 뒤 `CURTAINCALL_API_TARGET=http://localhost:50732 npm run dev -- --port 50733 --strictPort`. `demo` / `demo1234` 로그인 200(닉네임 '시연관객').
   - 데이터를 API로 만든 뒤 Playwright로 데스크톱 4장·휴대폰 2장을 찍었다. 좌석 선택은 알림 연결과 맞추기를 기다린 뒤 다른 사용자가 선점해, 고른 C6이 빠지는 잡힘 안내(R11)가 새로고침 없이 뜨는 것까지 확인하고 찍었다.
   - 여섯 장을 눈으로 확인했다. 첫 시도에 모두 의도대로 찍혀 다시 찍지 않았다. 지난 그림 두 장(`booking-complete.png`, `my-reservations.png`)은 지웠다. 끝난 뒤 앱을 내리고 임시 DB를 `down -v`로 지웠다.
5. README를 고쳤다([0512](../decisions/0512-readme-content-131.md)): 소개, 스크린샷 표, '주요 기능', '바로 써 보기'의 '혼자서 확인해 보기', 로컬 실행의 두 번째 계정 안내, '개발 과정'(검증 하네스, 사례 셋, 측정 결과 표, 문서 안내).
   사례 표의 문장은 `docs/agent-log.md`의 행과 결정 0462를 다시 읽고 맞췄다. 처음 쓴 '압축 때문에 실시간 반영이 늦게 도착할 수 있다'는 결정 0462의 확인(압축해도 이벤트는 3초 안에 왔다)과 달라, '명세의 압축하지 않음 위반'으로 고쳤다.
6. README의 상대 경로 링크와 이미지 20개가 모두 있는 파일인지, PR 링크 4개(#4·#78·#80·#123)가 병합된 PR인지, 배포 주소가 200인지 확인했다.
7. 측정 결과 표는 #130 병합 전이라 '(측정 중)'으로 비워 두었다. #130이 병합되면 main을 받아 값을 채우고 PR을 만든다.
8. 2026-12-01 #130(PR [#134](https://github.com/Rasit-NP/curtain-call/pull/134))과 #132(PR [#133](https://github.com/Rasit-NP/curtain-call/pull/133))가 병합된 뒤 `origin/main`(`9a37e75`) 위로 rebase했다.
   두 목차에서 #130·#132가 더한 행(결정 0500·0520, 기록 0130·0132)과 충돌해, 번호 순서대로 합쳤다(0500 → 0510~0512 → 0520, 0130 → 0131 → 0132).
9. 측정 결과 표를 두 보고서의 '7단계 재측정(#130, 2026-12-01)' 절의 값으로 채웠다. 부하 테스트는 CI 표준 러너 값을 옮겼다.
   이 Mac 값은 다른 세션의 테스트가 함께 돌면 흔들리고(보고서의 '바쁠 때' 측정), CI 러너가 기준 측정과 같은 종류의 환경이라 비교할 수 있기 때문이다. PIT는 두 곳의 판정이 같다.
   - PIT: 점수 96.3%, 변이 465개 중 448개 감지(시간 초과 4 포함), 27개 클래스, 기준 93%, 새로 살아남은 변이 없음.
   - k6 정합성: 5xx·정해지지 않은 응답·끝난 뒤 불일치 0건, 같은 키 재결제 21건 일치, rush 101석 2.6초 매진, 확인한 SOLD 101석.
   - k6 처리량: churn 2단계 초당 750건 p95 6.0ms, 4단계 초당 1,291건 p95 538.3ms(포화).

## 판단과 근거

- 사람이 정한 것: '개발 과정' 절과 그 내용([0510](../decisions/0510-readme-development-process-adopted.md)). 0172의 '지금 넣지 않는 것' 중 개발 방식과 `docs/` 안내를 이제 넣으므로 0172를 대체했다.
- 에이전트가 정한 것:
  - 스크린샷([0511](../decisions/0511-readme-screenshots-131.md)): 새 기능마다 한 장. 실시간 반영은 정지 화면으로 보이기 어려워, 그 결과인 잡힘 안내를 찍었다. 휴대폰은 작품 화면과 티켓.
  - 구성과 사례([0512](../decisions/0512-readme-content-131.md)): 사례는 찾는 방법이 서로 다른 셋(구현 전 독립 리뷰, 먼저 쓴 검사의 실패, 환경 차이와 재발 방지 검사).
    혼자 확인하는 방법에는 시크릿 창 안내를 넣었다. 같은 브라우저의 탭은 로그인을 함께 써서, 적지 않으면 두 번째 계정으로 로그인할 때 첫 창의 계정이 바뀐다.
  - 다시 재는 명령(`mutation`, `load-full`)은 README에 적지 않았다. 보고서에 있고, 이 세션에서 돌리면 같은 기기의 #130 측정을 흔든다.

## 실패와 수정

- 사례 표의 과장: 진행 5번. 기록을 다시 읽어 고쳤다. 제품 결함이 아니라 `docs/agent-log.md`에는 적지 않았다.

## 결과

사람이 PR [#135](https://github.com/Rasit-NP/curtain-call/pull/135)를 PR CI `verify`가 통과한 뒤 2026-12-01 17:08(한국 시간)에 main에 병합했다(병합 커밋 `24e602a`). main CD([실행 46604222643](https://github.com/Rasit-NP/curtain-call/actions/runs/46604222643))의 `verify`가 통과하고 `deploy`가 배포했다(바뀐 이미지가 없어 다시 띄운 컨테이너는 없음).
병합한 내용: docs: README 갱신 — 새 기능(작품 화면·남은 좌석, 예매 취소·상세, 선물하기, 좌석 실시간 반영), 측정 결과, 개발 과정, 스크린샷.

이 절은 처음에 없었다. 병합 뒤 [#136](https://github.com/Rasit-NP/curtain-call/issues/136)에서 더했다.
