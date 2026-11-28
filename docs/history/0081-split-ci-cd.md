# #81 CI와 CD 분리: PR 검증(ci.yml)과 main 배포(cd.yml)를 다른 워크플로로

- 기간: 2026-11-29 ~
- Issue: [#81](https://github.com/Rasit-NP/curtain-call/issues/81)
- 관련 결정: (작업하며 채운다)

## 배경

- #67(CI)과 #74(배포)를 거쳐 `.github/workflows/ci.yml`(이름 `CI`) 하나에 검증 잡 `verify`와 배포 잡 `deploy`가 있었다(결정 0193, 0244).
- 배포 잡은 main push에서만 돌아, PR의 checks에는 늘 건너뛴(skipped) `CI / deploy`가 함께 보였다. 사람이 PR을 볼 때 불편했고, 워크플로 이름(`CI`)도 하는 일(검증과 배포)과 맞지 않았다.
- 사람이 2026-11-29 메인 세션에서 CI와 CD를 다른 워크플로로 나누기로 정했다(Issue '이미 정한 정책').

## 진행

1. Issue, 루트 `CLAUDE.md`, 결정 목차와 관련 결정(0190, 0191, 0193, 0202, 0240~0244, 0250, 0251), 두 워크플로, `verify.sh`, 하네스, `ci-scope.sh`, `deploy/deploy.sh`, `docs/deploy.md`,
   공유 노트(#74, #79 인계)를 읽었다. `origin/main`(`ba01502`, #80 병합 뒤)에서 `chore/81-split-ci-cd`를 만들었다.
2. 지금 상태를 확인했다. main의 마지막 실행(`ba01502`)은 `CI / verify`와 `CI / deploy` 모두 성공이었다.
   main의 저장소 규칙(ruleset `Branch Protect`)은 삭제·강제 푸시 금지만 있고 필수 검사는 걸려 있지 않았다. 잡 이름 `verify`는 Issue대로 바꾸지 않는다.
