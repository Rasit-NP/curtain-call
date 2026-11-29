# #97 작품별 공연 목록(프론트엔드): 작품 카드 안에서 회차 고르기, E2E 갱신

- 기간: 2026-11-29 ~
- Issue: [#97](https://github.com/Rasit-NP/curtain-call/issues/97), PR: (만들기 전)
- 관련 결정: 기존 [0163](../decisions/0163-e2e-test-writing.md)(E2E 작성), [0280](../decisions/0280-ui-direction-adopted.md)~[0285](../decisions/0285-responsive-impl.md)(UI 기반·공통 컴포넌트·360px),
  [0300](../decisions/0300-screen-redesign-adopted.md)~[0302](../decisions/0302-screen-redesign-impl.md)(화면 개편·포스터 배치)를 따른다

## 배경

- 로드맵 2 #64의 '4단계 다음(선택): 작품별 공연 목록' 항목이다. 배포 사이트의 공연 목록은 회차마다 카드 하나라 같은 두 작품이 7번씩 나온다.
- 2026-11-29 메인 세션에서 사람이 정했다: 작품마다 카드 하나를 두고, 카드 안의 회차 버튼을 누르면 곧바로 좌석 선택 화면으로 간다.
  작품 화면과 달력은 우선 만들지 않고, 작품 정보는 제목·포스터·장소·가격만이다. 회차 버튼 표기(연도를 뺀 일시)와 장소·가격 표시 방법도 Issue 본문 초안으로 승인했다.
- 백엔드 #96(작품 테이블, `GET /api/works`, 새 포스터 파일)과 별도 워크트리 세션에서 동시에 진행한다.
  #96이 병합되기 전에는 MSW로 `GET /api/works`를 흉내 내고, E2E가 실제 백엔드의 새 API를 쓰므로 PR은 #96이 병합된 뒤 만든다.

## 진행

1. Issue #97·#96, 루트·`frontend/`·`e2e/` `CLAUDE.md`, 결정 목차와 관련 결정(0163, 0280~0286, 0300~0302), 명세 6.2·7.1·7.5·7.7,
   공연 목록 화면 코드와 테스트, `e2e/tests/` 전체를 읽었다. 워크트리 브랜치를 `feat/97-works-list-screen`으로 바꿨다(`origin/main` 1bd292d 위).
