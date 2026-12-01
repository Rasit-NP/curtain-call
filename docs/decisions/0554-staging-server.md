# 0554. 스테이징 서버: staging.curtain-call.cloud, 운영과 같은 크기, 누구나 접속하되 테스트 서버 안내와 검색 노출 막기, develop 검증 뒤 배포(1단계에서 구현)

- 상태: 채택
- 날짜: 2026-12-02
- 결정한 사람: 사람(2026-12-01~02 메인 세션, #140 '스테이징 서버')
- 관련: 로드맵 3 [#140](https://github.com/Rasit-NP/curtain-call/issues/140), Issue [#141](https://github.com/Rasit-NP/curtain-call/issues/141), 결정 [0210](0210-deploy-hosting.md), [0211](0211-prod-demo-data.md),
  [0240](0240-deploy-pipeline-adopted.md), [0243](0243-deploy-server-access.md), [0552](0552-branch-strategy-develop.md), [0553](0553-develop-push-verify.md)

## 결정

정한 것만 남긴다. 구현은 로드맵 3의 1단계 Issue에서 한다.

- 주소는 `staging.curtain-call.cloud`이고, 서버 크기는 운영과 같다(지금 2GB).
- 누구나 접속할 수 있다. 화면 맨 위에 '개발 중인 테스트 서버' 안내를 띄우고, 검색 엔진에 나오지 않게 하며, README에는 링크를 두지 않는다.
- 시연 데이터는 운영과 같은 방식으로 넣고, 운영 데이터는 복사하지 않는다. 배포할 때 데이터를 지우지 않으며, 필요하면 사람이 초기화한다.
- develop에 병합될 때마다 전체 검증을 통과하면 스테이징에 배포한다. 스테이징 배포가 실패하면 develop 검증 실패처럼 알리고, 고칠 때까지 릴리스하지 않는다.
- 수동 전체 부하 측정은 스테이징에 걸 수 있다. 운영에는 계속 부하를 걸지 않는다.
- 사람이 준비하는 것(#140 1단계): 서버, 고정 IP, 방화벽, DNS, 배포용 SSH 키, develop에서만 쓰는 GitHub `staging` 환경의 접속 정보, 운영과 다른 앱 비밀값.

## 근거

- 사람이 #140에서 정했다. develop에 병합된 기능을 운영에 내보내기 전에 실제 서버에서 확인하는 곳이 필요하다([0552](0552-branch-strategy-develop.md)).
- 운영 DB 백업과 릴리스 전 스냅샷이 없으므로([0552](0552-branch-strategy-develop.md)) DB 변경은 스테이징에서 먼저 확인된다.

## 고려했지만 고르지 않은 것

없음(메인 세션 기록에 남은 것이 없다).

## 적용과 남은 점

- 이 Issue(#141)에서는 develop push 검증만 더하고 스테이징 배포는 더하지 않는다([0553](0553-develop-push-verify.md)).
- 0210(운영 호스팅)·0240(운영 배포)·0243(서버 접속 보안)은 운영 서버의 결정이라 그대로다. 스테이징의 세부는 1단계 Issue에서 이 결정들을 따를지 정한다.
