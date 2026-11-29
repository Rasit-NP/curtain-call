# #104 예매 취소 API와 예매 상세 API(R9): 모의 환불, 예매번호, 좌석 제약 다시 설계, 새 오류 코드

- 기간: 2026-11-29 ~
- Issue: [#104](https://github.com/Rasit-NP/curtain-call/issues/104), PR: (만든 뒤 적는다)
- 짝 Issue: [#105](https://github.com/Rasit-NP/curtain-call/issues/105)(예매 상세 화면과 취소, 다른 워크트리 세션에서 동시에 진행. 이 PR이 먼저 병합된다)
- 관련 결정: 명세 Issue #102의 [0360](../decisions/0360-reservation-cancel-adopted.md)(사람), [0361](../decisions/0361-cancel-locking.md)~[0363](../decisions/0363-r9-test-matrix.md)(에이전트).
  기존 [0100](../decisions/0100-hold-concurrency-v2.md), [0143](../decisions/0143-payment-concurrency-test-latch.md), [0201](../decisions/0201-pit-target-classes.md)·[0274](../decisions/0274-pit-targets-r8.md)를 따른다

## 배경

- 로드맵 2(#64)의 5단계(예매 취소) 중 백엔드 항목이다. 명세 Issue #102(PR #103)가 새 규칙 R9, 취소·예매 상세 API, 상태 전이, 잠금 순서를 정했다.
- 지금은 예매를 취소할 수 없다. DB도 좌석 하나가 예매 하나에만 들어가게 막고 있어(V4의 `uk_reservation_seats_seat`) 취소한 좌석을 다시 팔 수 없다.
- Issue의 '아직 정하지 않은 정책'은 없다. 새 마이그레이션의 모양, 예매번호를 만드는 방법, 모의 환불 인터페이스의 자리, 뮤테이션 측정 대상은 에이전트가 정한다.

## 진행

1. Issue #104, 루트·`backend/`·`load/`의 `CLAUDE.md`, 결정 0100·0143·0201·0274·0360~0363, 명세 2.1~2.4·5·6.7~6.8·6.13·6.14·7.6, 대응표의 R9 절과 #102 행,
   예매·결제·선점 코드와 테스트, 운영 마이그레이션 순서 테스트(`ProdMigrationOrderTest`), k6 정확성 검사(`load/check.js`)를 읽었다. 브랜치를 `feat/104-reservation-cancel`로 바꿨다.
