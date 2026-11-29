# 커튼콜

소극장 공연 좌석 예매 서비스입니다. 좌석을 골라 5분 동안 잡아 두고(선점), 모의 결제로 예매를 확정합니다.

| 좌석 선택 | 예매 완료 | 내 예매 |
|---|---|---|
| ![좌석 선택 화면: 공연장 배치도에서 좌석 두 개를 고르고 합계를 본다](docs/images/seat-select.png) | ![예매 완료 화면: 공연, 좌석, 금액과 함께 예매가 완료되었다는 문구](docs/images/booking-complete.png) | ![내 예매 화면: 예매한 공연 두 건의 목록](docs/images/my-reservations.png) |

## 바로 써 보기

- 주소: https://curtain-call.cloud
- 시연 계정: `demo1` ~ `demo5`, 비밀번호는 모두 `demo1234`
- 결제는 모의 결제라 실제로 돈이 나가지 않습니다.
- 여러 사람이 같은 계정을 함께 쓸 수 있습니다. 한 계정은 공연 하나에 4석까지만 가질 수 있으니, 막히면 다른 시연 계정이나 다른 공연을 고르세요.

## 로컬에서 실행

### 준비물

- JDK 17 이상: Gradle을 실행할 때 필요합니다. 앱은 Java 21로 빌드하며, Java 21이 없으면 Gradle이 내려받습니다.
- Node.js 24.16.0(npm 포함): 루트 `.nvmrc`의 버전입니다. nvm을 쓰면 저장소 루트에서 `nvm use`를 실행합니다.
- Docker(Compose 포함): 개발 DB, 통합 테스트, E2E에 씁니다.

포트 5432(DB), 8080(백엔드), 5173(프론트엔드)을 씁니다.

### 1. 내려받고 DB 띄우기

```bash
git clone https://github.com/Rasit-NP/curtain-call.git
cd curtain-call
docker compose up -d --wait db
```

PostgreSQL 17이 `127.0.0.1:5432`에 뜹니다. 접속 정보는 `compose.yaml`의 개발 전용 값이라 따로 설정할 것이 없습니다.

### 2. 백엔드

```bash
cd backend
./gradlew bootRun
```

`http://localhost:8080`에 뜹니다. 뜰 때 DB에 테이블과 시연 데이터(계정, 공연장 4곳, 작품 4개, 내일부터 7일 동안의 공연)를 넣습니다.

### 3. 프론트엔드

새 터미널을 열고 저장소 루트에서 실행합니다.

```bash
cd frontend
npm ci
npm run dev
```

### 4. 접속

`http://localhost:5173`을 열고 시연 계정 `demo` / `demo1234`로 로그인합니다. 개발 서버가 `/api` 요청을 백엔드(8080)로 넘깁니다.

끌 때는 두 터미널에서 `Ctrl+C`를 누르고, 저장소 루트에서 `docker compose down`을 실행합니다. DB 데이터는 Docker 볼륨에 남아 다음에 다시 띄우면 그대로 있습니다.

## 검증

저장소 루트에서 실행합니다. 전체 검증, E2E, 부하 검사에는 Docker가 떠 있어야 합니다.

```bash
./scripts/verify.sh quick   # 백엔드 단위 테스트 + 프론트엔드 테스트
./scripts/verify.sh         # 전체: 검증 스크립트 자체 테스트 → 백엔드 → 프론트엔드 → E2E → 부하 검사
./scripts/verify.sh e2e     # E2E(Playwright)만
./scripts/verify.sh load    # 부하 검사(k6, 같은 좌석·같은 결제 키·같은 아이디 동시 요청)만
```

- E2E와 부하 검사는 실행마다 빈 포트에 백엔드(E2E는 프론트엔드도)·임시 DB를 새로 띄우고 끝나면 내립니다. 위에서 띄운 앱과 개발 DB는 쓰지 않으므로 꺼 두지 않아도 됩니다.
  처음 실행하면 npm 의존성과 Playwright의 Chromium, k6를 받습니다.
- 단계별 로그는 `.verify-logs/`에 남고, 실패하면 출력 끝에 실패 요약과 리포트 위치가 나옵니다.
