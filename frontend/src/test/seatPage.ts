import { screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { expect } from 'vitest';
import type { PerformanceDetail, Seat, SeatStatus } from '../api/types';
import { saveAccessToken } from '../auth/tokenStorage';
import { aPerformanceDetail, aSeat } from './data';
import { eventSources } from './eventSource';
import {
  HOLDS_PATH,
  PERFORMANCE_DETAIL_PATH,
  performanceDetailHandler,
  queueHandlers,
  type HoldRequestBody,
  type QueueRequestRecord,
  type QueueResponses,
} from './handlers';
import { renderApp } from './renderApp';
import { server } from './server';

// 좌석 선택 화면(spec 7.2) 테스트 도우미. SeatSelectPage.test.tsx와 SeatSelectPage.realtime.test.tsx가 함께 쓴다.

export const SEAT_PAGE_PATH = '/performances/7';

/**
 * 2줄 6칸 배치. 3번째 칸이 통로라, 통로 오른쪽 좌석(A3~A5, B3~B5)은 표시 번호보다 한 칸 오른쪽(4~6번째 칸)에 있다.
 * 기본 상태: B3은 선점됨(HELD), B4는 판매됨(SOLD), 나머지는 선택 가능. id는 A1=101…A5=105, B1=201…B5=205.
 */
export function layout(statuses: Record<string, SeatStatus> = {}): Seat[] {
  const defaults: Record<string, SeatStatus> = { B3: 'HELD', B4: 'SOLD' };
  return ['A', 'B'].flatMap((row, rowIndex) =>
    [1, 2, 3, 4, 5].map((number) => {
      const name = `${row}${number}`;
      return aSeat({
        id: seatId(name),
        row,
        number,
        gridRow: rowIndex + 1,
        gridColumn: number <= 2 ? number : number + 1,
        status: statuses[name] ?? defaults[name] ?? 'AVAILABLE',
      });
    }),
  );
}

/** layout()의 좌석 id. 예: A3 → 103, B1 → 201 */
export function seatId(name: string): number {
  return (name.charCodeAt(0) - 'A'.charCodeAt(0) + 1) * 100 + Number(name.slice(1));
}

export function detail(overrides: Partial<PerformanceDetail> = {}): PerformanceDetail {
  return aPerformanceDetail({
    id: 7,
    title: '한여름 밤의 꿈',
    venue: '혜화 소극장',
    startsAt: '2027-01-15T15:30:00Z',
    price: 30000,
    seats: layout(),
    ...overrides,
  });
}

/** 화면 본문(main). 공통 헤더의 메뉴와 섞이지 않게 여기서 찾는다. */
export function page() {
  return within(screen.getByRole('main'));
}

export function seat(name: string) {
  return page().getByRole('button', { name });
}

export function submitButton() {
  return page().getByRole('button', { name: '좌석 선택 완료' });
}

export function expectSummary(seats: string, total: string) {
  expect(page().getByText(/^선택한 좌석 /)).toHaveTextContent(`선택한 좌석 ${seats}`);
  expect(page().getByText(/^합계 /)).toHaveTextContent(`합계 ${total}`);
}

/** 응답을 테스트가 풀 때까지 붙잡아 두는 약속. */
export function gate() {
  let open!: () => void;
  const opened = new Promise<void>((resolve) => (open = resolve));
  return { open, opened };
}

/**
 * 대기열(spec 6.17)을 responses로 응답하고 받은 요청을 쌓는다. 기본은 줄 서기가 바로 입장(ADMITTED), 나가기가 204다.
 * 좌석 선택 화면은 공연 상세를 받은 뒤 줄을 서야 배치도를 그리므로(R13), 좌석 선택 화면 테스트 파일은 beforeEach에서 기본값으로 부르고
 * 다른 응답이 필요한 테스트는 다시 부른다(나중에 더한 핸들러가 먼저 쓰인다).
 */
export function queueServer(responses: QueueResponses = {}) {
  const requests: QueueRequestRecord[] = [];
  server.use(...queueHandlers(responses, requests));
  return {
    requests,
    count: (method: QueueRequestRecord['method']) => requests.filter((request) => request.method === method).length,
  };
}

/** 토큰을 저장하고 좌석 선택 화면을 열어 좌석이 그려질 때까지 기다린다. 대기열은 queueServer로 따로 둔다. */
export async function openPage(performance: PerformanceDetail = detail(), options: Parameters<typeof renderApp>[1] = {}) {
  saveAccessToken('token-1');
  server.use(performanceDetailHandler(performance));
  const rendered = renderApp(SEAT_PAGE_PATH, options);
  await page().findByRole('button', { name: 'A1 선택 가능' });
  // 입장하면 배치도와 함께 좌석 알림 연결을 켠다. 연결은 그린 뒤의 effect에서 만들므로 그때까지 기다린다(대기열, #156).
  await waitFor(() => expect(eventSources().length).toBeGreaterThan(0));
  return rendered;
}

/** POST /api/holds를 respond로 응답하고 받은 본문을 쌓는다. */
export function holdHandler(respond: () => Response | Promise<Response>) {
  const requests: HoldRequestBody[] = [];
  server.use(
    http.post(HOLDS_PATH, async ({ request }) => {
      requests.push((await request.json()) as HoldRequestBody);
      return respond();
    }),
  );
  return requests;
}

/** 공연 상세 요청을 차례로 responses로 응답한다(마지막 응답을 되풀이). 받은 요청 수를 센다. */
export function detailSequence(...responses: Array<() => Response | Promise<Response>>) {
  const calls = { count: 0 };
  server.use(
    http.get(PERFORMANCE_DETAIL_PATH, () => {
      const respond = responses[Math.min(calls.count, responses.length - 1)];
      calls.count += 1;
      return respond();
    }),
  );
  return calls;
}

/** 공연 상세 200 응답 */
export function detailResponse(overrides: Partial<PerformanceDetail> = {}) {
  return () => HttpResponse.json(detail(overrides));
}
