# #91 k6 부하 테스트: PR마다 동시성 정확성 검사(R1·R5), 수동 전체 측정과 보고서

- 기간: 2026-11-29 ~
- Issue: [#91](https://github.com/Rasit-NP/curtain-call/issues/91), PR: (PR을 만든 뒤 적는다)
- 관련 결정: (이 Issue에서 정한 결정을 적는다). 기존 [0001](../decisions/0001-verify-single-entry.md), [0161](../decisions/0161-e2e-environment.md)·[0162](../decisions/0162-e2e-setup-impl.md),
  [0190](../decisions/0190-ci-scope-docs-only.md)~[0193](../decisions/0193-ci-workflow-impl.md), [0202](../decisions/0202-pit-when-to-run.md), [0262](../decisions/0262-ci-cd-verify-job-sync.md)을 따른다

## 배경

- 로드맵 2(#64) 4단계 항목이다. 동시성 규칙(R1, R2, R5, R8)은 백엔드 통합 테스트가 MockMvc와 스레드 10개로 검증한다.
  실제 HTTP 서버(톰캣 스레드, DB 연결 풀)에 많은 사용자가 몰릴 때는 확인하지 않았다.
- 사람이 2026-11-28 브레인스토밍(로드맵 #64)에서 정한 것(Issue '이미 정한 정책'):
  PR마다 짧은 정확성 검사(R1, R5)를 돌리고 지연 시간은 기록만 한다. 전체 측정은 사람이 수동으로 돌린다. 가상 사용자마다 계정을 따로 만든다.
  배포 서버에는 부하를 걸지 않는다. 워크플로 액션은 공식 `actions/*`만 커밋 SHA로 고정한다(결정 0191).
- 사람이 2026-11-29 메인 세션에서 Issue 본문 초안을 그대로 승인했다. #92(E2E 회원가입 시나리오), #60(README)과 다른 워크트리 세션에서 동시에 진행한다.

## 진행

1. Issue, 로드맵, 루트·`backend/`·`e2e/`의 `CLAUDE.md`, 결정 목차와 관련 결정(0001, 0152, 0161·0162, 0190~0193, 0200~0204, 0260~0262), `verify.sh`, 하네스, 세 워크플로,
   선점·결제·가입 코드(`HoldService`, `SeatRepository`, `PaymentService`, `NewAccount`)와 명세 2.4·6장을 읽었다. `origin/main`(`7d2c8f8`, #90 병합 뒤)에서 브랜치를 `test/91-k6-load-test`로 바꿨다.
2. 도구를 확인했다. k6 최신 안정판은 v2.4.0(2026-11-12)이고, 이 Mac에는 Homebrew로 같은 판이 있었다. GitHub 릴리스에 플랫폼별 압축 파일과 SHA-256 체크섬 파일이 있다.
   Docker는 Docker Desktop(엔진 29.9.3), 이 Mac은 Apple Silicon 10코어·32GB, 셸은 bash 3.2.57이다.
