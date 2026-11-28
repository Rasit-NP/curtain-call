# 0240. 배포 파이프라인 정책: verify를 통과한 main 커밋만 Lightsail VM 한 대에 Docker Compose(Caddy)로 배포하고 배포 뒤 상태를 확인한다. 서버·도메인·GitHub 비밀값은 사람이 준비한다

- 상태: 채택
- 날짜: 2026-11-28
- 결정한 사람: 사람(2026-11-28 메인 세션. Issue #74 '이미 정한 정책')
- 관련: Issue [#74](https://github.com/Rasit-NP/curtain-call/issues/74), 로드맵 [#64](https://github.com/Rasit-NP/curtain-call/issues/64),
  결정 [0191](0191-ci-workflow-security.md), [0210](0210-deploy-hosting.md)(호스팅), [0220](0220-deploy-prep-frontend-adopted.md)(같은 출처·Caddy),
  [0241](0241-deploy-downtime-allowed.md)~[0244](0244-deploy-pipeline-impl.md)

## 결정

- 호스팅: AWS Lightsail 서울 리전 2GB Ubuntu VM 한 대에 Docker Compose로 웹(Caddy)·백엔드·PostgreSQL 17을 올린다. 바깥에는 웹만 열고, 프론트엔드와 API는 같은 출처로 둔다(0210과 같다).
- 웹 서버·프록시는 nginx가 아니라 Caddy다(HTTPS 인증서 자동 발급·갱신, 6단계 SSE 응답을 기본으로 바로 흘려보냄).
- 도메인은 사람이 사서 DNS를 서버로 연결한다.
- main에 병합되고 CI(`verify`)를 통과한 커밋만 배포하고, 배포한 뒤 상태를 확인한다.
- 서버 생성, 도메인 구입·DNS, GitHub Secrets 등록은 사람이 한다.
- 액션은 GitHub 공식 `actions/*`만 커밋 SHA로 고정해 쓴다(결정 0191). 그 밖의 일은 `docker`·`ssh` 명령으로 한다.

## 근거

메인 세션에서 사람이 정했다. 이 Issue는 그 정책을 따르는 배포 파이프라인을 만든다.

## 고려했지만 고르지 않은 것

메인 세션에서 다뤘다. 이 Issue 세션에서는 다시 고르지 않았다.

## 적용과 남은 점

- 구현은 결정 [0244](0244-deploy-pipeline-impl.md), 사람이 할 일의 절차는 `docs/deploy.md`.
- 배포 중 끊김(Issue '아직 정하지 않은 정책' 1번)은 [0241](0241-deploy-downtime-allowed.md), 이미지 전달은 [0242](0242-image-transfer-over-ssh.md), 서버 접속 보안은 [0243](0243-deploy-server-access.md).
