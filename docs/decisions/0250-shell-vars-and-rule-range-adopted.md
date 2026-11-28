# 0250. 셸 변수 표기 실수를 환경 개선 chore로 고치고, 루트 CLAUDE.md는 규칙 번호 범위(R1~R6)를 적지 않고 '비즈니스 규칙'을 가리킨다

- 상태: 채택
- 날짜: 2026-11-29
- 결정한 사람: 사람(2026-11-29 메인 세션. Issue #79 '이미 정한 정책')
- 관련: Issue [#79](https://github.com/Rasit-NP/curtain-call/issues/79), [#74](https://github.com/Rasit-NP/curtain-call/issues/74)(첫 번째 실수),
  [#73](https://github.com/Rasit-NP/curtain-call/issues/73)(R7), 결정 [0244](0244-deploy-pipeline-impl.md), [0251](0251-shell-vars-check-impl.md)

## 결정

- macOS 기본 bash 3.2에서 한글 바로 앞의 변수가 깨지는 실수(#74에 이어 두 번째)를 루트 `CLAUDE.md` '환경 개선'에 따라 `chore` Issue로 고친다.
- 루트 `CLAUDE.md`의 'R1~R6' 세 곳('정책 결정', '테스트 원칙', '리뷰' 표)은 번호 범위를 적지 않고 '비즈니스 규칙'을 가리키게 고친다.

## 근거

- R7(#73)이 생겼는데 세 곳이 'R1~R6'으로 남아, R7에는 '모호하면 묻기', '되돌림 확인', `high` 리뷰가 글자로는 걸리지 않았다.
- 번호 범위를 적지 않으면 R8(회원가입)이 생겨도 다시 고치지 않는다.

## 고려했지만 고르지 않은 것

메인 세션에서 다뤘다. 이 Issue 세션에서는 다시 고르지 않았다.

## 적용과 남은 점

- 규칙 문장과 하네스 검사는 결정 [0251](0251-shell-vars-check-impl.md).
- 세 곳은 '위 '비즈니스 규칙'이 모호하거나', '위 '비즈니스 규칙'의 테스트는', ''비즈니스 규칙' 구현'으로 고쳤다. 다른 문장은 바꾸지 않았다.
- `.github/pull_request_template.md`의 두 곳(관련 규칙, 되돌림 확인 안내)에도 'R1~R6'이 남아 있다. 이 Issue의 범위(루트 `CLAUDE.md` 세 곳) 밖이라 고치지 않았다.
