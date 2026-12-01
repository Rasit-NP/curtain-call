# 0510. README에 '개발 과정' 절을 둔다: 검증 하네스, 결함을 찾아 고친 사례 2~3개, 측정 결과 요약 표, 문서 안내. 자세한 내용은 링크로 넘긴다

- 상태: 채택
- 날짜: 2026-12-01
- 결정한 사람: 사람(로드맵 [#64](https://github.com/Rasit-NP/curtain-call/issues/64) 7단계의 Issue 초안을 메인 세션에서 승인하며 정함. Issue [#131](https://github.com/Rasit-NP/curtain-call/issues/131) '이미 정한 정책')
- 관련: Issue [#131](https://github.com/Rasit-NP/curtain-call/issues/131), [#130](https://github.com/Rasit-NP/curtain-call/issues/130)(측정값), 결정 [0170](0170-readme-korean-only.md),
  [0172](0172-readme-scope-run-first.md)(이 결정이 대체), [0511](0511-readme-screenshots-131.md), [0512](0512-readme-content-131.md)

## 결정

- 루트 `README.md`에 '개발 과정' 절을 둔다. 넣는 것:
  - 검증 하네스: `scripts/verify.sh`, Stop 훅, CI·CD
  - 에이전트가 결함을 찾아 고친 사례 2~3개와 `docs/agent-log.md` 링크
  - 측정 결과 요약 표(뮤테이션 테스트 점수, k6 정합성·처리량)와 두 보고서 링크. 값은 #130이 보고서에 적은 값을 옮긴다.
  - 문서 안내(`docs/spec.md`, `docs/test-matrix.md`, `docs/agent-log.md`, `docs/history/`, `docs/decisions/`, 두 보고서)
- 자세한 내용은 README에 옮겨 적지 않고 링크로 넘긴다.
- 결정 0172의 '지금 넣지 않는 것' 중 에이전트 개발 방식과 `docs/` 안내는 이제 넣는다. 0172가 '우선'이라 하고 마감 전 마무리 단계에서 다시 정하기로 한 범위를 여기서 정했다.
- 소개와 '주요 기능'에 새 기능(작품 화면과 남은 좌석 수, 예매 취소와 예매 상세, 선물하기, 좌석 실시간 반영)을 적는 것과, '바로 써 보기'에 혼자 확인하는 방법을 더하는 것도 같은 Issue 초안에서 정했다.

## 근거

- 공모전은 에이전트가 테스트 결과를 보고 스스로 분석·수정·재검증하는 개발 과정도 평가한다. README에는 그 과정을 남긴 문서로 가는 입구가 없었다.
- 마감 전 새 기능이 끝나 0172의 걱정(곧 바뀌어 다시 고쳐야 함)이 줄었다.

## 고려했지만 고르지 않은 것

- 개발 과정을 별도 문서에 쓰고 README에는 링크만 두기: 처음 보는 사람이 링크를 따라가지 않으면 과정이 보이지 않는다.
- README에 넣지 않기: 평가 대상인 개발 과정의 입구가 없다.

## 적용과 남은 점

- 측정값은 #130(PR #134)이 병합된 뒤 main을 받아 두 보고서의 '7단계 재측정' 값으로 채웠다(부하 테스트는 CI 표준 러너 값).
