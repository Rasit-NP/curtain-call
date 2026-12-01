import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { worksHandler } from '../test/handlers';
import { renderApp } from '../test/renderApp';
import { server } from '../test/server';

const STAGING_TEXT = '개발 중인 테스트 서버입니다. 데이터가 초기화될 수 있습니다.';
const PRODUCTION_URL = 'https://curtain-call.cloud/';

/**
 * 운영 웹 서버(Caddy)가 index.html의 <meta name="curtaincall-environment">에 서버 종류를 채운다(spec 7.9).
 * 테스트는 그 결과를 흉내 내 문서 머리에 둔다. 개발 서버와 E2E에서는 채우지 않은 틀 그대로다.
 */
function setSiteEnvironment(content: string) {
  const meta = document.createElement('meta');
  meta.name = 'curtaincall-environment';
  meta.content = content;
  document.head.append(meta);
}

function stagingBanner() {
  return screen.queryByRole('region', { name: '테스트 서버 안내' });
}

/** a가 문서에서 b보다 앞에 있는지 */
function precedes(a: Element, b: Element): boolean {
  return (a.compareDocumentPosition(b) & Node.DOCUMENT_POSITION_FOLLOWING) !== 0;
}

afterEach(() => {
  document.head.querySelectorAll('meta[name="curtaincall-environment"]').forEach((meta) => meta.remove());
});

describe('스테이징 안내 배너', () => {
  it('스테이징 서버면 모든 화면 맨 위(시연 안내 위)에 테스트 서버 안내와 운영 사이트 링크를 보여 준다', async () => {
    setSiteEnvironment('staging');
    server.use(worksHandler([]));

    renderApp('/');

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    const banner = stagingBanner();
    expect(banner).not.toBeNull();
    expect(banner).toHaveTextContent(STAGING_TEXT);
    const link = screen.getByRole('link', { name: '실제 서비스로 가기' });
    expect(link).toHaveAttribute('href', PRODUCTION_URL);
    expect(banner).toContainElement(link);
    // 시연 안내는 운영과 같게 그대로 둔다. 스테이징 안내는 그 위, 공통 헤더보다 앞이다.
    const demo = screen.getByRole('region', { name: '시연 안내' });
    expect(demo).toHaveTextContent('시연용 서비스입니다. 실제 결제는 이루어지지 않습니다.');
    expect(precedes(banner!, demo)).toBe(true);
    expect(precedes(banner!, screen.getByRole('banner'))).toBe(true);
  });

  it('스테이징 서버면 라우터의 오류 화면(없는 경로)에도 보인다', async () => {
    setSiteEnvironment('staging');
    vi.spyOn(console, 'error').mockImplementation(() => {});
    vi.spyOn(console, 'warn').mockImplementation(() => {});

    renderApp('/no-such-page');

    expect(await screen.findByText(/404/)).toBeInTheDocument();
    expect(stagingBanner()).toHaveTextContent(STAGING_TEXT);
  });

  it.each([
    ['운영 서버(production)', 'production'],
    ['개발 서버·E2E(웹 서버가 채우지 않은 틀)', '{{env `CURTAINCALL_ENVIRONMENT`}}'],
    ['값이 빈 경우', ''],
    ['대소문자가 다른 값', 'STAGING'],
  ])('%s면 보이지 않고 시연 안내만 있다', async (_name, content) => {
    setSiteEnvironment(content);
    server.use(worksHandler([]));

    renderApp('/');

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    expect(stagingBanner()).toBeNull();
    expect(screen.queryByRole('link', { name: '실제 서비스로 가기' })).toBeNull();
    expect(screen.getByRole('region', { name: '시연 안내' })).toBeInTheDocument();
  });

  it('서버 종류 표시가 없는 문서(단위 테스트의 기본)에서는 보이지 않는다', async () => {
    server.use(worksHandler([]));

    renderApp('/');

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    expect(stagingBanner()).toBeNull();
  });

  it('index.html에 웹 서버가 서버 종류를 채울 자리(<meta name="curtaincall-environment">)가 있다', () => {
    // 운영 웹 서버(Caddy templates)가 이 자리를 CURTAINCALL_ENVIRONMENT 값으로 바꾼다(frontend/Caddyfile, check-image.sh가 확인).
    const html = readFileSync(join(import.meta.dirname, '..', '..', 'index.html'), 'utf8');
    expect(html).toContain('<meta name="curtaincall-environment" content="{{env `CURTAINCALL_ENVIRONMENT`}}" />');
  });
});
