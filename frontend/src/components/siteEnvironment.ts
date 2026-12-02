/**
 * 이 화면을 내준 서버가 스테이징 서버인지(Issue #143, spec 7.5·7.9).
 * 운영 웹 서버(Caddy)가 index.html의 <meta name="curtaincall-environment">를 서버 .env의 CURTAINCALL_ENVIRONMENT 값으로 채운다.
 * 운영과 스테이징은 같은 웹 이미지라 빌드할 때 정하지 않고, 화면을 그릴 때 읽는다. 개발 서버·E2E·단위 테스트는 채우지 않아 스테이징이 아니다.
 */
export function isStagingSite(): boolean {
  return document.querySelector('meta[name="curtaincall-environment"]')?.getAttribute('content') === 'staging';
}
