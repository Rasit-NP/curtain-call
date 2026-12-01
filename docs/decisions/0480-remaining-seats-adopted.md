# 0480. 작품 화면의 남은 좌석 수: GET /api/works 회차마다 remainingSeats(좌석 선택 화면에서 '선택 가능'으로 보일 좌석, 만료된 선점 포함)와 totalSeats, 실시간 반영은 없음

- 상태: 채택
- 날짜: 2026-12-01
- 결정한 사람: 사람(2026-12-01 메인 세션. Issue #126 '이미 정한 정책'과 'API' 초안을 승인)
- 관련: Issue [#126](https://github.com/Rasit-NP/curtain-call/issues/126), [#127](https://github.com/Rasit-NP/curtain-call/issues/127)(화면), 로드맵 2 [#64](https://github.com/Rasit-NP/curtain-call/issues/64) '4단계 다음(선택)',
  결정 [0330](0330-works-adopted.md)(작품 API), [0440](0440-realtime-seats-adopted.md)(작품 화면은 실시간 반영 안 함), [0481](0481-remaining-seats-impl.md)(구현), spec 2.2, 5장, 6.3, 6.12

## 결정

- 남은 좌석은 좌석 선택 화면(6.3)에서 '선택 가능'으로 보일 좌석, 곧 좌석의 API 상태(spec 2.2)가 `AVAILABLE`인 좌석의 수다.
  만료된 선점(R3)의 좌석은 들어가고, 유효한 선점의 좌석과 판매된 좌석은 빠진다. 요청 때의 서버 시계로 판정한다.
- API: `GET /api/works`의 회차 객체에 두 필드를 더한다.

  ```text
  WorkPerformance { id, startsAt, venue, price, remainingSeats, totalSeats }
  ```

  - `remainingSeats`: 위의 남은 좌석 수(0 이상의 정수).
  - `totalSeats`: 좌석 상태와 관계없이 그 회차의 전체 좌석 수. 화면의 '76/100석'에서 100이다.
- 다른 API(공연 목록 6.2, 공연 상세 6.3, 좌석 알림 6.16 등)와 객체는 그대로다.
- 화면 표시('76/100석', 0석이면 '매진', 누를 수 있음)는 프론트엔드 Issue #127이 맡는다. 작품 화면의 숫자는 실시간으로 바뀌지 않는다(spec 8장, 결정 0440 10번).

## 근거

메인 세션에서 사람이 정했다. CGV 앱의 시간표처럼 시간 버튼에 남은 좌석 수를 보여, 좌석 선택 화면에 들어가기 전에 그 회차에 좌석이 얼마나 남았는지 알게 한다.
'선택 가능'으로 보일 좌석과 같게 세야 작품 화면의 숫자와 좌석 선택 화면이 어긋나지 않는다.

## 고려했지만 고르지 않은 것

메인 세션에서 다뤘다. 이 Issue 세션에서는 다시 고르지 않았다.

## 적용과 남은 점

- 명세 5장(`WorkPerformance`)과 6.12(두 필드의 정의와 예시)에 반영했다. 화면(7.11)과 8장은 #127이 고친다.
- 구현 세부는 [0481](0481-remaining-seats-impl.md)(에이전트 결정).
- 이 결정의 PR(#126)만 병합되면 배포 사이트의 화면은 바뀌지 않는다. 시간 버튼의 '76/100석'은 #127이 병합돼야 보인다.
