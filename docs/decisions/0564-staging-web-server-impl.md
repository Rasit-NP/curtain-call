# 0564. 스테이징 표시와 검색 노출 막기는 서버에서 정한다: 웹 이미지 하나에 서버 종류 CURTAINCALL_ENVIRONMENT, index.html의 meta는 Caddy templates로, 검색은 X-Robots-Tag 헤더로

- 상태: 에이전트 결정
- 날짜: 2026-12-02
- 결정한 사람: 사람이 정한 것(0554, 0560): 스테이징에서만 테스트 서버 안내와 검색 노출 막기, 운영은 그대로, 안내의 문구·모양·링크.
  에이전트가 정한 것(Issue #143 '에이전트가 정하는 것'): 스테이징에서만 켜는 방식, 검색 노출 막는 방법, 색 값
- 관련: Issue [#143](https://github.com/Rasit-NP/curtain-call/issues/143), 결정 [0220](0220-deploy-prep-frontend-adopted.md), [0222](0222-frontend-deploy-prep-recommended.md), [0223](0223-frontend-image-impl.md),
  [0244](0244-deploy-pipeline-impl.md), [0554](0554-staging-server.md), [0560](0560-staging-banner-adopted.md), [0563](0563-staging-deploy-impl.md)

## 결정

- **서버에서 정한다**: 운영과 스테이징은 같은 웹 이미지를 쓴다. 웹 컨테이너의 환경변수 `CURTAINCALL_ENVIRONMENT`(이미지 기본 production, 서버 `.env`에서 운영 Compose가 넘김)가 서버 종류다.
- **화면에 알리는 법**: `index.html`에 `` <meta name="curtaincall-environment" content="{{env `CURTAINCALL_ENVIRONMENT`}}" /> ``를 두고, Caddy가 index.html을 줄 때 `templates`(HTML만)로 값을 채운다.
  화면(`src/components/siteEnvironment.ts`)은 그 값이 정확히 `staging`일 때만 스테이징 안내 배너를 그린다. 개발 서버·E2E는 채우지 않은 틀 그대로라 스테이징이 아니다.
- **검색 노출 막기**: `staging`이면 Caddy가 모든 응답(화면, 산출물, 포스터, API, 404·502)에 `X-Robots-Tag: noindex, nofollow`를 하나 붙인다. 조건은 Caddyfile을 읽을 때 환경변수로 정해진다.
  `robots.txt`는 두지 않는다.
- **색**: `--color-staging: #f5a524`(주황 바탕), `--color-on-staging: #241f20`(글자·링크, 시연 안내의 어두운 색과 같음). 링크는 밑줄과 semibold로 구별한다.
- **확인**: 프론트엔드 테스트(`StagingBanner.test.tsx`: 스테이징일 때만, 위치, 링크, 다른 값들, index.html의 자리), 토큰 대비 검사, 이미지 확인 스크립트(기본은 운영 그대로, staging이면 meta와 헤더),
  배포 스크립트의 공개 주소 확인(0563).

## 근거

- **빌드가 아니라 서버**: 이미지 태그는 폴더 트리 해시라(0244) 같은 코드면 같은 이미지가 두 서버에 간다. 빌드 때 표시를 넣으면 스테이징에서 본 이미지와 운영 이미지가 달라진다.
- **meta + templates**: 화면이 뜨는 순간 바로 알 수 있어 띠가 늦게 나타나 화면이 밀리지 않는다(따로 요청해 받는 방식은 한 번 더 기다린다). 배포 스크립트가 `curl` 한 번으로 화면 종류를 확인할 수도 있다.
  주소(`staging.`)로 짐작하는 방식보다 서버 설정이 바뀌면 표시도 함께 바뀌어 어긋나지 않는다. templates는 빌드한 index.html 한 파일에만 쓰고 사용자 입력이 들어가지 않는다.
- **X-Robots-Tag만**: Google 문서에 따르면 `robots.txt`로 수집을 막으면 검색 엔진이 페이지의 `noindex`를 읽지 못해, 다른 곳에 걸린 링크로 주소만 검색 결과에 남을 수 있다.
  헤더는 HTML이 아닌 응답(포스터, API)에도 붙는다.
- **색**: 경고 느낌의 주황은 강조색(버건디)·오류색(주황빛 빨강)과 겹치지 않고, 어두운 글자와 대비가 넉넉하다(토큰 검사가 4.5:1 이상을 본다).

## 고려했지만 고르지 않은 것

- 화면이 주소(`location.hostname`이 `staging.`으로 시작)로 판단: 단순하지만 서버 설정과 따로 놀고, 운영 Compose·서버 준비 스크립트의 서버 종류와 이어지지 않는다.
- Caddy가 `/environment.js` 같은 파일을 따로 내주기: 요청이 하나 늘고, 개발 서버에서는 404가 난다.
- `robots.txt`의 `Disallow: /`를 함께: 위 근거대로 `noindex`를 가린다.
- HTML `<meta name="robots">`: HTML에만 붙어 포스터·API는 막지 못한다.

## 적용과 남은 점

- 이미지 확인 스크립트(`frontend/scripts/check-image.sh`)로 templates가 압축(gzip)·캐시 설정과 함께 동작하는 것을 확인했다(진행 기록 #143).
- 운영에 나가면 index.html의 meta가 `production`으로 채워진다. 화면은 그대로다.
