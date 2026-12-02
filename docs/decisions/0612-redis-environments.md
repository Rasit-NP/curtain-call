# 0612. Redis를 두는 곳과 띄우는 법: 로컬 Compose의 redis 서비스, 통합 테스트는 Testcontainers, E2E·k6 임시 환경은 실행마다 임시 Redis, 운영·스테이징은 운영 Compose 안(포트 없음, 비밀번호 없음, AOF, 메모리 64MB·내보내지 않음)

- 상태: 에이전트 결정
- 날짜: 2026-12-03
- 결정한 사람: 에이전트(Issue #153 '에이전트가 정하는 것': Redis를 두는 곳과 띄우는 방법, Redis 메모리 한도). 다시 시작해도 남기기·응답이 없으면 선점 막기·비밀번호 없음은 사람이 정했다([0610](0610-queue-adopted.md)의 6·10번)
- 관련: Issue [#153](https://github.com/Rasit-NP/curtain-call/issues/153), 결정 [0551](0551-queue-store-redis.md), [0610](0610-queue-adopted.md), [0611](0611-queue-server-design.md), [0161](0161-e2e-environment.md)(E2E 임시 DB), [0310](0310-k6-runner.md)(k6 임시 환경),
  [0214](0214-backend-image.md)(서버 메모리), [0244](0244-deploy-pipeline-impl.md)(배포), spec 2.6

## 결정

| 환경 | 띄우는 법 |
|---|---|
| 로컬 개발 | 루트 `compose.yaml`에 `redis` 서비스(`127.0.0.1:6379`, 볼륨 `redis-data`, 상태 확인 `redis-cli ping`). `docker compose up -d --wait db redis`. 백엔드 `local` 프로필은 `localhost:6379` |
| 백엔드 통합 테스트 | Testcontainers로 Redis 컨테이너 하나를 PostgreSQL처럼 테스트 실행 동안 함께 쓴다. 테스트마다 대기열 키를 지운다 |
| 백엔드 단위 테스트 | Redis 없이 대기열 판정을 바깥에서 주입해 시험한다(스크립트 자체는 통합 테스트) |
| E2E·k6 임시 환경 | 실행마다 임시 DB처럼 임시 Redis 컨테이너를 빈 포트에 띄우고 끝나면 지운다. 백엔드에 주소를 넘긴다 |
| 운영·스테이징 | 운영 Compose(`deploy/compose.prod.yaml`)에 `redis` 서비스. 백엔드만 붙고 바깥 포트는 열지 않는다. 백엔드는 Redis 상태 확인이 통과한 뒤 시작한다 |

- **판**: 공식 `redis` 이미지의 한 판을 다이제스트로 고정한다(운영 DB 이미지와 같은 방식, 판은 백엔드 Issue가 고른다). 로컬·테스트·임시 환경도 같은 판이다.
- **디스크에 남기기**(사람, 0610의 6번): AOF(`appendonly yes`, `appendfsync everysec`)를 켜고 데이터 폴더를 볼륨에 둔다. 다시 시작하면 AOF로 순서와 입장 상태를 되살린다.
  `everysec`이라 Redis가 갑자기 멈추면 마지막 1초 안의 줄 서기·반납을 잃을 수 있다. 잃은 줄 서기는 화면의 다음 확인이 `404`를 받아 '다시 줄 서기'를 보여 준다.
- **비밀번호**(사람, 0610의 10번): 두지 않는다. 운영 Compose 내부 망에만 두고 `ports`를 열지 않는다. 그래서 서버 준비에 사람이 할 일이 없다.
- **메모리**: `maxmemory 64mb`, `maxmemory-policy noeviction`. 한 사람의 자리는 집합 두세 개에 수십 바이트라 64MB면 수십만 자리다.
  `noeviction`은 넘치면 쓰기를 거절하게 해, 기다리는 사람이 말없이 지워지지 않고 `503 QUEUE_UNAVAILABLE`로 드러나게 한다. 2GB 서버에서 백엔드 힙(0214)·DB와 함께 쓴다.
- **로그**: 운영 Compose의 다른 서비스처럼 10MB × 3개까지 남긴다.
- **배포**: 서버가 Redis 이미지를 Docker Hub에서 받는다(DB 이미지와 같다). 배포 스크립트·하네스 검사는 백엔드 Issue가 서비스 하나를 더하는 만큼 고친다.
  배포 중 백엔드만 바뀌면 Redis는 다시 띄우지 않아 줄이 그대로다. Redis 판을 올리면 다시 시작하지만 AOF로 남는다.

## 근거

- 운영과 같은 종류를 쓴다(루트 `CLAUDE.md` '테스트 원칙'은 통합·동시성 테스트를 운영과 같은 DB에서 돌린다). 대기열 판정은 Lua 스크립트라 흉내로는 원자성을 볼 수 없다.
- 운영 Compose 안: 서버가 한 대이고 DB도 같은 방식이다. 관리형 Redis는 비용과 외부 계정이 든다.
- AOF `everysec`: 사람이 '남긴다'를 골랐다. `always`는 쓰기마다 디스크를 기다려 줄 서기가 몰릴 때 느려진다. 스냅샷(RDB)만 쓰면 마지막 저장 뒤 몇 분을 잃을 수 있다.

## 고려했지만 고르지 않은 것

- Valkey 등 호환 서버: 사람이 Redis로 정했다(0551).
- 내보내기 정책(`allkeys-lru` 등): 메모리가 차면 기다리던 사람이 말없이 사라진다.
- 로컬에서 Redis 없이 백엔드를 띄우는 길(메모리 대기열): 운영과 다른 구현이 하나 더 생긴다. 로컬은 DB처럼 Compose로 띄운다.

## 적용과 남은 점

- 명세 2.6에 반영했다. Compose 파일, 운영 Compose, E2E·k6 실행 스크립트, 백엔드 설정, 하네스, 루트 `CLAUDE.md` '구성'의 Compose 설명, `docs/deploy.md`의 서버 구성 설명은 백엔드 Issue가 고친다.
- 서버 준비에 사람이 할 일(비밀값, 서버 크기)은 없다. 메모리가 빠듯해 보이면 백엔드 Issue가 스테이징에서 재어 알린다.
