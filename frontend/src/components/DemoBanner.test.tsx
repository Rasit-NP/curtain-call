import { screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { saveAccessToken } from '../auth/tokenStorage';
import { aHold, aPerformanceDetail } from '../test/data';
import { holdHandler, performanceDetailHandler, performancesHandler, reservationsHandler } from '../test/handlers';
import { renderApp } from '../test/renderApp';
import { server } from '../test/server';

const BANNER_TEXT = '시연용 서비스입니다. 실제 결제는 이루어지지 않습니다.';

function banner() {
  return screen.getByRole('region', { name: '시연 안내' });
}

/** a가 문서에서 b보다 앞에 있는지 */
function precedes(a: Element, b: Element): boolean {
  return (a.compareDocumentPosition(b) & Node.DOCUMENT_POSITION_FOLLOWING) !== 0;
}

describe('시연 안내 배너', () => {
  it.each([
    ['공연 목록', '/', '공연 목록'],
    ['로그인', '/login', '로그인'],
    ['좌석 선택', '/performances/7', '좌석 선택'],
    ['결제', '/holds/31', '결제'],
    ['내 예매', '/reservations', '내 예매'],
  ])('%s 화면 맨 위(공통 헤더 위)에 한 줄 문구를 보여 준다', async (_name, path, title) => {
    saveAccessToken('token-1');
    server.use(
      performancesHandler([]),
      performanceDetailHandler(aPerformanceDetail({ id: 7 })),
      holdHandler(aHold({ id: 31 })),
      reservationsHandler([]),
    );

    renderApp(path);

    await screen.findByRole('heading', { level: 1, name: title });
    expect(banner()).toHaveTextContent(BANNER_TEXT);
    expect(precedes(banner(), screen.getByRole('banner'))).toBe(true);
    expect(precedes(banner(), screen.getByRole('main'))).toBe(true);
  });

  it('로그인하지 않아 로그인 화면으로 보낸 뒤에도 보인다', async () => {
    renderApp('/reservations');

    await screen.findByRole('heading', { level: 1, name: '로그인' });
    expect(banner()).toHaveTextContent(BANNER_TEXT);
  });

  it('없는 경로라 라우터의 오류 화면이 그려져도(공통 헤더 없음) 보인다', async () => {
    // 라우터의 기본 오류 화면은 개발용 안내를 console.error로도 남긴다. 이 테스트에서는 기대한 출력이라 감춘다.
    vi.spyOn(console, 'error').mockImplementation(() => {});
    vi.spyOn(console, 'warn').mockImplementation(() => {});

    renderApp('/no-such-page');

    expect(await screen.findByText(/404/)).toBeInTheDocument();
    expect(screen.queryByRole('banner')).not.toBeInTheDocument();
    expect(banner()).toHaveTextContent(BANNER_TEXT);
  });
});
