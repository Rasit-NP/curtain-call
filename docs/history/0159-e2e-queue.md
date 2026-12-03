# #159 E2E·부하: 대기열 — 화면으로 줄 서서 입장해 예매(시나리오 14), 대기 표시 360px, 스테이징 대기열 효과 측정과 입장 인원 값, #158 리뷰에서 남긴 고침

- 기간: 2026-12-03~
- Issue: [#159](https://github.com/Rasit-NP/curtain-call/issues/159)
- 브랜치: `test/159-e2e-queue`(`origin/develop`의 `3323ab5`에서 시작)
- 관련 결정: 명세 결정 [0610](../decisions/0610-queue-adopted.md)(사람), [0613](../decisions/0613-queue-capacity-seed.md)(입장 인원 처음 값), [0614](../decisions/0614-queue-test-matrix-and-docs.md)(대응표), [0622](../decisions/0622-k6-queue.md)(k6), [0632](../decisions/0632-queue-review-fixes-adopted.md)·[0637](../decisions/0637-queue-leave-once-adopted.md)(#158 리뷰)

## 배경

로드맵 3([#140](https://github.com/Rasit-NP/curtain-call/issues/140))의 3단계(대기열) 마지막 작업이다. 대기열 백엔드·화면(#155·#156, PR #157·#158)은 develop에 들어가 스테이징에 배포됐다.
남은 일은 화면으로 줄을 서 입장해 예매하는 E2E(시나리오 14)와 대기 표시 360px, 스테이징에서 대기열 효과를 재고 입장 인원 값을 정하는 것, #158 리뷰에서 남긴 작은 고침이다.

## 진행

1. 브랜치를 `origin/develop`(`3323ab5`)에 다시 맞추고 Issue #159, 루트·E2E·부하·프론트엔드·백엔드 `CLAUDE.md`, 결정 0561·0565·0570·0610~0614·0620~0623·0630~0637,
   명세 2.6·3.3·6.17·7.2·7.13, 대응표의 R12·R13 절과 'E2E 시나리오 대응', `docs/load-testing.md`, #155·#156 진행 기록을 읽었다.
   스테이징의 공개 작품 목록을 읽어 보니 인기 공연(입장 인원 2) 회차는 30석, 나머지 작품은 31~42석이다. 나머지 작품의 입장 인원 50은 좌석 수보다 크다.
