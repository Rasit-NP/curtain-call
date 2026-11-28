# 0261. 배포 구현(개정): 배포 잡은 CD 워크플로(cd.yml)에서 같은 워크플로의 verify를 기다리는 두 번째 잡이다. 나머지는 0244 그대로

- 상태: 에이전트 결정
- 날짜: 2026-11-29
- 결정한 사람: 에이전트(Issue #81: 결정 0244의 '배포 잡은 CI 워크플로의 두 번째 잡'을 새 결정으로 대체). 워크플로를 나누는 것은 사람이 정했다(결정 0260)
- 관련: Issue [#81](https://github.com/Rasit-NP/curtain-call/issues/81), 대체하는 결정 [0244](0244-deploy-pipeline-impl.md),
  결정 [0193](0193-ci-workflow-impl.md), [0240](0240-deploy-pipeline-adopted.md)~[0243](0243-deploy-server-access.md), [0260](0260-split-ci-cd-adopted.md), [0262](0262-ci-cd-verify-job-sync.md)

## 결정

0244를 대체한다. 바뀐 것은 배포 잡이 있는 워크플로와 그에 딸린 문장이다.
0244의 나머지(파일 표의 다른 행, 비밀값 이름, 시간 제한, 러너·서버·서버 준비, 확인 방법, 근거)는 그대로다.

- 배포 잡 `deploy`는 CD 워크플로(`.github/workflows/cd.yml`, 이름 `CD`)의 두 번째 잡이다. 같은 워크플로의 `verify`를 `needs`로 기다린다.
  CI 워크플로(`ci.yml`)에는 배포 잡이 없다. 0244 파일 표의 첫 행은 '`.github/workflows/cd.yml` 잡 `deploy`'로 읽는다.
- 잡의 내용은 0244 그대로 옮긴다: `if: push && refs/heads/main`, `environment: production`, 체크아웃(`fetch-depth: 0`), SSH 키 파일, `./deploy/deploy.sh`, 키 지우기, 배포 요약,
  `concurrency` 그룹 `deploy-production`(`cancel-in-progress: false`), 시간 제한(단계 25분, 잡 30분). 바꾼 것은 주석 두 줄(결정 번호, `if`를 남기는 이유)뿐이다.
- `if` 조건은 트리거가 main push뿐이어도 남긴다.
- 배포 요약, 실패 로그, '취소된 배포'를 다시 올리는 곳은 CD 실행이다(`docs/deploy.md`).

## 근거

- 같은 워크플로의 `needs`: 다른 워크플로의 결과를 기다리는 방법(`workflow_run`)은 0193·0260이 막는다. 검증 잡까지 CD에 함께 두면 '검증을 통과한 그 커밋만 배포'(0240)를 GitHub가 그대로 보장한다.
- 0244가 '배포 잡을 별도 워크플로로'를 고르지 않은 이유는 `workflow_run`과 재사용 워크플로였다. 이번 분리는 두 방법 모두 쓰지 않는다. 검증 잡을 두 워크플로에 함께 두는 법은 결정 0262.
- `if`를 남김: 비밀값을 쓰는 잡이다. 나중에 트리거를 넓히는 실수(예: CD에 `pull_request`를 더함)가 있어도 PR에서 배포 잡이 돌지 않게 한 번 더 막는다. 하네스도 이 조건을 본다.

## 고려했지만 고르지 않은 것

- `if` 조건 지우기: 트리거가 main push뿐이라 지금은 같은 뜻이지만, 위 근거대로 남긴다.

## 적용과 남은 점

- 하네스: 배포 잡 테스트는 `cd.yml`을 보고, 다른 워크플로가 `deploy/deploy.sh`를 부르지 않는지도 본다. 비밀값 테스트는 'CD의 `deploy` 잡에서만'을 본다.
- 0244의 상태를 `대체됨(→0261)`으로 바꿨다. 0244의 제목이 바뀐 내용('CI 워크플로의 deploy 잡')을 담고 있어서다.
- 병합 뒤 첫 main push에서 CD의 `verify` → `deploy`가 성공하는지 확인해 진행 기록(#81)에 적는다.
