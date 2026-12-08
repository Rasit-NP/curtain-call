# #191 README 검증 결과 최신화와 무중단 배포 문서 정리

- 기간: 2026-12-08 ~
- Issue: [#191](https://github.com/Rasit-NP/curtain-call/issues/191)(로드맵 3 [#140](https://github.com/Rasit-NP/curtain-call/issues/140) 6단계의 '문서 정리' 항목)
- 브랜치: `docs/191-readme-results-and-deploy-docs`(`origin/develop`의 `ab1a7f5`에서 시작)
- 관련 결정: [0760](../decisions/0760-no-zero-downtime-roadmap-3-adopted.md)(무중단 배포를 하지 않음, 0241 대체, 채택), [0761](../decisions/0761-readme-results-refresh.md)(README 값을 적는 방법, 에이전트 결정)

## 배경

공모전 심사는 평가 시점의 기본 브랜치(develop) README를 본다. README의 CI 결과·커버리지·로드맵 목록이 릴리스 4(#183) 때 값 그대로였고, 그 뒤 #184·#186·#188과 릴리스 5(PR #190)가 나갔다.
또 사람이 로드맵 3의 6단계(무중단 배포)를 하지 않기로 했는데(2026-12-08), 결정 0241과 `docs/deploy.md`·명세에 '이후 무중단 배포로 전환'·'8단계(무중단 배포)의 몫'이 앞으로 할 일로 남아 있었다.

## 진행

1. 세션의 워크트리가 main 병합 커밋(`e99dca2`)에서 만들어져 있었다. 커밋이 없어 `git reset --hard origin/develop`으로 `ab1a7f5`에 맞췄다.
2. 커버리지를 읽으려고 문서를 고치기 전에 develop `ab1a7f5` 그대로 `./scripts/verify.sh` 전체를 백그라운드로 돌렸다.
3. 무중단 배포 문서 정리
   - 새 결정 0760(채택): 무중단 배포는 로드맵 3에서 하지 않고, 배포 중 짧은 끊김 허용은 그대로, 백엔드 한 대. 0241의 상태를 `대체됨(→0760)`으로 바꿨다.
   - 0241을 지금 결정으로 가리키던 곳을 0760으로 바꿨다: 루트 `CLAUDE.md` '배포', `docs/deploy.md` '배포 중 끊김'(바뀐 서비스만 다시 띄우는 것은 구현 결정 0244로), 명세의 좌석 알림 연결이 닫히는 때와 배포 중 끊김 두 곳.
   - `docs/deploy.md` '배포 기록'의 '줄이는 일은 8단계(무중단 배포)의 몫'과 명세 '한도를 나누는 일은 무중단 배포(로드맵 8단계)에서 본다'를 지금 사실(하지 않음, 백엔드 한 대)로 고쳤다.
   - 고치지 않은 0241: `docs/deploy.md` '배포 기록'의 당시 기록(381·411·412행, 그때 0241대로 동작한 사실), 병합된 마이그레이션 V14·V15의 주석(병합된 마이그레이션은 고치지 않음),
     테스트 주석 둘(`ProdMigrationOrderTest`, `EntryCodeMigrationTest`: 되돌리기 호환을 설명하며 0241을 인용. 문서 PR에 코드를 섞지 않음), `docs/history/`와 다른 결정 파일.
4. 뮤테이션은 다시 재지 않았다. 확인한 사실:
   - README 점수(98%)의 측정은 #175 브랜치 `4e0214b`의 수동 실행 워크플로 `Mutation`(실행 47695571132, 2026-12-06 시작)이다.
   - `backend/build.gradle`의 `targetClasses` 35개(+ `SeatEventHub$*`)의 소스와 `build.gradle`이 `4e0214b`와 develop `ab1a7f5`에서 같다(`git diff --quiet 4e0214b ab1a7f5 -- <대상 소스> backend/build.gradle`).
   - #186(`5f86659`)이 바꾼 백엔드 소스는 `performance/domain/PerformanceSchedule.java` 하나이고 측정 대상이 아니다.
5. 커버리지는 develop `ab1a7f5` 그대로 돌린 전체 검증(2026-12-08 22시대, 이 Mac)의 리포트에서 읽었다.
   - 백엔드 JaCoCo XML(단위 `test.exec` + 통합 `integrationTest.exec`)의 보고서 합계: 줄 2,298 / 2,377(96.7%), 분기 773 / 830(93.1%). #184 때(2,294 / 2,373, 771 / 828)보다 #186의 `PerformanceSchedule` 변경만큼 늘었다.
   - 프론트엔드 v8(`frontend/coverage/index.html`): 줄 1,576 / 1,615(97.6%), 분기 1,155 / 1,238(93.3%). #186은 프론트엔드 테스트만 바꿔 #184 때와 같다.
6. README 고친 것
   - 'CI 검증 결과': README를 고칠 때의 develop `ab1a7f5` CD(실행 47994892261: `verify`·`deploy-staging` 성공, `deploy` 건너뜀)와 릴리스 5(PR #190의 CI `verify` 실행 48053791853: `pull_request`, 커밋 `ab1a7f5`, 11:51:25~12:01:46 UTC로 10분 21초 /
     main 병합 `e99dca2`의 CD 실행 48056833010: `verify`·`deploy` 성공). 모두 `gh run view`로 워크플로·이벤트·커밋·잡 결과를 확인했다.
   - '커버리지' 표와 그 위 문장(날짜·커밋), '로드맵' 절의 목록 끝(README #184·#188, 로드맵 밖 매일 23:55 회차 #186, 릴리스 #190), 로드맵 3 행에 '무중단 배포 단계는 하지 않음'과 결정 0760, '알려진 제한 사항'의 무중단 배포 줄에 결정 0760.
   - 사실과 달랐던 것: '로컬에서 실행'의 '내일부터 7일 동안의 공연(28개)'. #186 뒤로는 공연장 4곳 × 하루 두 회차 × 7일 = 56개다(`PerformanceSchedule.plan`, `DAYS_AHEAD = 7`).
   - 외부 스킬 표의 'Claude Code 판을 따름(지금 2.1.336)'을 'README를 고칠 때 2.1.336'으로. `claude --version`과 Orca `--version`이 2.1.336·1.4.287로 README와 같았다.

## 스스로 점검

- README에서 `지금|최신|2026-1[12]|커밋 7자리|실행 번호|N건|N개`를 모두 찾아 저장소와 대조했다.
  - 바꾼 값: CI 결과 세 실행, 커버리지 날짜·커밋·백엔드 값, 공연 56개, 스킬 표의 판 시점.
  - 그대로 둔 값(맞음을 확인): E2E 시나리오 16개(`e2e/tests`의 `시나리오 1`~`16`), 결함 사례 '100여 건'(`docs/agent-log.md` 표 104행), 뮤테이션 98%·817개 중 803개·35개 클래스·2026-12-07(실행 47695571132가 2026-12-06 20:06 UTC 시작, 대상 클래스 그대로),
    부하·대기열 측정 날짜(다시 재지 않음, `docs/load-testing.md`와 같음), QR 읽기 결함 비율(결정 0733), Claude Code 2.1.336·Orca 1.4.287(지금 판과 같음).
  - '지금 점수는 98%'(뮤테이션)는 대상 클래스가 측정 뒤 바뀌지 않아 지금도 맞아 그대로 두었다.
- `git grep -n 0241`(진행 기록·결정 파일 밖): 남은 것은 `docs/decisions/README.md`의 0241 행(상태 `대체됨(→0760)`), `docs/deploy.md` '배포 기록'의 당시 기록(381·410·411·412행),
  병합된 마이그레이션 V14·V15 주석, 테스트 주석 둘뿐이다. 0241을 지금 결정으로 가리키는 문서 문장은 남지 않았다.
- `git grep -n "8단계(무중단\|로드맵 8단계"`: 이 진행 기록의 인용 말고는 없다.
- 스테이징 주소는 README에 넣지 않았다(`git grep -n staging.curtain README.md` 없음).

## 검증

- `./scripts/verify.sh` 전체 통과(develop `ab1a7f5` 코드, 하네스·백엔드·프론트엔드·E2E·부하 검사). 이 실행의 리포트에서 커버리지를 읽었다.
  하네스는 문서를 고치기 전에 돌았으므로, 문서를 고친 뒤 `./scripts/verify.sh harness`를 다시 돌려 통과했다(목차 검사 포함). 이 PR은 코드를 바꾸지 않는다.
