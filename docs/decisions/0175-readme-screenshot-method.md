# 0175. README 따라 하기와 스크린샷: 임시 compose 프로젝트의 DB와 빈 포트의 bootRun·개발 서버, Playwright로 1280×800(2배율)을 전환 효과 없이 찍는다

- 상태: 대체됨(→0511)
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #60 '에이전트가 정하는 것': 스크린샷을 찍는 방법(빈 포트와 임시 DB))
- 관련: Issue [#60](https://github.com/Rasit-NP/curtain-call/issues/60), 결정 [0161](0161-e2e-environment.md), [0162](0162-e2e-setup-impl.md), [0173](0173-readme-screenshots.md)

## 결정

- **따라 하기 환경**: README 명령을 그대로 쓰되 포트와 DB만 바꾼다. 사람이 띄우는 8080 백엔드와 개발 DB(5432)는 쓰지 않는다.
  - DB: 같은 `compose.yaml`을 다른 프로젝트 이름으로 띄우고 포트만 덮어쓴다.
    `docker compose -p curtain-call-readme60 -f compose.yaml -f <덮어쓰기 파일> up -d --wait db`. 덮어쓰기 파일은 `services.db.ports: !override ["127.0.0.1:<빈 포트>:5432"]` 한 가지다.
    끝나면 `docker compose -p curtain-call-readme60 ... down -v`로 그 프로젝트의 컨테이너와 볼륨만 지운다.
  - 백엔드: `backend/`에서 `./gradlew bootRun --args='--server.port=<빈 포트> --spring.datasource.url=jdbc:postgresql://localhost:<DB 포트>/curtaincall'`(README와 같은 `local` 프로필).
  - 프론트엔드: `frontend/`에서 `npm ci` 뒤 `CURTAINCALL_API_TARGET=http://localhost:<백엔드 포트> npm run dev -- --port <빈 포트> --strictPort`.
- **스크린샷**: 저장소 밖(세션 임시 폴더)의 Node 스크립트가 `e2e/node_modules`의 Playwright Chromium으로 찍는다. 스크립트는 저장소에 넣지 않는다.
  - 창 1280×800, 배율 2(파일은 2560×1600), 로캘 `ko-KR`, 시간대 `Asia/Seoul`. 화면 전체가 아니라 창 크기만 찍어 세 장의 크기를 같게 한다.
  - `animations: 'disabled'`로 찍고, 찍기 전에 마우스를 화면 밖(0, 0)으로 옮긴다.
  - 데이터(임시 DB를 새로 만든 직후): API로 `demo`가 '작은 방의 햄릿' 첫 회차 B5·B6을 예매하고, '다락방의 갈매기' 첫 회차에 `e2e-user1`이 B3·B4를 예매, `e2e-user2`가 D7을 선점한다.
    그다음 화면에서 `demo`로 로그인해 갈매기 회차의 C4·C5를 고르고(좌석 선택) → 선점·결제(예매 완료) → 내 예매 순서로 찍는다.
  - 파일: `docs/images/seat-select.png`, `booking-complete.png`, `my-reservations.png`.

## 근거

- compose 프로젝트를 따로 쓰면 README의 `docker compose up -d --wait db`와 같은 파일·건강 확인으로 DB를 띄워 볼 수 있다. 프로젝트 이름(`-p`)이 `compose.yaml`의 `name: curtain-call`보다 앞서
  사람의 컨테이너(`curtain-call-db-1`)와 볼륨을 건드리지 않는다. 포트 목록은 덮어쓰기 파일에서 합쳐지므로 `!override`로 바꿔야 5432를 열지 않는다(`docker compose config`로 확인).
- `bootE2eRun`(e2e 프로필)도 빈 포트와 임시 DB를 쓰지만, README가 안내하는 것은 `local` 프로필의 `bootRun`이라 그것을 그대로 따랐다. 두 프로필의 시드(`db/seed`)는 같다.
- 전환 효과: 좌석 버튼에 배경색 전환(transition)이 있어, 누른 직후 찍으면 마지막에 누른 좌석이 옅은 색으로 찍혔다. 초점을 지워도 같았고(파일이 바이트까지 같았다), `animations: 'disabled'`로 전환을 끝낸 상태로 찍자 고른 두 좌석이 같은 색이 됐다.
- 다른 관객의 좌석: 모든 좌석이 '선택 가능'이면 범례의 '선택 불가'가 화면에 보이지 않는다. 예매(B3·B4)와 선점(D7) 모두 '선택 불가'로 보인다.
  공연장은 빈자리와 가로 통로가 있는 '혜화 다락극장'(갈매기)을 골라 배치도가 공연장마다 다르다는 것이 보이게 했다.
- 시연 계정의 앞선 예매: 내 예매가 목록이라는 것이 보이도록 두 건을 둔다.
- 2배율: 고해상도 화면에서 그림을 크게 열어도 글자가 흐리지 않다. 세 장을 합쳐 약 350KB다.

## 고려했지만 고르지 않은 것

- 사람의 개발 DB와 8080·5173: Issue '완료 조건'이 쓰지 말라고 한다.
- `docker run`으로 임시 PostgreSQL 띄우기: 되지만 README의 compose 명령과 건강 확인을 따라 해 보지 못한다.
- 스크립트를 저장소에 넣기: 이 Issue는 README·스크린샷·`docs/`만 고친다. 다시 찍을 때는 이 결정의 단계로 같은 그림을 만들 수 있다.
- 배포 서버에서 찍기: 배포 서버에는 예매를 만들지 않는다(Issue '완료 조건').

## 적용과 남은 점

- 화면이 바뀌어 다시 찍을 때는 임시 DB를 새로 만든 뒤 위 데이터 순서를 따른다(같은 데이터로 두 번 돌리면 이미 팔린 좌석이라 409로 멈춘다).
