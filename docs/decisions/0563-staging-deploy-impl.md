# 0563. 스테이징 배포 구성: CD에 운영과 단계가 같은 deploy-staging 잡, 배포 스크립트는 DEPLOY_TARGET으로 대상을 받아 도메인·서버 종류·화면 종류를 확인

- 상태: 에이전트 결정
- 날짜: 2026-12-02
- 결정한 사람: 사람이 정한 것(0554, Issue #143 '이미 정한 정책'): develop 검증 뒤 자동 배포, 실패하면 되돌리기, main·develop을 섞지 않기, develop 전용 `staging` 환경에 접속 정보만.
  에이전트가 정한 것(Issue #143 '에이전트가 정하는 것'): 워크플로 구성과 같은 시간에 하나씩 묶는 방식, 배포 스크립트와 서버 준비 스크립트가 운영과 스테이징을 구분하는 방식, 하네스 검사
- 관련: Issue [#143](https://github.com/Rasit-NP/curtain-call/issues/143), 결정 [0240](0240-deploy-pipeline-adopted.md), [0243](0243-deploy-server-access.md), [0244](0244-deploy-pipeline-impl.md),
  [0261](0261-deploy-job-in-cd.md), [0553](0553-develop-push-verify.md), [0554](0554-staging-server.md), [0562](0562-staging-deploy-key-adopted.md)

## 결정

- **워크플로**: CD(`cd.yml`)에 잡 `deploy-staging`을 더한다. `needs: verify`, 조건은 정확히 `github.event_name == 'push' && github.ref == 'refs/heads/develop'`,
  환경 `staging`, concurrency 그룹 `deploy-staging`(진행 중인 배포는 취소하지 않음). 운영 `deploy` 잡은 그룹 이름만 `deploy-production` 그대로이고 `DEPLOY_TARGET: production`을 더한다.
  두 잡의 단계(체크아웃, SSH 키 파일, `deploy.sh`, 키 지우기, 배포 요약)는 `DEPLOY_TARGET` 한 줄 말고 주석까지 같다.
- **접속 정보**: 두 환경에 같은 이름(`DEPLOY_SSH_KEY`, `DEPLOY_HOST`, `DEPLOY_SSH_KNOWN_HOSTS`, 변수 `DEPLOY_DOMAIN`)으로 각 서버의 값을 둔다. 저장소 전체(환경 밖)에는 두지 않는다.
- **배포 스크립트**(`deploy/deploy.sh`): 필수 값 `DEPLOY_TARGET`(production|staging)을 받는다.
  - 서버에 접속하기 전: 스테이징 도메인은 `staging.`으로 시작해야 하고 운영 도메인은 그렇게 시작하면 안 된다.
  - 서버를 바꾸기 전: 서버 `.env`에 `CURTAINCALL_ENVIRONMENT=staging` 줄이 있는지만 읽어(비밀값은 읽지 않음) 서버 종류가 대상과 같은지 본다.
  - 공개 주소 확인: 화면 응답 헤더와 본문으로, 스테이징은 `X-Robots-Tag: noindex`와 `curtaincall-environment=staging`이 둘 다 있어야 하고 운영은 둘 다 없어야 한다. 다르면 다시 시도하지 않고 실패한다.
  - 배포 요약의 첫 줄에 `대상: 운영(production)` 또는 `대상: 스테이징(staging)`을 적는다(실패해도).
- **서버 준비 스크립트**(`deploy/setup-server.sh`): 세 번째 값(production|staging, 없으면 production)을 받아 `.env`에 `CURTAINCALL_ENVIRONMENT`로 적는다. 다시 실행하면 비밀값은 두고 도메인과 서버 종류만 바꾼다.
- **Compose**: 운영 Compose 하나를 두 서버가 함께 쓴다. 웹만 `CURTAINCALL_ENVIRONMENT`(없으면 production)를 받는다.
- **하네스**: 두 배포 잡의 조건·환경·그룹·대상, 단계 비교, 비밀값·`vars`는 두 배포 잡에서만, 다른 워크플로에 `environment` 없음, 배포 스크립트의 스테이징 대상(같은 과정·대상 요약·화면 종류)과 대상 확인(대상 값, 도메인, 서버 종류), Compose의 서버 종류.

## 근거

- **같은 워크플로의 잡 둘**: 0553에서 develop push가 이미 CD의 `verify`를 돌므로 그 결과를 `needs`로 받으면 된다. 다른 워크플로의 결과를 기다리는 `workflow_run`은 쓰지 않는다(0193).
  잡 이름이 Actions 화면과 알림에 그대로 보여 운영인지 스테이징인지 바로 안다.
- **식으로 환경을 고르지 않음**: 잡 하나에서 `environment: ${{ ... && 'production' || 'staging' }}`로 고를 수도 있지만, 조건과 환경이 글자 그대로 적혀 있어야 하네스가 'develop에서만 staging, main에서만 production'을 확실히 본다.
- **단계 비교**: 스테이징 배포가 성공하면 릴리스 뒤 운영 배포도 같은 단계로 성공한다는 것이 스테이징의 쓸모다. 한쪽만 고치면 그 가정이 깨진다.
- **그룹을 대상마다**: 두 서버는 따로라 서로 기다릴 이유가 없다. 같은 대상 안에서는 지금처럼 하나씩 돌고 진행 중인 배포를 끊지 않는다(0240).
- **같은 이름, 세 겹의 확인**: 환경마다 이름을 다르게(`STAGING_DEPLOY_HOST` 등) 하면 두 잡의 단계가 달라진다. 대신 값이 엇갈려 들어가는 실수(운영 서버 IP를 staging 환경에 넣음 등)를
  도메인 모양, 서버 `.env`의 종류, 공개 화면의 종류로 세 번 잡는다. 서버 종류 확인은 이미지를 보내기 전에 해 운영 서버를 건드리지 않는다.
- **운영 화면에 표시가 없는지도 확인**: 운영이 검색에서 빠지면 바로 알기 어렵다. 지금 운영 서버의 `.env`에는 서버 종류가 없어 기본값 production이 되므로 다음 릴리스에서 그대로 통과한다.
- **서버 준비 스크립트의 세 번째 값**: 도메인으로 짐작하지 않고 사람이 명시한다. 잊으면 배포 스크립트의 서버 종류 확인이 스테이징 배포를 멈추고 다시 실행하라고 알려 준다.

## 고려했지만 고르지 않은 것

- 스테이징 전용 워크플로: `verify`를 또 돌리거나 `workflow_run`으로 기다려야 한다(0193).
- 스테이징 전용 Compose 파일: 운영과 스테이징의 차이는 웹의 값 하나라 파일을 나누면 둘이 어긋날 곳만 생긴다.
- 스테이징 이미지를 따로 만들기(빌드할 때 표시를 넣기): 스테이징에서 확인한 이미지와 운영에 나가는 이미지가 달라진다. 이미지 태그가 폴더 트리 해시라(0244) 같은 태그에 내용이 둘이 된다.

## 적용과 남은 점

- 새 검사가 결함을 잡는지 워크플로·스크립트를 망가뜨린 변형 9가지(스테이징 조건 넓히기, 스테이징 잡이 production 환경, 스테이징 잡이 운영 대상, 서버 종류 확인 빼기,
  스테이징 도메인 확인 빼기, 화면 종류 확인 빼기, 부하 대상 아무 값이나 받기, 정확성 검사에 대상 넘기기, Compose 서버 종류 고정)로 확인했다. 모두 하나 이상의 테스트가 잡았다(진행 기록 #143).
- 첫 스테이징 배포는 사람이 서버·DNS·키·`staging` 환경을 준비하고 이 PR이 develop에 병합된 뒤 돈다. 메인 세션이 확인한다.
- 운영 서버에는 다음 릴리스 때 `DEPLOY_TARGET`과 서버 종류 확인이 처음 적용된다. 운영 서버의 `.env`는 고치지 않아도 된다(기본 production).
- 0553 '적용과 남은 점'의 '스테이징 배포용 비밀값은 develop에서만 쓰도록 하네스 검사를 고친다'는 이 결정으로 끝났다.
