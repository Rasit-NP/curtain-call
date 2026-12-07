# 0710. 입장 처리 백엔드의 구조: V15 한 파일, 입장 코드는 DB 기본값을 엔티티가 읽기만, 직원 권한은 보안 설정의 AuthorizationManager, checkin·staff 패키지, 덧붙임 항목은 ApiException, 시험 회차는 공연 주기 생성, 요청 오류 로그의 값 빼기

- 상태: 에이전트 결정
- 날짜: 2026-12-07
- 결정한 사람: 에이전트(Issue #175 '에이전트가 정하는 것': 클래스·패키지 구조, 내부 이름, 마이그레이션 구성, 시드·시연 데이터를 넣는 방법)
- 관련: Issue [#175](https://github.com/Rasit-NP/curtain-call/issues/175), 결정 [0702](0702-entry-code-and-staff-storage.md)(저장), [0703](0703-check-in-order-and-locking.md)(순서·잠금),
  [0704](0704-check-in-api-and-screen-details.md)(API), [0705](0705-check-in-test-matrix-and-docs.md), [0711](0711-k6-check-in-round-design.md), spec 2.1·2.7·3.4·6.9·6.18

## 결정

1. **마이그레이션**: 스키마는 `V15__add_entry_codes_and_staff.sql` 한 파일이다. `reservations`에 `entry_code`(NOT NULL, 기본값 `'CC1-' || upper(replace(gen_random_uuid()::text,'-',''))`, 유니크),
   `checked_in_at`·`checked_in_by_user_id`(둘이 함께 있거나 함께 없다는 CHECK)를 더하고, `retired_entry_codes`(입장 코드 기본 키, 예매 id, 바꾼 시각), `staff_members`(사용자 id 기본 키, `all_venues`),
   `staff_venues`(직원·공연장 복합 키)를 만든다. 휘발성 기본값이라 이미 있는 예매(취소한 예매 포함)도 열을 더할 때 행마다 다른 값을 받는다.
2. **입장 코드를 만드는 곳은 DB 하나**: `Reservation.entryCode`는 `insertable=false, updatable=false`와 `@Generated`로 DB가 넣은 값을 읽기만 한다. 새 예매(결제 승인, 나눠 선물의 새 예매)는 INSERT에서 기본값을 받고,
   나누기·통째 선물의 바꾸기는 `ReservationRepository.retireEntryCode`의 CTE 한 문장(`SET entry_code = DEFAULT` + 바꾸기 전 값을 `retired_entry_codes`에 넣기)이다.
   JVM에서 난수를 만들지 않으므로 되돌린 직전 판 백엔드가 넣는 예매도 같은 규칙의 값을 받는다(0702의 7번).
3. **입장 처리의 찾기·잠금**: 입장 코드·예매번호로 예매 id만 잠그지 않고 찾고(엔티티를 읽지 않는 네이티브 조회) → `lockById`로 잠그며 읽고 → `checkin.domain.TicketCheck.judge`로 판정 → 잠근 뒤 읽은 시각으로 `Reservation.checkIn`.
   지금 값에 없으면 `isRetiredEntryCode`로 409 TICKET_REPLACED와 404 TICKET_NOT_FOUND를 가른다. 입장 가능 시간은 `checkin.domain.CheckInWindow`(공연 시작 시각과 지금의 한국 날짜가 같은가) 한 곳이다.
4. **직원 권한은 보안 설정에서**: `staff.infra.StaffAuthorization`이 `AuthorizationManager` 둘(`staffOnly`: `/api/staff/**`, `membersOnly`: 대기열 경로, `POST /api/holds`·`/api/payments`·`/api/payments/confirm`)을 주고,
   요청마다 토큰의 사용자 id로 `staff_members`를 읽는다. 로그인한 사용자의 거절은 `staff.infra.StaffForbiddenHandler`(AccessDeniedHandler)가 403 FORBIDDEN ProblemDetail로 쓴다.
   컨트롤러 앞에서 끝나므로 순서가 401 → 403 → 400이고, 직원의 줄 서기·선점·결제는 Redis·토스를 부르지 않는다. 역할을 토큰에 담지 않는다(0702의 6번).
5. **패키지**: 입장 처리는 `checkin`(`api.StaffController`·`CheckInRequest`·`CheckInResponse`, `application.CheckInService`·`CheckInResult`, `domain.TicketCheck`·`CheckInWindow`),
   직원은 `staff`(`domain.StaffMember`·`StaffMemberRepository`, `infra.StaffAuthorization`·`StaffForbiddenHandler`)다. 예매의 입장 기록·거절은 `Reservation`에 둔다(`checkIn`, `isCheckedIn`, 취소·선물·나누기에서 입장한 예매면 예외).
6. **거절의 덧붙임 항목**: `ApiException.withProperty(이름, 값)`으로 담고 `GlobalExceptionHandler`가 ProblemDetail의 `code` 옆에 그대로 둔다(`performance`는 공연 요약 응답, `checkedInAt`은 Instant).
   오류 본문을 만드는 곳은 지금처럼 공통 처리기 하나다.
7. **로그인 응답의 `staff`**: 로그인·회원가입 응답에 `staff`(불리언)를 더한다. 로그인은 그 사용자의 직원 행이 있으면 참, 회원가입은 늘 거짓이다(직원은 가입으로 만들 수 없다).
8. **직원 계정 넣기**: local·e2e는 시드 `V1008__seed_staff.sql`, prod는 시연 데이터 `db/demo/V15.1__demo_staff.sql`(아이디가 있으면 넣지 않음, 닉네임이 겹치면 실패)이다. 해시는 둘이 다르게 만들었다.
   처음에는 반복 마이그레이션(`R__demo_staff.sql`)으로 썼다가 되돌린 직전 판이 뜨지 못하는 것을 찾아 버전 15.1로 바꿨다(결정 [0713](0713-demo-staff-versioned-for-rollback.md)).
   develop에 병합된 시드·마이그레이션 파일은 고치지 않았다.
9. **입장 처리 시험 회차(spec 6.9)**: `PerformanceSchedule.checkInTrial`(오늘 한국 23:59, 첫 작품, 첫 공연장)과 `PerformanceGenerator.ensureCheckInTrial`(같은 공연장·시각이 있으면 그 회차)로 만들고,
   e2e 프로필의 `testsupport.api.CheckInTrialController`(`POST /api/test-support/check-in-performance`)가 부른다. 공연 주기 생성의 유니크 제약(공연장·시작 시각)을 그대로 쓴다.
10. **요청 오류 로그에서 값을 뺌**: `GlobalExceptionHandler`의 요청 오류 디버그 로그는 검증 실패(`BindException`)면 항목 이름만 남긴다(`summary`). 프레임워크 메시지에 거절된 값(입장 코드)이 들어 있어서다(spec 2.7).

## 근거

- 2: 입장 코드를 JVM과 DB 두 곳에서 만들면 되돌린 직전 판 백엔드가 넣는 예매에 값이 없어 NOT NULL이 깨지거나, 두 규칙이 어긋난다. DB 기본값 하나면 어느 판이 넣어도 같다.
- 3: 백엔드 규칙의 '잠금 조회 전에 같은 엔티티를 일반 조회로 불러오지 않는다'를 지키면서 입장 코드로 예매를 찾기 위해 id만 읽는다.
- 4: 역할을 토큰에 담으면 직원 행을 지워도 토큰 유효 시간(1시간) 동안 직원으로 남는다. 보안 설정에서 거절하면 컨트롤러·서비스마다 검사를 두지 않아도 되고 순서가 명세(6.18)와 맞는다.
- 10: `EntryCodeLoggingTest`가 디버그 로그에서 입장 코드를 찾아 드러났다(`docs/agent-log.md`).

## 고려했지만 고르지 않은 것

- 입장 코드를 JVM의 `SecureRandom`으로 만들어 INSERT에 넣기: 위 2번의 되돌리기 호환.
- 직원 여부를 서비스에서 검사하기: 400(입력 검증)이 403보다 먼저 나와 명세 순서와 다르고, 직원의 선점이 Redis를 부른다.
- 시험 회차를 별도 표·별도 작품으로 두기: 공연 주기 생성의 공연과 같은 모양이어야 화면·대기열·결제가 그대로 돈다.

## 적용과 남은 점

- 위 파일과 `SecurityConfig`, `ReservationGiftService`(바꾸기, 입장한 예매 거절, 직원 받는 사람), `ReservationCancelService`(입장한 예매 거절), 응답 DTO(`ReservationDetailResponse`의 `entryCode`·`checkedInAt`,
  `MyReservationResponse`의 `checkedInAt`), 루트 `CLAUDE.md`의 오류 코드 표, 프론트엔드 `errorMessages.ts`.
- 직원 화면은 프론트엔드 Issue #176이 만든다.
