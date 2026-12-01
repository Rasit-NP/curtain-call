# 0553. develop push 검증: CD 워크플로가 develop push에서도 같은 verify 잡을 돌리고 배포는 건너뛴다. 문서만 바뀐 push는 push 전 커밋부터 비교해 하네스만

- 상태: 에이전트 결정
- 날짜: 2026-12-02
- 결정한 사람: 사람이 정한 것(#140, Issue #141 '이미 정한 정책'·완료 조건): develop push마다 배포 없이 전체 검증, 문서만 바뀐 push는 PR과 같은 규칙, 운영 배포는 main push에서만.
  에이전트가 정한 것(Issue #141 '에이전트가 정하는 것'): 워크플로를 나누는 방법, '문서만 바뀐 push'의 판정, 하네스 검사
- 관련: Issue [#141](https://github.com/Rasit-NP/curtain-call/issues/141), 결정 [0190](0190-ci-scope-docs-only.md), [0193](0193-ci-workflow-impl.md), [0240](0240-deploy-pipeline-adopted.md),
  [0260](0260-split-ci-cd-adopted.md), [0262](0262-ci-cd-verify-job-sync.md), [0552](0552-branch-strategy-develop.md)

## 결정

- **워크플로**: 새 워크플로를 만들지 않고 CD(`cd.yml`)의 트리거를 `push: branches: [main, develop]`으로 넓힌다. develop push에서는 잡 `verify`만 돌고 잡 `deploy`는 조건(`main push`)에 걸려 건너뛴다.
  CI(`ci.yml`)는 지금처럼 PR마다(대상 브랜치 필터 없이) 돈다.
- **검증 범위**('검증 범위' 단계, 두 `verify` 잡에 똑같이):
  - PR: 지금처럼 병합 커밋의 첫 부모(`HEAD^1`)와 비교해 `scripts/ci-scope.sh`로 정한다(0190).
  - develop push: push 전 커밋(`github.event.before`)과 `HEAD`를 `ci-scope.sh`로 비교한다. 모두 `docs/` 아래면 하네스만, 아니면 전체다.
    push 전 커밋을 모르면(브랜치를 새로 만든 push는 0이 40개, 값이 비면 `unknown`) `ci-scope.sh`가 바뀐 파일을 알 수 없어 전체로 정한다.
  - main push: 지금처럼 늘 전체다(0190).
- **체크아웃 깊이**: `verify` 잡의 checkout을 `fetch-depth: 2`에서 `0`(이력 전체)으로 바꾼다. push 전 커밋이 몇 커밋 앞인지 미리 알 수 없기 때문이다.
- **하네스**(`scripts/harness.test.sh`):
  - 고친 테스트: CD 트리거가 main·develop 두 브랜치(경로 필터 없음)인지, '검증 범위' 단계를 임시 저장소에서 돌려 PR·main push·develop push(문서만, 코드 뒤 문서, push 전 커밋 모름·빈 값)의 범위를 확인, 배포 잡의 `if:` 조건이 정확히 `github.event_name == 'push' && github.ref == 'refs/heads/main'`인지.
  - 그대로: 두 `verify` 잡이 주석까지 같음(0262), 비밀값은 CD의 `deploy` 잡만, 공식 액션 SHA 고정 등.

## 근거

- **CD에 develop을 더함**: 두 `verify` 잡을 같게 두는 방법(복사 + 하네스 비교, 0262)을 그대로 쓴다. 새 워크플로를 만들면 세 번째 복사본이 생긴다.
  1단계 스테이징 배포는 develop push에서 검증 뒤 배포하는 잡이라, 같은 워크플로에 `deploy` 잡 옆에 두면 된다.
  develop의 실행은 `gh run list --workflow CD --branch develop`으로 본다.
- **push 전 커밋부터 비교**: develop은 PR 병합으로만 바뀌지만 병합 방식에 따라 한 번의 push에 커밋이 여럿일 수 있다(병합 커밋, rebase 병합). 마지막 커밋(`HEAD^1`과 비교)만 보면 앞 커밋이 코드를 바꿨어도 하네스만 돌 수 있다.
  main을 develop에 합칠 때도 급한 수정이 바꾼 파일을 모두 본다.
- **모르면 전체**: `ci-scope.sh`가 이미 '바뀐 파일을 알 수 없으면 전체'다(0193). develop을 처음 만드는 push가 전체 검증을 돌아, 저장소 설정 때 develop 검증이 실제로 도는지 확인할 수 있다.
- **이력 전체 받기**: 저장소가 작다(커밋 63개, 2026-12-02). PR도 같은 잡이라 함께 바뀌지만 `HEAD^1`은 그대로 쓸 수 있다.
- **배포 조건 전체 비교**: 이제 CD가 develop에서도 돌므로, 배포 조건에 다른 브랜치가 더해지면 develop 커밋이 운영에 나간다. 문자열 포함 검사로는 `|| github.ref == 'refs/heads/develop'`을 잡지 못한다.

## 고려했지만 고르지 않은 것

- develop 전용 워크플로(예: `develop.yml`): `verify` 잡 복사본이 셋이 되고, 1단계에서 스테이징 배포를 더할 때 또 나눠야 한다.
- CI 워크플로에 develop push를 더하기: CI는 PR 검증이고 PR의 checks에 `verify`만 보인다(0260). push와 PR의 동시 실행 그룹도 따로 다뤄야 한다.
- develop push도 `HEAD^1`과 비교: 위 근거대로 커밋이 여럿인 push를 잘못 판정할 수 있다.
- develop push는 늘 전체: 단순하지만 Issue #141 완료 조건('문서만 바뀐 push는 PR과 같은 규칙')과 다르다.
- `fetch-depth: 2`를 두고 push 전 커밋만 따로 받기(`git fetch`): checkout이 토큰을 남기지 않아(0191) 따로 받는 방법을 더 둬야 한다.

## 적용과 남은 점

- 새 검사가 결함을 잡는지 워크플로를 망가뜨린 변형 6가지(배포 조건에 develop 더하기, develop push를 `HEAD^1`로 비교, main push도 범위를 줄이기, CD 트리거를 develop 하나로, push 전 커밋이 비면 실패하게, 한쪽 파일만 깊이 바꾸기)로 확인했다. 모두 하나 이상의 테스트가 잡았다(진행 기록 #141).
- develop push 검증은 develop이 만들어진 뒤 첫 push에서 처음 돈다. 메인 세션이 저장소를 설정할 때 확인한다.
- 0262의 '트리거: CD는 `push: branches: [main]`'와 'CD는 main push만 받는다'는 이 결정으로 바뀐다. 나머지는 그대로라 0262의 상태는 바꾸지 않는다. 0190의 PR·main 규칙도 그대로다.
- 1단계에서 스테이징 배포 잡을 더할 때, 스테이징 배포용 비밀값은 develop에서만 쓰도록 하네스 검사를 고친다(#140 1단계).
