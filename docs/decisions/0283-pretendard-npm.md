# 0283. Pretendard는 공식 npm 패키지(pretendard)의 가변 글꼴 동적 서브셋을 번들에 넣어 우리 서버에서 내준다

- 상태: 에이전트 결정
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #84 '에이전트가 정하는 것': Pretendard를 들여오는 방법)
- 관련: Issue [#84](https://github.com/Rasit-NP/curtain-call/issues/84), 결정 [0280](0280-ui-direction-adopted.md), [0282](0282-design-tokens-impl.md), [0223](0223-frontend-image-impl.md)(운영 웹 이미지)

## 결정

- `frontend`의 dependencies에 `pretendard`(^1.3.9, SIL OFL 1.1)를 더하고, `src/main.tsx`에서 `pretendard/dist/web/variable/pretendardvariable-dynamic-subset.css`를 가져온다.
- Vite가 woff2 조각 92개(모두 합쳐 약 3MB)를 `/assets`에 내용 해시 이름으로 넣는다. 브라우저는 `unicode-range`로 화면에 쓰인 글자가 든 조각만 받는다.
  운영 웹 이미지(Caddy)는 다른 산출물처럼 1년 캐시(immutable)로 준다. `frontend/scripts/check-image.sh`가 `font/woff2`와 캐시 헤더를 확인한다.
- 글꼴 이름은 `'Pretendard Variable'`이고, 받기 전이나 받지 못하면 기기의 한글 글꼴(Apple SD Gothic Neo, Noto Sans KR, 맑은 고딕)을 쓴다(`font-display: swap`).

## 근거

- 가변 글꼴 하나로 굵기 4단계를 모두 쓰고, 동적 서브셋이라 첫 화면이 받는 양이 작다(조각 하나 20~45kB, 화면에 쓰인 글자 수만큼).
- 우리 서버에서 내주면 외부 CDN이 막히거나 느려도 같고, 사용자 접속 정보가 제3자에게 가지 않으며, E2E도 외부 네트워크에 기대지 않는다.

## 고려했지만 고르지 않은 것

- jsDelivr CDN의 `<link>`(Pretendard 공식 안내 방식): 빌드 비용이 없지만 실행 중 외부 출처에 기댄다.
- `@fontsource/pretendard`(16MB): 굵기마다 한글 전체가 든 파일(woff2 하나 약 700kB)이라 굵기 3개만 써도 첫 방문에 2MB가 넘는다.
- 필요한 woff2와 CSS를 저장소에 복사: 패키지 크기(내려받기 72MB)를 피하지만 바이너리 92개를 저장소에서 직접 관리하고 판 올림을 손으로 해야 한다.

## 적용과 남은 점

- 패키지의 내려받기 크기가 72MB라 `npm ci`가 그만큼 받는다. CI는 npm 캐시를 쓰고, 배포의 이미지 빌드는 프론트엔드가 바뀐 배포에서만 받는다. 느려지면 위 '저장소에 복사'를 다시 본다.
