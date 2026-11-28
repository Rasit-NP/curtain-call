# #83 회원가입 API와 닉네임(R8), 공연 포스터 주소(posterUrl)

- 기간: 2026-11-29 ~
- Issue: [#83](https://github.com/Rasit-NP/curtain-call/issues/83), PR: (작성 중)
- 관련 결정: (작성 중)

## 배경

로드맵 2 [#64](https://github.com/Rasit-NP/curtain-call/issues/64)의 3단계(회원가입과 UI 기반) 중 백엔드 항목이다. 지금까지 사용자 계정은 시드로만 만들었다(명세 2.1).
회원가입은 결정 [0181](../decisions/0181-signup-in-scope.md)로 범위에 넣었지만 세부 정책이 없었고, 2026-11-29 메인 세션에서 사람이 정했다.
공연 목록을 예매 서비스답게 보이도록 작품 포스터도 넣기로 해서, 공연 응답에 포스터 주소(`posterUrl`)를 더한다.

- 프론트엔드 UI 기반 [#84](https://github.com/Rasit-NP/curtain-call/issues/84)가 같은 때 다른 워크트리에서 진행한다. 포스터 SVG 파일은 #84가 `frontend/public/posters/`에 만든다.
  이 Issue가 고치는 프론트엔드 파일은 오류 코드 목록과 문구뿐이다.
- 회원가입 화면과 헤더의 닉네임 표시는 4단계 Issue 몫이다.

## 판단과 근거

### 사람이 정한 것

(작성 중)

### 에이전트가 정한 것

(작성 중)

## 진행

1. 브랜치 `feat/83-signup-nickname-poster`를 최신 `origin/main`(e47150f)에서 시작했다.

## 실패와 수정

(작성 중)

## 결과

(작성 중)

## 배운 점

(작성 중)
