import { describe, expect, it, vi } from 'vitest';
import { saveAccessToken } from '../auth/tokenStorage';
import { liveEventSource } from '../test/eventSource';
import { connectSeatEvents, type SeatEventHandlers } from './seatEvents';

function handlers() {
  return {
    onOpen: vi.fn(),
    onSeats: vi.fn(),
    onStarted: vi.fn(),
    onError: vi.fn(),
  } satisfies SeatEventHandlers;
}

describe('좌석 알림 API', () => {
  it('GET /api/performances/{id}/seat-events로 연결하고, 주소의 공연 번호를 경로 한 칸으로만 보낸다(/나 ?가 있어도 다른 경로나 쿼리가 되지 않는다)', () => {
    const connection = connectSeatEvents('1/2?x=3', handlers());

    const url = new URL(liveEventSource().url, window.location.href);
    expect(url.origin).toBe(window.location.origin);
    expect(url.pathname).toBe('/api/performances/1%2F2%3Fx%3D3/seat-events');
    expect(url.search).toBe('');
    connection.close();
  });

  it('R6: 저장된 토큰이 있어도 토큰을 붙이지 않는다(주소에 넣지 않고, 쿠키 등 자격 증명도 보내지 않는다)', () => {
    saveAccessToken('token-1');

    const connection = connectSeatEvents('7', handlers());

    const source = liveEventSource();
    expect(source.url).toBe('/api/performances/7/seat-events');
    expect(source.url).not.toContain('token-1');
    expect(source.withCredentials).toBe(false);
    connection.close();
  });

  it('연결이 열리면 알리고, seats 이벤트의 좌석 상태(id, status)를 받은 차례대로 넘긴다', () => {
    const calls = handlers();
    const connection = connectSeatEvents('7', calls);
    const source = liveEventSource();

    source.open();
    source.emit('seats', { seats: [{ id: 102, status: 'HELD' }, { id: 103, status: 'SOLD' }] });
    source.emit('seats', { seats: [{ id: 102, status: 'AVAILABLE' }] });

    expect(calls.onOpen).toHaveBeenCalledTimes(1);
    expect(calls.onSeats.mock.calls).toEqual([
      [[{ id: 102, status: 'HELD' }, { id: 103, status: 'SOLD' }]],
      [[{ id: 102, status: 'AVAILABLE' }]],
    ]);
    expect(calls.onError).not.toHaveBeenCalled();
    connection.close();
  });

  it('started 이벤트(공연 시작, data {})를 알린다', () => {
    const calls = handlers();
    const connection = connectSeatEvents('7', calls);
    const source = liveEventSource();
    source.open();

    source.emit('started', {});

    expect(calls.onStarted).toHaveBeenCalledTimes(1);
    expect(calls.onSeats).not.toHaveBeenCalled();
    connection.close();
  });

  it.each([
    ['열린 연결이 끊김(브라우저가 다시 연결하려 함)', true],
    ['서버가 연결을 거절함(브라우저가 닫음)', false],
  ])('error 이벤트를 알린다: %s', (_name, browserRetries) => {
    const calls = handlers();
    const connection = connectSeatEvents('7', calls);
    const source = liveEventSource();

    source.fail({ browserRetries });

    expect(calls.onError).toHaveBeenCalledTimes(1);
    expect(calls.onOpen).not.toHaveBeenCalled();
    connection.close();
  });

  it.each([
    ['JSON이 아님', 'not json'],
    ['seats가 배열이 아님', { seats: { id: 102, status: 'HELD' } }],
    ['id가 정수가 아님', { seats: [{ id: '102', status: 'HELD' }] }],
    ['명세에 없는 상태', { seats: [{ id: 102, status: 'EXPIRED' }] }],
  ])('seats 이벤트의 내용이 명세(6.16)의 모양이 아니면(%s) 좌석을 넘기지 않고 끊긴 것으로 알린다', (_name, data) => {
    const calls = handlers();
    const connection = connectSeatEvents('7', calls);
    const source = liveEventSource();
    source.open();

    source.emit('seats', data);

    expect(calls.onSeats).not.toHaveBeenCalled();
    expect(calls.onError).toHaveBeenCalledTimes(1);
    connection.close();
  });

  it('이름 없는 이벤트(message)와 주석 줄은 알림이 아니다', () => {
    const calls = handlers();
    const connection = connectSeatEvents('7', calls);
    const source = liveEventSource();
    source.open();

    source.emit('message', { seats: [{ id: 102, status: 'HELD' }] });

    expect(calls.onSeats).not.toHaveBeenCalled();
    expect(calls.onStarted).not.toHaveBeenCalled();
    expect(calls.onError).not.toHaveBeenCalled();
    connection.close();
  });

  it('close()로 연결을 닫는다', () => {
    const connection = connectSeatEvents('7', handlers());
    const source = liveEventSource();

    connection.close();

    expect(source.closed).toBe(true);
  });
});
