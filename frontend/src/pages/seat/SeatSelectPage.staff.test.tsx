import { screen, waitFor } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { saveAccessToken } from '../../auth/tokenStorage';
import { eventSources } from '../../test/eventSource';
import { performanceDetailHandler } from '../../test/handlers';
import { renderApp } from '../../test/renderApp';
import { detail, page, SEAT_PAGE_PATH } from '../../test/seatPage';
import { server, settleRequests } from '../../test/server';

// 직원 계정의 좌석 선택 화면(spec 7.2, 3.4, R6). 직원은 예매하지 않으므로 줄 서기(6.17)를 보내지 않는다.
// 대기열 핸들러를 두지 않아, 줄 서기·순서 확인·나가기를 보내면 '핸들러 없는 요청'으로 테스트가 실패한다(lifecycle.ts).

const STAFF_NOTICE = '직원 계정으로는 예매할 수 없습니다.';

describe('좌석 선택 화면: 직원 계정(R6)', () => {
  it('R6: 직원이면 줄을 서지 않고 공연 정보 아래 배치도·요약 자리에 안내만 보여 준다', async () => {
    saveAccessToken('token-1', '입장 직원', true);
    server.use(performanceDetailHandler(detail()));

    renderApp(SEAT_PAGE_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent(STAFF_NOTICE);
    expect(page().getByRole('heading', { level: 1, name: '좌석 선택' })).toBeInTheDocument();
    expect(page().getByText('한여름 밤의 꿈')).toBeInTheDocument();
    // 배치도·요약·대기 표시·좌석 알림이 없다.
    expect(page().queryByRole('button', { name: /선택 가능/ })).not.toBeInTheDocument();
    expect(page().queryByRole('button', { name: '좌석 선택 완료' })).not.toBeInTheDocument();
    expect(page().queryByText('입장을 기다리고 있습니다')).not.toBeInTheDocument();
    expect(page().queryByText('입장 후 5분 안에 좌석을 선택해 주세요.')).not.toBeInTheDocument();
    await settleRequests();
    expect(eventSources()).toHaveLength(0);
  });

  it('R6: 직원이 화면을 떠나도 나가기(DELETE)를 보내지 않는다', async () => {
    saveAccessToken('token-1', '입장 직원', true);
    server.use(performanceDetailHandler(detail()));
    const { router } = renderApp(SEAT_PAGE_PATH);
    await page().findByRole('alert');

    await router.navigate('/login');

    await waitFor(() => expect(screen.queryByText(STAFF_NOTICE)).not.toBeInTheDocument());
    // 핸들러 없는 DELETE가 나가면 lifecycle이 이 테스트를 실패로 만든다.
    await settleRequests();
  });
});
