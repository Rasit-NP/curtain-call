# 0761. README 검증 결과 최신화: '지금' 대신 'README를 고칠 때'의 커밋·실행·날짜로 적고, 릴리스 5와 그 뒤 develop 기준으로 바꾼다

- 상태: 에이전트 결정
- 날짜: 2026-12-08
- 결정한 사람: 에이전트(Issue [#191](https://github.com/Rasit-NP/curtain-call/issues/191) '에이전트가 정하는 것': 고칠 문장과 표현, '지금' 값을 적는 방식, 커버리지를 재는 방법)
- 관련: Issue [#191](https://github.com/Rasit-NP/curtain-call/issues/191), 결정 [0740](0740-readme-content-roadmap-3.md)(README 구성. 이 결정은 그 '커버리지'·'CI 결과' 값만 새로 적는 방법이다), [0760](0760-no-zero-downtime-roadmap-3-adopted.md)

## 결정

1. **시점을 적는다**: 이 PR이 병합되면 develop 커밋이 바뀌므로 '지금 develop'이라 쓰지 않고 'README를 고칠 때(2026-12-08)의 develop `ab1a7f5`'처럼 날짜와 커밋을 적는다.
2. **CI 검증 결과**: README를 고칠 때의 develop CD 실행(`verify`·`deploy-staging`)과 릴리스 5(PR #190의 CI `verify` 실행, main 병합 뒤 CD `verify`·`deploy` 실행)를 적는다. 릴리스 4의 실행은 뺀다(모든 실행은 Actions 화면에 있다).
   링크마다 `gh run view`로 워크플로·이벤트·커밋·잡 결과를 확인한다.
3. **커버리지**: #184와 같은 방법(전체 검증 `./scripts/verify.sh`가 만든 JaCoCo XML·v8 요약에서 줄·분기)으로 develop `ab1a7f5` 코드에서 다시 읽는다. 날짜·커밋·측정한 곳을 표 위에 적는다.
4. **뮤테이션 점수는 다시 재지 않는다**: 측정 대상 클래스(`backend/build.gradle`의 `targetClasses`)와 그 소스가 측정한 커밋(#175 브랜치 `4e0214b`, 실행 47695571132)과 develop `ab1a7f5`에서 같다는 것을 `git diff`로 확인했다.
   README의 값(98%, 2026-12-07)은 그대로 둔다.
5. **로드맵 절**: 기능별 Issue·PR 목록 끝에 README(#184·#188), 로드맵 밖의 매일 23:55 회차(#186), 릴리스 5(#190)를 더한다.
6. **그 밖의 값**: '지금'·'최신'·수치(E2E 시나리오 수, 결함 사례 건수, 공연 수 등)를 저장소와 대조해, 사실과 다른 것만 고친다. 구성·문장 꼴은 바꾸지 않는다(Issue '범위 밖': README 구성 바꾸기).

## 근거

- 심사자는 평가 시점의 develop README를 본다. '지금'이라는 말은 병합 순간부터 틀리지만, 날짜·커밋을 적으면 언제의 값인지 스스로 확인할 수 있다.
- 커버리지는 측정 방법을 #184와 같게 해야 두 값을 비교할 수 있다.

## 고려했지만 고르지 않은 것

- 릴리스 4 실행도 함께 남기기: 목록이 릴리스마다 길어지고, 지난 실행은 Actions 화면과 진행 기록에 있다.
- 이 PR 브랜치의 CI 실행을 적기: PR을 열기 전에는 실행 번호가 없고, 적으려면 PR을 연 뒤 다시 커밋해야 한다.
