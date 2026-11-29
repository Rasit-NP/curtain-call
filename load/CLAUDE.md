# 부하 테스트 규칙 (k6)

## 구성

- `load/`는 k6 시나리오와 실행기다. 실제 HTTP 서버(톰캣 스레드, DB 연결 풀)에 동시 요청을 보내 규칙이 지켜지는지 보고(PR마다), 지연 시간과 처리량을 잰다(수동).
- `run.sh`: 실행기. k6를 준비하고, 이 체크아웃의 백엔드를 띄우고, 시나리오를 돌린 뒤 백엔드를 내린다(결정 0310).
  - 백엔드는 E2E와 같은 방법으로 띄운다: `./gradlew bootE2eRun`(e2e 프로필, 실행마다 새 PostgreSQL 컨테이너)을 127.0.0.1의 빈 포트(20000~31999)에 연다(결정 0161·0162).
    사람이 띄운 8080 백엔드와 개발 DB(5432)는 쓰지도 끄지도 않는다. Docker가 필요하다.
  - k6는 `run.sh`의 `K6_VERSION`(지금 v2.4.0)을 GitHub 릴리스에서 받아 `run.sh`에 적은 SHA-256과 맞는지 확인한 뒤 캐시(`~/.cache/curtain-call/k6/<판>/k6`)에 둔다.
    다른 k6를 쓰려면 `K6=<경로>`를 준다. 판을 올릴 때는 판과 플랫폼별 SHA-256(릴리스의 `k6-<판>-checksums.txt`)을 함께 바꾼다.
  - `k6 run --quiet --no-usage-report`로 돌린다(진행 막대를 로그에 남기지 않고, Grafana로 사용 통계를 보내지 않는다). k6의 종료 코드를 그대로 돌려준다(임계값 실패는 99).
- `check.js`: 동시성 정확성 검사(R1·R5·R8, 결정 0311. R9는 #104, 결정 0373). 전체 검증(`verify.sh`)과 PR CI에서 돈다.
- `full.js`: 전체 측정(데우기 → rush → churn → 끝난 뒤 정합성 확인, 결정 0313). 수동으로 돌린다(결정 0312). 결과 해석은 `docs/load-testing.md`.
- `lib/api.js`: 두 시나리오가 함께 쓰는 API 도우미(요청 모양, 5xx 세기, 계정 만들기).
- 결과는 `load/results/`(git에 넣지 않음)에 남는다: `<check|full>-backend.log`(Gradle·백엔드 출력), `full-report.md`, `full-summary.json`.
  실행마다 그 모드의 파일을 지우고 새로 쓴다.

## 명령 (루트에서 실행)

- 정확성 검사: `./scripts/verify.sh load`(1분 안쪽, 로그 `.verify-logs/load-check.log`)
- 전체 측정: `./scripts/verify.sh load-full`(약 3분 30초). CI에서는 수동 실행 워크플로 `Load`(`gh workflow run load.yml --ref <브랜치>`)
- 실행기만: `bash load/run.sh check|full`. 포트를 정하려면 `LOAD_BACKEND_PORT=<포트>`

## 시나리오 작성

- 대상 주소는 실행기가 넘기는 `BASE_URL` 하나다. 배포 서버 주소를 넣지 않고, 배포 서버에는 부하를 걸지 않는다(Issue #91).
- 가상 사용자마다 계정을 따로 만든다(setup에서 회원가입). 선점·결제는 사용자 행을 먼저 잠가(spec 2.4) 계정 하나로 부하를 걸면 요청이 줄을 선다.
- 공연·좌석은 id나 시드 값을 가정하지 않고 공연 목록·상세 API로 찾는다(E2E와 같다).
- 판정(임계값)은 정확성만 둔다: 규칙의 결과, 5xx·연결 실패, 정해지지 않은 응답, 끝난 뒤 데이터 정합성. 지연 시간은 요약에 기록만 하고 임계값으로 쓰지 않는다
  (공용 러너와 개인 기기의 지연 시간은 흔들린다). 기록용 부분 지표는 늘 참인 조건(`max>=0`)으로 만든다.
- 검사(`check`) 이름은 규칙 번호로 시작하고 `{ rule: 'R1' }`처럼 태그를 단다. 라운드 번호 같은 바뀌는 값은 이름에 넣지 않는다(같은 이름끼리 모인다).
- 라운드로 판정할 때는 라운드의 검사가 모두 맞을 때만 `rN_rounds_passed`를 올리고, 임계값을 `count==라운드 수`로 건다. 라운드가 돌지 않아도 실패한다.
  실패한 라운드는 응답을 상태·code별로 센 글(`tally`)을 `console.error`로 남긴다.
- '동시에'는 `http.batch`로 만든다(요청마다 연결을 따로 열어 한꺼번에 보낸다). `batchPerHost`를 요청 수보다 크게 둔다(기본값 6).
- 요청에는 `name` 태그를 붙여 id가 들어간 경로를 한 줄로 모은다(`GET /api/holds/{id}`).
- 결과 해석과 측정 이력은 `docs/load-testing.md`에 쓴다. 시나리오를 바꾸면 그 문서의 시나리오 절과 결정 기록을 함께 고친다.

## 실패하면

- PR 검사: `.verify-logs/load-check.log`의 `R1 라운드 …: 201×2, 409 SEAT_ALREADY_HELD×18` 같은 줄과 끝의 THRESHOLDS·검사 목록(✗)을 먼저 본다.
  서버 쪽 원인은 `load/results/check-backend.log`. CI에서는 실패 산출물(`verify-failure-<시도>`)에 둘 다 있다.
- 백엔드가 뜨지 않으면 실행기가 백엔드 로그 끝을 보여 준다. Docker가 꺼져 있으면 `load-docker` 단계에서 먼저 실패한다.
- 측정 중 5xx나 정해지지 않은 응답이 나오면 제품 결함일 수 있다. 고치기 전에 사람에게 알리고 어디서 고칠지 묻는다(루트 `CLAUDE.md` '정책 결정').
