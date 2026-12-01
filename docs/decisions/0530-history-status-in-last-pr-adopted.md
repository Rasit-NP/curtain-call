# 0530. 진행 기록 목차의 상태는 Issue의 마지막 PR에서 '완료'로 쓴다. 정리 Issue로 몰아서 고치지 않는다

- 상태: 채택
- 날짜: 2026-12-01
- 결정한 사람: 사람(2026-12-01 메인 세션의 질문에 '추천대로'로 답함. Issue [#136](https://github.com/Rasit-NP/curtain-call/issues/136) '이미 정한 정책')
- 관련: Issue [#136](https://github.com/Rasit-NP/curtain-call/issues/136), [#39](https://github.com/Rasit-NP/curtain-call/issues/39)·[#46](https://github.com/Rasit-NP/curtain-call/issues/46)·[#61](https://github.com/Rasit-NP/curtain-call/issues/61)(예전의 정리 방식), 결정 [0534](0534-pre-submission-check-impl.md)

## 결정

- Issue의 마지막 PR에서 진행 기록 목차(`docs/history/README.md`)의 자기 줄을 '완료'로 쓴다. 목차 줄은 PR이 병합돼야 main에 들어가므로 병합되면 맞는 값이 된다.
- PR이 여러 개라 병합 뒤에도 일이 남는 Issue만 '진행 중'으로 둔다.
- 지금처럼 가끔 정리 Issue로 몰아서 고치는 방식(#39·#46·#61)은 그만둔다. 이번 #136의 38줄 정리가 마지막이다.

## 근거

- 진행 기록은 PR 안에서, 병합 전에 쓴다. 그래서 '진행 중'으로 쓴 줄은 병합 뒤에도 그대로 남았다. 2026-12-01에는 닫힌 Issue 38개가 '진행 중'이었다.
- PR이 병합되지 않으면 목차 줄도 main에 들어가지 않으므로, 병합 전에 '완료'로 써도 main에서 틀린 값이 되는 때가 없다.

## 고려했지만 고르지 않은 것

- 지금처럼 정리 Issue로 몰아서 고치기: 정리 사이에는 목차가 틀린 채로 남고, 정리할 때마다 수십 줄을 다시 확인해야 한다.
- 병합 뒤 main에 바로 커밋해 고치기: main에 직접 커밋하지 않는다(루트 `CLAUDE.md` '작업 흐름' 8번).

## 적용과 남은 점

- 루트 `CLAUDE.md` '문서화' 6번과 `docs/history/README.md` '쓰는 법'에 적었다. '결과'에도 병합 전에만 맞는 문장을 쓰지 않는다는 줄을 함께 더했다(결정 0534).
- 이 Issue의 줄도 이 규칙대로 '완료'로 썼다.
