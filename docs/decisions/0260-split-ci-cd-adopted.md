# 0260. CI와 CD를 다른 워크플로로: PR 검증은 CI(ci.yml), main push의 전체 검증과 배포는 CD(cd.yml)

- 상태: 채택
- 날짜: 2026-11-29
- 결정한 사람: 사람(2026-11-29 메인 세션, Issue #81 '이미 정한 정책')
- 관련: Issue [#81](https://github.com/Rasit-NP/curtain-call/issues/81), 결정 [0190](0190-ci-scope-docs-only.md), [0191](0191-ci-workflow-security.md),
  [0193](0193-ci-workflow-impl.md), [0240](0240-deploy-pipeline-adopted.md), [0244](0244-deploy-pipeline-impl.md), [0261](0261-deploy-job-in-cd.md)·[0262](0262-ci-cd-verify-job-sync.md)(구현)

## 결정

- CI와 CD를 다른 워크플로로 나눈다.
  - CI `.github/workflows/ci.yml`(이름 `CI`): PR에서만 돈다. 잡은 `verify`. 바꾼 파일이 모두 `docs/` 아래면 하네스만 돌린다(결정 0190 그대로).
  - CD `.github/workflows/cd.yml`(이름 `CD`): main push에서 돈다. 잡은 `verify`(전체 검증)와 `deploy`이고, 검증을 통과한 그 커밋만 배포한다.
    결정 0190의 'main push는 늘 전체'는 CD의 `verify`가 맡는다.
- PR checks에는 CI의 `verify`만 보인다. main 브랜치 보호의 필수 검사 `verify`(잡 이름)는 그대로 둔다.
- `workflow_run`은 쓰지 않는다(하네스 보안 검사 그대로, 결정 0193).

## 근거

- 배포 잡은 main push에서만 돌아, PR의 checks에는 늘 건너뛴(skipped) `CI / deploy`가 함께 보였다. PR을 볼 때 불편했다.
- 워크플로 이름 `CI`가 하는 일(검증과 배포)과 맞지 않았다.

## 고려했지만 고르지 않은 것

Issue에 적힌 것이다.

- CI가 끝나면 CD가 이어 받기(`workflow_run`): 하네스의 보안 규칙(결정 0193의 `workflow_run` 금지)을 풀어야 한다.
- 이름만 바꾸기: PR의 checks에 건너뛴 `deploy`가 그대로 보인다.

## 적용과 남은 점

- 구현: 배포 잡의 자리는 결정 [0261](0261-deploy-job-in-cd.md)(0244 대체), 두 `verify` 잡을 같게 두는 법·동시 실행·하네스는 [0262](0262-ci-cd-verify-job-sync.md).
- main 커밋의 checks 이름이 `CI / verify`·`CI / deploy`에서 `CD / verify`·`CD / deploy`로 바뀐다. 잡 이름(`verify`)은 그대로다.
- 2026-11-29 확인: main의 저장소 규칙(ruleset `Branch Protect`)에는 삭제·강제 푸시 금지만 있고 필수 상태 검사는 걸려 있지 않다.
  `verify`를 필수 검사로 걸려면 사람이 저장소 설정에서 한다. 잡 이름이 그대로라 걸어 둔 뒤에도 이 분리 때문에 바꿀 것은 없다.
