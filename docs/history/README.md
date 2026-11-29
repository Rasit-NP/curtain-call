# 진행 기록 (포트폴리오용)

프로젝트가 끝난 뒤 사람이 읽는 기록이다. Issue 하나에 파일 하나(`NNNN-제목.md`, NNNN은 Issue 번호)를 두고, 어떤 상황에서 무엇을 고민했고 어떤 근거로 골랐으며 결과가 어땠는지 시간 순서로 남긴다.

- 지금 유효한 결정만 빠르게 보려면 [`docs/decisions/`](../decisions/README.md)를 본다.
- 결함과 수정은 한 줄씩 [`docs/agent-log.md`](../agent-log.md)에도 있다.

## 쓰는 법

- Issue 작업을 시작하면 파일을 만들고, PR마다 그때그때 갱신한다. 끝난 뒤 몰아서 쓰지 않는다.
- 항목: 기간, Issue·PR, 관련 결정, 배경, 판단과 근거(사람이 정한 것과 에이전트가 정한 것을 구분), 실패와 수정, 리뷰, 결과, 배운 점.
- 대화에서 사람이 정하거나 바로잡은 것도 적는다.
- 목차와 파일이 어긋나면 `verify.sh harness`가 실패한다.

## 목차

| Issue | 제목 | 상태 |
|---|---|---|
| [0001](0001-harness.md) | 검증 하네스 정비 | 완료 |
| [0003](0003-spec.md) | 명세와 규칙-테스트 대응표 작성 | 완료 |
| [0005](0005-backend-setup.md) | 백엔드 첫 설정 | 완료 |
| [0006](0006-frontend-setup.md) | 프론트엔드 첫 설정 | 완료 |
| [0009](0009-review-depth.md) | 리뷰 강도를 PR 위험도에 맞추기 | 완료 |
| [0011](0011-docs-two-tracks.md) | 문서화 이원화 | 완료 |
| [0027](0027-backend-auth.md) | 백엔드 인증(R6) | 완료 |
| [0028](0028-frontend-auth.md) | 프론트엔드 인증(R6): 로그인 화면, 인증 가드, 401 AUTH_REQUIRED 처리 | 완료 |
| [0029](0029-agent-workflow-rules.md) | 작업 방식 규칙과 메인 체크아웃 수정 차단 훅 | 완료 |
| [0033](0033-ask-policy-decisions.md) | 정책 결정은 구현 전에 묻고, 결정 상태 '제안'은 물었을 때만 쓴다 | 완료 |
| [0035](0035-backend-query.md) | 백엔드 조회: 공연 목록·상세 API, 공연장별 좌석 배치, 공연·좌석 시드 | 완료 |
| [0036](0036-frontend-query.md) | 프론트엔드 조회 화면(R6): 공연 목록, 내 예매, 공통 헤더와 로그아웃 | 완료 |
| [0039](0039-history-sync.md) | 진행 기록 최신화: 병합된 Issue의 상태와 결과 문장, 대화에서 바로잡은 것 | 완료 |
| [0041](0041-backend-hold.md) | 백엔드 선점 생성(R1·R2·R3): 좌석 묶음 선점 API, 동시성, 4석 한도, 지연 만료 | 완료 |
| [0042](0042-frontend-seat-selection.md) | 프론트엔드 좌석 선택 화면(R1·R2·R6): 좌석 격자, 4석 선택, 선점 요청 | 완료 |
| [0045](0045-backend-input-validation.md) | 백엔드 입력 검증 보강: 경로 id 엄격 해석, 좌석 row 정렬 통합 테스트 | 완료 |
| [0046](0046-payment-lock-order.md) | 결제 동시성 설계 정정(R2·R4): 결제도 사용자 행을 먼저 잠근다, 진행 기록 목차 상태 정정 | 완료 |
| [0047](0047-seat-notice-clear-test.md) | 프론트엔드 좌석 선택 화면 테스트 보강(R2): 좌석을 고르면 안내 문구를 지운다 | 완료 |
| [0051](0051-backend-hold-query-release.md) | 백엔드 선점 조회·해제(R2·R3·R6): 내 선점 조회 API, 내 선점 해제 API, 해제 동시성 | 완료 |
| [0052](0052-frontend-payment.md) | 프론트엔드 결제·예매 확인 화면(R3·R4·R5·R6): 선점 불러오기, 남은 시간, 결제와 멱등 키, 떠날 때 선점 해제 | 완료 |
| [0055](0055-backend-payment.md) | 백엔드 결제·예매·내 예매(R2·R4·R6): 결제 API, 모의 결제, 예매 좌석을 보유 좌석 수에 반영, 내 예매 API | 완료 |
| [0056](0056-backend-idempotency.md) | 백엔드 멱등 키(R5): 결제 결과 저장과 재사용, 같은 키 동시 요청 | 완료 |
| [0059](0059-e2e-setup.md) | E2E 첫 설정(R1·R2·R6): Playwright 골격, e2e 프로필 데이터 초기화 API, 시나리오 1~4 | 진행 중 |
| [0060](0060-readme.md) | README: 배포 주소, 시연 계정, 실행 방법, 스크린샷 | 진행 중 |
| [0061](0061-history-review-cleanup.md) | 정리: 병합된 Issue의 진행 기록 상태·결과 최신화, PR #38에서 남긴 리뷰 지적(R6) | 진행 중 |
| [0065](0065-roadmap2-transition.md) | 로드맵 2 전환(0단계): 회원가입을 범위에 넣고, Issue 등록 전 승인 규칙과 CI·배포 넘김 조건 정리 | 진행 중 |
| [0067](0067-ci-github-actions.md) | CI(GitHub Actions): PR과 main push마다 verify.sh 전체 실행, 캐시, 이전 실행 취소 | 진행 중 |
| [0069](0069-pit-baseline.md) | 뮤테이션 테스트(PIT) 기준선: 규칙 코드 점수 측정, 살아남은 변이 분석·테스트 보강, 재측정 | 진행 중 |
| [0071](0071-backend-deploy-prep.md) | 배포 준비(백엔드): 컨테이너 이미지, 운영 시연 데이터, 운영에서 E2E 초기화 API 닫힘 확인 | 진행 중 |
| [0072](0072-frontend-deploy-prep.md) | 배포 준비(프론트엔드): 운영 이미지(같은 출처 /api), 시연 안내 배너, PERFORMANCE_STARTED 문구와 화면 처리 | 진행 중 |
| [0073](0073-r7-performance-generation.md) | 지난 공연(R7)과 공연 주기 생성: 시작한 공연은 목록에서 숨기고 상세·선점·결제 거절, 앞으로의 공연은 서버가 채운다 | 진행 중 |
| [0074](0074-deploy-pipeline.md) | 배포 파이프라인: main 병합 → 이미지 빌드·배포 → 상태 확인(Lightsail, Docker Compose) | 진행 중 |
| [0079](0079-shell-hangul-vars.md) | 환경 개선: 셸 스크립트에서 한글 바로 앞 변수는 ${...}로 감싸기(macOS bash 3.2), 하네스 검사, 루트 CLAUDE.md의 R1~R6 표기 | 진행 중 |
| [0081](0081-split-ci-cd.md) | CI와 CD 분리: PR 검증(ci.yml)과 main 배포(cd.yml)를 다른 워크플로로 | 진행 중 |
| [0083](0083-signup-nickname-poster.md) | 회원가입 API와 닉네임(R8), 공연 포스터 주소(posterUrl) | 진행 중 |
| [0084](0084-ui-foundation.md) | UI 기반: 디자인 토큰, 공통 컴포넌트, 헤더·레이아웃 반응형, 공연 포스터 이미지 | 진행 중 |
| [0087](0087-signup-screen.md) | 회원가입 화면: /signup, 로그인 화면·헤더의 링크, 헤더의 닉네임 표시 | 진행 중 |
| [0089](0089-screen-redesign.md) | 화면 개편: 공연 목록·좌석 선택·결제·내 예매, 공연 포스터 표시 | 진행 중 |
| [0091](0091-k6-load-test.md) | k6 부하 테스트: PR마다 동시성 정확성 검사(R1·R5), 수동 전체 측정과 보고서 | 진행 중 |
| [0092](0092-e2e-signup.md) | E2E 회원가입 시나리오: 화면으로 가입해 예매까지(R6), 아이디·닉네임 중복(R8) | 진행 중 |
| [0096](0096-works-backend.md) | 작품별 공연 목록(백엔드): 작품 테이블과 GET /api/works, 기존 회차 옮기기(새 마이그레이션) | 진행 중 |
