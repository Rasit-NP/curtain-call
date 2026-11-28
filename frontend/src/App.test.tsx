import { render, screen } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { describe, expect, it } from 'vitest';
import { App } from './App';
import { routes } from './routes';
import { performancesHandler } from './test/handlers';
import { server } from './test/server';

describe('라우터', () => {
  it('첫 화면 경로(/)에서 오류 없이 공통 레이아웃을 그린다', () => {
    // 첫 화면(공연 목록)이 부르는 API
    server.use(performancesHandler([]));
    const router = createMemoryRouter(routes, { initialEntries: ['/'] });

    render(<RouterProvider router={router} />);

    expect(screen.getByRole('main')).toBeInTheDocument();
  });

  it('실제 앱(App)은 시연 안내 배너를 공통 헤더 위에 그린다', async () => {
    server.use(performancesHandler([]));

    render(<App />);

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    const banner = screen.getByRole('region', { name: '시연 안내' });
    expect(banner).toHaveTextContent('시연용 서비스입니다. 실제 결제는 이루어지지 않습니다.');
    expect(banner.compareDocumentPosition(screen.getByRole('banner')) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it('/login 경로에서 로그인 화면을 그린다', () => {
    const router = createMemoryRouter(routes, { initialEntries: ['/login'] });

    render(<RouterProvider router={router} />);

    expect(screen.getByRole('button', { name: '로그인' })).toBeInTheDocument();
  });
});
