# #184 README 갱신: 로드맵 3 기능, 공모전 README 필수 항목, 시연 동영상 링크 자리, 알려진 제한 사항

- 기간: 2026-12-08 ~
- Issue: [#184](https://github.com/Rasit-NP/curtain-call/issues/184), PR: (만든 뒤 적는다)
- 관련 결정: [0740](../decisions/0740-readme-content-roadmap-3.md)·[0741](../decisions/0741-readme-screenshots-roadmap-3.md)(에이전트). 대체한 결정: [0512](../decisions/0512-readme-content-131.md)(→0740), [0511](../decisions/0511-readme-screenshots-131.md)(→0741)

## 배경

로드맵 [#140](https://github.com/Rasit-NP/curtain-call/issues/140) 7단계(README 갱신과 마지막 릴리스)다. 공모전 마감은 2026-12-09(수) 23:59(한국 시간)이고, 12-09 낮 12시 전에 PR을 만드는 것이 목표다.
README는 로드맵 2(#131, PR #135) 시점의 내용이라 결제를 '모의 결제'로 설명하고 로컬 실행에 Redis가 없었다. 로드맵 3의 토스 결제(테스트 모드), 대기열, 좌석 골라 선물하기,
입장 QR 코드와 직원용 입장 처리가 없고, 공모전 페이지(codemit.kr/contests/6)가 README에 요구하는 항목 여럿이 빠져 있었다.

- 이미 정한 정책(사람, Issue 본문): 무중단 배포는 하지 않고 '알려진 제한 사항'에 배포 중 끊김을 적음, 시연 동영상은 사람이 운영에서 녹화(README에는 링크 자리),
  커버리지는 재지 않고 뮤테이션 테스트의 범위·제외 사유를 적음, 공개 계정(`demo1`~`demo5`, `staff.demo`, 운영 주소만), 토스 테스트 모드 안내, 소개의 '소극장'을 뺌.
- 에이전트가 정하는 것: README 구성과 순서, 스크린샷과 찍는 방법, 사례와 측정값 고르기, 긴 내용은 `docs/`로 연결.

## 진행

1. Issue 본문, 공모전 페이지, 루트 `CLAUDE.md`, 지금 README, `docs/` 문서, 예전 README 결정(0173·0175·0511), 릴리스 PR 본문(#152·#163·#172·#183)을 읽었다.
   브랜치는 `origin/develop`(`726f4e6`)에서 `docs/184-readme-roadmap-3`으로 다시 만들었다.
2. 공모전 페이지를 서브에이전트로 읽어 Issue의 대조표와 견줬다. Issue에 없던 원문 항목 셋을 더 넣기로 했다: 외부 스킬의 수정 내용, 기존 개발 환경을 다른 작은 작업에 적용한 사례,
   오픈소스·기존 코드의 출처와 직접 구현 범위.
3. 적을 값을 코드와 기록에서 확인했다.
   - 계정: 로컬 시드 `demo`·E2E 계정 둘·`staff.demo`(`db/seed`), 운영 `demo1`~`demo5`(`db/demo/R__demo_users.sql`)·`staff.demo`(`V15.1`).
   - 공연: 내일부터 7일, 평일 19:30·주말 15:00(`PerformanceSchedule`). 새 DB에는 오늘 회차가 없어 로컬 입장 처리는 다음 날부터 된다.
   - 버전: Claude Code 2.1.336, Orca 1.4.287(이 세션에서 실행해 확인). 로드맵 1·2의 세션 판과 모델 판은 기록이 없어 모른다고 적었다.
   - 커버리지: 전체 검증이 JaCoCo·v8 리포트를 만든다(`verify.sh`의 `backend-build`·`frontend-test`). Issue 정책 3번('재지 않는다')과 표현이 달라, 리포트는 만들지만 수치를 쓰지 않는다고 적고 리뷰 요청에 알린다.
4. 토스 테스트 결제창에서 무엇을 누르는지는 저장소에 기록이 없다. 토스 공식 문서(환경 설정하기)는 '테스트 키 결제창에서는 결제가 가상으로 승인되고 돈이 나가지 않는다'까지만 적는다.
   사용자가 볼 안내라 메인 세션에 물었고(사람이 실제로 누른 순서를 받으면 그대로, 없으면 문서 범위의 문구), 답을 받기 전에는 문서 범위의 문구로 두었다.
5. README의 로컬 실행을 따라 했다. 같은 `compose.yaml`을 다른 프로젝트 이름(`curtain-call-readme184`)과 빈 포트로 `up -d --wait db redis` → `bootRun`(DB·Redis 포트만 바꿈, 2.6초, 공연 28개)
   → `npm run dev`. API로 `demo` 로그인, 줄 서기(`ADMITTED`), 선점, 결제 준비(`gateway: FAKE`), `staff.demo` 로그인을 확인하고 `down -v`로 지웠다.
6. 스크린샷 8장을 찍었다([0741](../decisions/0741-readme-screenshots-roadmap-3.md)). 입장 처리는 공연 당일에만 되므로 e2e 프로필의 시험 회차 API를 쓰려고 `bootE2eRun`(임시 DB·Redis)에서 찍었다.
   첫 실행에서 좌석 선택 화면 주소를 `/performances/{id}/seats`로 잘못 써(실제는 `/performances/{id}`) 고친 뒤 한 번에 모두 찍혔고, 여덟 장을 눈으로 확인했다. `mobile-works.png`는 지웠다.
7. README를 다시 썼다([0740](../decisions/0740-readme-content-roadmap-3.md)). 저장소 안 링크 115개가 모두 있는 파일이고 제목 앵커가 맞는지 스크립트로, Issue 20개·PR 11개 번호의 제목과 병합 여부,
   운영 주소(200), CI 실행 3개의 결과를 `gh`로 확인했다. 쓰다가 예전 QR 코드 거절 문구를 화면 문구('예전 QR 코드입니다.')와 다르게 쓴 것을 `errorMessages.ts`와 맞춰 고쳤다.
8. `./scripts/verify.sh` 전체를 돌렸다. 첫 실행은 백그라운드로 돌리고 턴을 끝내, Stop 훅의 `verify.sh quick`이 같은 `backend/build`에서 `gradlew test`를 함께 돌렸다.
   두 실행이 같은 테스트 결과 파일(`in-progress-results-generic.bin`)을 지워 둘 다 `backend-unit`에서 실패했다(코드 결함이 아니라 같은 체크아웃에서 Gradle 테스트를 겹쳐 돌린 탓).
   첫 실행을 멈추고 다시 돌려 턴 안에서 끝까지 기다렸고, 모든 단계(harness, 백엔드 단위·통합·빌드, 프론트엔드, E2E, 부하 검사)가 통과했다.
9. 브랜치를 push하고 메인 세션에 리뷰를 요청했다(공모전 대조표, 결정 번호, 영상 링크 필요, 결제창 안내 질문).
