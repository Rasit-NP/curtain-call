# 0280. UI 방향: 밝은 바탕에 버건디 강조색 하나, Pretendard, 라이트 모드만, 360px부터 반응형, 작품마다 직접 그린 SVG 포스터

- 상태: 채택
- 날짜: 2026-11-29
- 결정한 사람: 사람(2026-11-29 메인 세션. Issue #84 '이미 정한 정책')
- 관련: Issue [#84](https://github.com/Rasit-NP/curtain-call/issues/84), [#83](https://github.com/Rasit-NP/curtain-call/issues/83)(공연 응답의 `posterUrl`), 로드맵 2 [#64](https://github.com/Rasit-NP/curtain-call/issues/64),
  결정 [0180](0180-roadmap2-transition.md), [0281](0281-mobile-header-one-row.md)~[0286](0286-poster-files-impl.md)(이 방향의 구현)

## 결정

- **색**: 밝은 바탕에 강조색 하나를 쓴다. 강조색은 극장 커튼의 버건디(짙은 빨강)다. 국내 예매 서비스(인터파크 티켓, 멜론티켓)와 비슷한 구성으로 한다.
- **글꼴과 모드**: 글꼴은 Pretendard다. 라이트 모드만 만들고 다크 모드는 만들지 않는다.
- **반응형**: 휴대폰 폭 360px부터 데스크톱까지. #84는 헤더, 레이아웃, 공통 컴포넌트를 맡고, 화면마다 맞추는 일은 4단계 화면 개편이 맡는다.
- **포스터**: 작품마다 포스터를 넣는다. 저작권 문제가 없도록 에이전트가 직접 그린 SVG를 쓰고, 포스터가 없는 공연에는 기본 이미지를 보여 준다.
  - 파일은 `frontend/public/posters/`에 둔다: `small-room-hamlet.svg`('작은 방의 햄릿'), `attic-seagull.svg`('다락방의 갈매기'), 기본 이미지.
  - #83이 공연 응답의 `posterUrl`로 앞의 두 경로(`/posters/small-room-hamlet.svg`, `/posters/attic-seagull.svg`)를 준다. 값은 `null`일 수 있다.
- **유지**: 4단계 전까지 기존 문구와 화면 구조는 유지한다.

## 근거

- 메인 세션에서 사람이 정했다. UI를 상용 서비스 수준으로 다듬기로 했고([0180](0180-roadmap2-transition.md)), 화면을 하나씩 개편하기 전에 기반을 먼저 만든다.
- 강조색을 하나로 두면 주요 행동(버튼, 고른 좌석, 링크)이 한눈에 보이고, 극장 커튼의 버건디는 서비스 이름(커튼콜)과 맞는다.

## 고려했지만 고르지 않은 것

- 다크 모드: 사람이 만들지 않기로 했다.
- 실제 공연 포스터나 사진: 저작권 문제가 있다.

## 적용과 남은 점

- 토큰·글꼴·컴포넌트·반응형·포스터의 구현은 [0282](0282-design-tokens-impl.md)~[0286](0286-poster-files-impl.md), 휴대폰 폭의 헤더는 [0281](0281-mobile-header-one-row.md).
- 화면에 포스터를 보여 주는 일, 화면마다의 개편, 회원가입 화면은 4단계 Issue에서 한다.
