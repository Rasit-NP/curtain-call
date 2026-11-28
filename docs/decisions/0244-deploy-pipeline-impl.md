# 0244. 배포 구현: CI 워크플로의 deploy 잡이 deploy/deploy.sh를 부르고, 이미지 태그는 폴더 트리 해시, 서버는 :live 태그와 compose up --wait로 바꾸며 실패하면 직전 배포로 되돌린다

- 상태: 대체됨(→0261)
- 날짜: 2026-11-28
- 결정한 사람: 에이전트(Issue #74 '에이전트가 정하는 것': 태그, 배포 방식, 운영 Compose·서버 준비 스크립트 위치, 비밀값을 전하는 방식과 Secrets 이름, 상태 확인, 되돌리는 방법.
  결정 0215의 제안(배포 전 이미지 확인)을 쓸지와 첫 실제 배포 시점)
- 관련: Issue [#74](https://github.com/Rasit-NP/curtain-call/issues/74), 결정 [0001](0001-verify-single-entry.md), [0191](0191-ci-workflow-security.md), [0193](0193-ci-workflow-impl.md),
  [0210](0210-deploy-hosting.md), [0214](0214-backend-image.md), [0215](0215-deploy-check-methods.md), [0223](0223-frontend-image-impl.md), [0240](0240-deploy-pipeline-adopted.md)~[0243](0243-deploy-server-access.md)

## 결정

### 파일

| 파일 | 하는 일 |
|---|---|
| `.github/workflows/ci.yml` 잡 `deploy` | `needs: verify`, `if: push && refs/heads/main`, `environment: production`, 체크아웃(`fetch-depth: 0`), SSH 키 파일, `./deploy/deploy.sh`, 키 지우기, 배포 요약 |
| `deploy/deploy.sh` | 러너에서 도는 배포 스크립트. 배포 명령은 여기에만 둔다 |
| `deploy/server-deploy.sh` | 서버에서 도는 배포·되돌리기 스크립트. 배포마다 서버에 올린다 |
| `deploy/compose.prod.yaml` | 운영 Compose. 배포마다 서버의 `/opt/curtain-call/compose.yaml`로 올린다 |
| `deploy/setup-server.sh` | 새 서버를 한 번 준비하는 스크립트(사람이 실행) |
| `docs/deploy.md` | 사람이 할 일과 운영 절차 |

### 워크플로

- 배포 잡은 새 워크플로가 아니라 CI 워크플로(`ci.yml`)의 두 번째 잡이다. 다른 워크플로의 결과를 기다리는 `workflow_run`은 하네스가 막는다(결정 0193).
- 동시 실행: 잡의 `concurrency` 그룹 `deploy-production`, `cancel-in-progress: false`. 진행 중인 배포는 끊지 않는다. 기다리는 배포가 있는데 새 배포가 오면 기다리던 것은 GitHub가 취소한다.
  새 커밋이 `verify`에 실패하면 취소된 커밋은 배포되지 않고 남는다. 드물어 자동으로 다시 올리지 않고, 사람이 취소된 실행을 다시 돌린다(`docs/deploy.md` '운영').
- 비밀값 이름(환경 `production`): `DEPLOY_SSH_KEY`, `DEPLOY_HOST`, `DEPLOY_SSH_KNOWN_HOSTS`. 변수: `DEPLOY_DOMAIN`. 서버 사용자는 `deploy`로 고정한다(비밀값 아님).
- 시간 제한: `deploy.sh` 단계 25분, 잡 30분.

### 러너(deploy.sh)

1. **태그**: `curtain-call-backend:<backend/ 트리 해시 12자리>`, `curtain-call-web:<frontend/ 트리 해시 12자리>`(`git rev-parse --short=12 HEAD:backend`).
   두 이미지의 빌드 맥락이 그 폴더뿐이라 폴더 내용이 같으면 같은 이미지다. 이미지에는 커밋을 라벨(`org.opencontainers.image.revision`)로 남긴다.
2. **순서 꼬임**: 서버의 `release`에 적힌 커밋이 이 커밋의 자손이면(더 새 커밋이 이미 배포됨) 건너뛰고 성공으로 끝난다. 서버의 커밋을 이력에서 찾지 못하면 경고하고 배포한다.
3. **빌드·확인·전송**: 서버에 없는 이미지만 `docker build --platform linux/amd64`로 만든다. 백엔드 이미지는 `SKIP_BUILD=1 CHECK_IMAGE=<이미지> backend/scripts/check-image.sh`로 확인하고,
   실패하면 서버에 올리지 않는다(결정 0215의 제안을 씀). 웹 이미지는 확인 스크립트를 부르지 않는다. 전송은 결정 0242.
4. **서버 배포**: Compose 파일과 서버 배포 스크립트를 `incoming/`에 올리고 `server-deploy.sh deploy <커밋> <백엔드 태그> <웹 태그>`를 부른다.
5. **공개 확인**: `https://<도메인>/`이 `<div id="root">`를 담은 화면이고 `https://<도메인>/api/performances`가 JSON이면 성공. 180초 동안 5초마다 다시 본다(첫 배포의 인증서 발급).
   실패하면 되돌리지 않고 실패로 끝난다(서버의 컨테이너는 이미 상태 확인을 통과했으므로 원인은 DNS·인증서·방화벽일 가능성이 크다).
6. 출력 끝의 `===== 배포 요약`(커밋, 이미지와 새로 만들었는지, 공개 주소, 결과)을 워크플로가 실행 화면 요약으로 옮긴다.

### 서버(server-deploy.sh, compose.prod.yaml)

- 지금 배포할 이미지에 `:live` 태그를 붙이고 `docker compose up --detach --wait --wait-timeout 300 --remove-orphans --quiet-pull`. Compose는 이미지가 바뀐 서비스만 다시 만든다(결정 0241).
- 성공하면 `release`(COMMIT, BACKEND, WEB, DEPLOYED_AT)를 쓰고, 이미지나 Compose가 바뀐 배포일 때만 이전 `release`를 `release.previous`로 넘긴다. 지금·직전 배포의 이미지만 남기고 지운다.
- `--wait`가 실패하면 컨테이너 상태와 백엔드·웹 로그 80줄을 출력하고, 직전 배포의 이미지·Compose로 되돌린 뒤 실패로 끝난다. 첫 배포는 되돌릴 것이 없다.
- 사람이 서버에서 `server-deploy.sh rollback`으로 직전 배포로 되돌리고, 다시 부르면 되돌리기 전으로 간다.
- Compose(결정 0214의 조건): DB는 `pg_isready` 상태 확인, 백엔드는 `depends_on: db: condition: service_healthy`, 웹은 백엔드 healthy를 기다린다. 세 서비스 모두 `restart: unless-stopped`.
  바깥에는 웹의 80·443(TCP, UDP 443은 HTTP/3)만 연다. 프로젝트 이름은 `curtain-call-prod`(로컬 개발용 `curtain-call`과 섞이지 않게).
  PostgreSQL 이미지는 판·다이제스트로 고정한다(17.12). 백엔드·웹은 `pull_policy: never`. 컨테이너 로그는 10MB × 3개.

### 서버 준비(setup-server.sh)

- Ubuntu 저장소의 `docker.io`·`docker-compose-v2`(2026-11-28: 29.1.3, 2.40.3)를 쓴다. 스왑 2GB와 `vm.swappiness=10`. 결정 0243의 사용자·키·SSH 설정, 배포 폴더와 `.env`.
- 다시 실행해도 된다. `.env`가 있으면 비밀값은 그대로 두고 도메인만 바꾼다.

### 확인 방법

- 하네스(`scripts/harness.test.sh`)에 10개: 배포 잡의 조건, 비밀값을 쓰는 잡, 운영 Compose의 0214 조건, 배포 스크립트 동작 7개(가짜 docker·ssh·curl과 임시 git 저장소로 러너와 서버를 함께 흉내 냄).
  배포 스크립트는 `LC_ALL=C.UTF-8`로 돌린다(아래 '근거'의 로캘 결함).
- 첫 실제 배포는 병합 뒤에 한다. 비밀값이 main 전용이고, main 커밋만 배포한다는 정책(0240)을 지키기 위해서다. 결과는 후속 문서 PR로 진행 기록에 적는다.

## 근거

- **트리 해시 태그**: 문서만 바뀐 병합은 빌드·전송을 건너뛰고 아무것도 다시 띄우지 않는다. 커밋 SHA 태그는 모든 병합이 두 컨테이너를 다시 만들어 끊김(0241)을 늘린다.
  러너에는 빌드 캐시가 없어 같은 소스로 다시 만들어도 이미지 id가 달라지므로, 같은 이미지를 알아보는 기준은 빌드 입력(폴더 내용)이어야 한다.
- **순서 꼬임 확인**: main push의 CI는 커밋마다 따로 돌아(결정 0193), 먼저 병합한 커밋의 검증이 늦게 끝나면 그 배포가 더 새 배포를 덮을 수 있다. 잡의 `concurrency`는 동시에 돌지 않게 할 뿐 순서는 지키지 않는다.
- **백엔드 이미지 확인**: 깨진 이미지를 서버에 올리면 자동 되돌리기까지 끊긴다. 러너에서 먼저 보면 끊김 없이 실패한다. 이미지만의 결함(Dockerfile, 기반 이미지)은 PR CI가 잡지 않는다(결정 0215).
  웹 이미지 확인 스크립트는 이미 만든 이미지를 받지 않고 직접 빌드해, 같은 이미지를 한 번 더 만든다. 웹 서빙과 `/api` 넘김은 배포 뒤 공개 확인이 본다.
- **`:live` 태그**: 서버에서 사람이 `docker compose ps`·`logs`를 `.env`만으로 바로 쓸 수 있다(태그를 다른 파일에서 끼워 넣지 않는다). Compose는 같은 태그가 다른 이미지를 가리키면 컨테이너를 다시 만든다(로컬에서 확인).
- **자동 되돌리기**: `--wait`가 실패하면 새 판은 서비스할 수 없다. 직전 판이 상태 확인을 통과했던 판이므로 그쪽이 낫다. DB 마이그레이션이 이미 적용됐어도 Flyway는 기본으로
  모르는 미래 버전을 무시해(`ignoreMigrationPatterns`의 `*:future`) 직전 백엔드가 뜬다. 다만 직전 코드가 새 스키마와 맞지 않으면 되돌린 판도 실패할 수 있다(그때는 '되돌리지도 못했다'로 끝난다).
- **`release.previous`를 이미지·Compose가 바뀔 때만 넘김**: 같은 판을 다시 배포할 때(문서만 바뀐 병합, 잡 다시 실행) 넘기면 되돌리기가 지금과 같은 판으로 '되돌려' 아무것도 바꾸지 못한다.
  로컬 실제 실행에서 같은 커밋을 두 번 배포하다 찾았다(하네스 테스트를 먼저 고쳐 실패를 확인한 뒤 고침).
- **로캘**: macOS 기본 bash(3.2)는 UTF-8 로캘에서 `$deployed가`의 한글 바이트를 변수 이름으로 읽어 `set -u`에서 멈춘다(사람의 터미널은 보통 UTF-8). Ubuntu bash 5.2는 그렇지 않다.
  한글 앞의 변수는 `${...}`로 감싸고, 하네스가 C.UTF-8로 돌려 이 실수를 잡는다.
- **Ubuntu 저장소 Docker**: 자동 보안 업데이트(unattended-upgrades)가 받고, 다른 저장소의 서명 키를 등록할 필요가 없다. 쓰는 기능(`up --wait`, `--wait-timeout`, `start_interval`)이 2.40에 있다.
- **스왑**: 2GB에 JVM(약 700MiB, 0214)·PostgreSQL·Caddy가 돌고, 배포 때 이미지를 받아 푸는 동안 메모리를 더 쓴다. 모자라면 OOM으로 컨테이너가 끝난다.
- **첫 배포 시점(병합 뒤)**: 병합 전에 브랜치에서 배포하려면 환경의 브랜치 제한을 풀거나 main이 아닌 커밋을 배포해야 한다. 둘 다 0240·0243을 어긴다.

## 고려했지만 고르지 않은 것

- 배포 잡을 별도 워크플로로(`workflow_run`, 재사용 워크플로 `uses: ./...`): 하네스가 `workflow_run`을 막고, 재사용 워크플로는 하네스의 '공식 액션만' 검사와 검사 이름(`verify`)을 바꾼다.
- 커밋 SHA 태그: 위 근거.
- 서버에서 태그를 `release.env`로 끼워 넣기(`docker compose --env-file .env --env-file release.env`): 사람이 서버에서 compose 명령을 칠 때마다 두 파일을 붙여야 한다.
- 공개 확인 실패에도 되돌리기: DNS·인증서·방화벽 문제는 되돌려도 고쳐지지 않고, 멀쩡한 새 판을 내린다.
- Docker 공식 저장소(docker-ce): 최신판이지만 서명 키·저장소를 더 등록하고, 기본 자동 업데이트 대상이 아니다.
- 배포 스크립트를 워크플로 YAML에 직접: 하네스로 시험할 수 없다. 검증 명령을 `verify.sh`에만 두는 것(0001)과 같은 이유로 `deploy/`에 둔다.

## 적용과 남은 점

- 하네스 테스트 10개가 결함을 잡는지 구현을 망가뜨린 복사본 27가지로 확인했다(진행 기록 #74).
- 로컬 실제 실행(진행 기록 #74): Ubuntu 24.04 + Compose 2.40에서 첫 배포, 백엔드만 바뀐 배포, 시작하지 못하는 백엔드의 자동 되돌리기, 사람의 되돌리기 두 번.
  서버 준비 스크립트를 돌린 Ubuntu 컨테이너(안에서 dockerd)에 이 Mac에서 실제 SSH로 `deploy.sh` 전체(이미지 확인, 전송, 서버 배포)를 돌렸다. 공개 확인은 HTTPS 도메인이 없어 서버 안에서만 봤다.
- 실제 서버에서 처음 확인할 것: 인증서 발급(ACME), 러너→서울 전송 시간, 2GB 서버의 백엔드 교체 시간, 스왑.
- #73(PR #77)의 공연 주기 생성은 새 환경변수 없이 prod에서도 켜진다(결정 0234). 운영 Compose에 더한 것이 없다. 나중에 백엔드에 환경변수가 생기면 운영 Compose의 `backend.environment`와 서버 준비 스크립트(`.env`)에 더한다.
- `DEPLOY_PLATFORM`(기본 `linux/amd64`)은 다른 CPU의 기계에서 서버를 흉내 내 시험할 때만 바꾼다. 워크플로는 넘기지 않는다.
