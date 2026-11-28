# 0223. 프론트: 운영 웹 이미지는 Node 빌드 + Caddy 두 단계, 환경변수 두 개, /api만 프록시. 배너는 라우터 밖 틀에 두고, 이미지는 흉내 백엔드와 함께 띄워 확인한다

- 상태: 에이전트 결정
- 날짜: 2026-11-28
- 결정한 사람: 에이전트(Issue #72 '에이전트가 정하는 것': 이미지 구성, 배너 컴포넌트의 위치와 구조, 테스트 방법)
- 관련: Issue [#72](https://github.com/Rasit-NP/curtain-call/issues/72), 명세 7.2·7.5·7.9, 결정 [0022](0022-nvmrc-exact.md), [0133](0133-frontend-error-fallback-v2.md), [0161](0161-e2e-environment.md), [0191](0191-ci-workflow-security.md), [0220](0220-deploy-prep-frontend-adopted.md)~[0222](0222-frontend-deploy-prep-recommended.md)

## 결정

### 이미지

- `frontend/Dockerfile`은 두 단계다. `node:24.16.0-alpine`(루트 `.nvmrc`와 같은 판)에서 `npm ci`, `npm run build`를 하고, `caddy:2.11.9-alpine`에 `dist`를 `/srv`로, `frontend/Caddyfile`을 `/etc/caddy/Caddyfile`로 넣는다.
  두 베이스 이미지는 판과 다이제스트(`@sha256:…`)로 고정한다.
- `Caddyfile`:
  - 사이트 주소는 `CURTAINCALL_SITE_ADDRESS`(없으면 `:80`, HTTP만). 도메인을 주면 Caddy의 자동 HTTPS가 켜진다(포트 80·443, 인증서는 `/data`).
  - `/api/*`만 `CURTAINCALL_API_UPSTREAM`(없으면 `backend:8080`)으로 경로를 바꾸지 않고 넘긴다. `/actuator` 등은 넘기지 않는다.
  - `/assets/*`는 파일 그대로 주고 1년 `immutable` 캐시, 없으면 404. 그 밖은 `try_files {path} /index.html`과 `Cache-Control: no-cache`.
  - 보안 헤더 두 가지는 `header … defer`로 응답을 만든 뒤 덮어써, 백엔드(Spring Security)가 같은 헤더를 보내도 값이 하나만 남게 한다. `encode zstd gzip`.

### 배너와 화면

- 배너(`DemoBanner`)는 라우터 밖 틀 `AppShell`이 `RouterProvider` 위에 그린다. 실제 앱(`App`)과 화면 테스트의 `renderApp`이 같은 틀을 쓴다.
  배너는 이름이 '시연 안내'인 `<section>`(영역)이고 알림 역할을 주지 않는다.
- `PERFORMANCE_STARTED`: 좌석 선택 화면은 `started` 상태 하나로 모든 좌석을 고를 수 없게 한다. 고를 수 없는 좌석은 고른 좌석에 넣지 않으므로 고른 좌석도 비어 보인다.
  '공연 목록' 링크를 붙일 code(`NOT_FOUND`, `PERFORMANCE_STARTED`)는 한 함수(`leadsToList`)로 판단한다.
  `409 SEAT_ALREADY_HELD` 뒤 다시 불러오기가 `409 PERFORMANCE_STARTED`로 실패해도 같은 상태로 막는다(서버가 시작했다고 알린 것은 같으므로, [0221](0221-frontend-r7-human.md)을 이 경로에도 적용).
  결제 화면은 `started` 상태로 '결제하기'를 막고 링크를 보인다. 떠날 때의 해제는 기존 `useBlocker` 통로를 그대로 탄다(링크도 라우터 이동).

### 확인 방법

- `frontend/scripts/check-image.sh`가 이미지를 만들고 흉내 백엔드와 함께 빈 포트에 띄워 확인한 뒤 컨테이너·네트워크·이미지를 지운다.
  흉내 백엔드는 같은 Caddy 베이스 이미지에 설정 파일을 `docker cp`로 넣어, 받은 요청(메서드, 경로·쿼리, Authorization, 본문)을 JSON으로 돌려주고 보안 헤더도 보낸다.
  확인: 화면 경로·새로 고침·없는 경로, 산출물과 캐시·압축, 프록시 범위, 보안 헤더 값 하나, 백엔드가 꺼졌을 때 502, 사이트 주소 `localhost`로 HTTPS와 HTTP→HTTPS(Caddy 내부 인증서), Node 판 = `.nvmrc`.
- `verify.sh`에는 넣지 않고 이미지를 바꿀 때 직접 돌린다. 실제 백엔드와의 확인은 이 Issue에서 한 번 손으로 했다(`frontend/CLAUDE.md`에 방법).

## 근거

- 두 단계 이미지: 운영 이미지에 Node와 `node_modules`가 남지 않는다. Caddy 공식 이미지의 기본 명령이 `/etc/caddy/Caddyfile`을 읽는다.
- 판·다이제스트 고정: CI 액션을 커밋 SHA로 고정한 것(0191)과 같은 이유다. 같은 태그가 다른 이미지로 바뀌어도 빌드가 달라지지 않는다. Node 판은 `.nvmrc`(0022)와 같게 둬 개발·CI·운영이 같은 판으로 빌드한다.
- alpine: 잠금 파일에 rolldown·lightningcss의 `linux-*-musl` 바이너리가 있어 빌드된다(확인함).
- 사이트 주소 기본값 `:80`: 로컬·CI에서 인증서 없이 확인할 수 있고, 운영(#74)은 도메인만 넘기면 HTTPS가 된다. 백엔드 기본값 `backend:8080`은 Compose 서비스 이름을 가정한다(#74가 이름을 맞추거나 환경변수로 바꾼다).
- `/api/*`만: Issue가 정한 범위다. 상태 확인(`/actuator/health`)은 Compose 네트워크 안에서 백엔드에 직접 한다.
- `defer`: 끄면 `/api` 응답에 `X-Frame-Options`가 두 번 붙는 것을 확인 스크립트로 확인했다.
- 산출물 404: `try_files`가 없는 산출물까지 `index.html`로 바꾸면, 배포 직후 옛 화면이 새 이름의 파일을 찾을 때 HTML을 JavaScript로 받아 화면이 깨진다.
- 배너를 라우터 밖에: 없는 경로·코드 실수에서 라우터가 그리는 오류 화면은 루트 레이아웃(헤더) 밖이라, 레이아웃 안에 두면 그 화면에서 빠진다. '모든 화면'을 지키려면 라우터 위가 맞다.
- 영역(`region`): 화면마다 다시 읽히는 알림이 되면 안 되고, 화면 읽기 프로그램의 영역 목록에서 찾을 수 있어야 한다. 이름이 있어 화면 테스트·E2E의 다른 영역과 섞이지 않는다.
- `verify.sh` 밖: 이미지 빌드는 Docker와 시간(이 Mac에서 20초 남짓, 캐시 없으면 더 김)이 들고, 배포 파이프라인(#74)이 이미지를 빌드한다. #74가 CI에서 이 스크립트를 부를지 정한다.

## 고려했지만 고르지 않은 것

- Node 이미지에서 `vite preview`로 내주기: 운영용 서버가 아니고 HTTPS를 따로 해야 한다.
- 실행할 때 API 주소를 화면에 주입하기: 같은 출처라 필요 없다.
- 배너를 루트 레이아웃 안(헤더 위)에: 라우터 오류 화면에 빠진다. `index.html`에 정적 HTML로: React 테스트로 확인할 수 없다.
- `aside`(complementary), `role="note"`: 사이트 전체 안내라 보조 내용·주석보다 이름 붙은 영역이 맞다.
- 흉내 백엔드로 별도 이미지(Python 등): 이미 받는 Caddy 이미지로 충분하다.
- Caddy 관리 API 끄기(`admin off`): 컨테이너 안 localhost에서만 열리고, 끄면 설정 다시 읽기를 쓸 수 없다.

## 적용과 남은 점

- `frontend/Dockerfile`, `frontend/Caddyfile`, `frontend/.dockerignore`, `frontend/scripts/check-image.sh`, `frontend/src/components/AppShell.tsx`·`DemoBanner.tsx`.
- 확인 스크립트를 망가뜨린 Caddyfile 7가지(defer, try_files, /api, /assets, 보안 헤더, 프록시 범위, 기본 주소)로 돌려 모두 실패하는 것을 확인했다.
- 실제 도메인의 인증서 발급(ACME)은 로컬에서 확인할 수 없다. #74에서 서버에 올릴 때 확인한다.
