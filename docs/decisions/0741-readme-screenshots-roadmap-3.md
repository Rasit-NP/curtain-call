# 0741. README 스크린샷(로드맵 3): 데스크톱 6장(작품 화면·대기 표시·좌석 선택·예매 상세의 QR 코드·선물 창의 나눠 선물·직원 입장 완료)과 휴대폰 2장(티켓 QR 코드·직원 화면의 거절). e2e 프로필 백엔드와 빈 포트의 개발 서버에서 Playwright로 찍는다

- 상태: 에이전트 결정
- 날짜: 2026-12-08
- 결정한 사람: 에이전트(Issue [#184](https://github.com/Rasit-NP/curtain-call/issues/184) '에이전트가 정하는 것': 새로 찍을 스크린샷과 찍는 방법, 화면 데이터)
- 관련: Issue [#184](https://github.com/Rasit-NP/curtain-call/issues/184), 결정 [0511](0511-readme-screenshots-131.md)(이 결정이 대체), [0175](0175-readme-screenshot-method.md), [0705](0705-check-in-test-matrix-and-docs.md)(시험 회차)

## 결정

- **화면과 파일**(`docs/images/`, PNG)
  - 데스크톱(창 1280×800, 배율 2): `works.png`(작품 화면, 32/40석), `queue-waiting.png`(대기 표시 '내 앞에 2명', R12), `seat-select.png`(잡힘 안내, R11),
    `reservation-detail.png`(티켓 카드와 입장 QR 코드, R14), `gift-dialog.png`(선물 창 2단계의 보내는 좌석·내게 남는 좌석, R10), `staff-check-in.png`(직원 화면의 입장 완료, R15)
  - 휴대폰(창 390×844, 배율 2, 터치): `mobile-reservation-detail.png`(티켓의 QR 코드), `mobile-staff-check-in.png`(같은 표를 다시 보낸 '이미 입장한 표입니다')
  - `mobile-works.png`는 지운다(작품 화면은 데스크톱 그림이 있고, 휴대폰 자리는 로드맵 3의 화면에 쓴다).
- **README 배치**: 데스크톱 여섯은 세 줄짜리 2열 표, 휴대폰 둘은 그 아래 2열 표에 폭 300px.
- **찍는 곳**: 입장 처리는 공연 당일에만 되고 새 DB에는 오늘 회차가 없어, e2e 프로필의 시험 회차 API(`POST /api/test-support/check-in-performance`, 오늘 23:59)를 쓰려고
  `./gradlew bootE2eRun --args='--server.address=127.0.0.1 --server.port=<빈 포트>'`(실행마다 임시 DB·Redis)와 `CURTAINCALL_API_TARGET`을 준 Vite 개발 서버(빈 포트)에서 찍었다.
  시드는 local과 같다. 사람의 8080·5432·5173·6379는 쓰지 않았고, 운영·스테이징 서버에서 찍거나 그 데이터를 바꾸지 않았다.
  README의 로컬 실행 순서(compose의 `db`·`redis` → `bootRun` → `npm run dev`)는 따로 임시 compose 프로젝트(`curtain-call-readme184`, 빈 포트)로 따라 해 확인하고 `down -v`로 지웠다.
- **찍는 방법**: 저장소 밖(세션 임시 폴더)의 Node 스크립트가 `e2e/node_modules`의 Playwright Chromium으로 찍는다. 로캘 `ko-KR`, 시간대 `Asia/Seoul`, `animations: 'disabled'`, 마우스는 (0, 0). 스크립트는 저장소에 넣지 않는다.
- **데이터**(초기화 직후, API로)
  - '작은 방의 햄릿' 첫 회차: `e2e-user1` C3~C6 예매, `e2e-user2` D1·D2 선점, `demo` B5·B6 예매 → 작품 화면 32/40석.
  - '다락방의 갈매기' 첫 회차: `e2e-user1` B3·B4 예매, `e2e-user2` D7 선점. 화면에서 `demo`로 C4·C5·C6을 고르고 2.5초 뒤 `e2e-user2`가 C6을 선점해 잡힘 안내를 띄운다.
  - '다락방의 갈매기' 둘째 회차(입장 인원 2): `e2e-user1`·`e2e-user2`가 줄 서서 입장, 가입시킨 두 사용자가 기다림 → `demo`의 대기 표시 '내 앞에 2명'.
  - 시험 회차(오늘 23:59): `demo` A3~A6 예매(티켓·선물 창), `e2e-user1` B1·B2 예매(직원이 예매번호로 입장 처리, 휴대폰에서 같은 번호로 다시 → 이미 입장).
  - 선물 창은 받는 분 닉네임 `시연관객2`(임시 DB에 가입시킴, README '혼자서 확인해 보기'와 같은 값)로 2단계까지만 간다(보내지 않음).
- 화면에 보이는 값은 시드의 시연·직원 닉네임, 공연 정보, 서버가 무작위로 만든 예매번호와 임시 DB의 입장 코드(QR 코드)뿐이다. 비밀값과 실제 개인정보는 없다.

## 근거

- 로드맵 3의 네 기능(대기열, 좌석 골라 선물하기, 입장 QR 코드, 직원 입장 처리)이 그림 한 장씩에 보이게 했다. 실시간 반영은 예전처럼 잡힘 안내 한 장이다.
- 직원 화면의 카메라 영상은 헤드리스 브라우저에서 진짜처럼 찍을 수 없어(가짜 장치의 시험 무늬), 예매번호로 보낸 결과를 찍었다. 카메라 흐름은 README 글과 시연 동영상이 맡는다.
- 휴대폰 두 장은 관객(티켓)과 직원(입장 처리)이 실제로 휴대폰으로 쓰는 화면이다.
- 결제 화면은 로컬이 가짜 결제창이라 운영(토스 결제창)과 달라 찍지 않았다.

## 고려했지만 고르지 않은 것

- local 프로필(`bootRun`)에서 찍고 오늘 회차를 SQL로 넣기: 시험 회차 API가 같은 일을 시드 규칙대로 한다.
- 가짜 카메라로 카메라 화면 찍기: E2E의 가짜 카메라는 테스트용 주입이라 따로 붙여야 하고, 정지 화면으로는 읽는 동작이 보이지 않는다.
