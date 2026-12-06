# 0713. 운영 시연 데이터의 직원 계정은 반복 마이그레이션이 아니라 버전 15.1(db/demo/V15.1__demo_staff.sql): 새 반복 마이그레이션은 되돌린 직전 판을 띄우지 못한다

- 상태: 에이전트 결정
- 날짜: 2026-12-07
- 결정한 사람: 에이전트(Issue #175 '에이전트가 정하는 것': 시드·시연 데이터를 넣는 방법. 바깥에서 보이는 동작(운영에 시연 직원 계정이 있음)은 같다)
- 관련: Issue [#175](https://github.com/Rasit-NP/curtain-call/issues/175), 결정 [0213](0213-prod-demo-data-impl.md)(시연 데이터는 반복 마이그레이션), [0241](0241-deploy-downtime-allowed.md)(되돌리기),
  [0244](0244-deploy-pipeline-impl.md)(직전 판은 미래 버전을 무시해 뜸), [0702](0702-entry-code-and-staff-storage.md)의 7·8번, [0710](0710-check-in-backend-structure.md)의 8번

## 결정

1. 운영(prod) 시연 직원 계정 `staff.demo`는 `db/demo/V15.1__demo_staff.sql`(버전 마이그레이션 15.1)로 넣는다. 처음에 쓴 `R__demo_staff.sql`(반복 마이그레이션)은 쓰지 않는다.
   내용(아이디가 있으면 넣지 않음, 닉네임이 겹치면 실패, 모든 공연장 직원)은 같다.
2. db/demo에 새 반복 마이그레이션을 더하지 않는다. 운영에 이미 배포된 반복 마이그레이션은 `R__demo_users.sql`, `R__demo_venues.sql` 둘이고, 새 시연 데이터는 그때의 가장 큰 스키마 버전 바로 뒤의
   점이 든 버전(예: 15.1)으로 더한다. db/migration에는 같은 버전을 쓰지 않는다.
3. `ProdMigrationOrderTest`에 두 테스트를 더한다.
   - 지금 판이 마이그레이션한 운영 DB에서, 직전 판(가장 큰 스키마 버전과 그 뒤 버전의 마이그레이션, 운영에 배포되지 않은 반복 마이그레이션이 없는 판)의 Flyway가 prod 설정 그대로 검증을 지나고 아무것도 실행하지 않는다.
   - db/demo의 반복 마이그레이션은 운영에 배포된 둘뿐이다.

## 근거

- 0702의 7번(되돌리기 호환)을 `docs/deploy.md`에 쓰기 전에 직전 판(V14까지와 시연 데이터 둘을 아는 판)의 Flyway를 이 판이 마이그레이션한 DB에 실제로 돌려 보았다.
  V15는 미래 버전이라 무시됐지만 `R__demo_staff.sql`은 `APPLIED_REPEATABLE_MIGRATION_NOT_RESOLVED`(Detected applied migration not resolved locally: demo staff)로 검증에 실패했다.
  Spring Boot는 시작할 때 Flyway를 검증하므로 직전 판이 뜨지 못한다. 그러면 이 판의 배포가 상태 확인에 실패했을 때 자동 되돌리기도, 사람의 `rollback`도 실패해 서비스가 멈춘다.
- 버전 15.1은 직전 판에게 미래 버전이라 무시되고(0244), 스키마 V15 바로 뒤에 돌며(새 컬럼·표 뒤), 다음 스키마 V16보다 작아 out-of-order를 끈 prod의 순서 검증에도 걸리지 않는다.
  0213이 버전 마이그레이션을 피한 이유(`V1000__` 뒤에 더한 `V6__`이 순서 검증에 걸림)는 버전을 가장 큰 스키마 버전 바로 뒤로 두면 생기지 않는다.
- 첫 배포에서 닉네임이 겹쳐 15.1이 실패해도 PostgreSQL은 그 마이그레이션을 되돌리고 이력에 남기지 않으므로, 직전 판은 V15만 미래 버전으로 보고 뜬다.

## 고려했지만 고르지 않은 것

- prod에 `ignoreMigrationPatterns`로 `*:missing`을 더하기: 되돌릴 때 뜨는 것은 직전 판이고, 직전 판의 설정은 바꿀 수 없다. 다음 판부터만 효과가 있다.
- 직원 계정을 스키마 마이그레이션(db/migration)에 넣기: test·local·e2e에도 들어가 시드 V1008과 겹치고, 테스트 DB에 시연 계정이 생긴다.
- 반복 마이그레이션을 그대로 두고 되돌리기 위험을 문서에만 적기: 배포 실패가 곧 서비스 중단이 된다.

## 적용과 남은 점

- `backend/src/main/resources/db/demo/V15.1__demo_staff.sql`, 시드 `V1008`의 주석, `ProdMigrationOrderTest`, `backend/CLAUDE.md`의 '마이그레이션과 데이터', `docs/deploy.md`의 되돌리기.
- 0213의 '반복 마이그레이션' 결정은 이미 배포된 두 파일에 그대로 맞다. 0213은 고치지 않고, 새 시연 데이터의 규칙은 이 결정을 따른다.
- 이미 배포된 반복 마이그레이션의 내용을 바꾸는 경우(체크섬이 바뀜)의 되돌리기는 이 결정의 범위 밖이고 확인하지 않았다. 그런 변경을 할 때 위 테스트처럼 직전 판의 Flyway를 돌려 본다.
