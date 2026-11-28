# 0282. 디자인 토큰: CSS 변수 한 파일(tokens.css)과 얇은 전역 기본 스타일, 대비(WCAG AA)와 '토큰만 쓰기'를 Vitest로 검사

- 상태: 에이전트 결정
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #84 '에이전트가 정하는 것': 스타일 방식, 토큰 값)
- 관련: Issue [#84](https://github.com/Rasit-NP/curtain-call/issues/84), 결정 [0280](0280-ui-direction-adopted.md), [0283](0283-pretendard-npm.md), [0284](0284-common-components.md)

## 결정

- **스타일 방식**: 지금처럼 CSS Modules를 쓰고(`frontend/CLAUDE.md`), 값은 `frontend/src/styles/tokens.css`의 CSS 변수(`:root`) 한 곳에 둔다. 다른 CSS는 `var(--…)`만 쓴다.
  `src/main.tsx`가 글꼴 → 토큰 → 전역 기본 스타일(`src/styles/global.css`) 순서로 화면 CSS보다 먼저 넣는다.
- **토큰 값과 이름**
  - 색: 바탕(`--color-bg` 흰색, `--color-surface`·`--color-surface-muted` 옅은 따뜻한 회색), 테두리(`--color-border`, 입력·좌석의 `--color-border-strong`),
    글자(`--color-text` #1f1a1b, `--color-text-muted` #615758), 강조(`--color-accent` 버건디 #8a1c2b와 hover·active·soft), 오류(`--color-danger` 주황빛 빨강 #c4321c — 강조색과 구별),
    시연 안내 배너(`--color-ink` 어두운 띠, `--color-on-ink`), 비활성, 초점(강조색).
  - 글자에 쓰는 색은 이름을 `--color-text…`·`--color-on-…`로 둔다(강조·오류 글자도 `--color-text-accent`·`--color-text-danger` 별칭). 대비 검사가 이 이름으로 빠진 색을 찾는다.
  - 글자 크기 `--font-size-100`(12px)~`900`(28px), 본문 `500`(16px). 굵기 4단계, 줄 간격 2단계, 자간 3단계(한글은 조금 좁힘).
  - 간격 `--space-N` = N × 4px. 모서리 4·8·12px·원형, 그림자 2단계, 누르는 요소 높이 44·52px, 좌석 칸 최대 44px·최소 28px, 배치(전체 64rem, 본문 40rem, 폼 22.5rem, 좌우 여백 16px→24px).
  - 중단점은 미디어 쿼리에 변수를 쓸 수 없어 값으로 쓴다: 48rem(768px), 64rem(1024px). 기본 스타일이 휴대폰 폭이다([0285](0285-responsive-impl.md)).
- **전역 기본 스타일**은 얇게 둔다: box-sizing, 본문 글꼴·색·줄 간격, 한글 줄바꿈(`word-break: keep-all`, 넘치는 긴 문자열만 끊음), 제목 크기, 링크 색, 초점 표시, 움직임 줄이기.
  버튼·입력의 생김새는 전역에서 정하지 않고 공통 컴포넌트가 정한다(전역 `button` 모양이 좌석 버튼·헤더 버튼에 섞여 들지 않게).
- **대비 검사**(`src/styles/tokens.test.ts`): 화면에서 실제로 만나는 글자색·바탕색 조합 목록(PAIRS)마다 WCAG 2.x 대비를 토큰 값으로 계산해
  본문 4.5:1(큰 글자로만 쓰는 조합도 본문 기준), 테두리·초점·고른 좌석 같은 비텍스트 3:1을 넘는지 본다. 계산은 `src/styles/contrast.ts`(단위 테스트 있음).
  글자색 토큰이 조합 목록에 없으면 실패한다. 빼는 토큰은 이유와 함께 적는다(비활성 글자 `--color-text-disabled`: WCAG 1.4.3 예외).
- **토큰만 쓰기 검사**(같은 파일): `src` 아래 모든 CSS(토큰 파일 제외)의 선언에서
  ① 색 값을 직접 쓰지 않는다(#hex, rgb()/hsl() 등, 색 이름), ② 글꼴·글자 크기·굵기·줄 간격·자간·간격(margin·padding·gap)·모서리·그림자는 `var()`와 `0`·`auto` 같은 키워드만 쓴다
  (`calc(var(--space-2) * -1)`처럼 단위 없는 배수는 된다. 굵기·줄 간격은 수도 안 된다). 검사 규칙 자체가 직접 쓴 값을 잡는지도 테스트한다.
- CSS는 테스트에서 Node `fs`로 읽는다. Vitest는 CSS 가져오기를 비운 값(`?raw`는 빈 문자열, CSS Module은 `{}`)으로 바꾸기 때문이다.

## 근거

- CSS 변수는 빌드 도구나 새 라이브러리 없이 CSS Modules와 그대로 섞이고, 브라우저 개발 도구에서 값을 바로 볼 수 있다.
- 대비를 화면 스크린샷이 아니라 토큰 값으로 보면 빠르고(jsdom은 배치를 계산하지 않는다), 새 색을 더할 때 조합 목록을 고치게 만들어 빠뜨리기 어렵다.
- '토큰만 쓴다'를 문서로만 두면 4단계 화면 개편에서 값이 다시 흩어진다. fetch·localStorage 규칙을 린트로 막은 것([0021](0021-frontend-lint-boundaries.md))과 같은 이유로 테스트로 막는다.
- 오류 색을 버건디와 다른 주황빛 빨강으로 둔 것: 강조색이 이미 빨간 계열이라 같은 계열이면 '선택됨'과 '오류'가 구별되지 않는다.

## 고려했지만 고르지 않은 것

- TypeScript 객체로 토큰을 두고 CSS 변수를 만들어 넣기(CSS-in-JS 방식): CSS Modules에서 쓰려면 결국 CSS 변수가 필요하고, 런타임 주입이 한 단계 더 생긴다.
- stylelint와 플러그인(`declaration-strict-value`): 새 개발 의존성과 설정 파일이 늘고 verify.sh에 단계가 더해진다. 필요한 검사는 짧은 Vitest 테스트로 된다.
- 전역 `button`·`input` 기본 모양: 좌석 버튼·헤더 메뉴 버튼마다 되돌리는 스타일이 필요해진다.
- 간격·크기의 모든 속성(width, height, max-width 등) 검사: 좌석 표식·포스터 비율처럼 토큰으로 둘 이유가 없는 값까지 막는다. 배치 폭은 토큰으로 두되 검사는 위 속성만 한다.

## 적용과 남은 점

- 규칙 한 줄을 `frontend/CLAUDE.md`에 적었다. 기존 화면의 CSS Module 전부를 토큰으로 바꿨다(문구·화면 구조는 그대로).
- 테두리 두께(1px·2px)와 좌석 비활성의 흐림(opacity)은 검사 대상이 아니라 값으로 남아 있다.
