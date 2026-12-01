# #104 예매 취소 API와 예매 상세 API(R9): 모의 환불, 예매번호, 좌석 제약 다시 설계, 새 오류 코드

- 기간: 2026-11-29
- Issue: [#104](https://github.com/Rasit-NP/curtain-call/issues/104), PR: [#106](https://github.com/Rasit-NP/curtain-call/pull/106)
- 짝 Issue: [#105](https://github.com/Rasit-NP/curtain-call/issues/105)(예매 상세 화면과 취소, 다른 워크트리 세션에서 동시에 진행. 이 PR이 먼저 병합된다)
- 관련 결정: 명세 Issue #102의 [0360](../decisions/0360-reservation-cancel-adopted.md)(사람), [0361](../decisions/0361-cancel-locking.md)~[0363](../decisions/0363-r9-test-matrix.md)(에이전트).
  기존 [0100](../decisions/0100-hold-concurrency-v2.md), [0143](../decisions/0143-payment-concurrency-test-latch.md), [0201](../decisions/0201-pit-target-classes.md)·[0274](../decisions/0274-pit-targets-r8.md)를 따른다

## 배경

- 로드맵 2(#64)의 5단계(예매 취소) 중 백엔드 항목이다. 명세 Issue #102(PR #103)가 새 규칙 R9, 취소·예매 상세 API, 상태 전이, 잠금 순서를 정했다.
- 지금은 예매를 취소할 수 없다. DB도 좌석 하나가 예매 하나에만 들어가게 막고 있어(V4의 `uk_reservation_seats_seat`) 취소한 좌석을 다시 팔 수 없다.
- Issue의 '아직 정하지 않은 정책'은 없다. 새 마이그레이션의 모양, 예매번호를 만드는 방법, 모의 환불 인터페이스의 자리, 뮤테이션 측정 대상은 에이전트가 정한다.

## 진행

1. Issue #104, 루트·`backend/`·`load/`의 `CLAUDE.md`, 결정 0100·0143·0201·0274·0360~0363, 명세 2.1~2.4·5·6.7~6.8·6.13·6.14·7.6, 대응표의 R9 절과 #102 행,
   예매·결제·선점 코드와 테스트, 운영 마이그레이션 순서 테스트(`ProdMigrationOrderTest`), k6 정확성 검사(`load/check.js`)를 읽었다. 브랜치를 `feat/104-reservation-cancel`로 바꿨다.
2. 결정 번호: 짝 Issue #105와 동시에 진행하므로 #96·#97(0330번대·0340번대)처럼 번호대를 나눴다. 이 Issue는 0370번대를 쓰고, 세션 공유 메모에 #105는 0380번대를 쓰자고 남겼다.
3. **단위 테스트를 먼저** 썼다: 취소 마감 판정 경계(`CancellationTest`), 예매번호(`ReservationNumberTest`), 예매 취소 전이와 R2 예매 몫(`ReservationTest`), 좌석 판매 취소(`SeatTest`),
   결제 환불(`PaymentTest`), 모의 환불(`FakeRefundGatewayTest`). 새 동작을 `UnsupportedOperationException`으로 둔 뼈대로 컴파일해 새 단위 테스트 21개가 모두 실패하는 것을 본 뒤 구현했다.
4. 도메인을 구현했다.
   - 판정 한 곳: `Cancellation.at(performance, now)`가 `AVAILABLE`·`ON_SITE`·`CLOSED`를 정한다. 시작 판정은 R7의 `Performance.hasStartedAt`을 그대로 불러 R7 경계와 어긋나지 않게 했다.
   - 예매번호: 순수 함수 `ReservationNumber`(한국 날짜 + 0으로 채운 8자리, 겹치면 다시 뽑기, 10번 한도)와 `SecureRandom`·DB 조회를 넘기는 빈 `ReservationNumbers`로 나눴다(결정 [0371](../decisions/0371-reservation-number-generation.md)).
   - 모의 환불은 `PaymentGateway`와 따로 `RefundGateway`로 두고, 모의 결제의 조작 코드는 바탕 클래스 `FakeGateway`로 옮겨 함께 쓴다(결정 [0372](../decisions/0372-refund-gateway.md)).
     한 흉내에 두면 '다음 호출 거절'과 호출 횟수가 결제·환불에 섞인다.
5. **통합 테스트를 먼저** 썼다: 취소 API(R9·R2·R6), 예매 상세 API, 동시성(래치로 멈춘 모의 환불 + `pg_stat_activity`), R7·R5·R1 행, 예매 스키마, 배포 서버에 이미 있는 예매의 번호 채우기.
   구현 전에는 엔티티가 새 열을 기대해 컨텍스트가 뜨지 않아 30개가 모두 실패했다.
6. 가장 오래 고민한 것은 **좌석 제약**이다. '좌석 하나는 취소하지 않은 예매 하나에만'은 예매 좌석 행과 예매 행의 상태를 함께 봐야 하는데, 유니크 인덱스는 한 테이블만 본다.
   - 예매 좌석 행에 예매 상태를 두고 `(예매 id, 상태) → reservations (id, status) ON UPDATE CASCADE` 외래 키로 DB가 그 값을 따라 바꾸게 했다. 그 위에 `CONFIRMED` 행에만 거는 부분 유니크 인덱스를 둔다.
     앱은 예매의 상태만 바꾸고, 두 값은 어긋날 수 없다(결정 [0370](../decisions/0370-cancel-schema-migration.md)).
   - 앱이 예매 좌석 행의 상태를 직접 바꾸는 방법, 트리거, 취소할 때 예매 좌석 행을 옮기는 방법은 어긋나거나(두 곳 갱신), 제약이 숨거나, 판매 이력이 사라져 고르지 않았다.
   - 대가: `reservations.status`가 유니크 제약의 열이 되어 취소의 갱신이 예매 행을 `FOR UPDATE`로 잡는다. 결정 0361의 "취소가 바꾸는 열은 키가 아니다"와 다르지만, 이미 있는 예매를
     참조하는 행을 새로 넣는 요청이 없어 부딪히지 않는다. 결정 0370에 적었다.
7. 서비스를 구현했다: `ReservationCancelService`(예매 행 → 이미 취소함 → 좌석 → 현재 시각 → 판정 → 모의 환불 → 전이), `ReservationQueryService.getDetail`, 컨트롤러의 두 경로.
   R2의 예매 몫은 SQL `count`에서 '예매를 한 문장으로 읽어 `Reservation.confirmedSeatCount`로 세기'로 바꿨다. 대응표의 R2 단위 행을 스프링 없이 보고, PIT가 그 조건을 바꿔 볼 수 있다.
8. 통합 테스트 112개 중 1개가 실패했다: 같은 예매 동시 취소 테스트가 `ConcurrentModificationException`. 원인은 제품이 아니라 테스트였다.
   요청 빌더 하나를 10개 스레드에 함께 넘겼다(`Collections.nCopies`). 스레드마다 빌더를 만들게 고치고 세 번 연속 통과를 확인했다(`docs/agent-log.md`).
9. 새 오류 코드 두 개를 루트 `CLAUDE.md` 표, `ErrorCode`, `frontend/src/api/errors.ts`·`errorMessages.ts`와 그 테스트에 함께 더하고, 표 아래의 임시 안내 세 줄과 명세 6.13·7.6의 같은 안내를 고쳤다.
   표의 `PERFORMANCE_STARTED` 상황에 '예매 취소'를 더했다. 프론트엔드 화면 파일은 건드리지 않았다(#105가 맡는다).
10. 되돌림 확인: 대응표 R9의 계획 넷(예매 행 잠금, 이미 취소함, 마감 비교, 현재 시각을 읽는 자리)과 다섯 가지를 더 되돌려 모두 실패하는 것을 봤다(결정 [0373](../decisions/0373-r9-cancel-impl.md)).
    예매 행 잠금을 빼면 동시 취소 10건 중 9건이 "판매한 좌석만 판매를 취소한다: AVAILABLE"로 500이었다. 잠그지 않고 읽은 예매가 모두 CONFIRMED라 나중 요청들도 좌석까지 간다.
11. k6 정확성 검사에 R9 라운드(5라운드, 같은 예매의 취소 10건 동시)를 더했다. 검사 중에 마감이 오지 않게 시작까지 1시간보다 많이 남은 공연만 고른다.
12. 뮤테이션: 측정 대상에 `Cancellation`과 `ReservationCancelService`를 더했다(결정 [0374](../decisions/0374-pit-targets-r9.md)).
    첫 측정이 도는 동안 되돌림 확인 하나를 더 돌려 `build/classes`를 바꿔 버렸다. 그 결과는 믿을 수 없어 버리고, Gradle이 UP-TO-DATE로 건너뛰는 것도 보고 `--rerun`으로 다시 쟀다.

## 결과

- 로컬 `./scripts/verify.sh` 전체 통과(2026-11-29): 하네스, 백엔드 단위 298·통합 513개, 프론트엔드(타입·린트·테스트·빌드), E2E 14개, k6 정확성 검사(검사 96개, R9 5라운드 포함, 5xx 0건).
- 뮤테이션(`./gradlew pitest --rerun`): 대상 21개 클래스, 변이 297개 중 280개 감지(94%, 기준 93%). 새 대상 두 클래스의 변이 18개 중 17개가 죽고, 남은 1개는 죽은 코드(결정 0374).
- CI `verify` 통과(4분 10초, [실행 46274175404](https://github.com/Rasit-NP/curtain-call/actions/runs/46274175404)).
- 되돌림 확인 9가지 모두 실패를 확인하고 복구했다(결정 0373).
- 바뀐 API: `POST /api/reservations/{id}/cancel`, `GET /api/reservations/{id}`, `GET /api/reservations`(취소한 예매 빼기). 새 오류 코드 `402 REFUND_FAILED`, `409 CANCEL_DEADLINE_PASSED`.
- 사용자가 아직 볼 수 없는 것: 예매 상세 화면과 취소 버튼은 #105(프론트엔드)가 만든다. 이 PR만 병합되면 API는 있지만 화면에서는 취소할 수 없다.
- 리뷰(`/code-review high`): 머지 전에 고칠 결함은 없었다. 지적 4개 중 테스트 도우미의 예매번호가 1만 번째부터 형식을 어기는 것은 고쳤고, V10 뒤 되돌리기의 결제 500과
  예매번호 동시 충돌은 결정 0370·0371에 적은 대로 받아들였다. PR 템플릿의 'R1~R6' 표기는 이 Issue 밖이라 남겼다.
- 사람이 PR [#106](https://github.com/Rasit-NP/curtain-call/pull/106)을 PR CI `verify`가 통과한 뒤 2026-11-29 23:55(한국 시간)에 main에 병합했다(병합 커밋 `521061c`). main CD([실행 46275530586](https://github.com/Rasit-NP/curtain-call/actions/runs/46275530586))는 `verify`가 통과했지만 `deploy`가 백엔드 이미지를 만들다 Gradle 플러그인(`spring-boot-buildpack-platform`)을 Maven 저장소에서 내려받지 못해 실패했다(서버는 직전 배포 그대로). 15분 뒤 #105 병합 커밋(`19e6525`)의 CD가 이 변경까지 함께 배포했다. 이 줄은 병합 뒤 [#136](https://github.com/Rasit-NP/curtain-call/issues/136)에서 더했다.

## 배운 점

- 두 테이블에 걸친 불변식('취소하지 않은 예매의 좌석은 하나')은 값을 한 테이블로 옮겨야 DB 제약으로 걸 수 있다. 옮긴 값을 앱이 따로 맞추면 언젠가 어긋나므로,
  `ON UPDATE CASCADE` 복합 외래 키로 DB가 맞추게 했다. 대신 상태 열이 '키'가 되어 잠금 모드가 바뀌므로, 앞 결정(0361)의 잠금 서술과 다른 점을 새 결정에 적어 두었다.
- 동시성 테스트에서 MockMvc의 요청 빌더는 스레드마다 따로 만들어야 한다. 같은 실수가 다시 나오면 테스트 도우미(`submitTogether`)가 빌더 대신 빌더를 만드는 함수를 받게 바꾸는 것을 제안한다.
- 되돌림 확인과 뮤테이션 측정을 같은 체크아웃에서 함께 돌리면 안 된다. 되돌림 확인이 `build/classes`를 바꾸고, 그 뒤 원래대로 돌린 출력은 Gradle이 같은 입력으로 보아 오염된 측정을 UP-TO-DATE로 다시 쓴다.
  측정은 다른 Gradle 작업이 없을 때 돌리고, 의심되면 `--rerun`으로 다시 잰다.
