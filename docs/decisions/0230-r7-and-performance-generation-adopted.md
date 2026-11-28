# 0230. R7(시작한 공연)과 공연 주기 생성: 시작한 공연은 목록에서 숨기고 상세와 좌석·선점·결제는 409 PERFORMANCE_STARTED, 배포 서버는 초기화하지 않고 서버가 공연을 만든다

- 상태: 채택
- 날짜: 2026-11-28
- 결정한 사람: 사람(2026-11-28 메인 세션. Issue #73 '이미 정한 정책'. 공연 상세와 좌석의 거절은 #72 세션에서 사람이 정했다)
- 관련: Issue [#73](https://github.com/Rasit-NP/curtain-call/issues/73), [#72](https://github.com/Rasit-NP/curtain-call/issues/72), [#64](https://github.com/Rasit-NP/curtain-call/issues/64),
  결정 [0181](0181-signup-in-scope.md), [0182](0182-no-queue-no-performance-registration.md), [0211](0211-prod-demo-data.md), [0220](0220-deploy-prep-frontend-adopted.md), [0221](0221-frontend-r7-human.md),
  [0231](0231-r7-error-order.md)~[0236](0236-pit-targets-r7.md), spec 2.2, 2.5, 6.2~6.8, 8장

## 결정

- **R7**: 현재 시각이 공연 `startsAt`과 같거나 이후면 시작한 공연이다.
  - 시작한 공연은 공연 목록(`GET /api/performances`)에 나오지 않는다.
  - 서버는 시작한 공연에 대한 공연 상세와 좌석(`GET /api/performances/{performanceId}`), 선점(`POST /api/holds`), 결제(`POST /api/payments`)를 `409 PERFORMANCE_STARTED`로 거절한다.
    공연 상세와 좌석은 좌석 선택 화면이 부르는 유일한 API라, 시작한 공연의 좌석 선택 화면으로는 들어갈 수 없다(#72 세션에서 사람: "시작한 공연의 좌석 선택 화면으로는 이동할 수 없습니다. 서버에서 거절합니다.").
  - 내 예매(`GET /api/reservations`)와 선점 조회(`GET /api/holds/{holdId}`)는 응답에 공연 정보를 그대로 담는다.
- 오류 코드 `409 PERFORMANCE_STARTED`는 #72가 오류 코드 표·백엔드 enum·프론트 목록에 더했다. 이 Issue는 쓰기만 한다.
- 회원가입의 '같은 아이디로 동시에 가입하면 한 명만 성공' 규칙 후보는 R8로 미룬다(결정 0181에서는 R7 후보였다).
- 배포 서버의 데이터는 초기화하지 않고, 서버가 앞으로의 공연을 주기적으로 만든다.
- R3의 "스케줄러를 두지 않는다"는 선점 만료에 대한 말이다. 루트 `CLAUDE.md`와 명세 2.2에 그 범위를 적는다.
- 공연 등록(사람이 공연을 등록하는 화면과 권한)은 여전히 범위 밖이다(결정 0182). 명세 2.5·8장에 서버가 공연을 만드는 것과의 차이를 적는다.

## 근거

메인 세션에서 사람이 정했다. 공연이 시드로만 있고 일시가 고정이라, 초기화하지 않는 배포 서버에서는 시간이 지나면 예매할 공연이 없어진다.
공연을 계속 만들면 지난 공연이 목록 앞에 쌓이고 이미 시작한 공연도 예매되므로 지난 공연 규칙을 함께 만들었다.

## 고려했지만 고르지 않은 것

메인 세션에서 다뤘다(배포 서버를 매일 초기화하기 등). 이 Issue 세션에서는 다시 고르지 않았다.

## 적용과 남은 점

- 루트 `CLAUDE.md` 비즈니스 규칙(R7, R3의 범위), 명세 2.1·2.2·2.5·6.2~6.9·8장에 반영했다.
- 오류 검사 순서와 해제는 이 Issue 세션에서 물었다([0231](0231-r7-error-order.md), [0232](0232-r7-release-unchanged.md)). 구현은 [0233](0233-r7-impl.md)~[0236](0236-pit-targets-r7.md).
