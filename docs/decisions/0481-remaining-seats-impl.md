# 0481. 남은 좌석 수 구현: 좌석을 (공연, 저장 상태, 선점)별로 세는 쿼리 하나와 묶음마다 SeatAvailability 판정, 인덱스·마이그레이션 없음, 뮤테이션 측정 대상은 그대로

- 상태: 에이전트 결정
- 날짜: 2026-12-01
- 결정한 사람: 에이전트(Issue #126 '에이전트가 정하는 것': 좌석을 세는 쿼리, 인덱스, 클래스 구조, 테스트 방법. 바깥에서 보이는 동작은 [0480](0480-remaining-seats-adopted.md))
- 관련: Issue [#126](https://github.com/Rasit-NP/curtain-call/issues/126), 결정 [0009](0009-seat-hold-id.md), [0233](0233-r7-impl.md), [0332](0332-works-api-impl.md), [0441](0441-seat-event-server.md),
  [0453](0453-pit-targets-r11.md), spec 2.2, 6.3, 6.12

## 결정

- **세는 쿼리 하나**: `SeatRepository.countByPerformanceIdInGroupByStatusAndHoldId`가 작품 목록에 나올 회차들의 좌석을 `(공연 id, 저장 상태, holdId)`별로 센다(JPQL `group by`, 결과는 `SeatGroupCount`).
  회차마다 따로 세지 않고, 좌석 엔티티를 읽지 않는다. HELD 좌석은 선점마다 한 묶음(1~4석)이 되고, HELD가 아닌 좌석은 holdId가 없어 상태마다 한 묶음이다.
- **판정은 SeatAvailability 한 곳**: `PerformanceQueryService.findUpcomingWorks`가 HELD 묶음의 선점만 `findAllById`로 읽고, 묶음마다 `SeatAvailability.apiStatus(저장 상태, 선점, 현재 시각)`로 API 상태를 판정해
  `AVAILABLE`이면 남은 좌석에 더한다. 전체 좌석은 모든 묶음의 합이다. 만료 판정(`Hold.isValidAt`)을 SQL에 다시 쓰지 않는다.
- **같은 현재 시각**: R7(시작하지 않은 회차 고르기)과 좌석 판정에 `clock.instant()` 하나를 쓴다. 공연 상세(6.3)와 같은 판정이라 같은 시각이면 상세의 `AVAILABLE` 수와 같다.
- **좌석이 없는 회차는 0/0**: 세는 쿼리 결과에 없는 회차는 0으로 둔다(운영 데이터의 회차는 공연장 배치를 복사해 좌석이 있다).
- **클래스**: `UpcomingWork`의 회차를 `UpcomingPerformance(performance, remainingSeats, totalSeats)`로 바꾸고, `WorkPerformanceResponse`가 두 값을 내보낸다.
- **인덱스·마이그레이션 없음**: `seats`에는 `uk_seats_name (performance_id, seat_row, seat_number)`가 있어 `performance_id IN (...)`을 이 인덱스로 찾는다. 회차는 앞으로 7일·공연장 4곳이라 수십 개다.
- **뮤테이션 측정 대상은 그대로 27개다.** 바뀐 판정 코드는 이미 대상인 `PerformanceQueryService` 안에 있고, 판정 자체는 대상인 `SeatAvailability`·`Hold`에 있다.
  `SeatGroupCount`·`UpcomingWork`(값을 담는 record), 응답 DTO는 결정 0201의 기준대로 뺀다. 세는 쿼리는 JPQL 문자열이라 PIT가 바꾸지 못하고, 통합 테스트(회차마다 센다, 6.3과 같다)가 지킨다.
- **테스트 방법**: 통합 테스트 `WorkRemainingSeatsApiTest`. 선점·결제·해제·취소는 실제 API로 만들고(저장 상태를 SQL로 꾸미지 않는다), 시각은 테스트 시계로 옮긴다.
  6.3과 같은지는 판매·유효·만료·해제·덮어쓴 선점이 섞인 두 회차를 네 시각(두 선점의 만료 1초 전과 만료 시각)에 상세의 `AVAILABLE` 수와 비교한다.

## 근거

- **판정 한 곳**: 좌석의 API 상태는 공연 상세(6.3), 선점(R1), 좌석 알림(R11, `JpaSeatStateReader`)이 모두 `SeatAvailability`로 판정한다. 남은 좌석 수만 SQL로 만료를 판정하면
  R3 경계(`expires_at <= now`)가 두 곳이 되고, 한쪽만 바뀌면 작품 화면과 좌석 선택 화면의 숫자가 어긋난다(결정 0332가 R7 경계를 한 곳에 둔 이유와 같다).
  묶음마다 판정하므로 SQL에 이 판정을 둘 필요도 없다.
- **엔티티를 모두 읽지 않는 까닭**: 작품 화면은 첫 화면이라 자주 불린다. 회차 수십 개 × 좌석 40~100석의 좌석 엔티티를 매번 읽는 대신, 묶음 수(회차마다 상태 2~3개 + 선점 수)만큼의 행을 읽는다.
- **경합**: 세는 쿼리와 선점 읽기는 두 문장이라 그사이 결제·해제가 끼면 그 순간의 수가 한 묶음(최대 4석)만큼 어긋날 수 있다. 공연 상세(좌석 읽기 → 선점 읽기)와 같은 정도이고,
  숫자는 응답할 때의 값이며 실시간으로 맞추지 않는다(결정 0480). 좌석의 동시성(R1)과는 관계없다.

## 고려했지만 고르지 않은 것

- SQL 한 문장으로 세기(`count(*) filter (where status = 'AVAILABLE' or (status = 'HELD' and h.expires_at <= :now))`): 가장 가볍지만 위 근거대로 만료 판정이 두 곳이 되고, PIT가 경계 변이를 재지 못한다.
- 좌석 엔티티와 선점을 모두 읽어 좌석마다 판정(공연 상세와 같은 코드): 판정은 같지만 위 근거대로 첫 화면마다 수천 개의 엔티티를 읽는다.
- 회차마다 공연 상세를 불러 세기: 회차 수만큼 쿼리가 늘어난다(N+1).
- 트랜잭션 격리 수준을 REPEATABLE READ로 올려 두 문장을 한 스냅숏으로 읽기: 위 경합을 없애지만 공연 상세와 다른 방식이 되고, 실시간이 아닌 숫자에 필요한 정확도보다 크다.

## 적용과 남은 점

- 코드: `SeatRepository`(세는 쿼리), `SeatGroupCount`, `UpcomingWork.UpcomingPerformance`, `PerformanceQueryService.findUpcomingWorks`, `WorkPerformanceResponse`.
- 테스트: `WorkRemainingSeatsApiTest`(새), `WorkApiTest`의 모양 테스트(항목 6개).
- 되돌림 확인: 판정을 '저장 상태가 AVAILABLE인 좌석만'으로 바꾸자(만료된 선점의 좌석도 뺌) R3 테스트 4개가 실패했다. 판정 시각을 1초 앞으로 당기자 같은 4개가 실패했다. 원래대로 돌린 뒤 통과했다.
- 뮤테이션(2026-12-01, 로컬 `verify.sh mutation`): 465개 중 448개를 감지해 96.3%(기준 93% 통과). 대상은 그대로 27개이고, `PerformanceQueryService`의 변이 16개(새로 5개)가 모두 죽었다.
  남은 17개(살아남음 13, 덮이지 않음 4)는 #120 측정과 같은 클래스·분류다. 새로 남은 변이는 없다.
