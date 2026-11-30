import type { ApiPath } from './client';
import type { SeatStatus, SeatStatusItem } from './types';

/** 좌석 알림의 이벤트를 받는 쪽(spec 6.16) */
export interface SeatEventHandlers {
  /** 서버가 200 text/event-stream으로 연결을 열었다. */
  onOpen: () => void;
  /** seats 이벤트: 바뀐 좌석과 새 API 상태(좌석 순서) */
  onSeats: (seats: SeatStatusItem[]) => void;
  /** started 이벤트: 공연이 시작했다(R7). 서버가 이어서 연결을 닫는다. */
  onStarted: () => void;
  /**
   * 연결이 끊겼거나 서버가 거절했다(EventSource의 error), 또는 이벤트 내용이 명세의 모양이 아니다.
   * 브라우저는 거절 응답의 상태와 본문을 알려 주지 않으므로 이유를 구별하지 않는다(spec 6.16).
   */
  onError: () => void;
}

export interface SeatEventConnection {
  close: () => void;
}

/** 좌석 알림 경로. 공연 번호는 공연 상세(getPerformance)처럼 경로 한 칸으로만 들어가게 인코딩한다. */
function seatEventsPath(performanceId: string): ApiPath {
  return `/api/performances/${encodeURIComponent(performanceId)}/seat-events`;
}

const SEAT_STATUSES: ReadonlySet<SeatStatus> = new Set(['AVAILABLE', 'HELD', 'SOLD']);

/** seats 이벤트의 data(`{"seats": SeatStatus[]}`)를 읽는다. 명세의 모양이 아니면 null이다. */
function parseSeats(data: unknown): SeatStatusItem[] | null {
  let body: unknown;
  try {
    body = JSON.parse(String(data));
  } catch {
    return null;
  }
  const seats = typeof body === 'object' && body !== null ? (body as { seats?: unknown }).seats : undefined;
  if (!Array.isArray(seats)) return null;
  const items: SeatStatusItem[] = [];
  for (const seat of seats as unknown[]) {
    const { id, status } = (typeof seat === 'object' && seat !== null ? seat : {}) as { id?: unknown; status?: unknown };
    if (!Number.isInteger(id) || !SEAT_STATUSES.has(status as SeatStatus)) return null;
    items.push({ id: id as number, status: status as SeatStatus });
  }
  return items;
}

/**
 * 좌석 알림(GET /api/performances/{performanceId}/seat-events, spec 6.16)에 연결한다. EventSource는 여기서만 만든다(fetch와 같다).
 * - 공개 API이고 브라우저 기본 기능(EventSource)은 헤더를 붙일 수 없어 토큰을 붙이지 않는다. 주소에도 넣지 않는다(R6).
 * - 다시 연결은 부르는 쪽(좌석 선택 화면)이 한다. error를 받으면 이 연결을 닫고 새로 연결한다(spec 7.2, 결정 0442).
 * - 이벤트 내용이 명세의 모양이 아니면 그 이벤트를 버리고 끊긴 것으로 알린다. 다시 연결하면 공연 상세로 맞추므로 화면이 서버와 같아진다(R11).
 */
export function connectSeatEvents(performanceId: string, handlers: SeatEventHandlers): SeatEventConnection {
  const source = new EventSource(seatEventsPath(performanceId));
  source.addEventListener('open', () => handlers.onOpen());
  source.addEventListener('error', () => handlers.onError());
  source.addEventListener('seats', (event) => {
    const seats = parseSeats((event as MessageEvent).data);
    if (seats === null) {
      handlers.onError();
    } else {
      handlers.onSeats(seats);
    }
  });
  source.addEventListener('started', () => handlers.onStarted());
  return { close: () => source.close() };
}
