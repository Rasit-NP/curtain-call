# 0531. 뮤테이션 워크플로 시간 제한: PIT 단계 25분 → 40분, 잡 30분 → 45분. PIT 설정은 그대로

- 상태: 채택
- 날짜: 2026-12-01
- 결정한 사람: 사람(2026-12-01 메인 세션의 질문에 '추천대로'로 답함. Issue [#136](https://github.com/Rasit-NP/curtain-call/issues/136) '이미 정한 정책')
- 관련: Issue [#136](https://github.com/Rasit-NP/curtain-call/issues/136), [#130](https://github.com/Rasit-NP/curtain-call/issues/130)(7단계 재측정), 결정 [0200](0200-pit-setup.md), [0202](0202-pit-when-to-run.md), [0500](0500-final-remeasure.md)

## 결정

- `.github/workflows/mutation.yml`의 `verify.sh mutation` 단계 `timeout-minutes`를 40, 잡 `timeout-minutes`를 45로 늘린다.
- PIT 설정(연산자, 스레드 4, 대상, 기준 93%, 결정 0200·0203·0453)은 바꾸지 않는다.

## 근거

- 7단계 재측정(#130, `docs/mutation-testing.md`)에서 러너의 `verify.sh mutation` 단계가 19분 50초였다. 측정 대상이 R11까지 27개 클래스로 늘어 기준선(#69, 3분 남짓) 때의 25분 제한에 여유가 거의 없다.
- 40분이면 러너가 두 배 느려져도 끝난다. 잡 제한을 단계보다 5분 길게 두어, 단계가 시간 제한으로 끊겨도 요약과 리포트 올리기 단계가 돈다(원래 설계와 같다).

## 고려했지만 고르지 않은 것

- 스레드를 늘리거나 대상을 줄여 시간을 줄이기: 점수를 이전 측정과 그대로 비교할 수 없게 된다(결정 0200).

## 적용과 남은 점

- 워크플로 주석의 실행 시간(로컬 3분 30초)도 지금 값으로 고쳤다. `./scripts/verify.sh harness`가 통과했다.
