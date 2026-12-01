# #79 환경 개선: 셸 스크립트에서 한글 바로 앞 변수는 ${...}로 감싸기(macOS bash 3.2), 하네스 검사, 루트 CLAUDE.md의 R1~R6 표기

- 기간: 2026-11-29
- Issue: [#79](https://github.com/Rasit-NP/curtain-call/issues/79), PR: [#80](https://github.com/Rasit-NP/curtain-call/pull/80)
- 관련 결정: [0250](../decisions/0250-shell-vars-and-rule-range-adopted.md)(사람), [0251](../decisions/0251-shell-vars-check-impl.md)(에이전트).
  기존 [0001](../decisions/0001-verify-single-entry.md), [0193](../decisions/0193-ci-workflow-impl.md), [0244](../decisions/0244-deploy-pipeline-impl.md)를 따른다

## 배경

루트 `CLAUDE.md` '환경 개선'은 같은 종류의 실수가 두 번 나오면 원인과 함께 개선안을 `chore` PR로 제안하게 한다.

- 실수: macOS 기본 bash 3.2는 UTF-8 로캘에서 `"$name가"`처럼 변수 바로 뒤에 붙은 한글의 바이트를 변수 이름의 일부로 읽는다.
  `set -u`면 `unbound variable`로 멈추고, 아니면 빈 값이 된다. CI(Ubuntu bash 5.2)와 에이전트 셸(C 로캘)에서는 드러나지 않고 사람의 터미널(UTF-8)에서만 드러난다.
- 첫 번째는 #74(PR [#78](https://github.com/Rasit-NP/curtain-call/pull/78))의 배포 스크립트였다. 그 PR에서 고쳤고, 하네스가 배포 스크립트를 `LC_ALL=C.UTF-8`로 돌려 잡게 했다.
  다만 그 방법은 하네스가 실행하는 줄만 본다. 실패할 때만 실행되는 줄과 하네스가 돌리지 않는 스크립트는 남는다.
- 함께 고칠 것: R7(#73)이 생겼는데 루트 `CLAUDE.md`의 '정책 결정', '테스트 원칙', '리뷰' 세 곳이 'R1~R6'으로 남아,
  R7에는 '모호하면 묻기', '되돌림 확인', `high` 리뷰가 글자로는 걸리지 않았다.

## 진행

1. Issue, 루트 `CLAUDE.md`, 결정 목차와 관련 결정(0001, 0002, 0190~0193, 0240~0244), `verify.sh`·하네스, `docs/agent-log.md`의 #74 줄, 공유 노트(#74 인계)를 읽었다.
   `origin/main`(`619837b`, #78 병합 뒤)에서 `chore/79-shell-hangul-vars`를 만들었다.
2. macOS bash 3.2(`/bin/bash` 3.2.57)에서 어떤 문자가 결함을 일으키는지 먼저 확인했다(`set -u; x=1; echo "$x<문자>"`).
   - `C` 로캘은 모두 괜찮고, `en_US.UTF-8`·`C.UTF-8`·`ko_KR.UTF-8`에서는 한글뿐 아니라 `·`, `—`, `…`, `’`, `é`, `→`까지 모두 `x\xNN: unbound variable`로 멈췄다.
     첫 바이트 하나를 이름으로 읽는다. 그래서 검사 대상을 '한글'이 아니라 'ASCII 밖 문자'로 잡았다.
   - 위치·특수 매개변수(`$1가`, `$?가`)와 `${#1}가`는 UTF-8 로캘에서도 괜찮았다.
   - 사람의 기본 셸 zsh도 UTF-8 로캘에서 `$x가`를 빈 값으로 만든다(한글을 이름으로 읽음). 문서의 명령 예시를 복사할 때도 같은 일이 생길 수 있다.
3. #78 병합 뒤 main에서 같은 종류를 다시 찾았다(`*.sh` 전체, 주석 줄 제외).
   - Issue에 적은 하네스 두 줄(`$tool을`, `$tool까지`)은 #78이 이미 `${tool}`로 고쳐 남아 있지 않았다.
   - 남은 것: `frontend/scripts/check-image.sh:164`(`$failures건`)와 #78이 새로 더한 `deploy/setup-server.sh:144`(`$key가`). 둘 다 실패하거나 키가 없을 때만 실행되는 줄이다.
   - 주석에만 있는 것: `scripts/harness.test.sh`의 결함 설명 주석, Gradle이 만든 `backend/gradlew`의 주석.
4. 하네스 테스트 두 개를 먼저 썼다(결정 [0251](../decisions/0251-shell-vars-check-impl.md)).
   - 저장소의 모든 `*.sh`에서 `$이름` 바로 뒤에 ASCII 밖 문자가 붙은 줄을 찾는다. 위 두 줄로 실패하는 것을 확인했다.
   - 검사 함수가 결함 다섯 가지(한글, `·`, `—`, 이스케이프한 `\$이름` 등)를 잡고 `${이름}`·위치 매개변수·주석 줄은 잡지 않는지 본다.
   - 테스트를 쓰다가 실패 문구에 `"... $f가 없음"`을 그대로 적었다. 실행 전에 고쳤지만 첫 검사가 잡았을 줄이다.
   - 검사기 테스트의 결함 줄을 그대로 적으면 하네스 파일 자신이 첫 검사에 걸린다. `$` 대신 `@`로 적고 `sed`로 바꿔 쓴다.
5. 두 줄을 `${failures}건`, `${key}가`로 고쳐 첫 검사를 통과시켰다. 루트 `CLAUDE.md` '구성'에 규칙 한 줄을 더하고, 'R1~R6' 세 곳을 '비즈니스 규칙'을 가리키게 고쳤다(결정 [0250](../decisions/0250-shell-vars-and-rule-range-adopted.md)).
6. macOS bash 3.2(`LC_ALL=en_US.UTF-8 /bin/bash`)에서 main의 줄과 고친 줄을 그대로 실행했다.
   - `check-image.sh` 마지막 블록(실패 2건): main은 `failures\xea: unbound variable`로 끝나 실패 건수를 보여 주지 못했고, 고친 줄은 `실패 2건`을 출력한 뒤 종료 코드 1(의도대로).
   - `setup-server.sh:144`(호스트 키 없음): main은 `key\xea: unbound variable`(종료 코드 1), 고친 줄은 `[setup] 주의: …가 없다.`(종료 코드 0).
   - 하네스 전체도 `LC_ALL=en_US.UTF-8`로 돌려 통과했다(사람의 터미널에서 `verify.sh harness`를 돌리는 경우).
7. 검사가 결함을 잡는지 고친 줄을 되돌리거나 검사기를 망가뜨린 변형으로 확인했다. 첫 판에서 두 변형이 살아남았다.
   - C 로캘을 지운 검사기: 에이전트 셸이 C 로캘이라 그대로 통과했다. UTF-8 로캘의 grep은 한글을 출력 가능한 문자로 봐 아무것도 잡지 않는다(사람의 터미널, CI의 `C.UTF-8`).
     검사기 테스트가 검사기를 `LC_ALL=C.UTF-8`로 부르게 했다.
   - 새 파일(`--others`)을 보지 않는 목록: 목록을 확인하는 테스트가 없었다. 임시 git 저장소에서 추적 중인 파일, 새 파일(하위 폴더, 한글·공백 이름),
     무시 목록, 지운 파일, 다른 확장자로 목록을 확인하는 테스트를 더했다.
   - 다시 돌린 12가지 변형을 모두 하나 이상의 테스트가 잡았다(셸 스크립트 테스트 세 개: 저장소 검사 / 검사기 / 목록).

     | 변형 | 저장소 | 검사기 | 목록 |
     |---|---|---|---|
     | `check-image.sh`를 `$failures건`으로 되돌림 | 실패 | 통과 | 통과 |
     | `setup-server.sh`를 `$key가`로 되돌림 | 실패 | 통과 | 통과 |
     | `deploy.sh`에 `$x·`(한글 아닌 문자) 한 줄 | 실패 | 통과 | 통과 |
     | git에 더하지 않은 새 `.sh`에 `$x가` | 실패 | 통과 | 통과 |
     | `verify.sh`에 줄 끝 주석이 붙은 코드 `$x가` | 실패 | 통과 | 통과 |
     | 검사기: 주석 줄 제외를 지움 | 실패 | 실패 | 통과 |
     | 검사기: 이름 첫 글자 조건을 지움(`$1가`도 잡음) | 실패 | 실패 | 통과 |
     | 검사기: `LC_ALL=C`를 지움 | 통과 | 실패 | 통과 |
     | 검사기: 한글 첫 바이트(0xEA~0xED)만 봄 | 통과 | 실패 | 통과 |
     | 목록: 새 파일(`--others`)을 보지 않음 + 새 `.sh`에 `$x가` | 통과 | 통과 | 실패 |
     | 목록: 지운 파일 검사(`[ -f ]`)를 지움 | 통과 | 통과 | 실패 |
     | 목록: 패턴 오타(`'*.bash'`) | 실패 | 통과 | 실패 |
8. CI와 같은 Ubuntu 24.04 컨테이너(bash 5.2.21, GNU grep 3.11)에서 검사기 테스트를 C와 `C.UTF-8`로 부르고, 고친 저장소(결과 없음)와 main의 두 파일(두 줄을 잡음)을 검사했다.
   BSD grep(macOS)과 결과가 같았다.
9. 로컬 `./scripts/verify.sh harness`(41개)와 `./scripts/verify.sh` 전체(하네스, 백엔드, 프론트엔드, E2E)가 통과했다.
10. PR [#80](https://github.com/Rasit-NP/curtain-call/pull/80)을 열었다. 리뷰 강도는 설정·문서라 `low`(루트 `CLAUDE.md` '리뷰').

## 판단과 근거

- 사람이 정한 것(Issue '이미 정한 정책', 결정 0250): `chore` Issue로 진행, 'R1~R6' 세 곳은 번호 범위 없이 '비즈니스 규칙'을 가리킨다.
- 에이전트가 정한 것(결정 0251): 규칙은 루트 `CLAUDE.md` '구성'에 한 줄. 검사는 모든 `*.sh`(새 파일 포함, 주석 줄 제외)에서 `$이름` 바로 뒤의 ASCII 밖 바이트를 찾는다.
  '한글'이 아니라 'ASCII 밖 문자'로 넓힌 것은 2번의 확인 때문이다. 워크플로 `run:` 블록은 Ubuntu bash 5.2에서만 돌아 넣지 않았다.

## 범위 밖으로 남긴 것

- `.github/pull_request_template.md`의 'R1~R6' 두 곳(관련 규칙, 되돌림 확인 안내). Issue가 정한 범위는 루트 `CLAUDE.md` 세 곳이다.
- `docs/agent-log.md`의 #74 두 줄의 PR 칸이 '(이 PR)'로 남아 있다(PR #78).

## 결과

사람이 PR [#80](https://github.com/Rasit-NP/curtain-call/pull/80)을 PR CI `verify`가 통과한 뒤 2026-11-29 03:12(한국 시간)에 main에 병합했다(병합 커밋 `ba01502`). main push의 CI([실행 46174579336](https://github.com/Rasit-NP/curtain-call/actions/runs/46174579336))가 통과하고 배포 잡이 배포했다(웹 이미지만 새로 올림).
병합한 내용: chore: 셸 스크립트에서 한글 등 ASCII 밖 문자 바로 앞 변수는 ${...}로 감싸기(macOS bash 3.2), 하네스 검사, 루트 CLAUDE.md의 R1~R6을 '비즈니스 규칙'으로.

이 절은 처음에 없었다. 병합 뒤 [#136](https://github.com/Rasit-NP/curtain-call/issues/136)에서 더했다.
