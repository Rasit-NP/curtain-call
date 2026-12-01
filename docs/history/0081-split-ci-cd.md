# #81 CI와 CD 분리: PR 검증(ci.yml)과 main 배포(cd.yml)를 다른 워크플로로

- 기간: 2026-11-29
- Issue: [#81](https://github.com/Rasit-NP/curtain-call/issues/81), PR: [#82](https://github.com/Rasit-NP/curtain-call/pull/82)
- 관련 결정: [0260](../decisions/0260-split-ci-cd-adopted.md)(사람), [0261](../decisions/0261-deploy-job-in-cd.md)·[0262](../decisions/0262-ci-cd-verify-job-sync.md)(에이전트).
  [0261](../decisions/0261-deploy-job-in-cd.md)이 [0244](../decisions/0244-deploy-pipeline-impl.md)를 대체한다. 기존 [0190](../decisions/0190-ci-scope-docs-only.md), [0191](../decisions/0191-ci-workflow-security.md), [0193](../decisions/0193-ci-workflow-impl.md)을 따른다

## 배경

- #67(CI)과 #74(배포)를 거쳐 `.github/workflows/ci.yml`(이름 `CI`) 하나에 검증 잡 `verify`와 배포 잡 `deploy`가 있었다(결정 0193, 0244).
- 배포 잡은 main push에서만 돌아, PR의 checks에는 늘 건너뛴(skipped) `CI / deploy`가 함께 보였다. 사람이 PR을 볼 때 불편했고, 워크플로 이름(`CI`)도 하는 일(검증과 배포)과 맞지 않았다.
- 사람이 2026-11-29 메인 세션에서 CI와 CD를 다른 워크플로로 나누기로 정했다(Issue '이미 정한 정책').

## 진행

1. Issue, 루트 `CLAUDE.md`, 결정 목차와 관련 결정(0190, 0191, 0193, 0202, 0240~0244, 0250, 0251), 두 워크플로, `verify.sh`, 하네스, `ci-scope.sh`, `deploy/deploy.sh`, `docs/deploy.md`,
   공유 노트(#74, #79 인계)를 읽었다. `origin/main`(`ba01502`, #80 병합 뒤)에서 `chore/81-split-ci-cd`를 만들었다.
2. 지금 상태를 확인했다. main의 마지막 실행(`ba01502`)은 `CI / verify`와 `CI / deploy` 모두 성공이었다.
   main의 저장소 규칙(ruleset `Branch Protect`)은 삭제·강제 푸시 금지만 있고 필수 검사는 걸려 있지 않았다. 잡 이름 `verify`는 Issue대로 바꾸지 않는다.
3. 두 워크플로의 `verify` 잡을 어긋나지 않게 두는 법을 먼저 정했다(결정 [0262](../decisions/0262-ci-cd-verify-job-sync.md)).
   저장소 안 공통 단계(`uses: ./...`)는 공식 액션만 쓰는 규칙(0191)의 하네스 검사를 바꿔야 해 Issue가 묻게 했고, 재사용 워크플로는 검사 이름이 `verify / verify`로 바뀐다.
   두 파일에 잡을 주석까지 똑같이 두고 하네스가 비교하는 방법은 둘 다 피하므로 묻지 않고 에이전트가 정했다.
   이벤트에 따라 다른 것은 '검증 범위' 단계 하나인데, 원래 단계가 이미 `github.event_name`으로 갈라 잡 전체를 그대로 쓸 수 있었다.
4. 하네스 테스트를 먼저 고쳤다. 새 테스트 4개(CI 트리거·잡, CD 트리거·잡, 두 `verify` 잡 비교, 이벤트별 검증 범위)를 더하고,
   기존 4개(`verify.sh`만 부름, 요약 줄, 배포 잡, 비밀값)가 `cd.yml`을 보거나 두 파일을 함께 보게 고쳤다.
   나누기 전 저장소에서 8개가 실패하는 것을 확인했다(`ci.yml`의 push 트리거와 비밀값, `cd.yml` 없음).
   - '검증 범위' 테스트는 단계의 `run: |` 블록을 워크플로에서 꺼내, 문서만 바뀐 커밋의 임시 저장소에서 `EVENT_NAME`과 `GITHUB_OUTPUT`을 주고 실제로 돌린다.
     나누기 전에도 CI 쪽(PR → `harness`)은 통과해 꺼내는 방법이 맞는 것을 먼저 확인했다.
5. `ci.yml`을 PR 전용으로 줄이고, `cd.yml`을 새로 만들었다. `verify` 잡은 한 번 쓴 글을 두 파일에 그대로 넣었고, `deploy` 잡은 옛 `ci.yml`에서 주석 두 줄만 바꿔 옮겼다.
   CI의 동시 실행 그룹은 전과 같은 `ci-pr-<번호>`, CD에는 워크플로 단위 그룹을 두지 않았다. 하네스 45개가 모두 통과했다.
6. 새 검사가 결함을 잡는지 워크플로를 되돌리거나 망가뜨린 변형 22가지를 저장소 복제본에서 하나씩 돌렸다. 모두 하나 이상의 테스트가 실패했다.

   | 변형 | 잡은 테스트 |
   |---|---|
   | `ci.yml`에 main push 트리거를 되돌림 / 한 줄 형식 `on: [pull_request, push]` | CI 트리거 |
   | `ci.yml`의 PR 트리거에 `paths-ignore: docs/**` / `branches: [main]` | CI 트리거 |
   | `ci.yml`에 `deploy` 잡을 되돌림 | CI 잡, 배포 잡(CD 밖에서 배포), 비밀값 |
   | `cd.yml`에 `pull_request` 트리거를 더함 / 브랜치 `[main, dev]` / `paths-ignore` / 이름을 `CI`로 | CD 트리거 |
   | `cd.yml`을 `workflow_run`(CI 완료) 트리거로 | CD 트리거, 보안(위험한 트리거) |
   | `deploy`의 `needs: verify`를 지움 / `if` 조건을 지움 | 배포 잡 |
   | `mutation.yml`이 `./deploy/deploy.sh`를 부름 | 배포 잡 |
   | CD의 `verify` 시간 제한만 30분 / CD의 `verify` 주석 한 글자만 바꿈 | `verify` 잡 비교 |
   | CD의 맨 위 `defaults`(bash)를 지움 | `verify` 잡 비교 |
   | CD에서 `verify` 잡을 빼고 `deploy`만 / CD의 잡 이름을 `build`로 | CD 잡, `verify` 잡 비교, 검증 범위 |
   | 두 파일의 범위 단계가 늘 `ci-scope.sh`를 부름(문서만 바뀐 main 병합이 하네스만) | 검증 범위 |
   | 두 파일의 범위 단계가 늘 `all`(문서만 바꾼 PR도 전체) | 검증 범위 |
   | 두 `verify` 잡의 `verify.sh` 단계에 `secrets.DEPLOY_HOST`를 넘김 | 비밀값 |
   | 두 `verify` 잡에 저장소 안 공통 단계 `uses: ./.github/actions/verify` | 공식 액션 |

7. 옛 구조를 가리키는 곳을 고쳤다: 루트 `CLAUDE.md`('구성'의 `verify.sh` 줄, '명령'의 'CI' 절을 'CI·CD'로, '배포' 절), `docs/deploy.md`(그림, 파일 표, 첫 배포·취소된 배포·실패했을 때 보는 곳),
   `deploy/deploy.sh`와 `scripts/ci-scope.sh`의 머리 주석, `docs/test-matrix.md`(하네스 행 4개 추가, 배포 잡 행 2개).
   결정 0244는 고치지 않고 상태만 `대체됨(→0261)`으로 바꿨다. 0193은 트리거·동시 실행 일부만 바뀌고 나머지가 두 `verify` 잡에 그대로라 상태를 두었다(0262에 적음).
8. 로컬 `./scripts/verify.sh harness`(45개)와 `./scripts/verify.sh` 전체(하네스, 백엔드, 프론트엔드, E2E)가 통과했다.
9. CI 러너와 같은 Ubuntu 24.04 컨테이너(bash 5.2.21, 기본 awk가 mawk)에서 하네스를 돌렸다. 새·고친 CI·CD 테스트 8개를 포함해 43개가 통과했다.
   실패한 2개(`.gitignore`, 셸 변수 검사)는 이 워크트리의 `.git`이 마운트 밖(메인 체크아웃의 `.git/worktrees/…`)을 가리켜 컨테이너의 git이 저장소를 읽지 못한 것이다. 이 PR과 관계없고, CI의 실제 체크아웃에서 돈다.
10. PR [#82](https://github.com/Rasit-NP/curtain-call/pull/82)을 열었다. PR의 checks에는 CI의 `verify` 하나만 보였고(건너뛴 `deploy` 없음),
    [실행 46176928206](https://github.com/Rasit-NP/curtain-call/actions/runs/46176928206)이 검증 범위 `all`로 2분 40초 만에 통과했다.
11. 리뷰는 `/code-review medium`으로 했다(CI·배포 설정이지만 비밀값을 쓰는 잡을 옮김). 병합을 막는 지적은 없었고 하네스 검사 범위에 대한 nit 2개가 나왔다.
    CD에만 워크플로 맨 위 `env:`를 더하면 `verify` 잡 비교가 잡지 못하는 것, 같은 뜻의 `branches: ['main']`(따옴표)를 실패로 보는 것. 고치지 않고 남겼다.

## 판단과 근거

- 사람이 정한 것(Issue '이미 정한 정책', 결정 0260): CI·CD를 다른 워크플로로, PR checks에는 `verify`만, `workflow_run`은 쓰지 않음.
- 에이전트가 정한 것(결정 0261, 0262): 배포 잡은 CD의 두 번째 잡(0244 대체), 두 `verify` 잡은 주석까지 똑같이 두고 하네스가 비교, 검증 범위는 원래 단계대로 이벤트로 가름,
  CI만 PR마다 동시 실행 그룹. 공통 단계(`uses: ./...`)를 쓰지 않아 사람에게 물을 정책 결정은 생기지 않았다.

## 남은 일

- 병합 뒤 main push에서 CD의 `verify` → `deploy`가 성공하는지 확인해 이 기록에 적는다.
- main 저장소 규칙에 필수 상태 검사(`verify`)를 걸지는 사람이 정한다(지금은 걸려 있지 않음).

## 결과

사람이 PR [#82](https://github.com/Rasit-NP/curtain-call/pull/82)를 PR CI `verify`가 통과한 뒤 2026-11-29 03:47(한국 시간)에 main에 병합했다(병합 커밋 `e47150f`). 새로 만든 CD의 첫 main 실행([실행 46177724097](https://github.com/Rasit-NP/curtain-call/actions/runs/46177724097))에서 `verify` → `deploy`가 성공했다(바뀐 이미지가 없어 다시 띄운 컨테이너는 없음).
병합한 내용: chore: CI와 CD 분리 — PR 검증(ci.yml)과 main의 전체 검증·배포(cd.yml)를 다른 워크플로로.

이 절은 처음에 없었다. 병합 뒤 [#136](https://github.com/Rasit-NP/curtain-call/issues/136)에서 더했다.
