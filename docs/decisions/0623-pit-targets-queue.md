# 0623. 뮤테이션 측정 대상(대기열): QueueService·RedisQueueStore·QueueScope를 더해 30개 클래스, 기준 93%는 그대로, Lua 스크립트 안의 판정은 경계 통합 테스트와 되돌림 확인이 맡음

- 상태: 에이전트 결정
- 날짜: 2026-12-03
- 결정한 사람: 에이전트(Issue #155 '에이전트가 정하는 것': 뮤테이션 측정 대상에 대기열 클래스를 더할지, 결정 0611 '적용과 남은 점')
- 관련: Issue [#155](https://github.com/Rasit-NP/curtain-call/issues/155), 결정 [0201](0201-pit-target-classes.md), [0203](0203-pit-threshold.md), [0204](0204-pit-survivor-classification.md), [0453](0453-pit-targets-r11.md),
  [0583](0583-pit-targets-toss.md), [0620](0620-queue-backend-impl.md), `docs/mutation-testing.md` '대기열(#155)'

## 결정

- 기준은 0201·0453·0583과 같다: '이 클래스의 코드가 규칙(R1~R13)의 허용·거부를 정하거나, 규칙의 오류 코드를 낸다'.
- 더한다:

  | 규칙 | 클래스 | 하는 일 |
  |---|---|---|
  | R12·R13·R7 | `queue.application.QueueService` | 대기열 API의 공연 확인(404)·시작한 공연(409, 순서 확인이면 줄에서 뺌)·응답 없음(503), 선점의 입장 확인 결과를 `ADMISSION_REQUIRED`·`ADMISSION_EXPIRED`로, 결제 뒤 반납의 오류 무시 |
  | R12·R13 | `queue.infra.RedisQueueStore` | 스크립트 결과를 자리·입장으로 바꾸고, Redis 오류를 응답 없음(503)으로 바꾼다 |
  | R12·R13 | `queue.domain.QueueScope` | 입장 5분·무응답 2분의 명세 값과 키 청소 시각 |

- 선점의 입장 확인 위치(트랜잭션 전)와 결제 승인 뒤 반납은 이미 대상인 `HoldService`·`PaymentService`에 든다. 수는 30개다.
- 뺀 것: `QueueController`·`QueueStatusResponse`(경로와 응답 모양, 통합 테스트), `QueueKeys`(키 이름), `QueuePosition`·`QueueState`·`Admission`(값), `RedisConfig`(연결 설정, 단위 테스트 `RedisConfigTest`).
- Lua 스크립트(`queue/queue.lua`) 안의 판정(정리 순서, 입장 인원 비교, 2분·5분 경계, 끝난 입장 기록, 줄 서기의 이미 있는지)은 PIT가 바꾸지 못한다. 경계 통합 테스트가 맡고,
  손으로 바꾼 되돌림 확인 6가지를 history #155에 남겼다(결정 0204의 '손 변이'와 같은 방식).
- 기준(`mutationThreshold`)은 93%로 둔다(결정 0203).

## 근거

- 대기열의 허용·거부(503, 409 둘, 404)를 내는 자바 코드는 이 셋이다. 판정의 대부분은 스크립트에 있어 PIT로 잴 수 있는 것이 이 정도다.
- 새 대상은 변이가 41개(첫 측정)로 작아 점수를 크게 흔들지 않는다. 그 대신 대기열 통합 테스트가 선점·결제 경로를 덮어, 이미 대상인 클래스의 변이마다 돌릴 테스트가 늘어 측정 시간이 14분에서 37분(첫 측정)·21분(재측정)으로 늘었다.

## 고려했지만 고르지 않은 것

- 대기열 클래스를 대상에 넣지 않기: 503·409의 오류 코드를 내는 곳이 측정 밖에 남는다.
- 느린 대기열 테스트(Redis 멈춤, 반복 동시성)를 PIT에서 빼기: 그 테스트가 `QueueService`의 503 변이를 잡는 유일한 테스트라 뺄 수 없다. 측정 시간은 수동 실행(결정 0202)이라 받아들인다.

## 적용과 남은 점

- `backend/build.gradle`의 `targetClasses`, `backend/CLAUDE.md`, `docs/mutation-testing.md`에 반영했다.
- 첫 측정에서 `RedisQueueStore`에 남은 4개(결과 검사의 조건 1개, 빈 목록 검사 1개, 있을 수 없는 상태의 예외 2개)는 스크립트를 흉내 낸 단위 테스트(`RedisQueueStoreTest`)와 불필요한 검사 지우기로 고쳤고,
  그 클래스만 다시 재어 모두 죽는 것을 확인했다. 그 뒤 전체 재측정은 98%(604/618)이고, 새로 남은 것은 `QueueScope`의 동등 변이 하나다.
