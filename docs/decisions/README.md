# 결정 기록 (작업용)

에이전트가 작업 중에 지금 유효한 결정을 확인하는 문서다. 결정 하나에 파일 하나(`NNNN-제목.md`)를 둔다.
작업을 시작하기 전에 이 목차를 읽고, 관련 결정 파일을 연다. 판단의 자세한 경위는 [`docs/history/`](../history/README.md)에 있다.

## 쓰는 법

- 새 결정은 다음 번호로 파일을 만들고 이 목차에 한 줄을 더한다. 목차와 파일이 어긋나면 `verify.sh harness`가 실패한다.
- 항목: 상태, 날짜, 결정한 사람, 관련 Issue·PR, 결정, 근거, 고려했지만 고르지 않은 것, 적용과 남은 점.
- 상태는 '결정한 사람'으로 정한다([0045](0045-decision-status-by-decider.md)).
  - `채택`: 사람이 정했거나 확인한 결정.
  - `제안`: 사람에게 물었고 답을 기다릴 때만 쓴다. 답을 받으면 답대로 적고 `채택`으로 바꾼다.
  - `에이전트 결정`: 에이전트가 정하고 사람이 확인하지 않은 결정. PR이 병합돼도 `채택`으로 바꾸지 않는다. 사람이 확인하면 그때 `채택`으로 바꾼다.
  - `대체됨(→NNNN)`: 새 결정으로 바뀐 결정.
- 확인은 사람이 그 결정을 두고 답한 것이다. PR 병합, 보고 뒤 무응답은 확인이 아니다.
- '결정한 사람'에 사람과 에이전트가 함께 있으면, 사람이 정하거나 확인하지 않은 내용이 남아 있는 한 `에이전트 결정`이다. 사람이 정한 부분은 '결정한 사람'에 적는다.
- 결정을 바꿀 때는 원래 파일을 고치지 않는다. 새 파일을 만들고 원래 파일의 상태만 `대체됨(→NNNN)`으로 바꾼다.
- 목차의 상태와 파일의 상태를 같게 둔다.

## 목차

| 번호 | 결정 | 상태 |
|---|---|---|
| [0001](0001-verify-single-entry.md) | 검증은 verify.sh 하나로, 영역은 표식 파일로 판단 | 에이전트 결정 |
| [0002](0002-stop-hook-quick.md) | 작업을 끝낼 때 Stop 훅으로 quick 검증, 같은 턴에 한 번만 막기 | 에이전트 결정 |
| [0003](0003-hold-is-seat-bundle.md) | 선점 1건은 좌석 묶음(1~4석), 결제는 선점 1건 | 채택 |
| [0004](0004-hold-release.md) | 결제 전 다른 화면으로 가면 선점 해제, 창을 닫으면 만료까지 유지 | 채택 |
| [0005](0005-payment-failed-402.md) | 결제 거절은 402 PAYMENT_FAILED, 같은 키 재요청에는 같은 402 | 채택 |
| [0006](0006-idempotency-record.md) | 멱등 키는 사용자별, 검증을 통과한 결제 결과는 모두 저장, 같은 키 동시 요청은 기다림 | 에이전트 결정 |
| [0007](0007-flat-api.md) | API는 평면 자원으로 | 채택 |
| [0008](0008-auth-required-only.md) | 프론트의 '401이면 토큰 삭제·로그인 이동'은 AUTH_REQUIRED에만 | 채택 |
| [0009](0009-seat-hold-id.md) | 좌석에 지금 잡은 선점(holdId)을 둔다 | 에이전트 결정 |
| [0010](0010-security-in-auth-issue.md) | 첫 설정에서 Spring Security를 빼고 인증 Issue에서 한 번에 넣는다 | 채택 |
| [0011](0011-dev-db-credentials.md) | 로컬·E2E DB 접속 정보는 개발 전용 값으로 저장소에 둔다 | 에이전트 결정 |
| [0012](0012-backend-error-mapping.md) | 백엔드 오류 응답: 입력 오류 상태만 INVALID_INPUT, 기능 오류는 ApiException, 나머지는 500 | 에이전트 결정 |
| [0013](0013-flyway-out-of-order-local.md) | local·e2e에서 Flyway out-of-order를 켠다 | 에이전트 결정 |
| [0014](0014-error-code-table-test.md) | 오류 코드 enum은 루트 CLAUDE.md 표를 읽어 검사하고, Gradle 입력으로 선언한다 | 에이전트 결정 |
| [0015](0015-health-probes-off.md) | health 응답을 {"status":"UP"}로 두려고 프로브 그룹을 끈다 | 에이전트 결정 |
| [0016](0016-integration-test-base.md) | 통합 테스트는 컨테이너 하나 공유, 테스트 시계, 테이블 비우기 | 에이전트 결정 |
| [0017](0017-java21-toolchain.md) | Java 21을 Gradle 툴체인으로 고정 | 에이전트 결정 |
| [0018](0018-frontend-error-fallback.md) | 프론트: code가 없는 오류 응답은 INTERNAL_ERROR | 대체됨(→0133) |
| [0019](0019-frontend-no-response.md) | 프론트: '응답 없음'은 프론트 전용 NO_RESPONSE, 본문 수신 중 끊김도 포함 | 에이전트 결정 |
| [0020](0020-frontend-auth-option.md) | 프론트 API 클라이언트의 auth는 기본값 없는 필수 옵션 | 에이전트 결정 |
| [0021](0021-frontend-lint-boundaries.md) | fetch는 src/api, localStorage는 src/auth에서만 쓰도록 ESLint로 막는다 | 에이전트 결정 |
| [0022](0022-nvmrc-exact.md) | .nvmrc는 정확한 버전으로 고정 | 에이전트 결정 |
| [0023](0023-review-depth-by-risk.md) | 리뷰 강도는 PR 위험도로 정하고 항상 명시 | 에이전트 결정 |
| [0024](0024-docs-two-tracks.md) | 문서화를 작업용 결정 기록과 포트폴리오용 진행 기록으로 나눈다 | 채택 |
| [0025](0025-msw-unhandled-error-strategy.md) | 프론트 테스트: 핸들러 없는 요청은 MSW 'error' 전략으로 막고, 테스트가 끝날 때 처리 중인 요청을 기다린다 | 에이전트 결정 |
| [0026](0026-issue-creation-scope.md) | Issue 등록은 로드맵에서 지금 진행할 단계만, 더 필요하면 목록을 먼저 보여 주고 묻는다 | 대체됨(→0185) |
| [0027](0027-issue-per-worktree-session.md) | Issue 작업은 Issue마다 별도 세션과 그 세션의 git 워크트리에서, 메인 체크아웃은 고치지 않는다 | 채택 |
| [0028](0028-instruction-scope.md) | 사람의 마지막 지시에 적힌 일만 하고, 행동은 그 행동을 지시받은 뒤에 한다 | 채택 |
| [0029](0029-guard-main-checkout-hook.md) | 메인 체크아웃 파일 수정을 PreToolUse 훅으로 막고, 메인 워크트리는 git으로 판단한다 | 채택 |
| [0030](0030-guard-undecidable-input.md) | 메인 체크아웃 훅: 판단할 수 없는 입력과 다른 저장소의 파일은 막지 않고, jq가 없으면 sed로 읽는다 | 에이전트 결정 |
| [0031](0031-security-paths-and-error-dispatch.md) | 보안 설정: 공개 경로는 메서드까지 정하고, 오류 전달(ERROR 디스패치)은 인증 없이 지나게 한다 | 에이전트 결정 |
| [0032](0032-jwt-validation.md) | 토큰 검증: 기본 검증기 대신 주입한 시계·허용 오차 0·exp 필수·sub 숫자 필수 | 대체됨(→0038) |
| [0033](0033-current-user-id.md) | 컨트롤러는 현재 사용자 id를 @CurrentUserId로만 얻는다 | 대체됨(→0039) |
| [0034](0034-login-and-auth-errors.md) | 로그인은 빈이 아닌 DaoAuthenticationProvider로 확인하고, 인증 오류 응답도 공통 처리기가 만든다 | 에이전트 결정 |
| [0035](0035-errors-outside-mvc.md) | MVC 밖 오류: /error 컨트롤러, Tomcat 파라미터 해석 예외, Tomcat 오류 보고 밸브 | 대체됨(→0037) |
| [0036](0036-seed-accounts.md) | 계정 시드: 시연용 demo, E2E용 e2e-user1·e2e-user2, 테스트에서는 시드 파일을 직접 실행해 검증 | 에이전트 결정 |
| [0037](0037-errors-outside-mvc-v2.md) | MVC 밖 오류(개정): Tomcat이 거부한 요청은 별도 규칙으로 code를 정하고, 밸브는 공통 처리기와 같은 필드로 쓴다 | 에이전트 결정 |
| [0038](0038-jwt-validation-v2.md) | 토큰 검증(개정): sub는 1 이상의 long이어야 한다 | 에이전트 결정 |
| [0039](0039-current-user-id-v2.md) | 현재 사용자 id(개정): 토큰이 없으면 @CurrentUserId가 401 AUTH_REQUIRED를 낸다 | 에이전트 결정 |
| [0040](0040-frontend-auth-required-central.md) | 프론트: 401 AUTH_REQUIRED는 API 클라이언트가 토큰을 지우고 알리며, 최상위 레이아웃 한 곳이 로그인 화면으로 보낸다 | 대체됨(→0043) |
| [0041](0041-frontend-login-return-path.md) | 프론트: 로그인 뒤 돌아갈 경로는 location state로 넘기고 앱 안의 경로만 받는다. 가드 이동에는 안내 문구를 붙이지 않는다 | 에이전트 결정 |
| [0042](0042-frontend-guard-test-route.md) | 프론트 테스트: 가드는 실제 라우트 구성에 테스트용 보호 화면을 더해 검증하고, user-event와 가짜 타이머는 shouldAdvanceTime으로 함께 쓴다 | 에이전트 결정 |
| [0043](0043-frontend-auth-required-sent-token.md) | 프론트: 401 AUTH_REQUIRED 공통 처리는 그 요청에 보낸 토큰이 지금 토큰과 같을 때만 한다 | 에이전트 결정 |
| [0044](0044-ask-policy-before-implementing.md) | 정책 결정(사용자가 겪는 동작, API 계약, 계정·인증·보안, Issue에서 정하기로 한 값, 규칙 모호·충돌)은 구현 전에 Issue 세션에서 사람에게 묻는다 | 채택 |
| [0045](0045-decision-status-by-decider.md) | 결정 상태는 결정한 사람으로 정한다: '제안'은 물었을 때만, 확인받지 않은 에이전트 결정은 '에이전트 결정', 병합은 확인이 아니다 | 채택 |
| [0046](0046-venue-seat-layout.md) | 좌석 배치는 공연장마다 다르고, 통로와 빈자리까지 표현한다 | 채택 |
| [0047](0047-seat-grid-position.md) | 좌석 응답 Seat에 gridRow·gridColumn(1부터)을 더한다 | 채택 |
| [0048](0048-venue-performance-schema.md) | 공연장·배치·공연·공연 좌석 테이블: 공연 좌석은 공연장 배치를 복사하고, 제약은 공연 좌석에 직접 건다 | 에이전트 결정 |
| [0049](0049-performance-seed.md) | 공연 시드: 배치가 다른 공연장 2곳, 공연 3개, 모든 좌석 AVAILABLE. 시드 테스트는 값이 아닌 성질만 본다 | 에이전트 결정 |
| [0050](0050-performance-detail-id-errors.md) | 공연 상세의 performanceId: long으로 해석할 수 없으면 400 INVALID_INPUT, 0·음수는 없는 공연(404) | 채택 |
| [0051](0051-seat-grid-orientation-and-size.md) | 좌석 배치 격자: 1번째 줄이 무대 쪽이고, 격자 크기는 좌석 위치의 최댓값으로 정한다 | 채택 |
| [0060](0060-frontend-query-screens.md) | 프론트: 공연 목록·내 예매 화면 표시, 공통 헤더, 로그아웃 | 채택 |
| [0061](0061-frontend-header-login-logout.md) | 프론트: 헤더 로그인 뒤에는 보던 화면으로, 로그인 화면에도 헤더, 로그아웃 뒤 안내 문구 없음 | 채택 |
| [0062](0062-frontend-load-status-role.md) | 프론트: 화면 제목·항목 배치, 로딩·빈 목록 문구는 role="status"이고 오류 문구만 role="alert" | 에이전트 결정 |
| [0063](0063-frontend-header-token-subscription.md) | 프론트: 헤더의 로그인 상태는 토큰 저장소의 변경 알림으로 다시 그리고, 로그아웃은 일반 이동(push)으로 보낸다 | 에이전트 결정 |
| [0064](0064-frontend-date-format-intl.md) | 프론트: 일시는 Intl.DateTimeFormat(Asia/Seoul)의 부분을 받아 직접 이어 붙인다 | 에이전트 결정 |
| [0065](0065-frontend-load-hook-and-screen-tests.md) | 프론트: 화면 데이터는 useLoad 훅으로 불러오고, 화면 테스트는 라우터 위치가 아니라 그려진 화면을 기다린다 | 에이전트 결정 |
| [0070](0070-hold-schema.md) | 선점 테이블: holds와 hold_seats, 좌석의 hold_id, HELD일 때만 hold_id가 있다는 DB 제약 | 에이전트 결정 |
| [0071](0071-missing-token-user-not-handled.md) | 토큰의 사용자가 DB에 없으면 따로 처리하지 않는다(선점을 저장할 때 외래 키가 막아 500) | 채택 |
| [0072](0072-json-numbers-strict.md) | 요청 본문의 숫자 필드는 JSON 숫자 그대로만 받는다(정수 자리의 소수와 숫자 문자열은 400 INVALID_INPUT) | 채택 |
| [0073](0073-hold-concurrency.md) | 선점 동시성: 사용자 행 잠금으로 같은 사용자 요청을 한 줄로, 좌석은 id 오름차순 한 문장으로 잠그고, 404·한도 검사는 좌석을 잠그기 전에 | 대체됨(→0100) |
| [0074](0074-valid-hold-single-place.md) | 유효한 선점의 판정은 Hold.isValidAt 한 곳에 둔다: 보유 좌석 수와 좌석의 API 상태도 이 판정을 쓴다 | 에이전트 결정 |
| [0080](0080-frontend-seat-selection-human.md) | 프론트: 좌석 선택 화면 — 범례 두 가지, 표시 이름 A3, 409는 선택을 비우고 다시 불러오기, 5번째 좌석은 눌러도 선택되지 않음 | 채택 |
| [0081](0081-frontend-seat-selection-recommended.md) | 프론트: 좌석 선택 화면 — 공연 정보, 무대, 고른 좌석·합계, 빈 상태, 요청 중 막기, 문구 지우기, 409 뒤 다시 불러오기, 이동 방식 | 에이전트 결정 |
| [0082](0082-frontend-seat-selection-impl.md) | 프론트: 좌석 선택 화면은 공연마다 새로 만들고, 409 뒤 다시 불러오기는 화면이 직접 하며 그동안도 막는다. 격자 위치는 인라인 스타일로 검증한다 | 에이전트 결정 |
| [0090](0090-path-id-ascii-decimal.md) | 경로 id는 ASCII 10진 정수 표기만 받는다(공백·16진수·ASCII가 아닌 숫자는 400 INVALID_INPUT, `+2`·`02`는 받는다) | 채택 |
| [0091](0091-strict-long-binding.md) | 경로·쿼리의 long 값은 모든 컨트롤러의 바인더에 등록한 편집기 하나로 해석한다(변환 서비스의 변환기는 쓰지 않는다) | 에이전트 결정 |
| [0100](0100-hold-concurrency-v2.md) | 동시성 잠금 순서(개정): 사용자 행 → 선점 행 → 좌석 id 오름차순. 결제도 사용자 행을 먼저 잠가 같은 사용자의 선점 생성과 한 줄로 서고, 해제는 사용자 행을 잠그지 않는다 | 에이전트 결정 |
| [0110](0110-seat-notice-clear-on-select-test.md) | 프론트: '좌석을 고르면 안내 문구를 지운다'는 409 HOLD_LIMIT_EXCEEDED 뒤에 좌석을 고르는 새 테스트로 검증하고, 기존 테스트 이름은 '취소'만 말하게 바꾼다 | 에이전트 결정 |
| [0120](0120-hold-query-release-impl.md) | 선점 조회·해제 구현: 해제는 선점 행을 잠근 뒤 주인·상태를 보고, 선점의 좌석 묶음을 id 오름차순으로 잠가 holdId가 이 선점인 좌석만 되돌린다. 조회는 잠그지 않는다 | 에이전트 결정 |
| [0121](0121-release-race-test-staggered.md) | 해제·선점 경합 테스트: 해제를 반복마다 0~10ms 늦게 보내 선점이 먼저 좌석을 잡는 순서도 만든다 | 에이전트 결정 |
| [0130](0130-frontend-payment-human.md) | 프론트: 결제 화면 — 시계 없이 만료는 서버만 판단, 만료면 결제 버튼을 남기고 막음, 제한 안내 문구, '뒤로 가기' 버튼 | 채택 |
| [0131](0131-frontend-payment-recommended.md) | 프론트: 결제 화면 — 제목·정보, 예매 완료 표시, 결제 중 이동 막기, 해제를 기다린 뒤 이동, AUTH_REQUIRED는 해제하지 않음, 404 뒤 버튼, 문구 지우기 | 에이전트 결정 |
| [0132](0132-frontend-late-responses-and-auth-notice.md) | 프론트: 떠난 뒤 온 선점 성공은 해제하고, 떠난 뒤 온 로그인 성공은 토큰만 저장한다. AUTH_REQUIRED 문구는 로그인 화면에만 보인다 | 에이전트 결정 |
| [0133](0133-frontend-error-fallback-v2.md) | 프론트(개정): code가 없는 오류 응답은 INTERNAL_ERROR, 단 code가 없는 502·503·504는 응답 없음(NO_RESPONSE) | 에이전트 결정 |
| [0134](0134-frontend-payment-impl.md) | 프론트: 결제 화면은 라우터 이동을 useBlocker로, 로그아웃을 확인 장치로 막고 해제 판단을 한 함수에 모은다. '뒤로 가기'는 좌석 선택 화면이 남긴 기록 표시로 되돌릴지 정한다 | 에이전트 결정 |
| [0140](0140-reservation-payment-schema.md) | 예매·결제 테이블: reservations와 reservation_seats, payments. 한 선점에 예매 하나, 한 좌석에 예매 하나, 승인된 결제에만 예매가 있다는 DB 제약. 예매 시각은 판정 시각 | 에이전트 결정 |
| [0141](0141-idempotency-key-format.md) | Idempotency-Key는 ASCII 출력 문자(0x21~0x7E) 1~100자이고 헤더는 하나여야 한다. 그 밖은 400 INVALID_INPUT |대체됨(→0570) |
| [0142](0142-payment-impl.md) | 결제 구현: 잠금 뒤 판정하고 결과를 값으로 돌려 커밋한다(402도 결제 FAILED가 남는다). 선점은 판정 시각으로 PAID, 모의 결제는 한 구현에 테스트 조작을 둔다 | 에이전트 결정 |
| [0143](0143-payment-concurrency-test-latch.md) | 결제 동시성 테스트: 모의 결제를 멈추고, 나중 요청이 DB 행 잠금을 기다리는 것을 pg_stat_activity로 확인한 뒤 푼다 | 에이전트 결정 |
| [0150](0150-idempotency-record-schema.md) | 멱등 기록 테이블: (사용자, 키) 유니크, 선점은 외래 키 없이, 응답은 상태 코드와 본문(201은 응답 본문 JSON 그대로, 오류는 code·detail) | 에이전트 결정 |
| [0151](0151-idempotency-impl.md) | 멱등 키 처리: 사용자 행 뒤에 INSERT … ON CONFLICT DO NOTHING으로 키를 먼저 잡고, 결과 응답을 같은 트랜잭션에서 채운다. 응답 모양은 API 계층이 넘기고, 처음 응답도 저장값으로 만든다 | 에이전트 결정 |
| [0152](0152-idempotency-test.md) | 멱등 키 테스트: 다시 처리하면 결과가 달라지는 상황에서 같은 키로 보내고, 응답은 상태·Content-Type·본문 문자열로 비교한다. 500은 모의 결제의 '다음 호출 실패'로 만든다 | 에이전트 결정 |
| [0160](0160-e2e-reset-impl.md) | E2E 데이터 초기화: Flyway 이력을 뺀 모든 테이블을 한 트랜잭션에서 비우고 시드 파일을 다시 실행한다. 시드 실행은 운영 코드 한 곳에 둔다 | 에이전트 결정 |
| [0161](0161-e2e-environment.md) | E2E 환경: 실행마다 자기 전용 백엔드·프론트엔드·임시 DB를 빈 포트에 새로 띄우고 끝나면 내린다. 사람의 개발 환경은 쓰지도 건드리지도 않는다 | 채택 |
| [0162](0162-e2e-setup-impl.md) | E2E 구성: 백엔드는 따로 둔 소스 세트의 실행기(bootE2eRun)가 Testcontainers DB를 붙여 띄우고, 포트는 설정 파일이 고른 빈 포트를 환경변수로 작업자와 나눈다 | 에이전트 결정 |
| [0163](0163-e2e-test-writing.md) | E2E 테스트 작성: 공연·좌석은 API로 찾고 화면에서는 목록 위치로 고른다. 로그인은 화면으로, 다른 사용자의 선점은 API로 만들고, 요소는 화면 영역으로 좁힌다 | 에이전트 결정 |
| [0170](0170-readme-korean-only.md) | README는 한국어로만 쓴다 | 채택 |
| [0171](0171-readme-after-ui-improvement.md) | README(#60)는 프론트엔드 UI 개선이 병합된 뒤에 쓴다. 지금 화면으로는 스크린샷을 넣지 않고, 범위는 다시 시작할 때 묻는다 | 채택 |
| [0172](0172-readme-scope-run-first.md) | README 범위: 우선 실행 방법 위주로, 꼭 필요한 내용만 쓴다(규칙 요약·기술 스택·개발 방식·API·구성 그림은 지금 넣지 않음) | 대체됨(→0510) |
| [0173](0173-readme-screenshots.md) | README 스크린샷: 데스크톱 화면 3장(좌석 선택·예매 완료·내 예매)을 docs/images/에 PNG로 둔다 | 대체됨(→0511) |
| [0174](0174-readme-content.md) | README 내용 구성: 바로 써 보기 → 로컬 실행 → 검증. 준비물은 JDK 17 이상(앱은 Java 21 툴체인), Node.js 24.16.0, Docker | 대체됨(→0512) |
| [0175](0175-readme-screenshot-method.md) | README 따라 하기와 스크린샷: 임시 compose 프로젝트의 DB와 빈 포트의 bootRun·개발 서버, Playwright로 1280×800(2배율)을 전환 효과 없이 찍는다 | 대체됨(→0511) |
| [0180](0180-roadmap2-transition.md) | 로드맵 1(#13)을 닫고 로드맵 2(#64)로: CI·배포를 먼저 갖춘 뒤 회원가입·UI(필수)와 추가 기능(선택)을 만든다 | 채택 |
| [0181](0181-signup-in-scope.md) | 회원가입을 만든다(필수). 범위 밖 목록에서 빼고, 세부 정책은 로드맵 2의 3단계 Issue에서 정한다 | 채택 |
| [0182](0182-no-queue-no-performance-registration.md) | 대기열과 공연 등록은 만들지 않는다. 공연 등록을 범위 밖 목록에 더한다 | 채택 |
| [0183](0183-github-actions.md) | GitHub Actions를 도입한다 | 채택 |
| [0184](0184-deploy-first.md) | 지금까지 만든 것을 먼저 배포하고, 추가 기능은 그 뒤에 만든다 | 채택 |
| [0185](0185-issue-creation-approval.md) | Issue 등록(개정): 로드맵 #64에서 지금 진행할 단계만, 본문 초안을 사람에게 보여 승인을 받은 뒤 등록한다 | 채택 |
| [0186](0186-handoff-roadmap-issue-scope.md) | 사람에게 넘기는 조건(개정): 로드맵에 있는 Issue는 그 Issue가 범위로 다루는 인증·보안, CI·배포 설정을 그 범위 안에서 고친다 | 채택 |
| [0190](0190-ci-scope-docs-only.md) | CI 실행 범위: main push는 늘 전체, PR은 바꾼 파일이 모두 docs/ 아래면 하네스만 | 채택 |
| [0191](0191-ci-workflow-security.md) | CI 보안: GitHub 공식 actions/*만 커밋 SHA로 고정해 쓰고, 토큰은 contents: read, checkout은 토큰을 남기지 않는다 | 채택 |
| [0192](0192-ci-in-workflow.md) | 작업 흐름: PR 전 로컬 verify.sh 전체는 그대로, PR을 만든 뒤 CI 결과 확인과 실패 수정까지 완료 조건에 넣는다 | 채택 |
| [0193](0193-ci-workflow-impl.md) | CI 구성: ubuntu-24.04의 잡 하나가 verify.sh를 부르고 도구·캐시만 워크플로가 맡는다. 같은 PR의 이전 실행은 취소, 실패하면 요약과 산출물을 남긴다(0162의 'CI는 범위 밖' 대체) | 에이전트 결정 |
| [0200](0200-pit-setup.md) | 뮤테이션 테스트 도입: Gradle PIT 플러그인으로 규칙 코드에 단위·통합 테스트를 함께 돌리고, 연산자 STRONGER·스레드 4·증분 분석 없음으로 잰다 | 에이전트 결정 |
| [0201](0201-pit-target-classes.md) | 뮤테이션 측정 대상: R1~R6을 판정하거나 규칙의 오류 코드를 내는 15개 클래스. 컨트롤러·DTO·조회·공통 오류 처리·모의 결제·로그인은 뺀다 | 대체됨(→0236) |
| [0202](0202-pit-when-to-run.md) | 뮤테이션 테스트 실행 시점: 로컬 수동 명령(verify.sh mutation)과 수동 실행 워크플로. 전체 검증·quick·PR CI에는 넣지 않고, 측정 대상을 바꾼 PR은 돌려 PR 본문에 적는다 | 채택 |
| [0203](0203-pit-threshold.md) | 뮤테이션 점수 기준: 보강 후 재측정 점수의 소수점 버림(93%)보다 낮으면 실패한다. 실패시키는 곳은 verify.sh mutation과 수동 실행 워크플로 | 채택 |
| [0204](0204-pit-survivor-classification.md) | 살아남은 변이는 다섯 갈래로 나누고 설정으로 빼지 않는다. 스프링 시작 코드는 손으로 변이를 넣어 통합 테스트로 확인하고, 직접 만들 수 있으면 단위 테스트를 더한다 | 에이전트 결정 |
| [0210](0210-deploy-hosting.md) | 배포 호스팅: AWS Lightsail 서울 리전 2GB VM 한 대에 Docker Compose로 웹(Caddy)·백엔드·PostgreSQL 17, 프론트엔드와 API는 같은 출처 | 채택 |
| [0211](0211-prod-demo-data.md) | 운영 데이터: 공연장·배치와 시연 계정 demo1~demo5(demo1234), E2E 계정과 공연은 넣지 않고, 배포 서버의 데이터는 초기화하지 않는다 | 채택 |
| [0212](0212-prod-reset-api-closed.md) | 운영에서 E2E 초기화 API: 토큰이 없으면 401 AUTH_REQUIRED, 유효한 토큰이 있으면 404 NOT_FOUND(명세 6.9 그대로)를 prod 프로필 테스트로 고정한다 | 채택 |
| [0213](0213-prod-demo-data-impl.md) | 운영 시연 데이터 구현: prod 전용 Flyway 위치 db/demo에 반복 마이그레이션(R__)으로 두고 없는 행만 넣는다. 공연장은 local 시드와 같은 두 곳 | 에이전트 결정 |
| [0214](0214-backend-image.md) | 백엔드 이미지: 다단계 Dockerfile(JDK에서 bootJar, JRE에 층으로), 기반 이미지 다이제스트 고정, 비루트 uid 10001, prod 고정, 힙 512MiB·Serial GC, HEALTHCHECK | 에이전트 결정 |
| [0215](0215-deploy-check-methods.md) | 배포 준비 확인 방법: prod 프로필 통합 테스트는 공유 컨테이너의 새 DB에 환경변수 이름으로 붙이고, 이미지는 verify.sh 밖의 확인 스크립트로 본다 | 에이전트 결정 |
| [0220](0220-deploy-prep-frontend-adopted.md) | 배포 준비(프론트엔드): 같은 출처(Caddy, HTTPS 자동), 모든 화면 맨 위의 시연 안내 배너, R7 PERFORMANCE_STARTED 계약과 문구 | 채택 |
| [0221](0221-frontend-r7-human.md) | 프론트(R7): 시작한 공연의 좌석 선택 화면은 서버가 거절하고, 선점이 거절되면 모든 좌석을 '선택 불가'로 보인다 | 채택 |
| [0222](0222-frontend-deploy-prep-recommended.md) | 프론트(R7·배포): PERFORMANCE_STARTED 뒤 공연 목록 링크와 막기, 좌석 조회 거절 code, 오류 코드를 #72가 세 곳에 함께 추가, 보안 헤더 두 가지 | 에이전트 결정 |
| [0223](0223-frontend-image-impl.md) | 프론트: 운영 웹 이미지는 Node 빌드 + Caddy 두 단계, 환경변수 두 개, /api만 프록시. 배너는 라우터 밖 틀에 두고, 이미지는 흉내 백엔드와 함께 띄워 확인한다 | 에이전트 결정 |
| [0230](0230-r7-and-performance-generation-adopted.md) | R7(시작한 공연)과 공연 주기 생성: 시작한 공연은 목록에서 숨기고 상세와 좌석·선점·결제는 409 PERFORMANCE_STARTED, 배포 서버는 초기화하지 않고 서버가 공연을 만든다 | 채택 |
| [0231](0231-r7-error-order.md) | R7 오류 검사 순서: 404 NOT_FOUND 다음, 다른 409 앞. 결제의 이 응답도 멱등 기록에 저장한다 | 에이전트 결정 |
| [0232](0232-r7-release-unchanged.md) | 시작한 공연의 선점 해제는 지금처럼 204로 해제한다 | 에이전트 결정 |
| [0233](0233-r7-impl.md) | R7 구현: 판정은 Performance.hasStartedAt 한 곳, 목록은 쿼리(startsAt > now)로 거르고, 한 요청 안에서는 같은 현재 시각으로 판정한다 | 에이전트 결정 |
| [0234](0234-performance-generation-impl.md) | 공연 주기 생성 구현: 백엔드 안의 스케줄러가 시작할 때와 매일 00:05(한국 시간)에 내일부터 7일의 공연을 채운다. 공연장·시작 시각 유니크 제약으로 건너뛴다 | 에이전트 결정 |
| [0235](0235-seed-with-performance-generation.md) | local·e2e 시드는 시드 파일과 공연 주기 생성을 합친 것이다. E2E 초기화도 시드 파일 뒤에 생성기를 부르고, 고정 일시 시드 파일은 그대로 둔다 | 에이전트 결정 |
| [0236](0236-pit-targets-r7.md) | 뮤테이션 측정 대상(개정): R1~R7을 판정하거나 규칙의 오류 코드를 내는 17개 클래스. R7의 Performance와 PerformanceQueryService를 더하고 기준 93%는 그대로 | 대체됨(→0274) |
| [0240](0240-deploy-pipeline-adopted.md) | 배포 파이프라인 정책: verify를 통과한 main 커밋만 Lightsail VM 한 대에 Docker Compose(Caddy)로 배포하고 배포 뒤 상태 확인. 서버·도메인·GitHub 비밀값은 사람이 준비 | 채택 |
| [0241](0241-deploy-downtime-allowed.md) | 배포 중 끊김: 우선 컨테이너를 바꾸는 동안의 짧은 끊김을 허용하고, 이후 무중단 배포로 전환한다 | 대체됨(→0760) |
| [0242](0242-image-transfer-over-ssh.md) | 이미지 전달: 보관소 없이 Actions에서 만든 이미지를 SSH로 서버에 보낸다(docker save/load). 워크플로 토큰은 contents: read 그대로 | 에이전트 결정 |
| [0243](0243-deploy-server-access.md) | 서버 접속 보안: 키 로그인만, 배포 전용 사용자 deploy와 restrict 키, 비밀값은 main 전용 production 환경, 호스트 키 고정, DB 비밀번호·JWT 키는 서버 안에서 만듦 | 에이전트 결정 |
| [0244](0244-deploy-pipeline-impl.md) | 배포 구현: CI의 deploy 잡이 deploy/deploy.sh를 부르고, 태그는 폴더 트리 해시, 서버는 :live 태그와 compose up --wait, 실패하면 직전 배포로 되돌림 | 대체됨(→0261) |
| [0250](0250-shell-vars-and-rule-range-adopted.md) | 셸 변수 표기 실수를 환경 개선 chore로 고치고, 루트 CLAUDE.md는 규칙 번호 범위(R1~R6)를 적지 않고 '비즈니스 규칙'을 가리킨다 | 채택 |
| [0251](0251-shell-vars-check-impl.md) | 셸 변수 규칙과 하네스 검사: 모든 셸 스크립트(.sh)에서 '$이름' 바로 뒤에 ASCII 밖 문자가 붙은 줄을 찾는다(주석 줄 제외). 규칙은 루트 CLAUDE.md '구성'에 한 줄 | 에이전트 결정 |
| [0260](0260-split-ci-cd-adopted.md) | CI와 CD를 다른 워크플로로: PR 검증은 CI(ci.yml), main push의 전체 검증과 배포는 CD(cd.yml). PR checks에는 verify만, workflow_run은 쓰지 않는다 | 채택 |
| [0261](0261-deploy-job-in-cd.md) | 배포 구현(개정): 배포 잡은 CD 워크플로(cd.yml)에서 같은 워크플로의 verify를 기다리는 두 번째 잡이다. 나머지는 0244 그대로(0244 대체) | 에이전트 결정 |
| [0262](0262-ci-cd-verify-job-sync.md) | CI·CD 구성: 두 워크플로의 verify 잡은 주석까지 똑같이 두고 하네스가 비교한다. 검증 범위는 이벤트로 가르고, 동시 실행은 CI만 PR마다 묶는다 | 에이전트 결정 |
| [0270](0270-signup-nickname-poster-adopted.md) | 회원가입(아이디·비밀번호·닉네임 규칙, POST /api/auth/signup, 409 USERNAME_TAKEN·NICKNAME_TAKEN, R8)과 로그인 응답의 nickname, 공연 포스터 주소(posterUrl) | 채택 |
| [0271](0271-signup-impl.md) | 회원가입 구현: 입력 규칙은 NewAccount 한곳, 중복은 DB 유니크 제약(아이디, lower(닉네임))과 INSERT … ON CONFLICT DO NOTHING으로 판정하고 막혔을 때만 어느 쪽인지 조회한다 | 에이전트 결정 |
| [0272](0272-seed-nicknames.md) | 기존 계정의 닉네임: 로컬 시드는 시연관객·E2E관객1·E2E관객2, 운영 시연 계정은 시연관객1~5. 배포 서버에 이미 있는 행은 V7이, 빈 DB는 시드·R__가 같은 값을 넣는다 | 에이전트 결정 |
| [0273](0273-poster-url-storage.md) | 포스터 주소 저장: 공연 행의 poster_url(같은 출처 경로만 받는 CHECK), 공연 주기 생성은 작품의 경로를 함께 넣고, 이미 있는 공연은 V8이 제목으로 채운다 | 에이전트 결정 |
| [0274](0274-pit-targets-r8.md) | 뮤테이션 측정 대상(개정): R1~R8을 판정하거나 규칙의 오류 코드를 내는 19개 클래스. R8의 SignupService와 NewAccount를 더하고 기준 93%는 그대로 | 대체됨(→0374) |
| [0280](0280-ui-direction-adopted.md) | UI 방향: 밝은 바탕에 버건디 강조색 하나, Pretendard, 라이트 모드만, 360px부터 반응형, 작품마다 직접 그린 SVG 포스터와 기본 이미지, 4단계 전까지 문구·화면 구조 유지 | 채택 |
| [0281](0281-mobile-header-one-row.md) | 휴대폰 폭(360px)의 공통 헤더는 메뉴를 접지 않고 한 줄에 둔다(햄버거 메뉴·두 줄 헤더 아님) | 채택 |
| [0282](0282-design-tokens-impl.md) | 디자인 토큰: CSS 변수 한 파일(tokens.css)과 얇은 전역 기본 스타일, 대비(WCAG AA)와 '토큰만 쓰기'를 Vitest로 검사 | 에이전트 결정 |
| [0283](0283-pretendard-npm.md) | Pretendard는 공식 npm 패키지의 가변 글꼴 동적 서브셋을 번들에 넣어 우리 서버에서 내준다 | 에이전트 결정 |
| [0284](0284-common-components.md) | 공통 컴포넌트는 Button·TextField·Poster 셋, 기존 화면에는 그대로 끼울 수 있는 곳(주요 버튼, 로그인 입력)만 바꾼다 | 에이전트 결정 |
| [0285](0285-responsive-impl.md) | 반응형: 휴대폰 폭을 기본으로 넓은 화면만 덧붙이고, 좌석 칸은 배치도 폭에 맞춰 줄이며, 360px의 가로 스크롤은 E2E로 확인한다 | 에이전트 결정 |
| [0286](0286-poster-files-impl.md) | 공연 포스터: 600×800 SVG 세 장(기본 이미지 default.svg), 글자는 라틴 제목만, 운영 웹 서버는 /posters를 파일 그대로 주고 없으면 404 | 에이전트 결정 |
| [0290](0290-signup-screen-adopted.md) | 회원가입 화면: 문구, 칸 검사 시점, 중복 오류를 보여 주는 곳, 헤더의 긴 닉네임 말줄임, 만들지 않는 것 | 채택 |
| [0291](0291-header-nickname-impl.md) | 헤더의 닉네임: 토큰 저장 모듈이 함께 저장·삭제하고, "OO님"은 헤더 한 줄에 남는 폭만큼만 차지해 닉네임만 '…'으로 줄인다 | 에이전트 결정 |
| [0292](0292-signup-screen-impl.md) | 회원가입 화면 구현: 칸 검사는 순수 함수 하나, 문구는 화면 검사와 서버 중복 오류를 나눠 들고, 요청 중 막기·늦게 온 응답은 로그인과 같다 | 에이전트 결정 |
| [0300](0300-screen-redesign-adopted.md) | 화면 개편: 네 화면 모두 포스터(목록이 가장 크게), 대체 글은 비움, 회차마다 카드 하나, 휴대폰의 좌석 요약은 아래 고정 바, 문구·흐름·오류 처리는 그대로 | 채택 |
| [0301](0301-screen-redesign-layout.md) | 화면 개편의 모양: 공연 목록은 휴대폰 목록형(포스터 96px)·넓은 화면 3열(1024px 이상 4열) 카드, 작은 포스터 72px(넓은 화면 96px), 좌석 선택의 요약은 바·오른쪽 칸 안에 지금 순서 그대로 | 에이전트 결정 |
| [0302](0302-screen-redesign-impl.md) | 화면 개편 구현: 휴대폰 바는 position: sticky, 포스터는 공통 Poster를 그대로 끼우고, 꾸밈 그림은 presentation 역할로 찾으며, 바·포스터는 E2E로 잰다 | 에이전트 결정 |
| [0310](0310-k6-runner.md) | k6 실행 방법: 고정한 판의 k6 바이너리를 GitHub 릴리스에서 받아 SHA-256을 확인하고, 백엔드는 E2E처럼 127.0.0.1의 빈 포트에 임시 DB와 띄운다 | 에이전트 결정 |
| [0311](0311-load-pr-check.md) | PR 정확성 검사: verify.sh load(전체 검증의 E2E 뒤)가 R1·R5·R8을 라운드로 판정한다. 동시 요청은 http.batch, 임계값은 '모든 라운드 통과'와 5xx 0건 | 에이전트 결정 |
| [0312](0312-load-full-when-to-run.md) | 전체 측정 실행: 로컬 verify.sh load-full과 수동 실행 워크플로 Load. 전체 검증·quick·PR CI에는 넣지 않고, 결과는 성공해도 산출물로 남긴다 | 에이전트 결정 |
| [0313](0313-load-full-scenario.md) | 전체 측정 시나리오: 데우기 20초 → 매진 경쟁(200명) → 선점·해제 반복(초당 50→400회) → 끝난 뒤 정합성 확인. 실패 기준은 정합성만, 지연 시간은 단계·엔드포인트별로 기록 | 에이전트 결정 |
| [0320](0320-e2e-signup-scenarios.md) | E2E 회원가입 시나리오: 테스트 넷으로 나누고, 먼저 있는 계정은 회원가입 API로 만들며, 중복 문구는 칸의 설명으로·가입되지 않음은 로그인 API로도 본다 | 에이전트 결정 |
| [0330](0330-works-adopted.md) | 작품별 공연 목록: 작품을 서버 데이터로 두고(제목·포스터, 장소·가격은 회차), GET /api/works는 작품을 첫 회차순으로, 배포 서버의 회차도 옮긴다 | 채택 |
| [0331](0331-works-schema-migration.md) | 작품 스키마와 옮기기: works(제목 유일), performances.work_id(NULL 허용), V9가 이미 있는 회차를 제목별로 옮기고 공연 행의 제목·포스터 열은 남긴다 | 에이전트 결정 |
| [0332](0332-works-api-impl.md) | 작품별 공연 목록 구현: 공연 목록과 같은 쿼리를 작품별로 묶고, 공개 경로는 GET /api/works 하나만, 뮤테이션 측정 대상은 그대로 | 에이전트 결정 |
| [0333](0333-works-seed.md) | 작품 시드: 작품 4개(새 작품 2개와 직접 그린 포스터 2장), 공연장 4곳(새 공연장 2곳), 공연장마다 작품 하나 | 에이전트 결정 |
| [0340](0340-works-list-screen-adopted.md) | 작품별 공연 목록 화면: 작품마다 카드 하나, 카드 안의 회차 버튼이 곧바로 좌석 선택으로, 연도를 뺀 일시, 장소·가격은 같으면 카드에 한 번·다르면 회차마다 | 대체됨(→0343) |
| [0341](0341-works-list-layout.md) | 작품 카드의 모양과 회차 버튼: 휴대폰은 포스터·정보 아래에 회차 버튼 격자, 넓은 화면은 지금 열 그대로 버튼 한 줄에 하나, 버튼 이름은 '작품 제목 + 보이는 글자' | 대체됨(→0344) |
| [0342](0342-works-list-impl.md) | 작품별 공연 목록 구현: getWorks(토큰 없음), 화면 안의 WorkCard·SessionLink, 쓰지 않게 된 getPerformances 삭제, E2E는 작품 카드 이름과 카드 안 회차 위치로 고른다(0163의 '목록 위치로 고른다' 대체) | 대체됨(→0345) |
| [0343](0343-works-flow-cgv-adopted.md) | 작품별 공연 목록(개정): CGV 앱처럼 공연 목록(포스터·제목 카드) → 작품 화면 /works/{id}(날짜 띠 → 시간) → 좌석 선택, 남은 좌석 수는 로드맵 선택 항목으로(0340 대체) | 대체됨(→0350) |
| [0344](0344-works-page-layout.md) | 작품 화면의 모양과 접근성: 본문 폭 40rem, 날짜 버튼 최소 2.5rem 격자(360px에서 일곱 개), 고른 날짜는 강조색 채움, 시간 버튼은 secondary 모양, 이름은 날짜 + 보이는 글자(0341 대체) | 에이전트 결정 |
| [0345](0345-works-page-impl.md) | 작품 화면 구현: 작품 목록 응답에서 작품을 찾고 회차를 한국 날짜로 묶는다, getPerformances 삭제, E2E는 작품 카드 이름 → 날짜 위치 → 시간 위치로 고른다(0342 대체, 0163의 '목록 위치로 고른다' 대체) | 에이전트 결정 |
| [0346](0346-date-strip-two-lines-adopted.md) | 날짜 칸을 두 줄로: 위에 요일(오늘이면 '오늘'), 아래에 두 자리 일, 달이 바뀌는 날만 '12.1', 테두리 없이 고른 날만 강조색 채움(0343의 4번·0344의 날짜 버튼 모양 대체) | 채택 |
| [0350](0350-work-switcher-adopted.md) | 작품 화면(개정): 위쪽 포스터 줄에서 다른 작품 고르기, 작품을 바꿔도 같은 날짜 유지, 고른 날짜는 주소(?date=)에 담고 작품 바꾸기만 기록에 쌓기(0343 대체) | 채택 |
| [0351](0351-work-switcher-layout.md) | 포스터 줄의 모양과 접근성: 지금 작품 7rem(넓은 화면 8.5rem)·다른 작품 5rem(6rem), 휴대폰은 화면 끝까지 닿는 줄, 강조색 테두리, 이름이 '작품'인 navigation 안의 링크(0344의 작품 정보 대체) | 에이전트 결정 |
| [0352](0352-work-switcher-impl.md) | 작품 바꾸기 구현: 날짜는 useSearchParams(날짜 고르기는 replace), 작품을 바꿔도 화면을 새로 만들지 않음, 포스터 링크가 바꿀 날짜를 미리 계산, 화살표는 넘침을 재서(0345의 일부 대체) | 에이전트 결정 |
| [0360](0360-reservation-cancel-adopted.md) | 예매 취소(R9)와 예매 상세: 공연 시작 20분 전까지 전체 취소·전액 모의 환불, POST /api/reservations/{id}/cancel(204, 멱등 키 없음), 새 오류 코드 두 개, 예매 상세 API와 티켓 모양 화면 | 채택 |
| [0361](0361-cancel-locking.md) | 예매 취소의 잠금: 예매 행 → 좌석 id 오름차순, 잠금 순서는 사용자 행 → 선점 행 → 예매 행 → 좌석. 사용자 행·선점 행은 잠그지 않고, 현재 시각은 모두 잠근 뒤 읽는다 | 에이전트 결정 |
| [0362](0362-cancel-internal-states.md) | 예매 취소의 내부 상태와 명세 세부: 예매 CONFIRMED·CANCELED, 결제 REFUNDED, 선점은 PAID 그대로, 환불 거절은 기록하지 않음, 명세의 자리와 화면 세부 | 에이전트 결정 |
| [0363](0363-r9-test-matrix.md) | R9 대응표 구성: 백엔드 단위(판정 경계)·통합(정상·경계·실패·순서)·동시성(래치), 프론트(cancellation·응답별 처리), E2E(정상 흐름 하나), k6(같은 예매 동시 취소) | 에이전트 결정 |
| [0370](0370-cancel-schema-migration.md) | 예매 취소 스키마(V10): 예매 상태·취소 시각·예매번호 열, 결제 REFUNDED, 좌석 제약은 예매 좌석 행의 예매 상태(ON UPDATE CASCADE 복합 외래 키)와 부분 유니크 인덱스 | 에이전트 결정 |
| [0371](0371-reservation-number-generation.md) | 예매번호 만드는 방법: SecureRandom으로 8자리를 뽑고 DB에 있으면 다시 뽑는다(10번까지), 마지막은 유니크 제약 | 에이전트 결정 |
| [0372](0372-refund-gateway.md) | 모의 환불: PaymentGateway와 따로 둔 RefundGateway, 모의 결제와 함께 쓰는 흉내 바탕(FakeGateway) | 에이전트 결정 |
| [0373](0373-r9-cancel-impl.md) | R9 구현: 판정은 Cancellation 한 곳, 취소는 ReservationCancelService, R2의 예매 몫은 자바에서 세고, 동시성은 모의 환불 래치로, k6는 같은 예매 동시 취소 라운드 | 에이전트 결정 |
| [0374](0374-pit-targets-r9.md) | 뮤테이션 측정 대상(개정): R1~R9를 판정하거나 규칙의 오류 코드를 내는 21개 클래스. R9의 Cancellation과 ReservationCancelService를 더하고 기준 93%는 그대로 | 대체됨(→0413) |
| [0380](0380-app-dialog-a11y.md) | 앱 안의 창(확인 창·좌석 보기 창): 직접 만든 role="dialog"(aria-modal), 열면 '닫기'에 초점, Esc로 닫기(요청 중 제외), Tab은 창 안에서 돌기, 닫히면 여는 버튼(막혔으면 안내 문구)으로 초점 | 에이전트 결정 |
| [0381](0381-ticket-card-layout.md) | 예매 상세의 모양: 흐린 포스터 무대 위 흰 티켓 카드(최대 26rem), 아래 가장자리 V자 톱니(마스크), 점선 아래 항목 줄, 같은 폭 버튼 세 개, 내 좌석은 강조색 채움 | 에이전트 결정 |
| [0382](0382-reservation-detail-impl.md) | 예매 상세 구현: 배치도는 공통 SeatMap으로 나눠 함께 쓰기, 좌석 보기의 좌석은 이름 있는 그림(img), 취소 안내는 라우터 기록 state로 넘기고 보여 준 뒤 지우기, 응답별 처리와 테스트 방법 | 에이전트 결정 |
| [0390](0390-e2e-reservation-cancel.md) | E2E 예매 취소: 흐름은 시나리오 10 테스트 하나(화면으로 예매, 값은 실제 서버의 예매 상세와 맞춤), 360px은 시나리오 5에 API로 만든 공연장마다의 예매로, 무대에 잘린 티켓 카드도 잰다 | 에이전트 결정 |
| [0400](0400-gift-adopted.md) | 예매 선물하기(R10): 공연 시작 전까지 닉네임으로 예매 전체를 수락 없이 선물, 받는 사람 4석 제한, 다시 선물 없음, 선물받은 예매의 환불은 결제한 사람에게, POST /api/reservations/{id}/gift(204), 새 오류 코드 세 개 | 채택 |
| [0401](0401-gift-locking.md) | 예매 선물의 잠금: 받는 사람의 사용자 행 → 예매 행, 보낸 사람의 사용자 행·선점·좌석은 잠그지 않고, 현재 시각은 모두 잠근 뒤 읽는다. 잠금 순서는 그대로 | 에이전트 결정 |
| [0402](0402-gift-internal-and-api-details.md) | 예매 선물의 내부 저장·오류 검사 순서·명세 세부: 예매의 주인을 받는 사람으로 바꾸고 보낸 사람·선물한 시각을 남김, 이미 선물함(204)을 404·시작보다 먼저, 환불은 결제의 사용자로, 화면 배치 | 에이전트 결정 |
| [0403](0403-r10-test-matrix.md) | R10 대응표 구성: 백엔드 단위·통합·동시성(선물·취소, 선물·선물, 받는 사람의 선점·결제·다른 선물), 프론트(선물 창·응답별 처리·받은 예매), E2E(흐름 하나), k6(두 라운드) | 에이전트 결정 |
| [0410](0410-gift-schema-migration.md) | 예매 선물 스키마(V11): 보낸 사람(gifted_by_user_id, 사용자 외래 키)·선물한 시각(gifted_at) 열, 둘이 함께 있거나 함께 없음, 보낸 사람 ≠ 지금 주인 | 에이전트 결정 |
| [0411](0411-r10-gift-impl.md) | R10 구현: 선물은 ReservationGiftService, 닉네임 규칙은 Nickname 한 곳, 보유 좌석 수 읽기는 OwnedSeats 한 곳, 환불은 결제의 사용자로, 동시성은 반복과 래치, k6는 두 라운드 | 에이전트 결정 |
| [0412](0412-strict-string-body-field.md) | 요청 본문의 문자열 항목은 JSON 문자열만 받는다(StrictStringDeserializer): 예매 선물의 recipientNickname에 적용, 회원가입·로그인은 바꾸지 않음 | 대체됨(→0541) |
| [0413](0413-pit-targets-r10.md) | 뮤테이션 측정 대상(개정): R1~R10을 판정하거나 규칙의 오류 코드를 내는 24개 클래스. R10의 ReservationGiftService와 함께 쓰는 Nickname·OwnedSeats를 더하고 기준 93%는 그대로 | 대체됨(→0453) |
| [0420](0420-gift-screen-impl.md) | 선물 화면 구현: 선물 창은 앱 안의 창 하나를 두 단계로(GiftDialog), 닉네임 검사는 회원가입 규칙을 함께 쓰기, 버튼 아래 안내는 한 alert 안의 여러 줄, 내 예매 안내는 기록 state의 한 값(취소·선물), 꼬리표 모양 | 에이전트 결정 |
| [0430](0430-e2e-gift.md) | E2E 예매 선물하기: 흐름은 시나리오 11 테스트 하나(보낸 사람은 시드 E2E 계정, 받는 사람은 회원가입 API), 360px은 시나리오 5에 10자 닉네임 두 계정과 공연장마다 화면으로 선물 | 에이전트 결정 |
| [0440](0440-realtime-seats-adopted.md) | 좌석 실시간 반영(R11): 좌석 선택 화면에 바뀐 좌석을 SSE로 모아 보내기(한 연결 1초에 한 번 이하), 만료·공연 시작은 그 시각에 알림, 끊기면 다시 연결해 전체 맞추기와 5초 끊김 안내, 로그인 없는 연결과 연결 수 한도(503 CONNECTION_LIMIT_EXCEEDED) | 채택 |
| [0441](0441-seat-event-server.md) | 좌석 알림 서버 구조: 좌석을 바꾼 트랜잭션 안의 NOTIFY(seat_changes, 공연·좌석 id만) → 백엔드마다 LISTEN, 공연별로 모아 보낼 때 DB에서 API 상태를 다시 읽어 마지막으로 알린 상태와 비교, 새 연결 15초는 돌아온 좌석도, 만료·시작은 메모리 예약(첫 연결 때 DB에서 채움), 연결 수 한도 1,000·주석 줄 15초 | 에이전트 결정 |
| [0442](0442-seat-event-screen.md) | 좌석 선택 화면의 좌석 알림: 연결이 열릴 때마다 6.3으로 맞추고 그동안의 알림은 모았다가 차례로, 선점 요청 중에는 고른 좌석을 빼지 않고 응답 뒤 반영, 다시 연결은 화면이 직접(1·2·4·8초 뒤 15초마다 + 0~1초 무작위, online·탭 보임이면 바로), 끊김 안내는 role="status", 프록시는 모아 두거나 압축하지 않음 | 에이전트 결정 |
| [0443](0443-r11-test-matrix.md) | R11 대응표 구성: 백엔드 단위(모아 보내기 1초·돌아온 좌석·새 연결 15초)·통합(알림 대상, 알리지 않는 것, 다른 공연, LISTEN 다시 붙기, DB 연결 안 잡음)·동시성(커밋 전 알림 없음, 동시 변경 뒤 6.3과 일치), 프론트(연결·맞추기·순서·잡힘 안내·요청 중·다시 연결), E2E(다른 사용자의 선점·해제가 화면에 보임), k6 해당 없음, 시나리오 2는 프론트엔드 Issue가 고침 | 에이전트 결정 |
| [0450](0450-seat-change-notify-in-services.md) | 좌석 변경 NOTIFY는 트리거가 아니라 서비스 코드에서 트랜잭션마다 한 번 보낸다: 선점·해제·결제 승인·취소 승인이 바꾼 좌석을 모아 pg_notify, 트랜잭션 밖에서는 부를 수 없게(MANDATORY) | 에이전트 결정 |
| [0451](0451-seat-event-server-impl.md) | 좌석 알림 서버 구현: 판정은 스프링 없는 SeatEventHub 하나, 스레드 하나(SeatEventLoop)에 가두고 연결 등록은 응답 전에 끝내기, LISTEN은 풀 밖의 연결 하나, 예약은 주입한 Clock으로 깨우기, 서버가 멈출 때 연결을 먼저 닫기 | 에이전트 결정 |
| [0452](0452-seat-event-tests.md) | 좌석 알림 테스트 방법: 판정은 흉내 DB·연결로 단위 테스트, 통합은 실제 서버에 SSE로 연결하고 요청은 MockMvc로, 시각은 Clock을 옮긴 뒤 runDue, '오지 않음'은 표지 알림, 커밋 전은 래치와 예매 테이블 잠금 | 에이전트 결정 |
| [0453](0453-pit-targets-r11.md) | 뮤테이션 측정 대상(개정): R1~R11을 판정하거나 규칙의 오류 코드를 내는 27개 클래스. R11의 SeatEventTiming·SeatEventHub(안쪽 클래스 포함)·SeatEventService를 더하고 기준 93%는 그대로 | 에이전트 결정 |
| [0460](0460-seat-realtime-screen-impl.md) | 좌석 선택 화면의 실시간 반영 구현: 상태는 reducer 하나(seatScreen.ts), 연결은 훅 하나(useSeatEvents.ts), 공연 상세 요청마다 차례를 붙여 늦은 응답을 버리고, 화면을 열 때의 오류·좌석 없는 공연은 연결을 닫으며, 끊김 안내는 배치도와 요약 위의 회색 상자 | 에이전트 결정 |
| [0461](0461-seat-realtime-screen-tests.md) | 좌석 선택 화면 실시간 반영의 테스트 방법: 전역 흉내 EventSource와 테스트 끝의 닫히지 않은 연결 검사, 시간 경계는 setTimeout만 가짜로 바꾸고 fireEvent·act로, 테스트 파일을 나누고 도우미를 함께 쓰기 | 에이전트 결정 |
| [0462](0462-caddy-encode-excludes-sse.md) | 운영 웹 서버의 압축은 이 사이트의 글자 응답 종류를 직접 적어 좌석 알림(text/event-stream)을 뺀다. 이미지 확인은 같은 Caddy 이미지 안의 busybox nc로 연결을 연 채 이벤트를 보낸다 | 에이전트 결정 |
| [0463](0463-e2e-scenario2-blocks-seat-events.md) | E2E 시나리오 2(R1)는 그 테스트에서만 좌석 알림 경로를 막아 '실시간 반영이 끊긴 동안'의 흐름으로 고친다 | 에이전트 결정 |
| [0470](0470-e2e-realtime-seats.md) | E2E 좌석 실시간 반영: 흐름은 시나리오 12 테스트 하나(알림 연결과 맞추기를 기다린 뒤 다른 사용자가 API로 선점·해제), 360px은 시나리오 5에 끊김 안내(경로를 막고 5초를 기다림, 첫 공연장만)와 공연장마다 두 줄 안내 | 에이전트 결정 |
| [0480](0480-remaining-seats-adopted.md) | 작품 화면의 남은 좌석 수: GET /api/works 회차마다 remainingSeats(좌석 선택 화면에서 '선택 가능'으로 보일 좌석, 만료된 선점 포함)와 totalSeats, 실시간 반영은 없음 | 채택 |
| [0481](0481-remaining-seats-impl.md) | 남은 좌석 수 구현: 좌석을 (공연, 저장 상태, 선점)별로 세는 쿼리 하나와 묶음마다 SeatAvailability 판정, 인덱스·마이그레이션 없음, 뮤테이션 측정 대상은 그대로 | 에이전트 결정 |
| [0490](0490-remaining-seats-adopted.md) | 작품 화면의 남은 좌석 수(화면): 시간 버튼에 '76/100석', 0석이면 누를 수 있는 '매진', 숫자는 화면을 열 때 불러온 값(좌석 선택에서 돌아오면 다시), 매진 임박 강조·작품 카드 표시 없음 | 채택 |
| [0491](0491-remaining-seats-screen.md) | 남은 좌석 수의 모양과 접근성·구현: 시간 아래 작은 회색 '76/100석', '매진'은 같은 자리의 강조색 글자, 이름은 '76/100석(남은 좌석 76석, 전체 100석)', E2E는 시나리오 8에 다른 사용자 2석 선점 뒤 다시 열기 | 에이전트 결정 |
| [0492](0492-remaining-seats-bold-number.md) | 남은 좌석 수 글자: 남은 숫자만 진하고 굵게, '/100석'은 회색, 한 단계 크게(14px), '매진'도 같은 크기(0491의 '모양' 대체) | 채택 |
| [0500](0500-final-remeasure.md) | 7단계 재측정: PIT와 k6 전체 측정을 main 한 커밋에서 CI 러너와 이 Mac에서 한 번씩 재고, 비교는 마지막 측정(#120, #91)과 한다. 이 Mac이 바쁘면 조용해진 뒤 다시 잰다 | 에이전트 결정 |
| [0510](0510-readme-development-process-adopted.md) | README에 '개발 과정' 절: 검증 하네스, 결함을 찾아 고친 사례 2~3개, 측정 결과 요약 표, 문서 안내. 자세한 내용은 링크로. 새 기능과 혼자 확인하는 방법도 적음(0172 대체) | 채택 |
| [0511](0511-readme-screenshots-131.md) | README 스크린샷(개정): 데스크톱 4장(작품 화면·좌석 선택·예매 상세·선물 창)과 휴대폰 2장(작품 화면·예매 상세), 임시 DB와 빈 포트의 앱에서 Playwright로(0173·0175 대체) | 대체됨(→0741) |
| [0512](0512-readme-content-131.md) | README 구성(개정): 소개 → 스크린샷 → 주요 기능 → 바로 써 보기(혼자서 확인해 보기) → 로컬 실행 → 검증 → 개발 과정, 사례는 R5 멱등 키·좌석 알림 압축·bash 3.2(0174 대체) | 대체됨(→0740) |
| [0520](0520-wait-for-seat-events-close-in-tests.md) | 좌석 알림 연결이 닫혔는지 보는 테스트는 바뀐 화면을 기다린 뒤에도 닫힐 때까지 waitFor로 기다린다(act 밖에서 바뀐 화면은 DOM을 그린 다음 작업에서 effect 정리로 닫음, 결제 화면은 제목을 기다림). 간헐 실패는 같은 테스트 300번 반복과 4 CPU 리눅스 컨테이너 전체 실행 반복으로 재현 | 에이전트 결정 |
| [0530](0530-history-status-in-last-pr-adopted.md) | 진행 기록 목차의 상태는 Issue의 마지막 PR에서 '완료'로 쓴다. 병합 뒤에도 일이 남는 Issue만 '진행 중'. 정리 Issue로 몰아서 고치지 않는다 | 채택 |
| [0531](0531-mutation-workflow-timeout-adopted.md) | 뮤테이션 워크플로 시간 제한: PIT 단계 25분 → 40분, 잡 30분 → 45분. PIT 설정은 그대로 | 채택 |
| [0532](0532-production-site-check-adopted.md) | 배포 사이트 확인: 시연 계정 demo1·demo2로 흐름을 끝까지 해 보고 만든 예매는 취소, 회원가입은 중복 안내만, 부하 없음. 로그인은 사람이 한다 | 채택 |
| [0533](0533-frontend-test-rules-and-claude-md-adopted.md) | frontend/CLAUDE.md '테스트 작성'에 두 규칙(그려진 화면을 기다림, 정리 결과는 그 상태까지 기다림), 루트 CLAUDE.md는 줄이지 않고 머리 주석만 고침 | 채택 |
| [0534](0534-pre-submission-check-impl.md) | 제출 전 점검의 세부: 진행 기록 '결과'에 병합 커밋과 main CD 결과를 한 줄로, 첫 배포 기록은 deploy.md '배포 기록'에 배포 잡 기록으로, 닉네임 예시 '바다', 확인 순서 | 에이전트 결정 |
| [0540](0540-auth-non-string-input-adopted.md) | 회원가입·로그인 요청의 항목이 JSON 문자열이 아니면(숫자, 불리언, 배열, 객체) 400 INVALID_INPUT. 문자열로 바꿔 받지 않는다(이미 있는 값을 숫자로 보내도 409가 아니라 400) | 채택 |
| [0541](0541-strict-strings-on-all-request-bodies.md) | 요청 본문의 모든 문자열 항목에 StrictStringDeserializer를 항목마다 붙이고(전역 설정은 바꾸지 않음), 빠진 항목은 RequestBodyStringFieldsTest가 찾는다(0412 대체) | 에이전트 결정 |
| [0550](0550-roadmap3-scope-change.md) | 로드맵 3(#140)의 범위 변경: 대기열·토스 결제(테스트 모드)·좌석 골라 선물하기·입장 QR 코드와 직원용 입장 처리를 만든다. 실제 돈이 오가는 결제, 관리자 화면(직원 입장 화면 제외), 부분 취소는 계속 만들지 않는다 | 채택 |
| [0551](0551-queue-store-redis.md) | 대기열 저장소는 Redis이고, Redis는 대기열 저장소로만 쓴다 | 채택 |
| [0552](0552-branch-strategy-develop.md) | 브랜치 전략: 로드맵 3부터 develop에서 작업하고 큰 기능마다 main으로 릴리스한다. 릴리스 PR과 main을 develop에 합치는 PR은 사람이 만들고, 릴리스 전 스냅샷은 찍지 않는다 | 채택 |
| [0553](0553-develop-push-verify.md) | develop push 검증: CD 워크플로가 develop push에서도 같은 verify 잡을 돌리고 배포는 건너뛴다. 문서만 바뀐 push는 push 전 커밋부터 비교해 하네스만 | 에이전트 결정 |
| [0554](0554-staging-server.md) | 스테이징 서버: staging.curtain-call.cloud, 운영과 같은 크기, 누구나 접속하되 테스트 서버 안내와 검색 노출 막기, develop 검증 뒤 배포(1단계에서 구현) | 채택 |
| [0555](0555-toss-test-mode-scope.md) | 토스페이먼츠 테스트 모드 결제 도입(범위): 실제 돈은 나가지 않고, 자동 검증은 가짜 토스, 실제 토스 테스트 모드는 스테이징·운영 서버에서만 | 채택 |
| [0556](0556-service-description-wording.md) | 프로젝트 소개 문구에서 '소극장'을 뺀다: "공연 좌석 예매 서비스" | 채택 |
| [0557](0557-roadmap3-transition-docs.md) | 로드맵 3 전환 문서의 세부: 결정을 주제마다 나누고, 일부만 바뀐 이전 결정은 상태를 두고 가리킨다. 릴리스·급한 수정은 루트 CLAUDE.md의 새 소절, PR 템플릿에 대상 브랜치 안내 | 에이전트 결정 |
| [0560](0560-staging-banner-adopted.md) | 스테이징 안내: 시연 안내는 그대로 두고, 스테이징에서만 그 위에 주황 띠 '개발 중인 테스트 서버입니다. 데이터가 초기화될 수 있습니다.'와 운영 사이트 링크 | 채택 |
| [0561](0561-staging-load-data-adopted.md) | 스테이징 부하 측정이 남기는 데이터: 그대로 두고, 필요하면 사람이 배포 문서의 초기화 절차로 지운다 | 채택 |
| [0562](0562-staging-deploy-key-adopted.md) | 배포용 SSH 키는 서버마다 따로: 스테이징 서버에는 스테이징 전용 배포 키를 새로 만든다 | 채택 |
| [0563](0563-staging-deploy-impl.md) | 스테이징 배포 구성: CD에 운영과 단계가 같은 deploy-staging 잡, 배포 스크립트는 DEPLOY_TARGET으로 대상을 받아 도메인·서버 종류·화면 종류를 확인 | 에이전트 결정 |
| [0564](0564-staging-web-server-impl.md) | 스테이징 표시와 검색 노출 막기는 서버에서 정한다: 웹 이미지 하나에 서버 종류 CURTAINCALL_ENVIRONMENT, index.html의 meta는 Caddy templates로, 검색은 X-Robots-Tag 헤더로 | 에이전트 결정 |
| [0565](0565-load-target-choice.md) | 부하 측정 대상 고르기: LOAD_TARGET은 local(기본)과 staging 둘, 주소는 실행기에 하나만 적고, 스테이징 측정은 측정마다 다른 아이디와 측정 밖 판매를 기록만 | 에이전트 결정 |
| [0570](0570-toss-payment-adopted.md) | 토스 결제(테스트 모드): 카드(간편결제 포함)만, 스테이징·운영은 토스 테스트 모드·개발과 자동 검증은 가짜 토스와 가짜 결제창, 결제 준비 → 결제창 → 돌아와서 승인, 주문 번호가 멱등 키, 새 오류 코드 502 PAYMENT_GATEWAY_ERROR(0141 대체) | 채택 |
| [0571](0571-toss-integration-details.md) | 토스 연동 세부: 결제창 SDK v2(카드 통합결제창, 비회원), 서버가 만드는 UUID 주문 번호, 승인·취소·조회 API, 토스 멱등 키는 주문·결제에서 만든 값, 시간 제한과 다시 시도, 테스트 키만 받기 | 에이전트 결정 |
| [0572](0572-toss-confirm-flow-and-records.md) | 토스 결제의 서버 처리: 결제(주문) 행에 주문 번호·결제 키·저장한 응답, 상태 READY → SUCCEEDED·FAILED·CLOSED → REFUNDED, 잠금 안에서 토스 호출, 결과를 모르는 주문은 선점 만료 뒤 조회해 정리, 예전 결제는 토스 없이 환불 | 에이전트 결정 |
| [0573](0573-fake-toss.md) | 가짜 토스: 백엔드의 토스 승인·취소·조회 흉내(모의 결제·모의 환불의 테스트 조작을 옮김, 결과 모름 더하기), 화면의 가짜 결제창(앱 안의 창, 토스와 같은 주소로 돌아옴), 어떤 결제 키든 승인 | 에이전트 결정 |
| [0574](0574-payment-screen-details-adopted.md) | 결제 화면 세부(토스): 승인 결과를 모르면 '결제하기' 자리에 '다시 시도'·'뒤로 가기'는 남김, 결제창을 열지 못하면 결제 서비스 응답 없음 문구, 가짜 결제창의 제목·안내 | 채택 |
| [0575](0575-toss-test-matrix-and-docs.md) | 토스 결제 대응표 구성과 문서 자리: 규칙별로 토스가 더하는 행(미작성)과 바뀌는 행 안내, 규칙 밖 행, E2E 시나리오 13, 결정 파일 나누기 | 에이전트 결정 |
| [0580](0580-toss-payment-schema.md) | 토스 결제의 결제(주문) 스키마(V12): 주문 번호·결제 키·승인 시각·저장한 승인 응답과 그 요청, 예전 결제는 빈 값, 멱등 기록 표는 지우지 않음(되돌리기 호환), 주문 정리용 부분 인덱스 | 에이전트 결정 |
| [0581](0581-toss-integration-impl.md) | 토스 연동 구현: TossPayments 하나에 토스 구현(prod)과 가짜 토스, JDK HttpClient(새 라이브러리 없음), JDK HttpServer로 요청 모양 시험, 처리 중·예상과 다른 응답은 결과 모름 | 에이전트 결정 |
| [0582](0582-toss-cancel-key-after-decline.md) | 토스 결제 취소의 멱등 키는 거절 뒤에 바꾼다: 처음과 결과 모름 뒤에는 cancel-{결제 id}, 거절 뒤에는 cancel-{결제 id}-2 …(거절이 되풀이돼 다시 취소할 수 없는 일을 막음) | 에이전트 결정 |
| [0583](0583-pit-targets-toss.md) | 뮤테이션 측정 대상(토스 결제): 멱등 기록·Idempotency-Key 헤더 검사를 빼고 Payment·TossPaymentsClient를 더해 27개, 기준 93% 그대로 | 에이전트 결정 |
| [0584](0584-order-cleanup-impl.md) | 주문 정리 구현: 주문마다 트랜잭션·결제 행만 잠금·실패는 다음 번에, test가 아닌 프로필에서 1분마다(fixedDelay), 사유 '주문 정리', 닫힌 주문은 승인 전에 500 | 에이전트 결정 |
| [0585](0585-load-toss-payment.md) | k6의 토스 결제 단계: 결제 준비 → 승인(가짜 토스), PR 검사 R5는 주문 하나의 승인 10건을 동시에, 전체 측정은 승인 30%를 같은 주문으로 다시, 스테이징 측정은 선점·해제까지 | 에이전트 결정 |
| [0586](0586-toss-keys-deploy.md) | 토스 테스트 키 배포 설정: 운영 Compose는 백엔드에만 필수로, 서버 준비 스크립트는 키 줄을 남기고 없으면 이름만 알림, 이미지 확인은 가짜 test_ 키 | 에이전트 결정 |
| [0590](0590-toss-payment-screen-impl.md) | 토스 결제 화면 구현: SDK는 TOSS일 때만 동적 import, 결제창 닫기(USER_CANCEL)는 취소로, 돌아온 결과는 들어올 때의 상태와 가짜 결제창 버튼에서 처리, 가짜 결제창은 같은 화면 안의 이동 | 에이전트 결정 |
| [0591](0591-toss-payment-frontend-tests.md) | 토스 결제 화면·E2E 테스트 방법: SDK는 vi.mock, 돌아온 주소는 라우터 기록으로, 기존 E2E는 가짜 결제창 '승인' 도우미, API 예매는 준비 → 아무 결제 키로 승인 | 에이전트 결정 |
| [0592](0592-toss-checkout-robustness.md) | 토스 결제창 보강: SDK 불러오기는 10초 제한, 돌아온 주소는 '?'로 이어 붙인 결과도 읽음 | 에이전트 결정 |
| [0600](0600-e2e-payment-retry.md) | E2E 결제창 취소·카드 거절 뒤 다시 결제: 시나리오 13 테스트 하나(같은 선점으로 '결제 취소' → '카드 거절' → '승인'), 선점이 그대로인지는 다음 결제 준비 201로, 새 주문과 승인 한 번은 결제 요청을 지켜봄 | 에이전트 결정 |
| [0610](0610-queue-adopted.md) | 대기열(R12·R13): 규칙 둘로 나누기, 확인할 때 한 번 판정, 좌석 선택 주소의 대기 표시('내 앞에 N명', 0명은 '다음 차례입니다'), 2분 무응답이면 줄에서 뺌, 결제 중에도 입장 유지, 입장이 끝나도 유효한 선점으로 결제, Redis는 디스크에 남기고 응답이 없으면 선점을 막음, 대기열 API 셋과 새 오류 코드 셋, 백엔드·프론트엔드 PR 하나 | 채택 |
| [0611](0611-queue-server-design.md) | 대기열 서버 설계: 공연마다 Redis 정렬 집합 넷과 순번, 모든 동작은 주입한 시계의 시각을 받는 Lua 스크립트 하나, 입장은 다음 요청이 올 때 채움, 선점의 입장 확인은 DB 잠금 전, 결제 승인 뒤 반납 | 에이전트 결정 |
| [0612](0612-redis-environments.md) | Redis를 두는 곳과 띄우는 법: 로컬 Compose, 통합 테스트는 Testcontainers, E2E·k6는 실행마다 임시 Redis, 운영·스테이징은 운영 Compose 안(포트·비밀번호 없음, AOF, 64MB·noeviction) | 에이전트 결정 |
| [0613](0613-queue-capacity-seed.md) | 인기 공연과 입장 인원 처음 값: 작품마다 입장 인원(작품 표의 열, 기본 50), '다락방의 갈매기'만 2, 측정 뒤 바꿈 | 에이전트 결정 |
| [0614](0614-queue-test-matrix-and-docs.md) | 대기열 대응표 구성과 문서 자리, 화면 세부: R12·R13 절과 기존 규칙 절의 대기열 행(미작성), 명세 2.6·6.17·7.13, 들어올 때의 순서·대기 표시의 다시 확인·'대기 취소'가 가는 곳 | 에이전트 결정 |
| [0620](0620-queue-backend-impl.md) | 대기열 백엔드 구현: queue 패키지, 동작을 인자로 받는 Lua 스크립트 하나, 키 청소는 주입한 시계로 센 남은 시간, 선점은 트랜잭션 전에 404·R7·입장을 한 시각으로 확인, 결제 반납은 커밋 뒤, 끊긴 동안 명령 거절, Redis 8.10.3, 입장 인원 V13·시드 V1007 | 에이전트 결정 |
| [0621](0621-queue-backend-tests.md) | 대기열 백엔드 테스트 방법: 공유 Redis 컨테이너(호스트 포트 고정, 멈춤·다시 시작), 기존 선점 도우미는 보내기 직전에 입장, 대기열 규칙 테스트는 줄 서기 API로, 입장 확인 멈추기, Redis 판 비교 | 에이전트 결정 |
| [0622](0622-k6-queue.md) | k6와 대기열: 선점하는 사용자는 줄 서서 입장한 뒤, 공연은 모두 바로 입장하는 공연, R12·R13 라운드는 줄이 생기는 공연, 전체 측정은 입장 인원이 작은 공연을 빼고 줄 서기·나가기를 더함 | 에이전트 결정 |
| [0623](0623-pit-targets-queue.md) | 뮤테이션 측정 대상(대기열): QueueService·RedisQueueStore·QueueScope를 더해 30개 클래스, 기준 93%는 그대로, Lua 스크립트 안의 판정은 경계 통합 테스트와 되돌림 확인이 맡음 | 에이전트 결정 |
| [0630](0630-queue-screen-gaps-adopted.md) | 대기열 화면의 빈칸 넷: 줄에서 빠진 화면의 '나가기', 줄 서기의 그 밖의 오류는 3초 뒤 다시·404는 공연 없음, 입장 뒤 다시 불러오기 실패는 가진 좌석으로 배치도, 로그인을 거쳐도 '대기 취소'는 작품 화면 | 채택 |
| [0631](0631-queue-screen-impl.md) | 대기열 화면 구현: useQueue 훅과 QueueDisplay, 응답 뒤 3초 타이머, 떠날 때는 막았다 바로 보내는 useBlocker와 keepalive 나가기, 줄을 선 화면만 나가기, 좌석 없는 공연은 줄을 서지 않음, 테스트 방법 | 에이전트 결정 |
| [0632](0632-queue-review-fixes-adopted.md) | 대기열 PR 리뷰 뒤 고친 것: 선점의 공연 시작은 잠근 뒤 한 번 더, 나가기는 줄 서기 응답 뒤에, 나가기의 로그인 만료는 화면을 옮기지 않음, 줄 서기 실패 중 '나가기', 결제 뒤 반납의 모든 오류는 기록만 | 채택 |
| [0633](0633-queue-leave-token-and-auth.md) | 대기열 나가기를 고친 뒤의 리뷰 고침: 나가기는 떠난 순간의 토큰으로, 로그아웃은 줄 서기 응답을 기다리지 않음, 조용히 지운 토큰으로 보낸 다른 요청의 401은 로그인 화면으로, 떠난 뒤의 줄 서기 401은 화면 유지, 결제 뒤 반납은 범위 만들기도 잡음 | 채택 |
| [0634](0634-auth-required-by-current-screen-adopted.md) | 401 AUTH_REQUIRED는 지금 보는 화면으로 정함: 로그인이 필요한 화면이면 로그인 화면으로, 필요 없는 화면이면 토큰만 지움. 대기열 나가기는 곧바로, 줄 서기 응답 뒤 한 번 더 | 채택 |
| [0635](0635-queue-rejoin-and-auth-timing-adopted.md) | 같은 회차에 다시 줄을 섰으면 떠난 화면의 두 번째 나가기를 보내지 않음, 로그인 필요 판단은 화면을 그리기 직전의 화면으로, 탭을 닫는 순간의 순서 뒤집힘은 남김 | 채택 |
| [0636](0636-queue-review4-fixes-adopted.md) | 선점의 공연 시작 판정이 지키는 범위를 문서에 바로잡음(동작은 대기열 전과 같음), 두 번째 나가기는 같은 사용자가 다시 줄을 섰을 때만 생략 | 채택 |
| [0637](0637-queue-leave-once-adopted.md) | 떠날 때 나가기는 한 번만 보내고 줄 서기와의 순서 뒤집힘은 서버의 2분·5분 정리에 맡김(두 번째 나가기와 그 장치를 걷어 냄) | 채택 |
| [0640](0640-queue-measure-plan-and-relogin-adopted.md) | 스테이징 대기열 측정 계획(입장 인원 2명·50명 회차에 60명씩 몰림, 이 Mac에서, 메모리는 배포 키로 읽기만)과 줄 서기·순서 확인 중 다른 탭에서 다시 로그인했으면 곧바로 다시 보냄 | 채택 |
| [0641](0641-release-after-payment-error-scope.md) | 결제 승인 뒤 입장 반납이 잡는 오류의 범위를 코드와 맞게 바로잡음: 실행 오류(RuntimeException)까지, JVM 오류(Error)는 잡지 않음 | 에이전트 결정 |
| [0642](0642-e2e-queue-scenario.md) | E2E 대기열: 입장 인원이 작은 회차는 시험 지원 API 없이 줄을 세워 보아 찾음, 시나리오 14는 새 파일 queue.spec.ts, 대기 표시 360px는 시나리오 5의 일곱 번째 테스트 | 에이전트 결정 |
| [0643](0643-staging-queue-measure-tool.md) | 대기열 효과 측정 도구: load/queue.js(가상 사용자 하나가 회차의 60명을 batch로 흉내), verify.sh load-queue·run.sh queue(local·staging), 입장 인원 초과는 입장 응답~나가기 전송으로 센 사람 수로, 워크플로 없이 이 Mac에서 | 에이전트 결정 |
| [0644](0644-admission-capacity-kept-adopted.md) | 입장 인원 값은 측정 뒤에도 그대로: 인기 공연 2명, 나머지 작품 50명(새 마이그레이션 없음) | 채택 |
| [0645](0645-queue-auth-logout-other-tab-adopted.md) | 줄 서기·순서 확인 중 다른 탭에서 로그아웃했으면(토큰 없음) 로그인 화면으로 보냄 | 채택 |
| [0650](0650-design-check-before-new-tools-adopted.md) | 판정을 스스로 하는 새 도구·검사 로직은 구현 전에 설계 메모를 쓰고 점검함(기준값의 출처, 오류·중단·밖의 데이터, 망가뜨려 볼 방법) | 채택 |
| [0660](0660-gift-seats-adopted.md) | 좌석 골라 선물하기(R2·R9·R10 고침): 고른 좌석만 받는 사람의 새 예매로 나누고, 취소는 그 예매의 금액만 환불(토스 일부 취소), 선물 창 1단계에서 좌석 고르기, 일부 취소가 안 되는 결제는 통째 선물만, 선물·취소 요청에 좌석 목록(없으면 지금처럼), 백엔드·프론트엔드 PR 따로 | 채택 |
| [0661](0661-split-reservation-storage.md) | 나뉜 예매를 저장하는 방식: 받는 사람 몫은 새 예매 행(고른 좌석을 옮김), 예매가 결제를 가리켜 결제 하나에 예매 여럿, 나뉜 예매는 원래 예매를 가리킴, 금액은 1석 가격 × 좌석 수로 나눔 | 에이전트 결정 |
| [0662](0662-toss-partial-cancel.md) | 토스 일부 취소: 나뉜 예매는 그 예매의 금액만 취소(`cancelAmount`), 토스 멱등 키는 예매마다(원래 예매는 지금 키 그대로), 키는 거절 뒤에만 바꿈, '이미 취소된 결제'는 남은 금액 0일 때 환불 승인, 승인 때 일부 취소 가능 여부 저장 | 에이전트 결정 |
| [0663](0663-split-gift-locking.md) | 나눠 선물과 일부 취소의 잠금: 취소는 결제 행 → 예매 행 → 좌석(같은 결제의 취소가 한 줄로), 나눠 선물은 지금 선물처럼 받는 사람의 사용자 행 → 예매 행, 잠금 순서는 사용자 행 → 결제 행 → 선점 행 → 예매 행 → 좌석 | 에이전트 결정 |
| [0664](0664-gift-seats-api-and-screen-details.md) | 좌석 골라 선물하기의 API·화면 세부: 좌석 목록 `seatIds`의 형식과 오류 검사 순서, 같은 나눠 선물의 `204`는 좌석 묶음이 같을 때, 취소한 예매도 좌석이 다르면 '예매 내용이 바뀌었습니다', `splittable`은 결제로만 정함, 선물 창·응답별 처리 세부 | 에이전트 결정 |
| [0665](0665-gift-seats-test-matrix-and-docs.md) | 좌석 골라 선물하기 대응표 구성과 문서 자리: 규칙별로 나눠 선물·일부 취소가 더하는 행(미작성)과 바뀌는 행 안내, 규칙 밖 행, E2E 시나리오 15, k6 두 라운드, 결정 파일 나누기 | 에이전트 결정 |
| [0670](0670-fake-toss-partial-cancel-design.md) | 가짜 토스의 일부 취소 설계 메모: 결제마다 남은 금액·일부 취소 가능 여부를 두고 토스 문서대로 판정, 모르는 결제는 통합 테스트에서 오류로, 망가뜨려 보는 방법 | 에이전트 결정 |
| [0671](0671-split-reservation-schema-v14.md) | 나뉜 예매의 스키마(V14)와 되돌리기 호환: 예매의 결제 열은 빈 값 허용(비면 결제의 reservation_id로), 선점 하나에 원래 예매 하나는 부분 유니크 인덱스로, 나뉜 예매의 거절 횟수는 예매 행에 | 에이전트 결정 |
| [0672](0672-k6-split-gift-rounds.md) | k6 PR 검사의 나눠 선물 두 라운드: 한 결제에서 나뉜 두 예매의 동시 취소(예매마다 5건, 3라운드), 같은 좌석 나눠 선물 다섯 건 동시(3라운드) | 에이전트 결정 |
| [0673](0673-gift-seats-backend-test-methods.md) | 좌석 골라 선물하기 백엔드의 시험 방법과 클래스 구조: 새 규칙 클래스 없음(뮤테이션 대상 그대로), 가짜 토스 엄격 모드·clearCalls, 응답 모양 테스트의 항목 수 갱신, 테스트 먼저의 범위 | 에이전트 결정 |
| [0674](0674-gift-seats-review-fixes.md) | 좌석 골라 선물하기 백엔드 리뷰 반영: 이미 REFUNDED인 결제는 그대로, '이미 처리된 결제'도 일부 취소 가능 여부를 담음, 남은 금액 0은 balanceAmount로도 판정, 결제를 찾을 수 없는 예매는 500 | 에이전트 결정 |
| [0680](0680-gift-seats-screen-gaps-adopted.md) | 좌석 골라 선물하기 화면에서 명세에 없던 네 가지: 나눠 선물할 수 없다는 거절 뒤에는 좌석 자리의 안내 한 번만, 다시 불러오는 동안 '불러오는 중입니다.'(지난 좌석을 보이지 않음), 1석이 되면 '예매 내용이 바뀌었습니다'는 닉네임 칸 위, 나눠 선물 안내의 '을/를'은 읽는 소리대로 | 채택 |
| [0681](0681-gift-seats-screen-impl.md) | 좌석 골라 선물하기 화면의 구현: 다시 불러올 수 있는 상세 불러오기, 선물 창을 다시 불러오는 동안 열어 둠, 자리 순서를 고정한 상세 화면, 창을 닫고 다시 불러올 때의 초점, '예매 내용이 바뀌었습니다'는 '다음'으로 지움 | 에이전트 결정 |
| [0682](0682-e2e-gift-dialog-adapt.md) | 기존 E2E를 새 선물 창에 맞추는 방법: 시나리오 11은 2석을 모두 골라 통째 선물, 360px 선물 테스트는 좌석 버튼을 함께 재고 모두 골라 선물 | 에이전트 결정 |
| [0683](0683-gift-dialog-review-focus-fixes.md) | 선물 창 리뷰 지적의 수정: 다시 불러오는 동안 창을 닫을 때의 초점, 기다리는 동안 칸을 고치면 초점을 옮기지 않음, 나눌 수 없다는 거절 뒤 좌석 자리 안내를 읽어 줌 | 에이전트 결정 |
| [0684](0684-gift-reload-notice-clear-adopted.md) | 선물 창의 '예매 내용이 바뀌었습니다'·나눌 수 없음 문구는 다시 고른 좌석으로 '다음'을 눌러 넘어갈 때 지운다 | 채택 |
| [0690](0690-staging-partial-cancel-check-by-human-adopted.md) | 스테이징의 토스 일부 취소 확인은 사람이 세션의 절차서대로 결제·선물·취소를 하고 개발자센터 결과를 알려 줌 | 채택 |
| [0691](0691-e2e-split-gift-scenario.md) | E2E 좌석 골라 선물하기: 시나리오 15는 새 파일, 1석 금액은 나뉘기 전 예매 상세 API의 금액 ÷ 3, 예매번호는 예매 상세 API로(형식도), 받는 사람의 4석 선점 거절로 R2, 360px는 #116 선물 테스트를 4석 예매·나눠 선물로 바꿔 하나로(받는 사람 쪽은 받은 예매 모두), 되돌림 다섯 | 에이전트 결정 |
| [0692](0692-staging-partial-cancel-result-adopted.md) | 스테이징의 토스 일부 취소 확인 결과: 간편결제는 나눠 선물 → 받은 예매 취소(부분 취소) → 남은 예매 취소가 됨(기기 알림 25,000원·50,000원으로 결제 금액 전부 환불, 개발자센터 상태는 그대로 '부분 취소'), 결정 0662 '남은 점'을 닫음, 카드는 확인하지 못한 채 마침 | 채택 |
| [0700](0700-entry-qr-check-in-adopted.md) | 입장 QR 코드와 직원용 입장 처리(R14·R15 새로, R6·R7·R9·R10 고침): 예매마다 무작위 값의 고정 QR 코드, 나누기·통째 선물이면 새 QR 코드, 직원이 회차를 고르고 QR 코드나 예매번호로 입장 처리, 입장 가능 시간은 공연 당일(시연을 위해), 입장한 예매는 취소·선물 불가, 백엔드·프론트엔드 PR 따로 | 채택 |
| [0701](0701-check-in-follow-up-adopted.md) | 입장 처리 명세를 쓰다 더 물은 넷: 직원 계정에는 선물할 수 없음(없는 회원처럼), 권한 없음 문구, 예매번호는 숫자만 쳐도 됨, 시연용 직원 아이디는 가입으로 못 만드는 아이디(staff.demo) | 채택 |
| [0702](0702-entry-code-and-staff-storage.md) | 입장 처리의 용어와 저장: 공연장 입장은 '입장 처리(Check-in)', QR 코드 값 'CC1-'+UUID 32자(DB 기본값으로 만듦), 예매 행에 입장 코드·입장 시각·처리한 직원, 바꾼 코드는 지난 입장 코드 표에, 직원은 직원 표와 맡은 공연장 표, 역할은 요청마다 DB에서 | 에이전트 결정 |
| [0703](0703-check-in-order-and-locking.md) | 입장 처리의 판정 순서와 잠금: 권한 → 회차 → 입장 시간 → 표 찾기 → 예전 코드 → 취소 → 다른 회차 → 이미 입장, 예매 행 하나만 잠금, 취소·선물은 입장한 예매를 공연 시작 다음에 거절 | 에이전트 결정 |
| [0704](0704-check-in-api-and-screen-details.md) | 입장 처리의 API·화면 세부: `/api/staff/**` 두 요청, 입력은 입장 코드나 예매번호 중 하나, 오류 코드 이름 여덟, 거절의 덧붙임 항목, QR 코드는 화면이 그림, 직원 화면의 경로·응답별 처리, 라이브러리 후보 | 에이전트 결정 |
| [0705](0705-check-in-test-matrix-and-docs.md) | 입장 처리 대응표 구성과 문서 자리: R14·R15 새 절과 기존 규칙 절의 행(미작성), 규칙 밖 행, E2E 시나리오 16, k6 PR 검사에 같은 표 동시 입장 처리 라운드, E2E·k6가 쓰는 오늘 회차(e2e 프로필 시험 API, 자정 근처면 기다림), 명세 2.7·3.4·6.18·7.14 새 절 | 에이전트 결정 |
| [0710](0710-check-in-backend-structure.md) | 입장 처리 백엔드의 구조: V15 한 파일, 입장 코드는 DB 기본값을 엔티티가 읽기만, 직원 권한은 보안 설정의 AuthorizationManager, checkin·staff 패키지, 덧붙임 항목은 ApiException, 시험 회차는 공연 주기 생성, 요청 오류 로그의 값 빼기 | 에이전트 결정 |
| [0711](0711-k6-check-in-round-design.md) | k6 입장 처리 라운드 설계: 같은 표에 10건 동시, 시험 회차는 setup 맨 앞에서 얻고(자정 근처면 기다림) 다른 라운드에서 뺌, 판정 기준은 규칙의 상수와 따로 읽은 예매 상세, CI·CD verify 시간 제한 25분·잡 30분(사람이 정함) | 에이전트 결정 |
| [0712](0712-check-in-tests-and-pit-targets.md) | 입장 처리 백엔드의 테스트 방법과 뮤테이션 대상: 기능별 통합 테스트 클래스 여섯, 동시성은 예매 행을 직접 잠가 순서를 만듦, 입장 코드는 DB에서 읽는 도우미, 새 뮤테이션 대상 다섯 | 에이전트 결정 |
| [0713](0713-demo-staff-versioned-for-rollback.md) | 운영 시연 데이터의 직원 계정은 반복 마이그레이션이 아니라 버전 15.1(db/demo/V15.1__demo_staff.sql): 새 반복 마이그레이션은 되돌린 직전 판을 띄우지 못한다, 직전 판의 Flyway를 돌려 보는 테스트 | 에이전트 결정 |
| [0714](0714-mutation-workflow-timeout.md) | 수동 실행 워크플로 `Mutation`의 시간 제한을 늘린다: verify.sh mutation 단계 40 → 60분, 잡 45 → 65분 | 채택 |
| [0720](0720-qr-libraries.md) | QR 코드 그리기는 `qrcode.react`, 읽기는 `@zxing/browser`(+ `@zxing/library`), 읽기는 카메라를 켤 때 동적 import | 에이전트 결정 |
| [0721](0721-camera-qr-test-design.md) | 카메라·QR 코드 읽기와 티켓 QR 코드의 시험 방법(설계 메모): 카메라와 읽기를 나눔, 흉내 카메라·흉내 읽기, 티켓의 QR 코드는 다른 라이브러리로 풀어 확인 | 에이전트 결정 |
| [0722](0722-staff-screen-gaps-adopted.md) | 직원 화면에서 명세에 없던 넷: '카메라 끄기'를 둠, 카메라를 쓸 수 없다는 안내 아래 '카메라 켜기'를 남김, 결과가 떠 있어도 예매번호로 '확인', 회차 문제 결과 아래에는 '회차 바꾸기'만 | 채택 |
| [0723](0723-staff-screen-implementation-details.md) | 직원 화면과 입장 QR 코드의 구현 세부: 회차는 링크, 그 밖의 오류는 문구만, 초점, 예매번호 칸의 모양, 화면 구조, 포스터 검사 도우미 | 대체됨(→0725) |
| [0724](0724-check-in-review-answers-adopted.md) | 입장 처리 화면의 리뷰 뒤 셋: 예매번호 결과 뒤 칸(성공은 비움, 그 밖은 남기고 전체 선택), 그 밖의 오류는 회색 문구만, 카메라가 끊기면 안내와 '카메라 켜기' | 채택 |
| [0725](0725-staff-screen-implementation-details-v2.md) | 직원 화면과 입장 QR 코드의 구현 세부(0723을 대신함): 회차는 링크, 초점, 예매번호 칸의 모양, 카메라 열기·끊김, 화면 구조, 포스터 검사 도우미, 리뷰 뒤 고친 세부 | 대체됨(→0735) |
| [0730](0730-staging-check-in-phone-check-by-human-adopted.md) | 스테이징의 휴대폰 카메라 확인은 사람이 세션의 절차서대로 하고 결과를 알려 줌 | 채택 |
| [0731](0731-e2e-fake-camera-and-trial-wait-design.md) | E2E의 가짜 카메라와 시험 회차 기다림(설계 메모): 관객 화면이 그린 QR 코드 그림을 직원 화면의 카메라 영상으로 넣고 실제 읽기로 읽힘, 자정 근처의 기다림은 테스트 시간 제한을 그만큼 늘림 | 에이전트 결정 |
| [0732](0732-e2e-check-in-scenario.md) | E2E 입장 처리: 시나리오 16은 새 파일에 테스트 둘(본 흐름, 예전 QR 코드), 직원은 가짜 카메라를 단 다른 브라우저 창, 입장 코드는 API와 요청 본문으로 비교, 360px는 시나리오 5에 테스트 하나(긴 회차 이름과 회차 문제 거절만 응답을 바꿈) | 에이전트 결정 |
| [0733](0733-qr-read-defect-after-release-4-adopted.md) | 직원 화면의 QR 코드 읽기 결함 후보(일부 입장 코드를 풀지 못함)는 릴리스 4 전에 고치지 않고, PR 본문에 알려진 문제로 적음 | 채택 |
| [0734](0734-staging-phone-check-result-and-next-ticket-focus-adopted.md) | 스테이징 휴대폰 확인 결과(Android·Chrome 정상, '다음 표 찍기' 뒤 키패드가 뜨는 불편)와 그 불편은 릴리스 4 전에 따로 만드는 프론트엔드 Issue에서 고침(카메라가 켜져 있으면 초점을 카메라 쪽에) | 채택 |
| [0735](0735-staff-screen-implementation-details-v3.md) | 직원 화면과 입장 QR 코드의 구현 세부(0725를 대신함): '다음 표 찍기' 뒤 초점은 카메라가 켜져 있으면 카메라 화면(사람이 정한 0734), 카메라 화면은 `tabIndex={-1}`·이름 '카메라 화면', 결과가 사라진 뒤 옮기고 스크롤은 막지 않음 | 에이전트 결정 |
| [0740](0740-readme-content-roadmap-3.md) | README 구성(로드맵 3): 공모전 README 항목 순서의 절, 바로 써 보기(대기열·선물·입장 처리), 커버리지 수치(기준 없음)와 측정 범위, 뮤테이션 범위, 에이전트 개발 구조, 사례 다섯, 최신 측정값(0512 대체) | 에이전트 결정 |
| [0741](0741-readme-screenshots-roadmap-3.md) | README 스크린샷(로드맵 3): 데스크톱 6장(작품·대기 표시·좌석 선택·티켓 QR 코드·나눠 선물 창·직원 입장 완료)과 휴대폰 2장(티켓 QR 코드·직원 거절), e2e 프로필의 시험 회차와 빈 포트에서 Playwright로(0511 대체) | 에이전트 결정 |
| [0750](0750-daily-2355-show-adopted.md) | 매일 23:55 회차: 모든 공연장에 주말 포함 매일 23:55 회차(평일 19:30·23:55, 주말 15:00·23:55), 오늘 회차는 그대로 만들지 않음(반영한 다음 날부터), 로드맵 3 밖, 규칙은 그대로 | 채택 |
| [0751](0751-daily-2355-show-impl.md) | 매일 23:55 회차의 구현과 점검: 같은 공연장의 두 회차는 같은 작품·가격, 일정은 시작 시각순, 직원 화면은 코드를 바꾸지 않고 백엔드 통합·프론트·E2E 360px(회차 목록 응답에 같은 날 회차 8개)로 점검 | 에이전트 결정 |
| [0760](0760-no-zero-downtime-roadmap-3-adopted.md) | 무중단 배포: 로드맵 3에서 하지 않는다. 배포 중 짧은 끊김을 허용하는 것은 그대로, 백엔드 한 대(0241 대체) | 채택 |
| [0761](0761-readme-results-refresh.md) | README 검증 결과 최신화: 'README를 고칠 때'의 커밋·실행·날짜로 CI 결과(develop CD, 릴리스 5)·커버리지를 다시 적고, 로드맵 절에 #184·#186·#188·#190, 뮤테이션은 대상 클래스가 그대로라 다시 재지 않음 | 에이전트 결정 |
| [0770](0770-wait-for-final-screen-in-frontend-tests.md) | 프론트엔드 테스트는 effect가 만드는 상태(초점·전체 선택)를 그 상태가 될 때까지 기다리고, 기다리는 조건은 최종 화면에서만 참이게 씀. 간헐 실패는 React Scheduler를 늦춰 확정 재현하고 전체를 훑음 | 에이전트 결정 |
