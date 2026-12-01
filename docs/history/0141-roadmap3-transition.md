# #141 로드맵 3 전환(0단계): 범위 변경(대기열·Redis, 토스 결제 테스트 모드, 직원 입장 화면), develop 브랜치 규칙, develop push 검증

- 기간: 2026-12-02
- Issue: [#141](https://github.com/Rasit-NP/curtain-call/issues/141), PR: [#142](https://github.com/Rasit-NP/curtain-call/pull/142)
- 관련 결정: 사람이 정한 [0550](../decisions/0550-roadmap3-scope-change.md)(범위 변경), [0551](../decisions/0551-queue-store-redis.md)(Redis), [0552](../decisions/0552-branch-strategy-develop.md)(브랜치 전략),
  [0554](../decisions/0554-staging-server.md)(스테이징), [0555](../decisions/0555-toss-test-mode-scope.md)(토스 결제), [0556](../decisions/0556-service-description-wording.md)(소개 문구),
  에이전트 결정 [0553](../decisions/0553-develop-push-verify.md)(develop push 검증), [0557](../decisions/0557-roadmap3-transition-docs.md)(문서 세부).
  기존 [0182](../decisions/0182-no-queue-no-performance-registration.md), [0190](../decisions/0190-ci-scope-docs-only.md), [0262](../decisions/0262-ci-cd-verify-job-sync.md)의 일부가 바뀐다

## 배경

2026-12-01~02 메인 세션에서 사람이 로드맵 3([#140](https://github.com/Rasit-NP/curtain-call/issues/140))의 기능과 브랜치 운영 방식을 정했다.
기능은 토스 결제(테스트 모드), 대기열(Redis), 좌석 골라 선물하기, 입장 QR 코드와 직원용 입장 처리이고, 로드맵 3부터는 develop에서 작업해 큰 기능마다 main으로 릴리스한다.
지금 문서와 CI는 세 가지가 어긋났다. 범위 밖 목록이 대기열·Redis·결제 대행사 연동·관리자 화면을 막고, 작업 흐름이 main 기준이고, develop에 병합된 뒤 검증하는 단계가 없다.
이 Issue는 그것을 문서와 CI에 옮기는 0단계이고, main을 대상으로 하는 마지막 PR이다.

## 진행

1. 앞서 이 Issue를 맡은 세션이 작업 전에 멈추고 빈 브랜치 `chore/141-roadmap3-transition`(`origin/main`과 같은 `1951288`)만 남겼다.
   이 워크트리를 그 브랜치로 옮기고, 앱이 만든 원래 브랜치(고유 커밋 없음)는 지웠다. `origin/main` 최신과 같았다.
2. Issue, 루트 `CLAUDE.md`, 두 목차, 결정 0180·0182·0190·0262, `ci.yml`·`cd.yml`·`ci-scope.sh`·PR 템플릿, 하네스의 CI·CD 검사, 명세 7.12·8장, #140 본문을 읽었다.
3. **사람에게 물은 것**(Issue '아직 정하지 않은 정책' 1~4, 한 번에): 질문마다 상황 예시 → 지금 → 선택지 → 추천과 근거 순서로 물었다.
   - 1 소개 문구의 '소극장': 추천대로 "공연 좌석 예매 서비스"로 고친다(0556).
   - 2 Redis를 쓰는 범위: 추천대로 대기열 저장소로만 쓴다(0551).
   - 3 릴리스 PR과 급한 수정 뒤 main을 develop에 합치는 PR을 누가 만드는지: 추천(메인 세션이 지시를 받아 만든다)과 달리 **사람이 직접 만든다**(0552).
   - 4 릴리스 전 운영 서버 스냅샷: 추천(병합 직전에 사람이 찍는다)과 달리 **찍지 않는다**(0552).
4. **하네스 테스트 먼저**: CD 트리거가 main·develop인지, '검증 범위' 단계를 임시 저장소에서 develop push(문서만 → 하네스, 코드 뒤 문서 → 전체, push 전 커밋 모름·빈 값 → 전체)와 main push(문서만이어도 전체)로 돌려 보는 경우,
   배포 잡의 `if:` 조건 전체 비교를 더했다. 워크플로를 고치기 전에 돌려 두 테스트가 실패했다(트리거가 main 하나, develop push의 범위가 `harness`가 아니라 `all`).
   배포 조건 검사는 지금 워크플로가 이미 맞아 통과했고, 아래 변형으로 잡는 것을 확인했다.
5. **CI 구현**(0553): `cd.yml` 트리거에 develop을 더하고, 두 `verify` 잡의 '검증 범위' 단계에 develop push 갈래(push 전 커밋과 `HEAD`를 `ci-scope.sh`로 비교)를, checkout에 이력 전체(`fetch-depth: 0`)를 넣었다.
   두 잡은 주석까지 같게 고쳤다. 하네스 통과.
6. **새 검사가 결함을 잡는지**: 워크플로를 망가뜨린 변형 6가지를 하나씩 넣고 하네스를 돌렸다. 모두 하나 이상의 테스트가 실패했다.

   | 변형 | 잡은 테스트 |
   |---|---|
   | 배포 조건에 develop 브랜치를 더함 | 배포 잡 |
   | develop push를 `HEAD^1`과 비교 | 검증 범위(코드 뒤 문서) |
   | main push도 범위를 줄임 | 검증 범위(main push 문서만) |
   | CD 트리거를 develop 하나로 | CD 트리거 |
   | push 전 커밋이 비면 실패하게(`${BEFORE:-unknown}` → `$BEFORE`) | 검증 범위(빈 값) |
   | `cd.yml`만 체크아웃 깊이를 2로 | 두 verify 잡 비교, 배포 잡 |

7. **문서**: 루트 `CLAUDE.md`(첫 줄, 구성, CI·CD, 배포, 작업 흐름, 새 소절 '릴리스와 급한 수정', Issue 등록 범위, Issue별 세션, 문서화 6번, 금지 사항, 사람에게 넘기는 조건), 명세 7.12·8장, PR 템플릿 안내 주석, `ci-scope.sh` 머리 주석, 결정 0550~0557을 썼다.

## 판단과 근거

- **사람이 정한 것**: 범위 변경, Redis를 대기열에만, 브랜치·릴리스·급한 수정 규칙, DB 변경 기준을 develop으로, 스테이징과 토스 결제의 범위(#140), 질문 1~4의 답.
- **에이전트가 정한 것**
  - develop push 검증을 새 워크플로가 아닌 CD에 더함: `verify` 잡 복사본을 둘로 유지하고, 1단계 스테이징 배포 잡을 같은 워크플로에 둘 수 있다.
  - develop push는 push 전 커밋부터 비교: 한 번의 push에 커밋이 여럿이면 마지막 커밋만 봐서는 앞 커밋의 코드 변경을 놓친다. 모르면 전체로 떨어진다.
  - 배포 조건을 문자열 전체로 검사: CD가 develop에서도 돌게 되어, 조건에 develop이 섞이면 develop 커밋이 운영에 나간다.
  - 일부만 바뀐 이전 결정(0182 등)은 상태를 바꾸지 않고 새 결정에서 가리킴(Issue가 정한 방식).
  - 릴리스·급한 수정은 '작업 흐름'의 새 소절에, PR 템플릿에는 대상 브랜치 안내 주석.

## 실패와 수정

- 하네스 테스트를 먼저 고쳐 두 테스트가 실패하는 것을 확인한 것 말고는 실패가 없었다. 로컬 전체 검증은 처음 실행에서 통과했다.

## 리뷰

- `/code-review low`(규칙·문서·CI 설정): 워크플로·`ci-scope.sh` 변경 한 번 훑기, 지적 없음.

## 결과

- 로컬 `./scripts/verify.sh` 전체 통과(하네스, 백엔드, 프론트엔드, E2E, 부하 검사).
- 배포 사이트에는 바뀌는 것이 없다. develop push 검증은 메인 세션이 develop을 만든 뒤 첫 push에서 처음 돈다.

## 배운 점

- 추천과 다른 답(질문 3·4)이 나온 정책은 결정 기록에 추천과 물을 때 알린 위험(운영 DB에 백업이 없음)을 함께 남겨야, 나중에 같은 질문을 다시 하지 않는다.
