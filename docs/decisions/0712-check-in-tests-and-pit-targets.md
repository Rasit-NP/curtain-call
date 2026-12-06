# 0712. 입장 처리 백엔드의 테스트 방법과 뮤테이션 대상: 기능별 통합 테스트 클래스 여섯, 동시성은 예매 행을 직접 잠가 순서를 만듦, 입장 코드는 DB에서 읽는 도우미, 새 뮤테이션 대상 다섯

- 상태: 에이전트 결정
- 날짜: 2026-12-07
- 결정한 사람: 에이전트(Issue #175 '에이전트가 정하는 것': 테스트 방법, 뮤테이션 대상)
- 관련: Issue [#175](https://github.com/Rasit-NP/curtain-call/issues/175), 결정 [0705](0705-check-in-test-matrix-and-docs.md)(대응표), [0710](0710-check-in-backend-structure.md), [0711](0711-k6-check-in-round-design.md)(k6),
  [0143](0143-payment-concurrency-test-latch.md)(래치), [0453](0453-pit-targets-r11.md)·[0623](0623-pit-targets-queue.md)(뮤테이션 대상), `docs/test-matrix.md` R14·R15 절

## 결정

1. **통합 테스트 클래스**(모두 `backend/src/test/java/com/curtaincall/checkin/`, `@Tag("integration")`):
   - `CheckInApiTest`: 입장 처리 API의 정상·거절·경계·판정 순서·덧붙임 항목, 회차 목록, 입장 처리가 R2·좌석·선점·결제를 바꾸지 않음, 시작한 회차(R7).
   - `StaffAuthorizationApiTest`: 401 → 403 → 400 순서, 직원의 줄 서기·순서 확인·나가기·선점·결제 준비·승인 403. Redis를 멈춰 두고도 403이 나오는 것으로 직원 요청이 Redis를 부르지 않음을 본다.
   - `EntryCodeApiTest`: R14(결제·나누기·통째 선물의 입장 코드, 다시 보낸 같은 선물, 거절된 선물, 취소, 시간, 목록·남의 상세).
   - `CheckedInReservationApiTest`: 입장한 예매의 취소·선물·나눠 선물 거절과 순서(R7·R9·R10).
   - `CheckInConcurrencyTest`: 같은 표 동시 입장 처리(반복), 입장 처리와 취소·선물의 겹침, 같은 결제의 다른 예매 취소를 기다리지 않음.
     겹침은 테스트가 예매 행을 직접 `FOR UPDATE`로 잡아 두고 두 요청을 차례로 보내 순서를 정한다(`inLockOrder`, 결정 0143의 래치와 같은 생각).
   - `CheckInSideEffectsTest`: 입장 처리가 좌석 알림(R11)·대기열과 그 입장(R12·R13)을 바꾸지 않음(`SeatEventIntegrationTest` 상속).
   - 그 밖에 `EntryCodeMigrationTest`(V14 → 최신에서 이미 있는 예매 채우기, 직전 판이 입장 코드 없이 넣는 예매), `EntryCodeLoggingTest`(로그에 입장 코드가 없음), e2e 프로필의 `testsupport.CheckInTrialApiTest`.
2. **도우미**: `support.CheckInRequests`(입장 처리·회차 목록 요청), `support.TestStaff`(직원 만들기·지우기, 입장 코드·지난 입장 코드·입장 기록을 DB에서 읽기).
   취소한 예매는 예매 상세가 404라 입장 코드를 DB에서 읽는다. 입장 코드는 테스트에서도 로그에 남기지 않는다.
3. **단위 테스트**: `CheckInWindowTest`(한국 날짜 경계), `TicketCheckTest`(판정 순서), `StaffAuthorizationTest`(익명·회원·직원), `RequestErrorLogSummaryTest`(검증 실패 로그에 값이 없음),
   `ReservationTest`·`PerformanceScheduleTest`에 더한 테스트.
4. **기존 테스트의 기대값 변경**: 명세가 바꾼 응답 모양(예매 상세 12항목, 내 예매 8항목, 로그인·회원가입 응답 `staff`)과 시드 내용(직원 계정, `staff_members` 표)만 고쳤다. 규칙의 기대값은 바꾸지 않았다.
5. **뮤테이션 대상**(`build.gradle`의 `targetClasses`): `checkin.domain.CheckInWindow`, `checkin.domain.TicketCheck`, `checkin.application.CheckInService`, `staff.infra.StaffAuthorization`,
   `staff.infra.StaffForbiddenHandler`를 더한다(30 → 35개). R14의 바꾸기·입장한 예매 거절은 이미 대상인 `ReservationGiftService`·`ReservationCancelService`·`Reservation`에 든다.
   입장 코드를 만드는 일과 바꾸는 CTE는 SQL이라 PIT가 바꾸지 못하고 통합 테스트가 맡는다.

## 근거

- 1: 대응표의 R14·R15 행이 많아(백엔드 행 40개 남짓) 한 클래스에 모으면 읽기 어렵다. 관점(API, 권한, 입장 코드, 입장한 예매, 동시성, 부작용)으로 나눴다.
- 1의 겹침: 래치로 서비스 안에 멈출 곳을 만들면 운영 코드에 시험용 훅이 생긴다. 예매 행을 테스트가 먼저 잠그면 운영 코드 그대로 '먼저 잠근 쪽'을 정할 수 있다.
- 5: 판정(입장 시간, 판정 순서, 잠금 뒤 기록, 직원 권한)을 내는 클래스만 더한다. 응답 DTO와 컨트롤러는 판정이 없다.

## 고려했지만 고르지 않은 것

- 입장 코드를 테스트에서 예매 상세 API로만 읽기: 취소한 예매는 404라 읽을 수 없다.
- `StaffController`·`CheckInRequest`를 뮤테이션 대상에 넣기: 입력 검증(둘 중 하나)은 검증 어노테이션이라 API 테스트가 직접 본다. 넣으면 측정 시간만 는다.
