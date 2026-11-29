# E2E 규칙

## 구성

- `e2e/`는 독립된 npm 패키지다. Playwright(TypeScript)와 Chromium만 쓰고, Node 버전은 루트 `.nvmrc`를 따른다.
  TypeScript 컴파일러는 타입 검사(`npm run typecheck`)에만 쓴다. Playwright는 타입을 검사하지 않고 읽는다.
- E2E는 실행마다 이 체크아웃의 백엔드·프론트엔드·임시 DB를 새로 띄우고, 끝나면 내린다(결정 0161).
  사람이 띄운 서버(8080·5173)와 개발 DB(compose `db`, 5432)는 쓰지도 건드리지도 않는다.
- `playwright.config.ts`가 127.0.0.1의 빈 포트 둘을 골라 `E2E_BACKEND_PORT`·`E2E_FRONTEND_PORT`에 두고(미리 주면 그 값을 쓴다),
  `webServer`로 두 서버를 띄운다(결정 0162). 워크트리 여러 곳에서 동시에 돌려도 부딪히지 않는다.
    - 백엔드: `cd ../backend && ./gradlew bootE2eRun --args='--server.address=127.0.0.1 --server.port=<포트> ...'`.
      e2e 프로필로 뜨고, DB는 실행마다 새로 만드는 PostgreSQL 컨테이너(Testcontainers)다. Flyway가 마이그레이션과 시드를 넣는다.
      준비 확인 `/actuator/health`, 대기 시간 3분. 로그는 `test-results/backend.log`에 남는다.
    - 프론트엔드: `cd ../frontend && npm run dev -- --host 127.0.0.1 --port <포트> --strictPort`, 준비 확인은 그 주소, 대기 시간 1분.
      `CURTAINCALL_API_TARGET`으로 `/api`를 위 백엔드로 넘긴다(`frontend/vite.config.ts`).
    - 이미 떠 있는 서버는 다시 쓰지 않는다(`reuseExistingServer: false`). 끝날 때 SIGTERM으로 내리고, 임시 DB는 백엔드와 함께 지워진다
      (프로세스가 강제로 끝나도 Testcontainers의 정리 컨테이너가 지운다).
- 임시 DB를 띄우므로 Docker가 떠 있어야 한다. `scripts/verify.sh e2e`가 먼저 `docker info`로 확인한다.
- 테스트의 API 호출(`request` 픽스처)도 baseURL(프론트엔드 개발 서버)의 `/api`로 보낸다.
- 테스트들이 DB 하나를 공유하므로 하나씩 순서대로 실행한다(`workers: 1`, `fullyParallel: false`). `.only`가 남아 있으면 실패한다(`forbidOnly`).
- 리포터는 `list`와 `html`을 쓰고, html은 반드시 `open: 'never'`로 둔다.
  기본값은 실패 시 리포트 서버를 띄우고 기다리기 때문에 명령이 끝나지 않는다.
- 실패한 테스트만 스크린샷과 트레이스를 남긴다(`screenshot: 'only-on-failure'`, `trace: 'retain-on-failure'`).

## 명령 (`e2e/`에서 실행)

- 처음 한 번: `npm ci`, `npx playwright install chromium`, 프론트엔드 의존성(`cd ../frontend && npm ci`). `scripts/verify.sh e2e`는 없으면 설치한다.
- 전체: `npx playwright test` (서버와 DB를 따로 띄우지 않는다)
- 파일 하나: `npx playwright test tests/booking.spec.ts`
- 타입 검사: `npm run typecheck`
- 결과 위치: 리포트 `playwright-report/`, 스크린샷·트레이스·백엔드 로그(`backend.log`) `test-results/`

## 테스트 데이터

- 모든 테스트는 `beforeEach`에서 `POST /api/test-support/reset`을 호출해 데이터를 초기화한다(`tests/support/api.ts`의 `resetData`).
  `beforeEach`는 spec 파일마다 둔다. 도우미 모듈 안에서 등록하면 그 모듈을 처음 가져온 파일에만 걸린다. 다른 테스트가 남긴 데이터에 기대지 않는다.
- 공연·좌석은 초기화 뒤의 id나 시드 값(제목, 좌석 수)을 가정하지 않고 작품 목록·공연 상세 API로 찾는다(`findPerformance`, `listWorks`).
  목록에는 시작하지 않은 공연만 나온다(R7). 초기화는 시드 파일 뒤에 공연 주기 생성을 불러 내일부터 7일의 공연을 만들므로, 날짜와 상관없이 고를 공연이 있다(결정 0235).
  화면에서 공연을 고를 때는 공연 목록의 작품 카드(이름 = 작품 제목, `workCard`) → 작품 화면 날짜 버튼의 위치(`dateButtons(page).nth(n)`) → 그날 시간 버튼의 위치(`timeLinks(page).nth(n)`)로 고른다(`choosePerformance`).
  화면은 작품 목록 API 순서대로이고, 날짜는 회차를 한국 날짜로 묶은 것이다(`performanceDays`). 날짜·시간 표기는 E2E가 다시 만들지 않는다(결정 0345).
- 로그인은 시드에 있는 E2E 전용 계정(`tests/support/accounts.ts`)으로 화면에서 한다. 시연용 계정은 쓰지 않는다.
- 시드에 없는 계정(회원가입 시나리오의 새 사용자, 긴 닉네임 계정)은 테스트가 아이디·닉네임을 정한다(`NewAccount`). 화면으로 가입하는 것이 시나리오인 사용자만 화면으로 가입하고,
  준비로 먼저 있어야 하는 계정(중복 시나리오의 먼저 가입한 사용자 등)은 회원가입 API(`signUp`)로 만든다. 시드 계정의 닉네임에 기대지 않는다(결정 0320).

## 시나리오

1. 로그인 → 공연 선택 → 좌석 2석 선점 → 결제 → 예매 완료 → 내 예매에서 확인(`tests/booking.spec.ts`)
2. R1: 다른 사용자가 먼저 선점한 좌석을 고르면 안내 문구가 보이고 선점되지 않는다(`tests/seat-conflict.spec.ts`)
3. R2: 4석을 고른 뒤에는 5번째 좌석을 고를 수 없다(`tests/seat-limit.spec.ts`)
4. R6: 로그인하지 않고 좌석 선택 화면에 들어가면 로그인 화면으로 이동한다(`tests/auth-guard.spec.ts`)
5. 반응형: 360px 폭에서 모든 화면(공연장마다의 좌석 배치도, 회원가입 화면 포함)에 가로 스크롤이 없고, 헤더는 한 줄이다(`tests/responsive.spec.ts`, 결정 0281·0285).
   공연 목록의 작품 카드와 작품마다 작품 화면의 날짜 버튼·시간 버튼은 화면 폭을 넘거나 글자가 상자보다 길지 않다(결정 0345).
   작품 화면 위쪽의 포스터 줄은 줄 안에서만 옆으로 넘기고(가로 스크롤 검사에서 줄 안의 상자만 뺀다, 문서 전체는 잰다), 줄 상자는 화면 폭 안이며, 끝까지 넘기면 마지막 포스터가 다 보인다(결정 0352).
   10자 닉네임으로 로그인한 헤더도 한 줄이고 닉네임만 '…'으로 줄며, 1280px에서는 줄지 않는다(결정 0291). 이 계정은 회원가입 API로 만든다(`signUp`).
   360×640에서는 좌석 선택의 아래 고정 바가 맨 위와 끝까지 스크롤한 뒤 모두 보이고, 끝까지 스크롤하면 마지막 좌석 줄을 가리지 않는다(결정 0300·0302).
   공연장마다 API로 만든 예매(`reserveSeats`)의 예매 상세는 가로 스크롤이 없고, 티켓 카드는 화면 폭을 넘거나 무대(`overflow: hidden`)에 잘리지 않으며, 버튼 세 개가 한 줄이고 넘치지 않는다.
   확인 창과 좌석 보기 창(공연장마다의 배치도)도 창이 화면 폭 안이고 창·배치도 안에 가로 스크롤이 없다(결정 0390).
   가로 넘침, 글자 잘림, 겹침(`document.elementFromPoint`), 조상 상자에 잘림은 배치를 재는 것이라 이 검사만 `page.evaluate`·`locator.evaluate`로 요소의 크기·위치를 본다.
6. 공연 포스터: 실제 백엔드가 준 `posterUrl`로 공연 목록의 작품 카드마다 포스터 그림을 실제로 불러온다(`tests/poster.spec.ts`, 결정 0302).
   포스터는 대체 글이 빈 꾸밈 그림이라 `getByRole('presentation')`으로 찾고, 그림 크기(`naturalWidth`)를 재는 것만 `locator.evaluate`로 본다.
7. 회원가입(`tests/signup.spec.ts`, 결정 0320):
   R6 로그인하지 않고 좌석 선택 화면 → 로그인 화면 → 회원가입 링크 → 화면에서 가입 → 원래 좌석 선택 화면, 헤더에 "OO님" → 선점 → 결제 → 내 예매.
   화면으로 가입한 계정으로 로그아웃한 뒤 다시 로그인하면 같은 "OO님". R8 이미 있는 아이디, 이미 있는 닉네임(대소문자만 다른 것 포함)으로 가입하면
   그 칸 아래에 문구가 보이고 가입되지 않는다. 문구가 그 칸의 것인지는 칸의 설명(`toHaveAccessibleDescription`)으로, 가입되지 않았는지는 로그인 API(401)로도 본다.
   같은 아이디·닉네임의 동시 가입(R8 동시성)은 백엔드 테스트가 맡는다.
8. 작품별 공연 목록과 작품 화면(`tests/works-list.spec.ts`, 결정 0345): 로그인하지 않고 공연 목록(작품 카드가 작품 목록 API 순서, 카드는 작품 화면 링크) →
   날짜가 이틀 이상인 작품의 작품 화면(날짜 띠, 처음은 첫 날) → 마지막 날(시간 버튼이 그날 회차를 순서대로 가리킴) → 마지막 시간 → 로그인 화면(R6) → 그 회차의 좌석 선택 화면.
9. 작품 화면에서 다른 작품 고르기(`tests/works-list.spec.ts`의 둘째 테스트, 결정 0352): 두 작품이 함께 가진 날 중 바꿀 작품의 첫 날이 아닌 날을 작품 목록 API로 찾는다(`findSharedDay`).
   로그인 → 작품 화면(포스터 줄이 API 순서, 지금 작품 `aria-current`) → 그 날짜(주소 `?date=`, 한국 날짜는 `koreaDayKey`) → 다른 작품의 포스터(`workStripLink`, 같은 날짜가 눌림, 시간 버튼이 그날 그 작품의 회차)
   → 뒤로·앞으로가기(작품과 날짜) → 마지막 시간 → 그 회차의 좌석 선택 화면 → 뒤로(날짜 그대로).
10. R9 예매 취소(`tests/reservation-cancel.spec.ts`, 결정 0390): 화면으로 예매(시나리오 1과 같은 흐름) → 내 예매의 예매 카드 → 예매 상세(티켓 카드의 예매번호·장소는 예매 상세 API 값과,
    금액은 가격 × 좌석 수와, 일시는 내 예매 카드의 글자와 맞춤) → '좌석 보기' 창(실제 서버의 `seatMap` 전체, 고른 두 좌석만 '내 좌석') → '예매 취소' → 확인 창(제목, 일시·장소, 좌석, 환불 금액) → 창의 '예매 취소'
    → 내 예매에 취소 안내와 빈 목록, 카드 없음 → '공연 목록' 링크 → 같은 회차의 좌석 선택 화면에서 두 좌석을 다시 고름 → 다른 사용자(`request` 픽스처)의 선점이 201(R1).
    앱 안의 창은 화면 영역 밖에 그려지므로 `appDialog`(화면 전체의 `getByRole('dialog', { name })`)로 찾는다.

- 화면 흐름의 자세한 단계는 `docs/test-matrix.md` 'E2E 시나리오 대응'에 있다.
- 선점 만료(R3, R4)는 시간을 조작해야 하므로 E2E가 아니라 백엔드 테스트로 검증한다. 같은 멱등 키 재요청(R5)도 화면으로 만들 수 없어 백엔드 테스트가 맡는다.
  예매 취소(R9)의 마감·시작 경계, 환불 거절, 같은 예매 동시 취소도 서버 시계를 옮기거나 모의 환불을 거절로 지정해야 해 백엔드·프론트·k6 테스트가 맡는다(결정 0363).

## 작성 규칙

- 요소는 `getByRole`, `getByLabel`로 찾는다. CSS 선택자와 고정 대기(`waitForTimeout`)는 쓰지 않는다.
- 헤더와 이름이 겹치는 요소(예: '내 예매'·'회원가입' 링크)는 화면 영역으로 좁힌다(`tests/support/ui.ts`의 `screenRegion`: 화면 제목이 이름인 region).
  헤더의 "OO님"은 보이는 닉네임이 '…'으로 줄 수 있어 전체 "OO님"인 title로 찾는다(`headerUserName`, 결정 0291).
- 다른 사용자의 행동은 브라우저를 하나 더 띄우지 않고 `request` 픽스처로 API를 호출해 만든다.
- 테스트 이름은 관련 규칙이 있으면 규칙 번호로 시작한다.
- 실패하면 `test-results/`의 오류 메시지와 스크린샷부터 확인한다. 서버가 뜨지 않았으면 `test-results/backend.log`를 본다.
