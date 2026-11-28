# 0220. 배포 준비(프론트엔드): 같은 출처(Caddy, HTTPS 자동), 모든 화면 맨 위의 시연 안내 배너, R7 PERFORMANCE_STARTED 계약과 문구

- 상태: 채택
- 날짜: 2026-11-28
- 결정한 사람: 사람(2026-11-28 메인 세션. Issue #72 '이미 정한 정책')
- 관련: Issue [#72](https://github.com/Rasit-NP/curtain-call/issues/72), [#73](https://github.com/Rasit-NP/curtain-call/issues/73), [#64](https://github.com/Rasit-NP/curtain-call/issues/64),
  명세 7.5·7.6·7.9, 결정 [0184](0184-deploy-first.md), [0210](0210-deploy-hosting.md), [0221](0221-frontend-r7-human.md), [0222](0222-frontend-deploy-prep-recommended.md), [0223](0223-frontend-image-impl.md)(구현)

## 결정

- **같은 출처**: 운영 이미지가 정적 파일(화면)과 `/api` 프록시를 함께 맡는다. 웹 서버·프록시는 nginx가 아니라 Caddy이고, HTTPS 인증서 발급·갱신도 Caddy가 자동으로 한다.
  호스팅(Lightsail VM 한 대, Docker Compose)과 같은 출처 자체는 [0210](0210-deploy-hosting.md)에 있고, 이 결정은 그중 웹 이미지가 맡는 부분이다(서버 준비와 Compose 파일은 #74).
- **시연 안내 배너**: 모든 화면 맨 위에 한 줄, 모든 환경에서 보인다. 문구는 "시연용 서비스입니다. 실제 결제는 이루어지지 않습니다."
- **R7 계약**: 현재 시각이 공연 `startsAt`과 같거나 이후면 선점(`POST /api/holds`)과 결제(`POST /api/payments`)가 `409 PERFORMANCE_STARTED`다.
  문구는 "이미 시작된 공연이라 예매할 수 없습니다." 공연 목록은 API가 시작한 공연을 거르므로 목록 화면은 바꾸지 않는다.
  (좌석 선택 화면이 불러오는 `GET /api/performances/{id}`도 거절하는 것은 이 세션에서 사람이 정했다. [0221](0221-frontend-r7-human.md))

## 근거

- 메인 세션에서 사람이 정했다. 같은 출처면 CORS 설정과 API 주소 주입이 필요 없고, 코드가 지금처럼 `/api`로 시작하는 상대 경로만 쓰면 된다(`frontend/CLAUDE.md`).
- 배포 서버를 초기화하지 않고 서버가 앞으로의 공연을 만들기로 해(#73), 시작한 공연의 예매를 막는 규칙과 그 화면 문구가 필요해졌다.

## 고려했지만 고르지 않은 것

- nginx: 사람이 Caddy를 골랐다. HTTPS 인증서를 따로 발급·갱신하는 설정이 필요 없다.

## 적용과 남은 점

- 명세 7.5(배너), 7.6(문구 표), 7.9(운영 웹 서버)에 반영했다. 구현과 확인 방법은 [0223](0223-frontend-image-impl.md).
- 오류 코드 `PERFORMANCE_STARTED`는 [0222](0222-frontend-deploy-prep-recommended.md) 4번에 따라 이 Issue가 루트 `CLAUDE.md` 표·백엔드 enum·프론트 목록에 함께 더했다. R7 규칙 문장과 서버 판정은 #73이다.
