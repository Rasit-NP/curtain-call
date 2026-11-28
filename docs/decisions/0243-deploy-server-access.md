# 0243. 서버 접속 보안: SSH는 키 로그인만(22번은 모든 IP), 배포 전용 사용자 deploy와 restrict 키, 비밀값은 main 전용 production 환경, 호스트 키 고정, DB 비밀번호·JWT 키는 서버 안에서 만든다

- 상태: 에이전트 결정
- 날짜: 2026-11-28
- 결정한 사람: 에이전트. 계정·보안이라 이 Issue 세션에서 다섯 항목을 묶어 추천·근거와 함께 물었고, 사람이 "추천대로 진행합니다"라고 맡겼다.
- 관련: Issue [#74](https://github.com/Rasit-NP/curtain-call/issues/74), 결정 [0191](0191-ci-workflow-security.md), [0240](0240-deploy-pipeline-adopted.md), [0242](0242-image-transfer-over-ssh.md), [0244](0244-deploy-pipeline-impl.md)(구현)

## 결정

1. **SSH 22번**: 모든 IP에 열되 키로만 로그인한다. 서버 준비 스크립트가 비밀번호·키보드 대화형 로그인과 root 로그인을 끈다.
2. **배포 전용 사용자와 키**: 사용자 `deploy`(비밀번호 잠금)와 배포 전용 ed25519 키. `deploy`는 docker 그룹이라 사실상 서버 관리자 권한이다.
   `authorized_keys`에는 배포 키 하나만 두고 `restrict`(포트·에이전트·X11 포워딩, 터미널 할당, `~/.ssh/rc` 금지)를 붙인다. 명령 실행은 된다.
3. **비밀값 보관**: 배포 키, 서버 주소, 서버 호스트 키는 GitHub `production` 환경(Environment)의 비밀값으로 두고, 이 환경은 main 브랜치에서만 쓰게 한다.
   비밀값은 CI 워크플로의 `deploy` 잡만 쓴다(검증 잡과 다른 워크플로는 쓰지 않는다, 하네스가 검사).
4. **호스트 키 고정**: 서버 호스트 키를 비밀값(`DEPLOY_SSH_KNOWN_HOSTS`)으로 미리 등록하고 `StrictHostKeyChecking=yes`로 접속한다. 처음 보는 키는 받아들이지 않는다.
   사람은 등록 전에 `ssh-keyscan` 결과의 지문을 서버 준비 스크립트가 출력한 지문과 대조한다.
5. **DB 비밀번호·JWT 서명 키**: 서버 준비 스크립트가 서버 안에서 무작위로 만들어 서버의 `.env`(deploy 소유, 600)에만 둔다. 출력하지 않고, 사람도 값을 다루지 않는다.

## 근거

물을 때 보인 근거다.

- Actions 러너는 매번 다른 IP로 돌고 IP 대역이 수천 개라 방화벽으로 22번을 좁힐 수 없다. 키 로그인만 받으면 비밀번호 대입을 막는다(Lightsail 기본도 비밀번호 로그인 꺼짐).
- 배포에는 docker가 필요해 `deploy`의 권한을 더 줄일 수 없다. 대신 사람의 관리 계정(`ubuntu`)과 키를 나누고, 배포 키로는 터미널·터널을 열지 못하게 한다.
- 저장소가 공개라 누구나 PR을 열 수 있다. `production` 환경을 main 전용으로 두면 PR이나 다른 브랜치에서 워크플로를 고쳐도 배포 키를 읽지 못한다.
  같은 저장소의 브랜치 PR은 저장소 비밀값을 받으므로, 저장소 비밀값이 아니라 환경 비밀값에 둔다.
- 호스트 키를 고정하지 않으면(`accept-new`) 첫 접속이나 키가 바뀐 서버에 배포 키로 붙고 이미지를 보낸다.
- 비밀값을 서버 밖으로 꺼내지 않으면 대화·터미널 기록·GitHub에 남을 일이 없다.

## 고려했지만 고르지 않은 것

- 22번을 사람의 IP로만 열고 서버 안의 실행기(self-hosted runner)로 배포: 공개 저장소에서는 외부 PR의 코드가 서버에서 돌 수 있어 GitHub가 권하지 않는다.
- `authorized_keys`의 `command=`로 배포 키가 부를 수 있는 명령을 고정: 이미지와 Compose를 올리는 키라 고정해도 서버 관리자 권한과 같다. 구성만 복잡해진다.
- 저장소 비밀값(환경 없이): 같은 저장소 브랜치의 PR 워크플로가 읽을 수 있다.

## 적용과 남은 점

- 구현: `deploy/setup-server.sh`(1, 2, 5와 지문 출력), `.github/workflows/ci.yml`의 `deploy` 잡(3), `deploy/deploy.sh`의 ssh 옵션(4), 하네스(3의 비밀값 위치, 4의 ssh 옵션).
- 로컬에서 서버 준비 스크립트를 돌린 Ubuntu 24.04 컨테이너에 실제 SSH로 확인했다: 명령 실행과 docker 사용은 되고, 터미널 할당("PTY allocation request failed")과
  포트 포워딩("administratively prohibited")은 거절, 비밀번호 로그인은 `Permission denied (publickey)`, 다른 호스트 키를 등록하면 접속하지 않는다.
- 환경 만들기와 비밀값 등록은 사람이 한다(`docs/deploy.md` 7·8번). 저장소 설정의 '환경 보호 규칙'(승인자 지정 등)은 두지 않았다. main 병합이 곧 배포 승인이다.
