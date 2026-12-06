# 0714. 수동 실행 워크플로 `Mutation`의 시간 제한을 늘린다: verify.sh mutation 단계 40 → 60분, 잡 45 → 65분

- 상태: 채택
- 날짜: 2026-12-07
- 결정한 사람: 사람(Issue #175 리뷰 중 메인 세션이 물어 사람이 정함)
- 관련: Issue [#175](https://github.com/Rasit-NP/curtain-call/issues/175), 결정 [0202](0202-pit-when-to-run.md)(뮤테이션은 수동 실행), [0712](0712-check-in-tests-and-pit-targets.md)(뮤테이션 대상 35개),
  [0711](0711-k6-check-in-round-design.md)의 7번(CI·CD verify 시간 제한), `docs/mutation-testing.md`

## 결정

1. `.github/workflows/mutation.yml`의 `verify.sh mutation` 단계 `timeout-minutes`를 40에서 60으로, 잡 `timeout-minutes`를 45에서 65로 늘린다.
2. 단계 제한은 잡 제한보다 5분 짧게 두어, 단계가 시간 초과로 끝나도 요약과 산출물 단계가 돈다(#136의 방식 그대로).
3. 이 PR을 푸시한 뒤 이 브랜치에서 워크플로를 한 번 돌려, 새 제한 안에 끝나는지와 고친 코드의 점수를 함께 확인한다. 러너의 시간·점수·새로 남은 변이는 `docs/mutation-testing.md`에 적는다.

## 근거

- 입장 처리(#175)로 뮤테이션 대상이 30개에서 35개가 되어 이 Mac의 측정이 21분(#155)에서 32분으로 늘었다.
- #130에서 러너는 로컬의 약 1.3배(로컬 15분 17초, 러너 19분 50초)였다. 같은 비율이면 러너에서 42분 남짓이라 40분 제한을 넘을 수 있다.

## 고려했지만 고르지 않은 것

- 제한을 그대로 두고 대상을 줄이기: 입장 처리의 판정 클래스가 측정에서 빠진다.
- 제한을 그대로 두고 이 Issue에서는 알리기만: 다음 측정이 시간 초과로 끝나 점수를 얻지 못할 수 있다.

## 적용 결과

- 이 브랜치의 실행([47695571132](https://github.com/Rasit-NP/curtain-call/actions/runs/47695571132))에서 verify.sh mutation 단계가 43분 13초(PIT 42분 22초)로 새 제한 안에 끝났다. 예전 40분이면 시간 초과였다.
