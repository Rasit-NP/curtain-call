# 프론트엔드 규칙

## 기술 구성

- React + TypeScript, Vite, React Router
- 테스트: Vitest(jsdom), React Testing Library, user-event, jest-dom, MSW, `@vitest/coverage-v8`
- 패키지 관리자는 npm이다. Node.js는 LTS 버전을 쓰고 루트 `.nvmrc`에 고정한다.
- 상태 관리 라이브러리와 UI 컴포넌트 라이브러리는 쓰지 않는다. React 기본 훅과 CSS Modules로 만든다.
- 글꼴은 Pretendard다. npm `pretendard`의 가변 글꼴 동적 서브셋을 `src/main.tsx`에서 가져와 번들에 넣는다(결정 0283).

## npm 스크립트

`scripts/verify.sh`가 아래 이름으로 호출하므로 이름을 바꾸지 않는다.

- `dev`: `vite`
- `build`: `tsc -b && vite build`
- `typecheck`: `tsc -b`
- `lint`: `eslint .`
- `test`: `vitest run`
- `test:coverage`: `vitest run --coverage`
- 파일 하나만 실행: `npx vitest run src/pages/seat/SeatSelectPage.test.tsx`

## 구조

- `src/api/`: API 클라이언트. `fetch` 호출과 `EventSource`(좌석 알림, `seatEvents.ts`)는 여기서만 쓴다. 밖에서 쓰면 린트가 막는다.
- `src/auth/`: 로그인 상태와 토큰·닉네임 저장, 로그인·회원가입 화면의 돌아갈 화면(`loginRedirect.ts`)
- `src/pages/`: 라우트 단위 화면(로그인, 회원가입, 공연 목록, 작품 화면(회차 선택), 좌석 선택, 결제·예매 확인, 내 예매, 예매 상세, 직원 화면(회차 고르기, 입장 처리)). 회원가입 칸 검사 규칙은 `src/pages/signup/signupRules.ts`이고,
  닉네임 규칙(`isValidNickname`, `NICKNAME_HINT`)은 예매 상세의 선물 창(`src/pages/reservations/GiftDialog.tsx`)도 함께 쓴다(결정 0420)
  결제 화면(`src/pages/payment/`)은 결제 준비 → 결제창 → 돌아와서 승인이다(`docs/spec.md` 7.3, 결정 0590). 토스 결제창 SDK(npm `@tosspayments/tosspayments-sdk`)는 `tossCheckout.ts`에서만 쓰고
  준비 응답의 `gateway`가 `TOSS`일 때 동적 import한다. `FAKE`면 가짜 결제창(`FakeCheckoutDialog.tsx`)이고, 둘 다 같은 돌아올 주소(`/holds/{holdId}?payment=success|fail`, `checkoutReturn.ts`)로 돌아온다.
  직원 화면(`src/pages/staff/`, `docs/spec.md` 7.14, R15)은 `/staff`(회차 고르기, `StaffPerformancesPage`)와 `/staff/performances/:performanceId`(입장 처리, `CheckInPage`)다.
  둘 다 틀 `StaffScreen`(`StaffOnly.tsx`)이 저장한 staff를 보고, 직원이 아니면 본문을 그리지 않는다(요청 없음). 카메라는 `camera.ts`(뒤 카메라 열기·트랙 멈추기),
  QR 코드 읽기는 `qrReader.ts`(npm `@zxing/browser`를 카메라를 켤 때 동적 import, 250ms마다 장면을 캔버스로 옮겨 풀고 한 번 넘기면 멈춤), 입장 코드·예매번호 칸의 모양은 `ticketInput.ts`다(결정 0720·0721·0724·0735).
  '다음 표 찍기' 뒤 초점은 카메라 화면이 보이면 카메라 화면(`<video tabIndex={-1}>`, 휴대폰 키패드가 뜨지 않게), 없으면 예매번호 칸이다(결정 0734·0735).
  예매 상세의 입장 QR 코드는 npm `qrcode.react`의 `QRCodeSVG`로 그린다(이름 '입장 QR 코드', `role="img"`, 값은 글자로 두지 않는다, R14).
- `src/components/`: 여러 화면에서 쓰는 컴포넌트. 라우터 밖 틀(`AppShell`, 시연 안내 배너)도 여기 있다.
  공통 컴포넌트는 `Button`(primary·secondary, md·lg), `TextField`(라벨·도움말·오류), `Poster`(포스터, 없거나 못 불러오면 기본 이미지)다(결정 0284). `Button`·`TextField`는 초점을 옮길 때 쓰는 `ref`를 받는다.
  `SeatMap`(무대·좌석 격자·범례, 좌석 요소는 화면이 그림)은 좌석 선택과 예매 상세의 '좌석 보기'가, `Dialog`(앱 안의 창)는 예매 상세의 확인 창·좌석 보기 창·선물 창과 결제 화면의 가짜 결제창이 쓴다(결정 0380·0382·0420·0590).
- `src/styles/`: 디자인 토큰(`tokens.css`), 전역 기본 스타일(`global.css`), 대비 계산(`contrast.ts`)과 토큰 검사(`tokens.test.ts`)
- `public/posters/`: 작품 포스터 SVG와 기본 이미지(`default.svg`). 빌드 결과 `/posters/...`에 그대로 나간다(결정 0286). 작품과 포스터 경로는 백엔드가 정하고,
  백엔드 `PosterFilesTest`와 `src/components/posterFiles.test.ts`가 파일이 있는지 본다(결정 0333).
- `src/test/`: 테스트 설정, MSW 핸들러, 테스트 데이터 생성 함수, 흉내 EventSource(`eventSource.ts`), 좌석 선택 화면 테스트 도우미(`seatPage.ts`, 대기열 흉내 `queueServer`),
  흉내 카메라·흉내 QR 코드 읽기(`camera.ts`), 그린 QR 코드 svg를 zxing으로 푸는 `qrCode.ts`(결정 0721)
- `Dockerfile`, `Caddyfile`, `scripts/check-image.sh`: 운영 웹 이미지와 그 확인 스크립트(아래 '운영 이미지')

## API 연동

- 개발 서버는 `/api` 요청을 백엔드(`http://localhost:8080`)로 프록시한다. 코드에서는 `/api`로 시작하는 상대 경로만 쓴다.
  환경변수 `CURTAINCALL_API_TARGET`이 있으면 그곳으로 넘긴다. E2E가 자기가 띄운 백엔드로 바꿀 때 쓴다(결정 0161·0162).
  운영에서는 웹 이미지의 Caddy가 같은 출처에서 `/api`를 백엔드로 넘긴다(`docs/spec.md` 7.9).
- 오류는 응답 본문(`ProblemDetail`)의 `code`로 구분한다. 사용자에게 보여 줄 문구는 code별로 한 파일에 모은다.
- 좌석 선택 화면은 좌석 알림(`GET /api/performances/{id}/seat-events`, SSE)에 EventSource로 연결한다(R11, `docs/spec.md` 6.16·7.2). 공개 API라 토큰을 붙이지 않는다(R6).
  상태와 그 바뀜(공연 상세와 알림의 순서, 잡힘 안내, 선점 요청 중, started)은 `src/pages/seat/seatScreen.ts`의 reducer,
  연결·다시 연결(1·2·4·8초 뒤 15초마다 + 0~1초 무작위, online·탭 보임이면 바로)·끊김 안내 5초는 `useSeatEvents.ts`다(결정 0442·0460).
  폴링은 하지 않는다. 6.3은 화면을 열 때, 알림 연결이 열릴 때(맞추기), `409 SEAT_ALREADY_HELD` 뒤, 기다리다 입장했을 때만 부른다.
- 좌석 선택 화면은 공연 상세를 받은 뒤 대기열에 줄을 서고(`src/api/queue.ts`, spec 6.17·7.2, R12·R13) 입장(`ADMITTED`)해야 배치도를 그리고 좌석 알림에 연결한다.
  줄 서기·3초마다 순서 확인(앞 응답 뒤, 탭이 보이면 바로)은 `src/pages/seat/useQueue.ts`, 대기 표시(7.13)는 `QueueDisplay.tsx`, 입장이 끝난 선점 거절과 '다시 줄 서기'는 `seatScreen.ts`의 `admissionEnded`다(결정 0631).
  앱 안의 다른 화면으로 떠나면(결제 화면으로 가는 것 빼고) `useBlocker`로 막았다 곧바로 이동하고 나가기(`DELETE`, `keepalive`, 응답을 기다리지 않음)를 보낸다. 로그아웃은 `registerLeaveGuard`로 토큰을 지우기 전에 보낸다.
  나가기는 떠날 때 한 번만 보낸다. 줄 서기와 순서가 뒤집혀 남은 자리는 서버가 2분·5분 뒤 정리하므로 화면이 따로 막지 않는다(결정 0637).
  결제 화면은 해제 뒤 그 공연의 좌석 선택 화면이 아닌 곳으로 가면 나가기를 보낸다. 작품 화면의 시간 링크는 '대기 취소'가 돌아갈 수 있게 `FROM_WORK_STATE`를 담는다.
- `401 AUTH_REQUIRED`를 받으면 저장된 토큰을 지우고, 지금 화면이 로그인이 필요한 화면(가드 `RequireAuth` 라우트의 handle `REQUIRES_LOGIN`)이면 로그인 화면으로 보낸다.
  로그인이 필요 없는 화면이면 옮기지 않는다(떠난 화면이 보낸 요청의 늦은 응답, `AuthRequiredRedirect`, 결정 0634). 지금 화면은 그리기 직전(layout effect)에 기록한다(결정 0635).
  로그인 실패(`401 INVALID_CREDENTIALS`)에는 적용하지 않고, 로그인 화면에 안내 문구만 보여 준다(`docs/spec.md`).

## 인증 토큰

- 로그인·가입 응답의 액세스 토큰과 닉네임, 직원인지(로그인 응답의 `staff`가 `true`일 때만 저장)는 `localStorage`에 함께 저장하고(`saveAccessToken`), `src/auth/` 밖에서는 직접 읽거나 쓰지 않는다.
  토큰을 지우면(로그아웃, `AUTH_REQUIRED`) 닉네임과 직원 표시도 지운다. 헤더는 `useAccessToken`·`useNickname`·`useStaff`로 읽는다.
  직원이면 로그인 뒤 돌아갈 화면과 관계없이 `/staff`로 가고, 헤더는 '내 예매' 대신 '입장 처리'다. 좌석 선택 화면은 직원이면 줄을 서지 않고 '직원 계정으로는 예매할 수 없습니다.'만 보인다(`docs/spec.md` 7.1·7.2·7.8).
- 인증이 필요한 API 요청에는 `Authorization: Bearer <토큰>`을 붙인다.
- 좌석 선택, 결제, 내 예매, 예매 상세, 직원 화면은 로그인하지 않으면 로그인 화면으로 보낸다.

## 스타일

- 스타일 값(색, 글꼴, 글자 크기, 굵기, 줄 간격, 자간, 간격, 모서리, 그림자)은 `src/styles/tokens.css`의 토큰(CSS 변수)만 쓴다. 직접 쓴 값은 `src/styles/tokens.test.ts`가 잡는다(결정 0282).
- 글자색 토큰(`--color-text…`, `--color-on-…`)을 더하거나 바꾸면 `tokens.test.ts`의 대비 조합(PAIRS)에 그 색과 바탕을 더한다. 본문 4.5:1, 테두리·초점 3:1을 넘어야 한다.
- 밝은 바탕에 강조색(버건디) 하나, 라이트 모드만 둔다(결정 0280). 버튼·입력은 공통 컴포넌트를 쓰고, 전역 스타일에는 요소의 생김새를 두지 않는다.
- 기본 스타일이 휴대폰 폭(360px~)이고 넓은 화면은 `@media (min-width: 48rem)`으로 덧붙인다. 360px에서 모든 화면에 가로 스크롤이 없어야 한다(E2E 시나리오 5, 결정 0285).
  헤더는 휴대폰 폭에서도 메뉴를 접지 않고 한 줄이다(결정 0281).
- CSS Module 안의 클래스 이름은 파일 하나에서 한 가지 뜻으로만 쓴다. 같은 이름을 두 곳에 쓰면 두 규칙이 합쳐져 엉뚱한 요소의 모양이 바뀌고, jsdom 테스트는 이것을 잡지 못한다(#89).
- 마우스를 올렸을 때의 모양은 `@media (hover: hover)` 안에 둔다. 터치 화면은 누른 뒤에도 `:hover`가 남는다(결정 0301).

## 화면과 접근성

- 버튼과 입력은 역할과 이름으로 찾을 수 있게 만든다(`<button>`, `<label>` 사용). 단위 테스트와 E2E가 이 이름으로 요소를 찾는다.
- 좌석 버튼의 접근성 이름에는 좌석 표시 이름과 상태를 넣는다. 예: `A3 선택 가능`, `A3 선택됨`, `A4 선택 불가`(`docs/spec.md` 7.2)
- 좌석 선택 화면의 잡힘 안내('{좌석} 좌석을 다른 고객이 먼저 선택해 선택에서 뺐습니다.')는 안내 문구와 같은 `role="alert"` 상자의 마지막 줄이고,
  끊김 안내('실시간 좌석 반영이 끊겼습니다. 다시 연결하는 중입니다.')는 배치도와 요약 위의 `role="status"`다(R11, 결정 0440·0460).
- 공연 목록의 작품 카드는 카드 전체가 작품 화면 링크이고 이름은 작품 제목이다(`docs/spec.md` 7.7).
  내 예매의 예매 카드도 카드 전체가 예매 상세(`/reservations/{id}`) 링크이고, 이름은 카드의 글자(제목, 일시·장소, 좌석, 금액)다(`docs/spec.md` 7.4).
  선물받은 예매(`giftedBy`가 있음)는 제목 위에 '{보낸 사람 닉네임}님이 보낸 선물' 꼬리표가 있어 링크 이름이 그것으로 시작한다(R10).
- 작품 화면(회차 선택)의 날짜 버튼은 이름이 '날짜'인 group 안의 `<button aria-pressed>`이고 이름은 `11. 30.(월)`(오늘이면 `11. 30.(월) 오늘`)이다. 시간 버튼(링크)은 이름이 '시간'인 목록에 있고,
  접근성 이름은 '날짜 + 보이는 글자'다. 예: `11. 30.(월) 19:30 76/100석(남은 좌석 76석, 전체 100석)`, 매진이면 `11. 30.(월) 14:00 매진`
  (장소·가격이 회차마다 다른 작품은 그 뒤에 장소·가격까지, `docs/spec.md` 7.11, 결정 0344·0491). 남은 좌석 수는 작품 목록 응답 값 그대로이고 '매진'도 누를 수 있다(결정 0490).
- 작품 화면 위쪽의 포스터 줄(`src/pages/works/WorkSwitcher.tsx`)은 이름이 '작품'인 navigation 안의 링크들이고, 링크 이름은 작품 제목, 지금 작품은 `aria-current="page"`다.
  넓은 화면에서 줄이 넘칠 때만 '이전 작품 보기'·'다음 작품 보기' 버튼이 생긴다. 고른 날짜는 주소의 `?date=`(한국 날짜 `2026-12-02`, `WORK_DATE_PARAM`)이고,
  날짜 고르기는 기록을 바꾸고(`replace`) 작품 바꾸기는 기록에 쌓는다(`docs/spec.md` 7.11, 결정 0350~0352).
- 공연 포스터는 공통 `Poster`에 공연 응답(공연 목록·작품 화면은 작품 응답)의 `posterUrl`을 넘겨 보여 준다. 여섯 화면(공연 목록, 작품 화면, 좌석 선택, 결제, 내 예매, 예매 상세) 모두 옆(예매 상세는 흐린 포스터 위 티켓 카드)에 제목이 글자로 있어 `alt=""`(꾸밈 그림)다(결정 0300).
  작품 화면의 포스터는 포스터 줄의 링크(이름 = 작품 제목) 안에 있어 역시 꾸밈 그림이다(결정 0351). 테스트는 지금 작품의 포스터를 그 링크 안에서 찾는다.
  꾸밈 그림은 역할이 `presentation`이라, 테스트는 `src/test/poster.ts`의 `posterIn`·`expectDecorativePoster`로 찾는다.
  예매 상세에는 이름 있는 그림(입장 QR 코드 svg)이 있어, `expectDecorativePoster`는 img 역할인 `<img>`가 없는지만 본다(결정 0735의 6번, 0725에서 그대로).
- 데이터를 불러오는 화면은 로딩, 빈 목록, 오류 상태를 모두 보여 준다.
- 예매 상세(`docs/spec.md` 7.12): 티켓 카드는 이름이 공연 제목인 `article`이다. '예매 취소'·'선물하기'를 누를 수 있는지는 응답의 `cancellation`·`giftedBy`(와 취소·선물 응답 409)로만 정하고
  기기 시계로 판단하지 않는다(R9, R10). 버튼 아래 안내(`role="alert"`)는 상자 하나에 줄마다 쌓는다(현장 취소 → 다시 선물 → 마지막 응답 문구, `CLOSED`는 한 줄, 결정 0420).
  앱 안의 창(`src/components/Dialog.tsx`)은 `role="dialog"`(`aria-modal`, 이름 = 창 제목)이고 본문(`main`) 밖에 그린다. 테스트는 `screen.getByRole('dialog', { name })`으로 찾는다.
  열면 `data-autofocus` 요소(확인 창·좌석 보기 창은 '닫기')에 초점을 두고, Esc로 닫으며(요청 중 제외) Tab이 창 밖으로 나가지 않고, 닫히면 여는 버튼(막혔으면 안내 문구)으로 초점을 돌려준다(결정 0380).
  좌석 보기의 좌석은 누를 수 없는 표시라 `role="img"`이고, 이름은 내 좌석 `A1 내 좌석`, 다른 좌석 `A2`다.
  선물 창(`GiftDialog`)은 창 하나를 두 단계로 쓴다: 1단계 '예매 선물하기'(좌석 자리, 칸 '받는 분 닉네임', '닫기'·'다음'), 2단계 '{닉네임}님에게 선물할까요?'(보내는 좌석, 일부면 내게 남는 좌석, 안내 두 줄, '이전'·'선물하기', 초점은 '이전').
  좌석 자리는 2석 이상이고 `splittable`이면 이름이 '선물할 좌석'인 `role="group"` 안의 좌석 버튼(`aria-pressed`, 처음 초점), 나눌 수 없는 결제면 안내, 1석이면 없다(초점은 칸).
  '다음'은 좌석과 닉네임을 함께 검사한다. 닉네임은 회원가입과 같은 규칙이고, 보내는 값과 2단계 제목은 NFC로 바꾼 값이다(결정 0402·0420·0664).
  선물·취소 요청은 늘 `seatIds`를 담는다. 일부만 보낸 선물(나눠 선물)의 204와 두 거절(예매가 바뀜, 나눌 수 없음)·취소의 '예매가 바뀜'은 상세를 다시 불러온다(페이지의 `useReservationDetail`).
  다시 불러오는 동안은 카드·버튼 대신 '불러오는 중입니다.'이고 버튼 아래 안내는 그 위에 남으며, 선물 창은 1단계로 열어 둔 채 좌석 자리에 '불러오는 중입니다.'를 보인다(결정 0680·0681).
  취소·선물 뒤 내 예매의 안내는 라우터 기록 state(`reservationsNoticeState`: 취소 금액과 결제한 사람, 또는 받는 분)로 넘기고, 내 예매가 보여 준 뒤 기록의 state를 지운다(결정 0382·0420). 나눠 선물은 상세에 머문다.
- 모든 화면 맨 위에는 시연 안내 배너(이름 '시연 안내'인 영역)가 있다(`docs/spec.md` 7.5). 배너 문구에 '결제'가 들어 있으므로,
  화면 테스트는 글자로 찾을 때 화면 본문(`main`)이나 이름 붙은 영역 안으로 좁힌다.
  스테이징 서버에서만 그 위에 스테이징 안내 배너(이름 '테스트 서버 안내'인 영역, 주황 띠, '실제 서비스로 가기' 링크)가 있다. 서버 종류는 `src/components/siteEnvironment.ts`가
  `index.html`의 `<meta name="curtaincall-environment">`로 읽는다. 개발 서버·E2E·단위 테스트는 스테이징이 아니고, 테스트는 그 meta를 문서 머리에 넣어 흉내 낸다(Issue #143).

## 운영 이미지

- `Dockerfile`: Node(루트 `.nvmrc`와 같은 판)로 빌드하고 Caddy 이미지에 `dist`와 `Caddyfile`을 넣는다. 두 베이스 이미지는 판과 다이제스트로 고정한다(결정 0223).
- `Caddyfile`: 화면 경로는 `index.html`로 대체(새로 고침 포함), `/api/*`만 백엔드로 넘긴다. 압축할 글자 응답 종류를 직접 적어 좌석 알림(`text/event-stream`)은 압축하지 않는다(결정 0462).
  새 글자 응답 종류가 생기면 그 목록에 더한다. `/assets/*`(글꼴 조각 포함, 1년 캐시)와 `/posters/*`(매번 확인)는 파일 그대로 주고 없으면 404다. 환경변수 세 개를 받는다.
  - `CURTAINCALL_SITE_ADDRESS`: 사이트 주소. 도메인을 주면 HTTPS 인증서를 자동으로 받고(포트 80·443을 열고 `/data`를 볼륨으로 남긴다) HTTP는 HTTPS로 보낸다. 없으면 `:80`(HTTP만).
  - `CURTAINCALL_API_UPSTREAM`: 백엔드 주소(호스트:포트). 없으면 `backend:8080`.
  - `CURTAINCALL_ENVIRONMENT`: 서버 종류. `production`(이미지 기본값) 또는 `staging`(Issue #143). 운영과 스테이징은 같은 이미지라 빌드할 때 정하지 않는다.
    `index.html`의 `<meta name="curtaincall-environment">`를 이 값으로 채우고(Caddy `templates`), `staging`이면 모든 응답에 `X-Robots-Tag: noindex, nofollow`를 붙인다.
- 만들기: `frontend/`에서 `docker build -t curtain-call-web .`
- 확인: `frontend/`에서 `./scripts/check-image.sh`(20초 남짓, Docker 필요). 이미지를 만들고 흉내 백엔드와 함께 빈 포트에 띄워
  화면 경로·새로 고침, 산출물·캐시·압축, 글꼴(`font/woff2`), 포스터(`image/svg+xml`, 없으면 404), `/api` 프록시(경로·쿼리·메서드·헤더·본문, `/actuator`는 넘기지 않음),
  좌석 알림(흉내 SSE 서버가 연결을 연 채 보낸 이벤트가 바로 오고 `Content-Encoding`이 없음), 서버 종류(기본 production은 검색 노출 막기 헤더 없음, staging은 표시와 헤더), 보안 헤더, 백엔드가 꺼졌을 때 502,
  사이트 주소를 줬을 때 HTTPS를 확인하고 모두 지운다. `Dockerfile`이나 `Caddyfile`을 바꾸면 돌린다. `verify.sh`에는 들어 있지 않다.
- 실제 백엔드와 확인할 때는 사람이 띄운 8080 백엔드나 개발 DB(5432)를 쓰지 않는다. 지금 코드의 백엔드를 빈 포트에 띄우고(`backend/`에서
  `./gradlew bootE2eRun --args='--server.address=127.0.0.1 --server.port=<포트>'`, 실행마다 임시 DB) 이미지를
  `docker run -e CURTAINCALL_API_UPSTREAM=host.docker.internal:<포트> -p 127.0.0.1::80 <이미지>`로 띄운 뒤, E2E 계정으로 로그인·선점·결제를 해 본다. 끝나면 둘 다 내린다.

## 테스트 작성

- 사용자 관점에서 검증한다. `getByRole`, `getByLabelText`로 요소를 찾고 `user-event`로 조작한다.
  상태 변수나 CSS 클래스 같은 구현 세부는 검사하지 않는다.
- API는 MSW로 흉내 낸다. 실패 응답(401, 409, 500)과 느린 응답도 핸들러로 만들어 검증한다.
- 토스 결제창 SDK는 `vi.mock('@tosspayments/tosspayments-sdk')`로 흉내 내고 부른 값을 비교한다. 실제 토스 스크립트는 불러오지 않는다. 결제 준비·승인 핸들러는 `preparePaymentHandler`·`confirmPaymentHandler`다(결정 0591).
- 좌석 알림은 흉내 EventSource(`src/test/eventSource.ts`, `setup.ts`가 전역으로 둔다)로 본다. 연결은 저절로 열리지 않고 테스트가 `open()`·`emit()`·`fail()`로 서버 쪽 일을 일으킨다.
  테스트가 끝날 때 닫히지 않은 연결이 있으면 실패한다. 시간 경계(끊김 안내 5초, 다시 연결 간격)는 `vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })`와
  `act(() => vi.advanceTimersByTimeAsync(ms))`로 보고, 그동안은 user-event 대신 `fireEvent`를 쓴다(React Testing Library의 `setTimeout(0)` 대기가 멈춘다, 결정 0461).
- 직원 화면의 카메라와 QR 코드 읽기는 흉내(`src/test/camera.ts`)로 본다. `setup.ts`가 테스트마다 흉내 카메라(`navigator.mediaDevices.getUserMedia`)를 허용으로 두고,
  입장 처리 화면 테스트는 `vi.mock('./qrReader', …fakeQrReaderModule)`로 읽기를 바꾼다. `camera.setMode('deny'|'none'|'unsupported')`, `camera.hold()`, `camera.show(text)`(읽는 중인 읽기에만 넘김)로 상황을 만든다.
  테스트가 끝날 때 켜진 트랙이나 멈추지 않은 읽기가 남으면 `lifecycle.ts`가 실패로 만든다. 티켓의 QR 코드는 `decodeQrSvg`로 풀어 entryCode와 비교한다(결정 0721).
- 좌석 선택 화면으로 가는 테스트는 대기열 핸들러가 있어야 한다(없으면 '핸들러 없는 요청'으로 실패한다). 좌석 선택·작품·결제 화면 테스트 파일은 `beforeEach`에서 바로 입장(`queueServer()`·`queueHandlers()`)으로 두고,
  대기열을 보는 테스트(`SeatSelectPage.queue.test.tsx`)가 응답을 다시 정한다. 3초 순서 확인은 위의 가짜 타이머로 본다.
- 화면을 옮긴 뒤에는 라우터 위치(`router.state.location`)만 기다리지 말고, 옮겨 간 화면의 요소(제목·안내 문구)가 그려질 때까지 `findBy…`로 기다린 뒤 확인하거나 조작한다.
  React Router는 화면 이동을 transition으로 그려, 위치가 바뀐 뒤에도 잠시 이전 화면이 DOM에 남는다. 위치는 화면을 기다린 뒤에 확인한다(결정 0065).
- 화면이 사라질 때의 정리(좌석 알림 연결 닫기 등)의 결과는 바뀐 화면을 기다린 뒤에도 `await waitFor(() => …)`로 그 상태가 될 때까지 기다린다.
  `act` 밖(MSW 응답, `navigate`)에서 바뀐 화면은 DOM이 바뀐 다음 작업에서 effect를 정리해, 화면이 그려진 순간에는 연결이 아직 열려 있을 수 있다(결정 0520).
  응답을 '화면을 떠난 뒤'로 보내는 테스트도 그 정리가 끝난 것을 기다린 뒤 응답을 보낸다. 그 전 틈(새 화면은 그렸고 정리는 아직)은 알려진 화면 경쟁이라 이 규칙으로 감추지 않는다.
  틈을 시험하는 테스트는 그 경쟁을 고칠 때 쓴다(진행 기록 0192 '찾았지만 고치지 않은 화면 경쟁').
- 응답 뒤 effect가 만드는 상태(초점, 칸 전체 선택)도 같다. `findBy…`·`waitFor`로 그려진 화면을 찾은 바로 뒤에 동기로 단언하지 말고 `await waitFor(() => expect(…).toHaveFocus())`로 그 상태를 기다린다.
  기다리는 상태가 effect 전에도 참이면(번호를 치던 칸은 이미 초점이 있다) effect만 만드는 것(전체 선택)을 기다린다. 응답 뒤 창이 초점을 옮기기 전에 키를 누르지 않는다(결정 0770).
- 기다리는 조건은 최종 화면에서만 참이어야 한다. '불러오는 중입니다.'도 `role="status"`라 status 개수나 처음 보이는 status를 기다리면 불러오는 중에 끝난다.
  받은 뒤에만 있는 문구·요소를 기다린다. 글자 일부(`toContain('A1, A2')`)는 지난 화면('A1, A2, A3, A4')에도 참이니 요소의 글자 전체(`findByText('A1, A2')`)를 기다리고,
  불러오기 전에도 있는 제목을 찾은 뒤 받은 데이터를 바로 찾지 않는다(결정 0770).
- 간헐 실패가 의심되면 결정 0770의 재현 방법(React Scheduler의 `setImmediate`를 늦추는 미리 불러오기)으로 그 테스트와 전체를 돌려 본다. 반복 실행으로는 잘 재현되지 않는다.
- 화면마다 정상 흐름, 입력 검증(예: 5번째 좌석 선택 막기), 오류 코드별 안내 문구, 로딩 상태를 검증한다.
- 테스트 이름은 관련 규칙이 있으면 규칙 번호로 시작한다. 예: `R2: 5번째 좌석은 선택할 수 없다`
- 커버리지에서 `src/test/`, `src/main.tsx`, 타입 정의 파일(`*.d.ts`)은 뺀다.