# #155 대기열(백엔드): Redis 줄 서기·순서 확인·나가기 API, 입장해야 선점(R12·R13), 결제 승인 뒤 반납, 모든 환경에 Redis

- 기간: 2026-12-03~
- Issue: [#155](https://github.com/Rasit-NP/curtain-call/issues/155). PR은 프론트엔드 Issue [#156](https://github.com/Rasit-NP/curtain-call/issues/156)이 이 브랜치에 이어서 하나로 만든다(결정 0610의 9번).
- 브랜치: `feat/155-queue-backend`(`origin/develop`의 `3c7a960`에서 시작)
- 관련 결정: 명세 결정 [0610](../decisions/0610-queue-adopted.md)(사람), [0611](../decisions/0611-queue-server-design.md)~[0614](../decisions/0614-queue-test-matrix-and-docs.md)

## 배경

로드맵 3([#140](https://github.com/Rasit-NP/curtain-call/issues/140))의 3단계(대기열)의 백엔드다. #153(PR [#154](https://github.com/Rasit-NP/curtain-call/pull/154))에서 정한 명세(2.2~2.6, 6.4, 6.7, 6.9, 6.17)를 구현한다.
R13으로 선점하려면 먼저 입장해야 하므로, 백엔드만 develop에 병합하면 지금 화면과 E2E의 선점이 모두 거절된다. 그래서 토스 결제(#147·#148) 때처럼 이 Issue는 PR을 만들지 않고 브랜치를 올리며,
#156이 같은 브랜치에서 화면과 기존 E2E를 고쳐 PR 하나로 함께 병합한다.

## 진행

1. 브랜치를 `origin/develop` 최신(`3c7a960`)에서 다시 만들고 Issue #155, 루트·백엔드·부하·E2E·프론트엔드 `CLAUDE.md`, 결정 0610~0614,
   명세 2.2~2.6·6.4·6.7·6.9·6.17·7.6, 대응표의 R12·R13 절과 '읽는 법', 지금 선점·결제 코드와 테스트 도우미를 읽었다.
