# #126 작품 화면의 남은 좌석 수(백엔드): GET /api/works 회차마다 남은 좌석 수와 전체 좌석 수

- 기간: 2026-12-01
- Issue: [#126](https://github.com/Rasit-NP/curtain-call/issues/126), PR: [#128](https://github.com/Rasit-NP/curtain-call/pull/128)
- 짝 Issue: [#127](https://github.com/Rasit-NP/curtain-call/issues/127)(작품 화면의 남은 좌석 수 표시, 다른 워크트리 세션에서 동시에 진행. 이 Issue의 PR이 먼저 병합된다)
- 관련 결정: [0480](../decisions/0480-remaining-seats-adopted.md)(사람), [0481](../decisions/0481-remaining-seats-impl.md)(에이전트). 기존 [0330](../decisions/0330-works-adopted.md)·[0332](../decisions/0332-works-api-impl.md)(작품 API),
  [0453](../decisions/0453-pit-targets-r11.md)(뮤테이션 측정 대상), [0440](../decisions/0440-realtime-seats-adopted.md)(작품 화면은 실시간 반영 안 함)을 따른다

## 배경

- 로드맵 2(#64) '4단계 다음(선택)'의 마지막 항목이다. 작품 화면(명세 7.11)의 시간 버튼은 시각만 보여 주고, 그 회차에 좌석이 얼마나 남았는지는 좌석 선택 화면에 들어가야 안다.
- 사람이 2026-12-01 메인 세션에서 정한 것(Issue '이미 정한 정책'): 남은 좌석은 좌석 선택 화면에서 '선택 가능'으로 보일 좌석(API 상태 `AVAILABLE`, 만료된 선점 포함)의 수,
  `GET /api/works` 회차에 `remainingSeats`·`totalSeats`를 더한다. 화면('76/100석', 0석이면 '매진')은 #127이 맡고, 숫자는 실시간으로 바뀌지 않는다.
- '아직 정하지 않은 정책'은 없었다. 구현하며 새로 보인 정책 결정도 없었다(좌석이 없는 회차의 0/0은 운영 데이터에 없는 경우이고 API 값만 정하면 된다).

## 진행

1. Issue #126, 루트·`backend/`의 `CLAUDE.md`, 결정 0330·0332·0201·0236·0453·0440, 명세 2.2·5장·6.2·6.3·6.12, #96 기록, 공연 조회 코드(`PerformanceQueryService`, `SeatAvailability`,
   `SeatRepository`, `HoldRepository`, 좌석 알림의 `JpaSeatStateReader`)를 읽었다. `origin/main`(`fa0db9a`, #125 병합 뒤)에서 브랜치를 `feat/126-remaining-seats-api`로 바꿨다.
2. **세는 방법**을 정했다(결정 [0481](../decisions/0481-remaining-seats-impl.md)). 좌석의 API 상태는 공연 상세·선점·좌석 알림이 모두 `SeatAvailability` 한 곳으로 판정한다.
   SQL 한 문장으로 만료까지 세면 가장 가볍지만 R3 경계가 두 곳이 되고, 좌석 엔티티를 모두 읽으면 첫 화면마다 수천 개를 읽는다.
   그래서 좌석을 `(공연, 저장 상태, holdId)`로 묶어 세고, 묶음마다 `SeatAvailability`로 판정했다. HELD 좌석은 선점마다 한 묶음이라 판정 횟수는 선점 수만큼이다.
3. **실패하는 테스트를 먼저 썼다.** `WorkRemainingSeatsApiTest`(새, 8개)와 `WorkApiTest` 모양 테스트(회차 항목 4개 → 6개). 선점·결제·해제·취소는 실제 API로 만들었다.
   돌리자 9개가 기대한 이유(항목 없음)로 실패했다.
4. 구현했다: 세는 쿼리(`SeatRepository`), `SeatGroupCount`, `UpcomingWork.UpcomingPerformance`, `findUpcomingWorks`, `WorkPerformanceResponse`. 작품·공연 테스트가 모두 통과했다.
   회차가 하나도 없을 때 세는 쿼리에 빈 id 목록이 가는데, Hibernate가 처리해 빈 목록 테스트가 통과했다(따로 막지 않았다).
5. **되돌림 확인**(R3):
   - 판정을 '저장 상태가 AVAILABLE인 좌석만'으로 바꿔 만료된 선점의 좌석도 빼자 R3 테스트 4개(상태 섞임, 만료 경계, 덮어쓴 선점, 6.3과 같음)가 실패했다.
   - 판정 시각을 1초 앞으로 당기자 같은 4개가 실패했다.
   - 원래대로 돌린 뒤 모두 통과했다.
6. `./scripts/verify.sh mutation`: 465개 중 448개를 감지해 96.3%(기준 93% 통과). 측정 대상(27개)은 바꾸지 않았다.
   `PerformanceQueryService`의 변이는 16개(#120 측정보다 5개 늘어남)이고 모두 죽었다. 남은 17개(살아남음 13, 덮이지 않음 4)는 #120 측정(`docs/mutation-testing.md` 'R11 대상 추가')과 같은 클래스·분류다.
7. 문서: 명세 5장(`WorkPerformance`)·6.12(두 필드의 정의와 예시), 대응표(R3·R9 행과 '규칙 밖 명세 동작'의 작품별 공연 목록 행), 결정 0480·0481.
8. `origin/main`에 새 커밋이 없었다. 로컬 `./scripts/verify.sh` 전체(하네스 → 백엔드 → 프론트엔드 → E2E → 부하 검사)가 통과했다.
9. PR [#128](https://github.com/Rasit-NP/curtain-call/pull/128)을 열었다. 구현 결함은 찾지 않아 `docs/agent-log.md`는 고치지 않았다.

## 결과

사람이 PR [#128](https://github.com/Rasit-NP/curtain-call/pull/128)을 PR CI `verify`가 통과한 뒤 2026-12-01 15:13(한국 시간)에 main에 병합했다(병합 커밋 `2a65b3c`). main CD([실행 46588774958](https://github.com/Rasit-NP/curtain-call/actions/runs/46588774958))가 `verify`의 프론트엔드 테스트 간헐 실패(#132에서 고침)로 멈춰 이 커밋은 배포되지 않았다. 17분 뒤 #127 병합 커밋(`0cde540`)의 CD가 이 변경까지 함께 배포했다.
병합한 내용: feat: 작품 화면의 남은 좌석 수(백엔드) — GET /api/works 회차마다 remainingSeats·totalSeats.

이 절은 처음에 없었다. 병합 뒤 [#136](https://github.com/Rasit-NP/curtain-call/issues/136)에서 더했다.
