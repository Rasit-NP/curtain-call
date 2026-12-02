# 0586. 토스 테스트 키 배포 설정: 운영 Compose는 두 키를 백엔드에만 필수로 넘기고, 서버 준비 스크립트는 키 줄을 쓰지 않되 다시 실행해도 남기며 없으면 이름만 알리고, 이미지 확인은 가짜 test_ 키로 띄운다

- 상태: 에이전트 결정
- 날짜: 2026-12-02
- 결정한 사람: 에이전트(Issue #147 완료 조건 'deploy/': Compose가 두 키를 백엔드에만, 서버 준비 스크립트를 다시 실행해도 두 값이 남음, .env.example에는 이름만, 하네스 시험을 먼저)
- 관련: Issue [#147](https://github.com/Rasit-NP/curtain-call/issues/147), 결정 [0215](0215-deploy-check-methods.md), [0243](0243-deploy-server-access.md), [0244](0244-deploy-pipeline-impl.md), [0555](0555-toss-test-mode-scope.md), [0571](0571-toss-integration-details.md)의 7번, `docs/deploy.md` '토스페이먼츠 테스트 키'

## 결정

- `deploy/compose.prod.yaml`: 백엔드의 `environment`에 `TOSS_CLIENT_KEY: ${TOSS_CLIENT_KEY:?…}`, `TOSS_SECRET_KEY: ${TOSS_SECRET_KEY:?…}`. 없거나 비면 Compose가 멈추고 '토스페이먼츠 테스트 키' 절을 가리킨다.
  DB·웹은 받지 않는다(화면용 키는 결제 준비 응답으로 화면에 간다).
- `deploy/setup-server.sh`: `.env`를 만들고 고치는 부분을 표식 사이의 함수(`set_env_value`, `prepare_env_file`, `remind_toss_keys`)로 둔다(스크립트는 여전히 한 파일).
  새 `.env`에는 토스 키 줄을 쓰지 않는다(스크립트가 만들 수 없고, 빈 줄을 두면 사람이 맨 아래에 더할 때 같은 이름이 둘이 된다). 다시 실행하면 도메인·서버 종류 줄만 제자리에서 바꾸고
  다른 줄(비밀값, 사람이 더한 토스 키)은 한 바이트도 바꾸지 않는다. GNU 전용 `sed -i` 대신 같은 폴더의 임시 파일에 쓴 뒤 바꿔 넣는다. 맨 끝에 토스 키가 없거나 비어 있으면 그 이름만 알린다(값은 출력하지 않는다).
- `.env.example`: 1부에 두 이름과 규칙(prod만, `test_ck_`·`test_sk_`만, 그 밖의 프로필은 가짜 토스), 2부에 사람이 넣는다는 안내.
- `backend/scripts/check-image.sh`: 이미지를 prod로 띄울 때 이 실행만의 가짜 키(`test_ck_checkimage…`, `test_sk_checkimage…`)를 넘긴다. 이 확인은 결제 API를 부르지 않는다. CD의 배포 잡이 이 스크립트로 이미지를 확인하므로 넘기지 않으면 배포가 멈춘다.
- 하네스(`scripts/harness.test.sh`): Compose가 두 키를 백엔드에만 필수로 넘기는지, 서버 준비 함수의 새 `.env`·다시 실행·빠진 키 알림을 root·apt 없이 함수만 꺼내 시험한다(테스트 4개를 먼저 써서 실패를 본 뒤 고쳤다).

## 근거

- 키가 없을 때 Compose에서 멈추면 새 백엔드는 뜨지 않고, 서버 배포 스크립트가 직전 Compose(키를 모름)로 되돌려 직전 판이 계속 돈다. 백엔드가 뜬 뒤 상태 확인에서 실패하는 것보다 원인이 바로 보인다.
- 사람이 서버 `.env`에 키를 넣었고(Issue #147 '선행'), 서버 준비 스크립트를 다시 실행하는 일(도메인 바꾸기 등)로 그 줄이 사라지면 다음 배포가 멈춘다.

## 고려했지만 고르지 않은 것

- 서버 준비 스크립트를 함수 파일과 본 파일로 나누기: 사람이 서버에서 `curl`로 한 파일만 받는 절차(docs/deploy.md)가 바뀐다.
- 서버 준비 스크립트가 키를 물어 받기: 키 값이 터미널 기록에 남을 수 있고, 사람이 `.env`에 직접 넣는 지금 절차로 충분하다.

## 적용과 남은 점

- 실제 서버에서는 이 브랜치가 develop(스테이징), 그 뒤 릴리스(운영)로 배포될 때 Compose가 두 키를 읽는다. 사람이 두 서버 `.env`에 키를 넣어 두었다(2026-12-02).
- `backend/scripts/check-image.sh`는 `verify.sh`에 없다. 이 Issue에서 한 번 돌려 확인했다(진행 기록 #147).
