# 0462. 운영 웹 서버의 압축은 이 사이트의 글자 응답 종류를 직접 적어 좌석 알림(text/event-stream)을 뺀다. 이미지 확인은 같은 Caddy 이미지 안의 busybox nc로 연결을 연 채 이벤트를 보낸다

- 상태: 에이전트 결정
- 날짜: 2026-11-30
- 결정한 사람: 에이전트(결정 0442의 8번 '`text/event-stream`은 압축에서 뺀다'의 구현 방법, Issue #121 '에이전트가 정하는 것'의 테스트 방법)
- 관련: Issue [#121](https://github.com/Rasit-NP/curtain-call/issues/121), 결정 [0223](0223-frontend-image-impl.md)(운영 웹 이미지), [0442](0442-seat-event-screen.md), spec 7.9

## 결정

1. `frontend/Caddyfile`의 `encode zstd gzip`에 응답 조건(`match`)을 더해 압축할 `Content-Type`을 직접 적는다.
   - 적는 종류: `text/html`, `text/css`, `text/javascript`, `text/plain`, `application/javascript`, `application/json`, `application/problem+json`, `image/svg+xml`.
   - 각각 뒤에 `*`를 붙인다(`; charset=…` 포함). 좌석 알림의 `text/event-stream`은 목록에 없어 압축하지 않는다.
   - `reverse_proxy`는 그대로다. Caddy는 `text/event-stream` 응답을 받는 대로 흘려보낸다.
2. `frontend/scripts/check-image.sh`에 좌석 알림 확인을 더한다.
   - 흉내 백엔드(같은 Caddy 이미지)가 `/api/performances/*/seat-events`를 같은 컨테이너의 busybox `nc` 서버로 넘긴다.
     `nc`는 `200 text/event-stream`과 이벤트 하나를 보낸 뒤 10초 동안 연결을 연다.
   - 웹 이미지를 거쳐 `Accept-Encoding: zstd, gzip`으로 3초 받는다. 볼 것: 연결이 열린 채 시간 초과(curl 28), `200`, `Content-Type: text/event-stream`, `Content-Encoding` 없음, 이벤트가 그 3초 안에 도착.
   - 압축 목록을 직접 적었으므로 CSS와 포스터 SVG가 여전히 gzip으로 압축되는지도 본다(JS는 이미 봤다).

## 근거

- Caddy 2.11.9에서 확인했다. 기본 `encode zstd gzip`은 응답 조건이 없으면 Caddy 기본 목록을 쓴다. 이 목록에는 `text/*`가 있어 `text/event-stream`을 zstd로 압축했다.
  확인 스크립트의 'Content-Encoding 없음'이 실패했다(`Content-Encoding: zstd`).
  이벤트는 3초 안에 왔다. Caddy가 흘려보낼 때 압축기도 비운다. 그래도 명세 7.9가 '압축하지 않고'를 정했고, 압축기의 버퍼에 기대지 않는 편이 안전하다.
- Caddy의 응답 조건에는 '이 종류는 빼기'가 없다. 헤더 값은 '있으면 맞음'만 된다. 그래서 압축할 종류를 적는다. 이 사이트가 내주는 글자 응답은 위 목록이 전부다.
  `application/problem+json`(오류 응답)은 기본 목록에 없던 것을 더했다. 512바이트보다 작은 응답은 Caddy가 어차피 압축하지 않는다.
  `index.html`(394바이트)이 그렇다.
- 확인은 이미 받는 Caddy 이미지 안에서 한다(0223과 같은 이유). busybox `nc -lk -e`로 응답을 글자 그대로 쓰고 연결을 열어 두면 '연결이 닫히기 전에 도착'을 볼 수 있다.
  Caddy의 `respond`는 본문을 한 번에 보내고 끝나 이것을 볼 수 없다.

## 고려했지만 고르지 않은 것

- 좌석 알림 경로만 `encode` 밖의 `handle`로 빼기: 경로에 매여, 앞으로 생길 다른 이벤트 스트림 응답을 놓친다. 결정 0442가 '`text/event-stream`은'으로 정했다.
- 흉내 SSE 서버로 Python·Node 이미지 쓰기: 이미지를 하나 더 받아야 한다.
- 목록에 `font/*` 등 기본 목록의 나머지를 그대로 옮기기: 이 사이트가 내주지 않는 종류다. 글꼴(woff2)은 이미 압축된 형식이다.

## 적용과 남은 점

- `frontend/Caddyfile`, `frontend/scripts/check-image.sh`, `frontend/CLAUDE.md` '운영 이미지'.
- 되돌림 확인: 압축 목록을 빼 원래의 `encode zstd gzip`으로 돌리면 'Content-Encoding 없음'이 실패한다. 이 PR에서 확인했다.
- 이 사이트에 새 글자 응답 종류(예: `application/xml`)가 생기면 목록에 더해야 압축된다.
- 사람의 확인이 있으면 `채택`으로 바꾼다.
