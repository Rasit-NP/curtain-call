# #121 좌석 선택 화면의 실시간 반영(R11): 좌석 알림 연결과 맞추기, 잡힘 안내, 끊김 안내, 다시 연결, 운영 웹 서버 설정

- 기간: 2026-11-30 ~
- Issue: [#121](https://github.com/Rasit-NP/curtain-call/issues/121), PR: 만드는 중
- 관련 결정: 사람이 정한 [0440](../decisions/0440-realtime-seats-adopted.md)(R11 정책·문구, #118 세션의 11·12번 포함), #118의 에이전트 결정 [0442](../decisions/0442-seat-event-screen.md)(화면의 연결·순서·다시 연결·프록시)·[0443](../decisions/0443-r11-test-matrix.md)(대응표),
  기존 [0080](../decisions/0080-frontend-seat-selection-human.md)~[0082](../decisions/0082-frontend-seat-selection-impl.md)(좌석 선택 화면), [0132](../decisions/0132-frontend-late-responses-and-auth-notice.md)(늦게 온 응답), [0223](../decisions/0223-frontend-image-impl.md)(운영 웹 이미지)

## 배경

- 로드맵 2 #64 6단계(좌석 실시간 반영)의 프론트엔드 항목이다. 명세 Issue #118(PR #119)이 화면을 정했다(명세 2.4·6.16·7.2·7.6·7.9).
- 지금 좌석 선택 화면은 열 때 한 번, 그리고 `409 SEAT_ALREADY_HELD` 뒤에만 좌석을 불러온다. 다른 사람이 잡은 좌석은 '좌석 선택 완료'를 눌러야 안다.
  이 Issue는 좌석 알림(6.16)에 연결해 다른 사람의 선점·해제·결제·취소와 만료를 새로 고침 없이 배치도에 반영하고, 고른 좌석이 잡히면 안내하며, 끊기면 다시 연결하며 안내한다.
- 백엔드 Issue #120(좌석 알림 API)과 별도 워크트리 세션에서 동시에 진행한다. 개발하는 동안에는 흉내 EventSource(jsdom에는 없다)와 MSW로 명세 6.3·6.16을 흉내 낸다.
  PR은 #120이 병합된 뒤 main을 받아 전체 검증(E2E 포함)을 통과시키고 만든다. 알림 API가 없는 서버에 이 화면만 배포되면 좌석 화면마다 끊김 안내가 뜨기 때문이다.

## 진행

1. Issue #121, 루트·`frontend/`·`e2e/` `CLAUDE.md`, 결정 0440~0443·0080~0082·0132·0223, 명세 2.4·5장·6.3·6.16·7.2·7.5·7.6·7.9, 대응표의 R6·R7·R11 절과 규칙 밖 명세 동작,
   좌석 선택 화면 코드와 테스트, 운영 웹 서버 설정(`Caddyfile`)과 확인 스크립트, E2E 시나리오 2를 읽었다. 브랜치를 `feat/121-seat-realtime-screen`으로 만들었다(`origin/main` 0f9f89f 위).
   공유 노트 폴더는 비어 있었고, 결정 번호는 0460번대를 쓴다고 남겼다. 이때 #120은 PR이 없었다.
