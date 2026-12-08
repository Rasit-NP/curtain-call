# 배포 (Lightsail, Docker Compose)

배포 서버를 준비하고 운영하는 사람용 절차다. 구성의 근거는 결정 [0240](decisions/0240-deploy-pipeline-adopted.md)~[0244](decisions/0244-deploy-pipeline-impl.md)에 있고,
배포 잡을 CD 워크플로로 옮긴 것은 [0260](decisions/0260-split-ci-cd-adopted.md)·[0261](decisions/0261-deploy-job-in-cd.md)이다.
develop을 자동으로 배포하는 두 번째 서버(스테이징)는 아래 '스테이징 서버'에 있다. 처음 준비와 운영은 두 서버가 같고, 다른 값만 그 절에 적었다.

## 한눈에

```text
main에 병합 ──▶ CD 잡 verify(verify.sh 전체) ──통과──▶ CD 잡 deploy(deploy/deploy.sh)
                                                      │ 1. 서버의 배포 기록을 읽어, 더 새 커밋이 배포돼 있으면 건너뜀
                                                      │ 2. 서버에 없는 이미지만 러너에서 만들고(백엔드는 확인 스크립트로 확인) SSH로 보냄
                                                      │ 3. 서버에서 compose를 올리고 상태 확인을 기다림. 실패하면 직전 배포로 되돌림
                                                      ▼ 4. https://<도메인>/ 과 /api/performances 가 응답하는지 확인
                              Lightsail VM(서울, 2GB, Ubuntu 24.04)
                              /opt/curtain-call: compose.yaml, .env, release
                              web(Caddy, 80·443) ─▶ backend(8080, 안에서만) ─▶ db(PostgreSQL 17, 안에서만)
                                                                            └─▶ redis(대기열, 6379, 안에서만)
```

- Redis(Issue #155, 결정 [0612](decisions/0612-redis-environments.md)·[0620](decisions/0620-queue-backend-impl.md))는 대기열(줄 서기·입장)만 담는다. 서버가 Docker Hub에서 이미지를 받고(다이제스트 고정),
  비밀번호가 없으며 바깥에 포트를 열지 않는다. 사람이 서버에서 준비할 일(비밀값, `.env`)은 없다. 데이터는 볼륨 `curtain-call-prod_redis-data`에 AOF(1초마다)로 남아 다시 시작해도 줄과 입장이 그대로다.
  메모리는 64MB이고 차면 쓰기를 거절한다(선점이 `503 QUEUE_UNAVAILABLE`). 백엔드는 Redis 상태 확인(`redis-cli ping`)이 통과한 뒤 뜨고, 백엔드의 상태 확인(`/actuator/health`)에는 Redis가 들지 않는다.
  배포 중 백엔드만 바뀌면 Redis는 다시 띄우지 않는다.

| 파일 | 하는 일 |
|---|---|
| `.github/workflows/cd.yml`(CD)의 잡 `deploy` | main push에서 같은 워크플로의 `verify`가 통과하면 `deploy/deploy.sh`를 대상 production으로 부른다. production 환경의 비밀값을 쓴다. PR 검증(`ci.yml`, CI)에는 배포 잡이 없다 |
| CD의 잡 `deploy-staging` | develop push에서 같은 방법으로 대상 staging(스테이징 서버)에 배포한다. staging 환경의 비밀값을 쓴다. 단계는 `deploy`와 같다 |
| `deploy/deploy.sh` | 러너에서: 대상·도메인·서버 종류 확인, 이미지 태그(폴더 트리 해시), 순서 꼬임 확인, 빌드·확인·전송, 서버 배포 호출, 공개 주소(와 화면 종류) 확인 |
| `deploy/server-deploy.sh` | 서버에서: `:live` 태그, `docker compose up --wait`, 실패하면 되돌리기, 배포 기록, 오래된 이미지 정리. 사람이 `rollback`으로 되돌릴 때도 쓴다 |
| `deploy/compose.prod.yaml` | 운영 Compose. 서버의 `/opt/curtain-call/compose.yaml`로 올라간다 |
| `deploy/setup-server.sh` | 새 서버를 한 번 준비한다(스왑, Docker, 배포 사용자·키, 배포 폴더와 `.env`(서버 종류 포함), SSH 설정) |

- 배포 중 끊김: 무중단 배포는 하지 않고 짧은 끊김을 허용한다(결정 0760). 이미지가 바뀐 서비스만 다시 띄운다(결정 0244). 웹만 바뀌면 2초 안쪽 화면이 열리지 않는다. 백엔드가 바뀌면 다시 뜨는 15초 남짓 `/api`가 502를 주는데,
  웹도 함께 바뀌면 웹은 새 백엔드가 healthy가 된 뒤에 뜨므로 그동안 화면도 열리지 않는다. #138 전까지 백엔드가 바뀐 배포는 모두 이 경우였다(아래 '배포 기록'). 문서만 바뀐 병합은 아무것도 다시 띄우지 않는다.
- 데이터: DB는 Docker 볼륨 `curtain-call-prod_db-data`에 남는다. 배포는 초기화하지 않는다(결정 0211). 백업은 범위 밖이다.

## 처음 준비 (사람이 한다)

순서대로 한다. 비밀값(개인 키, DB 비밀번호, JWT 서명 키)은 대화·저장소·PR에 붙여 넣지 않는다.
DB 비밀번호와 JWT 서명 키는 6번의 스크립트가 서버 안에서 만들어 서버에만 두므로 직접 다룰 일이 없다.

### 1. 서버 만들기 (Lightsail 콘솔)

1. <https://lightsail.aws.amazon.com/> → **Create instance**
2. **Instance location**: Seoul (`ap-northeast-2`), 가용 영역은 아무거나
3. **Select a platform**: Linux/Unix → **Select a blueprint**: **OS Only** → **Ubuntu 24.04 LTS**
4. **SSH key pair**: 기본 키를 그대로 둔다(사람이 관리용으로 접속할 때 쓴다. 배포 키와 다르다)
5. **Choose your instance plan**: 메모리 **2 GB** 플랜(IPv4 포함)
6. 이름(예: `curtain-call`)을 정하고 **Create instance**

### 2. 고정 IP

인스턴스 → **Networking** 탭 → **Attach static IP** → 새 고정 IP를 만들어 붙인다. 이 IP를 아래에서 `<서버 IP>`로 쓴다.

### 3. 방화벽

인스턴스 → **Networking** 탭 → **IPv4 Firewall** → **Add rule**로 다음이 되게 한다.

| Application | Protocol | Port | 용도 |
|---|---|---|---|
| SSH | TCP | 22 | 배포(Actions)와 관리 접속. 기본으로 있다. Actions의 IP는 정해져 있지 않아 '모든 IP'로 둔다(결정 0243) |
| HTTP | TCP | 80 | 인증서 발급, HTTPS로 보내기 |
| HTTPS | TCP | 443 | 화면과 API |
| Custom | UDP | 443 | HTTP/3(선택. 없어도 브라우저가 HTTP/2로 받는다) |

IPv6 방화벽은 DNS에 AAAA 레코드를 두지 않으면 쓰이지 않는다.

### 4. 도메인 연결 (도메인을 산 곳의 DNS 설정)

- A 레코드: 이름 `@`(또는 쓸 하위 도메인), 값 `<서버 IP>`
- AAAA 레코드는 두지 않는다.
- 확인(이 Mac에서): `dig +short <도메인>`이 `<서버 IP>`를 돌려주면 된다. 퍼지는 데 몇 분~몇 시간이 걸릴 수 있다.

### 5. 배포 전용 SSH 키 (이 Mac에서)

```bash
ssh-keygen -t ed25519 -N '' -C curtain-call-deploy -f ~/.ssh/curtain-call-deploy
```

- `~/.ssh/curtain-call-deploy`(개인 키)는 8번에서 GitHub에만 넣는다. `~/.ssh/curtain-call-deploy.pub`(공개 키)는 6번에서 서버에 넣는다.

### 6. 서버 준비 스크립트

Lightsail 콘솔에서 인스턴스의 **Connect using SSH**(브라우저 터미널)를 열고 실행한다. `<커밋>`은 스크립트가 있는 커밋(병합 뒤에는 `main`), `<도메인>`은 4번의 도메인이다.

```bash
curl -fsSLO https://raw.githubusercontent.com/Rasit-NP/curtain-call/<커밋>/deploy/setup-server.sh
less setup-server.sh
sudo bash setup-server.sh <도메인> '<~/.ssh/curtain-call-deploy.pub 파일 내용 한 줄>'
```

- 공개 키 내용은 이 Mac에서 `cat ~/.ssh/curtain-call-deploy.pub`로 본다(`ssh-ed25519 AAAA... curtain-call-deploy` 한 줄).
- 끝에 나오는 **서버 호스트 키 지문**(`256 SHA256:... (ED25519)`)을 적어 둔다. 8번에서 대조한다.
- 다시 실행해도 된다. `.env`가 있으면 비밀값은 그대로 두고 도메인만 바꾼다. 배포 키는 넘긴 키로 바꾼다.

### 7. GitHub 환경(Environment) 만들기 (이 Mac에서)

배포 비밀값은 main 브랜치에서만 쓸 수 있는 `production` 환경에 둔다. PR이나 다른 브랜치의 워크플로는 읽을 수 없다.

```bash
gh api -X PUT repos/Rasit-NP/curtain-call/environments/production -F 'deployment_branch_policy[protected_branches]=false' -F 'deployment_branch_policy[custom_branch_policies]=true'
```

```bash
gh api -X POST repos/Rasit-NP/curtain-call/environments/production/deployment-branch-policies -f name=main -f type=branch
```

화면으로 할 때: 저장소 **Settings → Environments → New environment** → 이름 `production` →
**Deployment branches and tags**에서 **Selected branches and tags** → **Add deployment branch or tag rule** → `main`.

### 8. 비밀값과 변수 등록 (이 Mac에서)

| 이름 | 종류 | 값 |
|---|---|---|
| `DEPLOY_SSH_KEY` | 환경 비밀값 | 5번의 개인 키 파일 내용 |
| `DEPLOY_HOST` | 환경 비밀값 | `<서버 IP>` |
| `DEPLOY_SSH_KNOWN_HOSTS` | 환경 비밀값 | 서버 호스트 키 한 줄(`<서버 IP> ssh-ed25519 AAAA...`) |
| `DEPLOY_DOMAIN` | 환경 변수(비밀 아님) | `<도메인>`(`https://` 없이) |

먼저 호스트 키를 받아 6번에서 적은 지문과 같은지 본다. 다르면 멈추고 확인한다(가짜 서버일 수 있다).

```bash
ssh-keyscan -t ed25519 <서버 IP> > /tmp/curtain-call-known-hosts && ssh-keygen -lf /tmp/curtain-call-known-hosts
```

같으면 등록한다(값이 터미널 기록에 남지 않게 파일에서 읽는다).

```bash
gh secret set DEPLOY_SSH_KNOWN_HOSTS --env production --repo Rasit-NP/curtain-call < /tmp/curtain-call-known-hosts
```

```bash
gh secret set DEPLOY_SSH_KEY --env production --repo Rasit-NP/curtain-call < ~/.ssh/curtain-call-deploy
```

```bash
gh secret set DEPLOY_HOST --env production --repo Rasit-NP/curtain-call --body '<서버 IP>'
```

```bash
gh variable set DEPLOY_DOMAIN --env production --repo Rasit-NP/curtain-call --body '<도메인>'
```

확인: `gh secret list --env production --repo Rasit-NP/curtain-call`(이름 3개), `gh variable list --env production --repo Rasit-NP/curtain-call`(1개).

### 9. 접속 확인 (선택, 이 Mac에서)

```bash
ssh -i ~/.ssh/curtain-call-deploy -o UserKnownHostsFile=/tmp/curtain-call-known-hosts deploy@<서버 IP> docker compose version
```

`Docker Compose version ...`이 나오면 Actions도 같은 방법으로 들어간다. 배포 키는 터미널을 열 수 없게 막혀 있어(`restrict`) 명령만 실행된다.

### 10. 첫 배포

준비가 끝나면 main에 병합한다(또는 이미 병합된 뒤라면 Actions의 **CD** 워크플로 마지막 실행에서 **Re-run all jobs**).
CD 실행 화면의 `deploy` 잡 요약에 `결과: 배포함`이 나오고, 브라우저로 `https://<도메인>/`이 열리면 끝이다.
첫 배포는 Caddy가 인증서를 받는 동안 공개 주소 확인을 다시 시도한다(실제 첫 배포는 컨테이너가 뜬 뒤 13초, 아래 '배포 기록').

## 운영

관리 접속은 Lightsail 기본 사용자(`ubuntu`, 브라우저 터미널 또는 기본 키)로 한다. 배포 키로는 터미널을 열 수 없다.
배포 폴더는 `deploy` 사용자만 읽을 수 있어(`.env`에 비밀값이 있다) 아래처럼 `sudo`로 본다.

| 할 일 | 명령(서버에서) |
|---|---|
| 상태 | `sudo -u deploy /opt/curtain-call/server-deploy.sh status` |
| 로그 | `sudo docker compose -f /opt/curtain-call/compose.yaml logs --tail 100 backend` (`web`, `db`, `redis`) |
| 대기열이 응답하는지 | `sudo docker compose -f /opt/curtain-call/compose.yaml exec redis redis-cli ping`(`PONG`), 메모리 `… redis-cli info memory` |
| 직전 배포로 되돌리기(급할 때) | `sudo -u deploy /opt/curtain-call/server-deploy.sh rollback` (다시 부르면 되돌리기 전으로) |
| 다시 띄우기 | `sudo docker compose -f /opt/curtain-call/compose.yaml up -d --wait` |

- **취소된 배포**: 배포는 한 번에 하나씩 돈다. 배포가 도는 동안 병합이 둘 더 오면 먼저 기다리던 배포는 GitHub가 취소한다(새 커밋이 그 내용을 담고 있다).
  그런데 새 커밋이 `verify`에 실패하면 취소된 커밋도 배포되지 않는다. 그때는 취소된 CD 실행에서 **Re-run all jobs**로 다시 올린다.
- **되돌리기의 기본은 되돌리기(revert) PR이다.** main에 병합하면 보통 배포처럼 올라간다. 서버의 `rollback`은 급할 때만 쓰고, 다음 main 배포가 다시 덮는다.
  - 좌석 골라 선물하기(V14, #166) 뒤 직전 판으로 되돌리면(결정 [0671](decisions/0671-split-reservation-schema-v14.md)의 '되돌린 동안'):
    - 결제·통째 선물·나뉘지 않은 예매의 취소는 그대로 된다. 직전 판은 예매를 예매의 결제(`payment_id`) 없이 넣고, 새 판이 다시 올라오면 결제의 `reservation_id`로 찾는다.
    - 나눠 선물로 생긴 예매의 취소는 직전 판이 결제를 찾지 못해 500으로 끝나고 아무것도 바뀌지 않는다(새 판을 다시 올린 뒤 취소하면 된다).
    - 나뉜 원래 예매(일부 좌석을 선물한 예매)를 직전 판에서 취소하면 직전 판은 토스에 금액 없이(전액) 취소를 보내, 토스에 남은 금액 전부(아직 취소하지 않은 나뉜 예매의 몫 포함)가 결제한 사람에게 환불되고 결제는 REFUNDED가 된다.
      나뉜 예매는 그대로 남고, 새 판에서 그 예매를 취소하면 토스가 '이미 취소된 결제'로 답해 추가 환불 없이 취소된다. 한 결제의 환불 합계는 결제 금액을 넘지 않지만, 받은 사람의 좌석 몫이 먼저 환불된다.
      되돌린 동안에는 새 판을 빨리 다시 올리는 것이 우선이고, 이런 예매는 `SELECT r.id FROM reservations r JOIN payments p ON p.id = r.payment_id WHERE p.status = 'REFUNDED' AND r.status = 'CONFIRMED'`로 찾는다.
  - 입장 QR 코드와 입장 처리(V15·시연 직원 V15.1, #175) 뒤 직전 판으로 되돌리면(결정 [0702](decisions/0702-entry-code-and-staff-storage.md)의 7번, [0713](decisions/0713-demo-staff-versioned-for-rollback.md)):
    - 직전 판은 뜬다. V15·V15.1은 직전 판이 모르는 미래 버전이라 무시된다(`ProdMigrationOrderTest`가 직전 판의 Flyway를 이 판이 마이그레이션한 DB에 돌려 확인한다).
      처음에 시연 직원 계정을 반복 마이그레이션(`R__`)으로 썼을 때는 직전 판이 검증에 실패해 뜨지 못했다. 새 시연 데이터는 반복 마이그레이션으로 더하지 않는다.
    - 결제·나눠 선물로 직전 판이 넣는 예매도 입장 코드를 받는다(열 기본값, `EntryCodeMigrationTest`가 입장 코드 없이 넣은 예매로 확인한다).
    - 직전 판은 입장 코드를 모른다. 되돌린 동안의 나눠 선물·통째 선물은 입장 코드를 바꾸지 않아, 선물하기 전 QR 코드로 계속 입장할 수 있다(새 판을 다시 올려도 그대로다).
    - 직전 판은 입장 처리를 모른다. 입장한 예매도 취소(환불)·선물할 수 있고, 시연 직원 계정도 줄 서기·선점·결제를 하고 선물을 받을 수 있다. 입장 처리 API는 없다(404).
    - 되돌린 동안에는 새 판을 빨리 다시 올리는 것이 우선이다. 입장한 뒤 취소·선물된 예매는
      `SELECT id FROM reservations WHERE checked_in_at IS NOT NULL AND (status = 'CANCELED' OR gifted_at > checked_in_at)`로,
      입장한 예매에서 나눠 선물로 떨어져 나간 예매는 `SELECT r.id FROM reservations r JOIN reservations c ON c.payment_id = r.payment_id AND c.id <> r.id WHERE c.checked_in_at IS NOT NULL AND r.gifted_at > c.checked_in_at`로 찾는다.
- **배포가 실패했을 때**: CD 실행 화면의 `deploy` 잡 요약(배포 요약, 첫 줄이 `대상: 운영(production)`), `gh run view <실행 id> --log-failed`의 `[deploy]`·`[server]` 줄을 본다.
  - `서버에 접속하지 못했다`: `DEPLOY_HOST`·키·known_hosts 비밀값, 방화벽 22번
  - `상태 확인을 통과하지 못해 직전 배포로 되돌렸다`: 로그의 `[server]` 아래 컨테이너 상태와 백엔드 로그. 서버는 직전 판으로 돌고 있다
  - `공개 주소 확인 실패`: DNS(`dig +short <도메인>`), 방화벽 80·443, `sudo docker compose -f /opt/curtain-call/compose.yaml logs web`(인증서 발급 오류)
- **도메인 바꾸기**: 서버에서 `sudo bash setup-server.sh <새 도메인> '<공개 키>'`, GitHub 변수 `DEPLOY_DOMAIN`을 바꾸고 다시 배포한다.
- **배포 키 바꾸기**: 5번으로 새 키를 만들고, 서버에서 6번을 새 공개 키로 다시 실행한 뒤 `DEPLOY_SSH_KEY`를 바꾼다.
- **하지 말 것**: `docker compose down -v`(DB·Redis 볼륨이 지워진다), `.env`의 `DB_PASSWORD` 바꾸기(이미 만든 DB에 접속하지 못한다), 서버에서 `compose.yaml` 고치기(다음 배포가 덮는다).

## 스테이징 서버

develop에 병합된 기능을 운영에 내보내기 전에 실제 서버에서 보는 두 번째 서버다(Issue #143, 결정 [0554](decisions/0554-staging-server.md), 구성은 [0563](decisions/0563-staging-deploy-impl.md)).
주소는 `https://staging.curtain-call.cloud`이고 크기는 운영과 같다(2GB). 운영 서버와 운영 주소는 그대로다.

```text
develop에 병합 ──▶ CD 잡 verify ──통과──▶ CD 잡 deploy-staging(deploy/deploy.sh, 대상 staging) ──▶ 스테이징 서버
main에 병합    ──▶ CD 잡 verify ──통과──▶ CD 잡 deploy(deploy/deploy.sh, 대상 production)     ──▶ 운영 서버
```

- 배포 방법은 운영과 같다: 서버에 없는 이미지만 만들어 보내고, 상태 확인에 실패하면 직전 배포로 되돌리고, `https://staging.curtain-call.cloud/`의 화면과 API를 확인한다.
  이미지도 운영과 같은 것을 쓴다. 스테이징에서 확인한 이미지가 릴리스 때 그대로 운영에 올라간다.
- 운영과 다른 점은 서버의 `.env`에 적힌 서버 종류(`CURTAINCALL_ENVIRONMENT=staging`) 하나다. 웹 서버가 이것을 보고
  화면 맨 위에 '개발 중인 테스트 서버' 안내(주황 띠, 운영 사이트 링크, [결정 0560](decisions/0560-staging-banner-adopted.md))를 띄우고, 모든 응답에 검색 엔진이 수집하지 않게 하는 헤더(`X-Robots-Tag: noindex, nofollow`)를 붙인다.
- 배포 접속 정보는 develop에서만 쓸 수 있는 GitHub `staging` 환경에 둔다. 배포 키는 운영과 따로 만든다(스테이징 키가 새어도 운영 서버에는 들어가지 못한다, [결정 0562](decisions/0562-staging-deploy-key-adopted.md)).
- 시연 데이터는 운영과 같은 방식(시연 계정 demo1~demo5, 공연장, 공연 주기 생성)으로 들어간다. 운영 데이터는 복사하지 않는다. 배포는 데이터를 지우지 않는다.
- 스테이징 배포가 실패하면 develop의 CD 실행이 실패로 표시되고 GitHub가 알린다. 고칠 때까지 릴리스하지 않는다(루트 `CLAUDE.md` '릴리스와 급한 수정').
- 수동 전체 부하 측정(워크플로 `Load`)은 대상을 스테이징으로 골라 돌릴 수 있다. 측정은 가상 사용자 약 550명을 가입시키고 가장 이른 공연 3개를 매진시키며, 그 데이터는 남는다.
  필요하면 아래 '초기화'로 지운다([결정 0561](decisions/0561-staging-load-data-adopted.md)). 운영에는 부하를 걸지 않는다.

### 사람이 준비할 것 (PR 병합 전에)

PR이 develop에 병합되면 곧바로 첫 스테이징 배포가 돈다. 그 전에 아래를 끝내지 않으면 배포가 실패하고 그동안 릴리스가 막힌다.
순서와 방법은 위 '처음 준비'와 같고, 다른 값만 적는다. 비밀값(개인 키)은 대화·저장소·PR에 붙여 넣지 않는다.

1. **서버 만들기**: 1번과 같다. 이름은 `curtain-call-staging`, 메모리 **2 GB** 플랜, 서울, Ubuntu 24.04.
2. **고정 IP**: 2번과 같다. 새 고정 IP를 만들어 스테이징 서버에 붙인다. 아래에서 `<스테이징 IP>`로 쓴다.
3. **방화벽**: 3번 표와 같게 연다(TCP 22·80·443, 선택으로 UDP 443).
4. **DNS**: `curtain-call.cloud`의 DNS 설정에 A 레코드 이름 `staging`, 값 `<스테이징 IP>`를 더한다. 기존 `@` 레코드(운영)는 그대로 둔다.
   확인: `dig +short staging.curtain-call.cloud`가 `<스테이징 IP>`를 돌려주면 된다.
5. **스테이징 배포 전용 SSH 키**(이 Mac에서. 운영 키와 따로 만든다):

   ```bash
   ssh-keygen -t ed25519 -N '' -C curtain-call-staging-deploy -f ~/.ssh/curtain-call-staging-deploy
   ```

6. **서버 준비 스크립트**: 스테이징 서버의 **Connect using SSH**에서 실행한다. 마지막에 `staging`을 붙이는 것이 운영과 다르다.
   스크립트는 이 PR 브랜치의 것을 쓴다(병합 뒤에는 `develop`).

   ```bash
   curl -fsSLO https://raw.githubusercontent.com/Rasit-NP/curtain-call/chore/143-staging-server/deploy/setup-server.sh
   less setup-server.sh
   sudo bash setup-server.sh staging.curtain-call.cloud '<~/.ssh/curtain-call-staging-deploy.pub 파일 내용 한 줄>' staging
   ```

   - 끝에 `완료(서버 종류: staging).`와 **서버 호스트 키 지문**이 나온다. 지문은 8번에서 대조한다.
   - DB 비밀번호와 로그인 서명 키는 이 서버에서 무작위로 만들어지므로 운영과 다르다. 직접 다룰 일이 없다.
7. **GitHub `staging` 환경**(develop 브랜치에서만 쓸 수 있게):

   ```bash
   gh api -X PUT repos/Rasit-NP/curtain-call/environments/staging -F 'deployment_branch_policy[protected_branches]=false' -F 'deployment_branch_policy[custom_branch_policies]=true'
   ```

   ```bash
   gh api -X POST repos/Rasit-NP/curtain-call/environments/staging/deployment-branch-policies -f name=develop -f type=branch
   ```

   화면으로 할 때: **Settings → Environments → New environment** → 이름 `staging` → **Selected branches and tags** → 규칙 `develop`.
8. **접속 정보 등록**: 이름은 운영과 같고 `--env staging`으로 넣는다. 저장소 전체(환경 밖)에는 넣지 않는다.
   먼저 호스트 키를 받아 6번의 지문과 같은지 본다. 다르면 멈추고 확인한다.

   ```bash
   ssh-keyscan -t ed25519 <스테이징 IP> > /tmp/curtain-call-staging-known-hosts && ssh-keygen -lf /tmp/curtain-call-staging-known-hosts
   ```

   ```bash
   gh secret set DEPLOY_SSH_KNOWN_HOSTS --env staging --repo Rasit-NP/curtain-call < /tmp/curtain-call-staging-known-hosts
   ```

   ```bash
   gh secret set DEPLOY_SSH_KEY --env staging --repo Rasit-NP/curtain-call < ~/.ssh/curtain-call-staging-deploy
   ```

   ```bash
   gh secret set DEPLOY_HOST --env staging --repo Rasit-NP/curtain-call --body '<스테이징 IP>'
   ```

   ```bash
   gh variable set DEPLOY_DOMAIN --env staging --repo Rasit-NP/curtain-call --body 'staging.curtain-call.cloud'
   ```

   확인: `gh secret list --env staging --repo Rasit-NP/curtain-call`(이름 3개), `gh variable list --env staging --repo Rasit-NP/curtain-call`(1개).
   배포 스크립트는 대상이 스테이징인데 도메인이 `staging.`으로 시작하지 않거나, 서버의 `.env`에 `CURTAINCALL_ENVIRONMENT=staging`이 없으면 서버를 바꾸기 전에 멈춘다.
9. **접속 확인**(선택): 9번과 같고 키와 known_hosts만 스테이징 것으로 바꾼다.

   ```bash
   ssh -i ~/.ssh/curtain-call-staging-deploy -o UserKnownHostsFile=/tmp/curtain-call-staging-known-hosts deploy@<스테이징 IP> docker compose version
   ```

10. **첫 배포**: PR이 develop에 병합되면 CD 실행의 `deploy-staging` 잡이 올린다. 잡 요약에 `대상: 스테이징`, `결과: 배포함`이 나오고,
    `https://staging.curtain-call.cloud/`에 주황 안내 띠가 보이면 끝이다. 이미 병합된 뒤 준비를 마쳤으면 develop의 마지막 CD 실행에서 **Re-run all jobs**.

### 운영 (스테이징)

명령은 위 '운영'과 같다. 스테이징 서버의 브라우저 터미널에서 실행한다.

- **배포가 실패했을 때**: develop의 CD 실행에서 `deploy-staging` 잡 요약(첫 줄에 `대상: 스테이징`)과 `gh run view <실행 id> --log-failed`의 `[deploy]`·`[server]` 줄을 본다.
  원인별로 볼 곳은 위 '운영'과 같다. 그 밖에 스테이징만의 실패는 다음과 같다.
  - `도메인이 스테이징 주소가 아니다`: `staging` 환경의 변수 `DEPLOY_DOMAIN`
  - `서버가 스테이징으로 준비되지 않았다`: 서버 준비 스크립트를 마지막 값 `staging`으로 다시 실행한다(비밀값은 그대로 남는다)
- **되돌리기**: 기본은 develop에 되돌리기(revert) PR이다. 급하면 서버에서 `sudo -u deploy /opt/curtain-call/server-deploy.sh rollback`. 다음 develop 배포가 다시 덮는다.
- **릴리스 전 확인**: develop → main 릴리스 PR을 병합하기 전에 develop의 마지막 CD 실행에서 `deploy-staging`이 성공했는지 본다.

  ```bash
  gh run list --workflow CD --branch develop --limit 1
  ```

### 초기화 (스테이징만)

부하 측정이 남긴 가상 사용자와 매진된 공연, 시연하다 쌓인 예매를 지우고 처음 상태(시연 계정, 공연장, 새로 만든 공연)로 되돌린다.
**스테이징 서버에서만** 한다. 운영 서버에서는 하지 않는다(운영 데이터는 초기화하지 않는다, 결정 0211).

```bash
sudo grep -x CURTAINCALL_ENVIRONMENT=staging /opt/curtain-call/.env
```

위 명령이 `CURTAINCALL_ENVIRONMENT=staging`을 출력한 서버에서만 아래를 차례로 실행한다.

```bash
sudo docker compose -f /opt/curtain-call/compose.yaml down
```

```bash
sudo docker volume rm curtain-call-prod_db-data curtain-call-prod_redis-data
```

```bash
sudo docker compose -f /opt/curtain-call/compose.yaml up -d --wait
```

- 백엔드가 다시 뜨면서 빈 DB에 시연 계정과 공연장을 넣고, 공연 생성기가 공연을 만든다(운영 첫 배포와 같다). 대기열(Redis)도 비어 있다.
- Compose 프로젝트 이름이 운영과 같은 `curtain-call-prod`라 볼륨 이름도 같다. 서버가 다르므로 운영 데이터와는 관계없다.
- 인증서(`caddy-data` 볼륨)는 지우지 않는다. 지우면 다시 발급받는다.

## 토스페이먼츠 테스트 키 (사람이 한다)

로드맵 3의 2단계에서 결제를 토스페이먼츠 테스트 모드로 바꾼다(Issue #145, 결정 [0555](decisions/0555-toss-test-mode-scope.md)·[0570](decisions/0570-toss-payment-adopted.md)·[0571](decisions/0571-toss-integration-details.md), 명세 6.7.5).
운영·스테이징 백엔드는 서버의 `.env`에서 토스 테스트 키를 읽고, 키가 없거나 테스트 키가 아니면 뜨지 않는다. 그래서 아래를 **기한 전에** 끝내야 배포가 실패하지 않는다.
테스트 키로는 실제 돈이 나가지 않는다. 키 값은 대화·저장소·PR·GitHub 환경에 붙여 넣지 않는다.

| 할 일 | 기한 |
|---|---|
| 1~3(가입, 키 확인, 공개 사이트 사용 확인) | 2단계 백엔드 Issue를 시작하기 전(지금 해도 된다) |
| 4(스테이징 서버 `.env`) | 2단계 백엔드 PR이 develop에 병합되기 전(병합되면 스테이징 배포가 키를 읽는다) |
| 4(운영 서버 `.env`) | 그 기능을 담은 develop → main 릴리스 PR을 병합하기 전 |

1. **가입**: 토스페이먼츠 개발자센터(`https://developers.tosspayments.com`)에 이메일로 가입한다. 사업자 등록이나 계약 없이 테스트 키를 볼 수 있다.
2. **테스트 키 확인**: 개발자센터의 API 키 화면에서 **API 개별 연동 키**의 두 값을 본다.
   - 클라이언트 키(화면용, `test_ck_`로 시작)와 시크릿 키(서버용, `test_sk_`로 시작). 두 값은 한 쌍이다.
   - 결제위젯 연동 키(`test_gck_`, `test_gsk_`)가 아니다. 운영 키(`live_`)도 아니다(넣으면 백엔드가 뜨지 않는다).
   - 운영과 스테이징은 서로 다른 키 쌍을 쓴다(결정 0555). 개발자센터에서 두 번째 쌍(다른 상점)을 만들 수 없으면 2단계 백엔드 Issue를 시작하기 전에 메인 세션에 알린다.
3. **공개 사이트에서 써도 되는지 확인**: 테스트 키를 누구나 들어오는 공개 사이트(운영·스테이징)에서 계속 써도 되는지 토스페이먼츠에 확인한다. 공식 문서에서는 답을 찾지 못했다(Issue #145).
4. **서버 `.env`에 넣기**: 서버의 **Connect using SSH**(브라우저 터미널)에서 연다. 스테이징 서버에는 스테이징 키 쌍, 운영 서버에는 운영 키 쌍을 넣는다.

   ```bash
   sudo nano /opt/curtain-call/.env
   ```

   맨 아래에 두 줄을 더하고 저장한다(값에 따옴표를 붙이지 않는다).

   ```text
   TOSS_CLIENT_KEY=<클라이언트 키 test_ck_...>
   TOSS_SECRET_KEY=<시크릿 키 test_sk_...>
   ```

   확인: 아래 명령이 이름만 두 줄(`TOSS_CLIENT_KEY`, `TOSS_SECRET_KEY`) 보여 주면 된다.

   ```bash
   sudo grep -o '^TOSS_[A-Z_]*' /opt/curtain-call/.env
   ```

   - 넣기만 해서는 아무것도 바뀌지 않는다. 토스 결제를 담은 백엔드가 배포될 때 읽는다. 그전의 백엔드는 이 두 값을 쓰지 않는다.
   - 운영 Compose(`deploy/compose.prod.yaml`)가 이 두 값을 백엔드에만 넘긴다. 없거나 비면 Compose가 '토스페이먼츠 테스트 키'를 가리키며 멈추고, 서버 배포 스크립트가 직전 판으로 되돌린다(Issue #147, [결정 0586](decisions/0586-toss-keys-deploy.md)).
   - 서버 준비 스크립트(`deploy/setup-server.sh`)를 다시 실행해도 두 줄은 그대로 남는다. 스크립트는 이 줄을 쓰지 않고, 두 값이 없거나 비어 있으면 끝에 그 이름을 알린다(값은 출력하지 않는다).
5. **확인**(배포 뒤): 그 서버에서 좌석을 골라 '결제하기'를 누르면 토스 결제창(테스트 결제 표시)이 뜬다. 결제하고 예매를 만든 뒤에는 예매를 취소해 둔다(결정 [0532](decisions/0532-production-site-check-adopted.md)).

## 배포 기록 (실제 서버)

main 배포 잡의 기록(배포 요약, `[deploy]`·`[server]` 줄, 서버의 `docker compose up --wait` 출력)에서 읽은 값이다. 시각은 한국 시간이다.
'끊긴 시간'은 서버 출력의 컨테이너 `Recreate`부터 새 컨테이너가 `Healthy`(백엔드)·`Started`(웹)가 될 때까지로, 사용자 쪽에서 잰 값이 아니다.
#136에서 2026-12-01까지의 기록을 모아 적었다(#74·#81이 남긴 일, 결정 0241·0244 '적용과 남은 점').

### 첫 배포 (2026-11-29 02:18~02:21)

#74의 PR [#78](https://github.com/Rasit-NP/curtain-call/pull/78) 병합 커밋 `619837b`를 그때의 main CI 배포 잡이 올렸다([실행 46169491390](https://github.com/Rasit-NP/curtain-call/actions/runs/46169491390)).
CD 워크플로는 그다음(#81, PR #82)에 생겼다. 배포 잡은 2분 45초였고, 결과는 `배포함`(백엔드·웹 이미지 새로 만듦)이다.

| 단계 | 시간 |
|---|---|
| 백엔드 이미지 만들기 → 확인 스크립트 → 웹 이미지 만들기(러너) | 40초 → 19초 → 14초 |
| 서버로 보내기(두 이미지, SSH) | 41초 |
| 서버에서 올리기(`up --wait`): 백엔드가 뜬 뒤 healthy까지 15초, 그 뒤 웹 | 30초 |
| 공개 주소 확인: Caddy가 인증서를 받는 동안 두 번 TLS 오류(`tlsv1 alert internal error`), 세 번째에 `https://curtain-call.cloud/`과 `/api/performances`가 응답 | 13초 |

- 인증서: Caddy가 도메인 인증서를 스스로 받았고, 컨테이너가 뜬 뒤 13초 만에 HTTPS가 열렸다. 사람이 손댄 일은 없었다.
- 끊긴 시간: 첫 배포라 그 전에 돌던 서비스가 없었다.

### 그 뒤 배포 (2026-11-29 ~ 12-01, main 배포 잡 31번, 첫 배포 포함)

| 바뀐 것 | 횟수 | 배포 잡의 배포 단계(시작 → 공개 주소 확인) | 서버로 보내기 | 서버에서 올리기 | 끊긴 시간 |
|---|---|---|---|---|---|
| 백엔드·웹 이미지 둘 다 | 7 | 1분 54초 ~ 2분 40초 | 26 ~ 41초 | 16 ~ 30초 | `/api`와 화면 모두 14 ~ 17초(첫 배포 빼고) |
| 백엔드 이미지만 | 1 | 1분 52초 | 30초 | 17초 | `/api` 15초(화면은 그대로) |
| 웹 이미지만 | 7 | 29 ~ 36초 | 10 ~ 14초 | 3초 | 화면 2초 안쪽(1.6 ~ 2.2초) |
| 없음(문서·테스트만, 이미지가 이미 서버에 있음) | 12 | 10 ~ 16초 | 없음 | 2초 | 없음 |
| 건너뜀(서버에 더 새 커밋) | 1 | - | - | - | 없음 |
| 실패 | 2 | - | - | - | 없음 |

- **백엔드가 바뀐 배포는 웹도 함께 바뀐 경우가 많았다.** 백엔드를 바꾼 병합 8번 가운데 7번이 프론트엔드(오류 코드 문구 등)도 바꿔 웹 이미지가 함께 바뀌었다. 웹은 `depends_on`으로 새 백엔드가 healthy가 된 뒤에 뜨므로,
  그동안 화면도 열리지 않았다. 결정 0241의 '웹이 바뀌면 1~2초'는 웹만 바뀐 경우에 맞다. 이 끊김은 결정 0241이 허용한 범위였다. 무중단 배포는 로드맵 3에서 하지 않기로 해(결정 0760) 이 끊김은 지금도 그대로다.
- **백엔드만 바뀐 배포**: #137 병합(`384af23`, 2026-12-01 20:12~20:14)이 처음이었다([실행 46633208498](https://github.com/Rasit-NP/curtain-call/actions/runs/46633208498)). 웹은 다시 띄우지 않았고(결정 0241대로),
  백엔드를 바꾸는 동안 `/api`만 15초 끊겼다. 결정 0241이 로컬에서 잰 2.5초보다 길다. 2GB 서버에서 JVM이 뜨고 상태 확인을 통과하는 데 13초 남짓 걸린다.
- **건너뜀**: #96 병합(`7a61817`) CD의 `verify`가 늦게 끝나는 사이 #97 병합(`041fde1`)이 먼저 배포돼, 순서 꼬임 확인(결정 0244)대로 배포하지 않았다([실행 46236905203](https://github.com/Rasit-NP/curtain-call/actions/runs/46236905203)).
- **실패 1**: #104 병합(`521061c`) CD의 `deploy`가 러너에서 백엔드 이미지를 만들다 Gradle 플러그인을 Maven 저장소에서 내려받지 못해 멈췄다([실행 46275530586](https://github.com/Rasit-NP/curtain-call/actions/runs/46275530586)).
  서버에 닿기 전이라 서비스는 직전 판 그대로였고, 15분 뒤 #105 병합(`19e6525`)의 배포가 이 변경까지 올렸다.
- **실패 2**: #126 병합(`2a65b3c`) CD가 `verify`의 프론트엔드 테스트 간헐 실패(#132에서 고침)로 멈춰 배포 잡이 돌지 않았다([실행 46588774958](https://github.com/Rasit-NP/curtain-call/actions/runs/46588774958)).
  17분 뒤 #127 병합(`0cde540`)의 배포가 이 변경까지 올렸다.
- 자동 되돌리기(서버의 상태 확인 실패)와 사람의 `rollback`은 한 번도 쓰지 않았다.
