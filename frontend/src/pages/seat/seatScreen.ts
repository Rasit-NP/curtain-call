import { isShownOnScreen } from '../../api/errorMessages';
import type { ApiErrorCode } from '../../api/errors';
import type { PerformanceDetail, SeatStatusItem } from '../../api/types';

// 좌석 선택 화면(spec 7.2)의 상태와 그 바뀜. 화면(SeatSelectPage)은 요청을 보내고 결과를 action으로 넘기며, 무엇을 그릴지는 여기서 정한다.
// 좌석 알림(R11)과 공연 상세(6.3)가 겹칠 때의 순서 처리는 결정 0442, 이 모양으로 나눈 이유와 세부는 결정 0460이다.

/** 한 번에 고를 수 있는 좌석 수(R2). 화면은 이번에 고른 좌석만 센다. 이미 가진 좌석까지 합친 한도는 서버가 막는다(spec 7.2). */
export const MAX_SEATS = 4;

/**
 * 요약의 안내(role="alert", spec 7.2·7.6). codes의 문구를 차례로 보이고, 그 아래 줄에 잡힘 안내를 보인다.
 * id가 바뀌면 같은 문구라도 새로 그려 화면 읽기 프로그램이 처음부터 다시 읽는다. 잡힘 안내를 더하거나 고칠 때는 id를 그대로 둬
 * 떠 있던 문구는 다시 읽지 않고 바뀐 줄만 읽게 한다.
 */
export interface Notice {
  id: number;
  codes: ApiErrorCode[];
  /** 다른 고객이 먼저 잡아 선택에서 뺀 좌석(잡힘 안내). 비었으면 그 줄이 없다. */
  takenIds: number[];
}

/** 화면을 열 때 공연 상세를 불러오는 중, 불러오지 못함(code), 그릴 공연 상세가 있음 */
export type SeatScreen =
  | { status: 'loading' }
  | { status: 'error'; code: ApiErrorCode }
  | { status: 'ready'; performance: PerformanceDetail };

/** 공연 상세를 부른 까닭. 실패했을 때의 처리가 다르다(spec 7.2). */
export type DetailPurpose = 'open' | 'sync' | 'reload';

interface DetailRequest {
  /** 보낸 차례. 클수록 나중에 보냈다. */
  seq: number;
  /** 보낼 때까지 받은 seats 알림 수. 이 요청의 응답을 반영한 뒤 그 뒤에 받은 알림을 다시 반영한다. */
  from: number;
}

interface ReceivedSeats {
  /** 받은 차례(0부터) */
  index: number;
  seats: SeatStatusItem[];
}

export interface SeatScreenState {
  screen: SeatScreen;
  selectedIds: ReadonlySet<number>;
  /** '좌석 선택 완료' 요청 중(409 SEAT_ALREADY_HELD 뒤 다시 불러오기 포함). 좌석과 완료 버튼을 막고, 고른 좌석을 빼지 않는다. */
  holding: boolean;
  /** 서버가 공연이 시작했다고 알렸다(started, 맞추기·선점·다시 불러오기의 409 PERFORMANCE_STARTED). 알림 연결을 닫고 다시 열지 않는다. */
  startedNotified: boolean;
  /** 시작한 공연으로 막았다(R7). 모든 좌석이 '선택 불가'다. 선점 요청 중에 알림을 받았으면 응답을 처리한 뒤 막는다. */
  started: boolean;
  notice: Notice | null;
  noticeCount: number;
  /**
   * '좌석 선택 완료'가 입장이 끝났다고 거절됐다(409 ADMISSION_EXPIRED·ADMISSION_REQUIRED, R13). 그 code의 문구와 '다시 줄 서기'를 보이고
   * '좌석 선택 완료'를 막는다(다시 눌러도 같은 거절이다). 좌석을 고르거나 취소해도 남고, '다시 줄 서기'(rejoined)로 지운다(spec 7.2).
   */
  admissionEnded: ApiErrorCode | null;
  /** 응답을 기다리는 공연 상세 요청 */
  requests: DetailRequest[];
  /** 반영한 공연 상세 응답 중 가장 나중에 보낸 요청의 차례. 이보다 먼저 보낸 요청의 응답은 늦게 와도 반영하지 않는다. */
  appliedSeq: number;
  /** 지금까지 받은 seats 알림 수 */
  received: number;
  /** 배치도에 반영한 알림 수. 공연 상세 응답을 기다리는 동안 받은 알림은 모아 두고 반영하지 않는다(spec 7.2 '맞추기'). */
  shown: number;
  /** 다시 반영할 수 있게 남겨 둔 알림(기다리는 요청을 보낸 뒤 받은 것, 아직 반영하지 않은 것) */
  log: ReceivedSeats[];
}

export type SeatScreenAction =
  | { type: 'detailRequested'; seq: number }
  | { type: 'detailLoaded'; seq: number; detail: PerformanceDetail }
  | { type: 'detailFailed'; seq: number; purpose: DetailPurpose; code: ApiErrorCode }
  | { type: 'seatsReceived'; seats: SeatStatusItem[] }
  | { type: 'startedReceived' }
  | { type: 'seatToggled'; seatId: number }
  | { type: 'holdRequested' }
  | { type: 'holdRejected'; code: ApiErrorCode }
  | { type: 'holdFinished' }
  | { type: 'rejoined' };

const NO_SEATS: ReadonlySet<number> = new Set();

/** 화면을 열 때 보내는 공연 상세 요청의 차례. 화면을 그리기 전에 보내므로 처음 상태에 들어 있다. 그 뒤의 요청은 2부터다. */
export const OPEN_REQUEST_SEQ = 1;

export function initialSeatScreenState(): SeatScreenState {
  return {
    screen: { status: 'loading' },
    selectedIds: NO_SEATS,
    holding: false,
    startedNotified: false,
    started: false,
    notice: null,
    noticeCount: 0,
    admissionEnded: null,
    requests: [{ seq: OPEN_REQUEST_SEQ, from: 0 }],
    appliedSeq: 0,
    received: 0,
    shown: 0,
    log: [],
  };
}

export function seatScreenReducer(state: SeatScreenState, action: SeatScreenAction): SeatScreenState {
  switch (action.type) {
    case 'detailRequested':
      return { ...state, requests: [...state.requests, { seq: action.seq, from: state.received }] };
    case 'detailLoaded':
      return settle(trimLog(detailLoaded(state, action.seq, action.detail)));
    case 'detailFailed':
      return settle(trimLog(detailFailed(state, action.seq, action.purpose, action.code)));
    case 'seatsReceived': {
      const next = {
        ...state,
        received: state.received + 1,
        log: [...state.log, { index: state.received, seats: action.seats }],
      };
      return settle(trimLog(next.requests.length === 0 ? showLog(next) : next));
    }
    case 'startedReceived':
      return settle({ ...state, startedNotified: true });
    case 'seatToggled':
      return seatToggled(state, action.seatId);
    case 'holdRequested':
      // '좌석 선택 완료'도 다음 행동이라 떠 있던 안내를 지운다(spec 7.2).
      return { ...state, holding: true, notice: null };
    case 'holdRejected':
      return holdRejected(state, action.code);
    case 'holdFinished':
      return settle({ ...state, holding: false });
    case 'rejoined':
      // '다시 줄 서기': 고른 좌석을 비우고 안내를 지운다. 다시 입장하면 빈 선택으로 배치도가 열린다(결정 0610의 11번).
      return { ...state, selectedIds: NO_SEATS, notice: null, admissionEnded: null };
  }
}

/**
 * 공연 상세 응답. 더 나중에 보낸 요청의 응답을 이미 반영했으면 버린다(더 먼저 읽은 상태라 더 새로운 상태를 덮는다).
 * 반영하면 그 요청을 보낸 뒤 받은 알림을 받은 순서대로 다시 반영한다. 알림도 응답도 좌석의 지금 상태라 한 번 더 반영해도 결과가 같다(spec 2.4).
 */
function detailLoaded(state: SeatScreenState, seq: number, detail: PerformanceDetail): SeatScreenState {
  const request = state.requests.find((candidate) => candidate.seq === seq);
  const next = { ...state, requests: state.requests.filter((candidate) => candidate.seq !== seq) };
  if (request === undefined || seq < state.appliedSeq || state.screen.status === 'error') {
    return next.requests.length === 0 ? showLog(next) : next;
  }
  const replay = state.log.filter((entry) => entry.index >= request.from);
  return {
    ...next,
    screen: { status: 'ready', performance: replay.reduce((performance, entry) => withSeats(performance, entry.seats), detail) },
    appliedSeq: seq,
    shown: state.received,
  };
}

function detailFailed(state: SeatScreenState, seq: number, purpose: DetailPurpose, code: ApiErrorCode): SeatScreenState {
  let next = { ...state, requests: state.requests.filter((candidate) => candidate.seq !== seq) };
  if (purpose === 'open') {
    // 화면을 열 때의 오류: 다른 요청으로 이미 그렸으면 버리고, 아니면 code별 문구(404·409는 '공연 목록' 링크도)만 보여 준다(spec 7.2).
    if (state.screen.status === 'loading' && state.appliedSeq === 0) next = { ...next, screen: { status: 'error', code } };
  } else if (purpose === 'sync') {
    // 맞추기의 404는 화면을 열 때의 404와 같이, 409 PERFORMANCE_STARTED는 started와 같이 보여 준다.
    // 그 밖의 오류는 화면이 연결을 닫고 다시 연결한다(문구 없음).
    if (code === 'NOT_FOUND') next = { ...next, screen: { status: 'error', code }, selectedIds: NO_SEATS, notice: null };
    if (code === 'PERFORMANCE_STARTED') next = { ...next, startedNotified: true };
  } else {
    // 409 SEAT_ALREADY_HELD 뒤 다시 불러오기: 격자는 그대로 두고 두 문구를 함께 보여 준다. 그 사이 공연이 시작했으면 남은 좌석도 막는다(R7).
    next = withNotice(next, ['SEAT_ALREADY_HELD', code]);
    if (code === 'PERFORMANCE_STARTED') next = { ...next, started: true, startedNotified: true, selectedIds: NO_SEATS };
  }
  return next.requests.length === 0 ? showLog(next) : next;
}

function seatToggled(state: SeatScreenState, seatId: number): SeatScreenState {
  if (state.screen.status !== 'ready' || state.holding || state.started) return state;
  if (state.selectedIds.has(seatId)) {
    return { ...state, selectedIds: without(state.selectedIds, [seatId]), notice: null };
  }
  if (state.selectedIds.size >= MAX_SEATS) {
    // 5번째 좌석은 고르지 않고 안내만 한다(R2). 누를 때마다 새로 보여 다시 읽게 한다.
    return withNotice(state, ['HOLD_LIMIT_EXCEEDED']);
  }
  const seat = state.screen.performance.seats.find((candidate) => candidate.id === seatId);
  if (seat?.status !== 'AVAILABLE') return state;
  return { ...state, selectedIds: new Set(state.selectedIds).add(seatId), notice: null };
}

function holdRejected(state: SeatScreenState, code: ApiErrorCode): SeatScreenState {
  if (code === 'SEAT_ALREADY_HELD') {
    // 고른 좌석을 모두 비우고(R1), 화면이 좌석 상태를 다시 불러온다. 다시 불러오기가 끝날 때까지 막아 둔다.
    return withNotice({ ...state, selectedIds: NO_SEATS }, ['SEAT_ALREADY_HELD']);
  }
  if (code === 'ADMISSION_EXPIRED' || code === 'ADMISSION_REQUIRED') {
    // 입장이 끝났다(R13). 고른 좌석은 그대로 두고 '다시 줄 서기'를 기다린다. 좌석은 막지 않는다(spec 7.2 '입장이 끝남').
    return { ...state, admissionEnded: code };
  }
  if (code === 'PERFORMANCE_STARTED') {
    // 다시 눌러도 같은 거절이므로 모든 좌석을 막고 연결도 닫는다(R7).
    return withNotice({ ...state, started: true, startedNotified: true, selectedIds: NO_SEATS }, ['PERFORMANCE_STARTED']);
  }
  // 한도 초과(R2), 404, 그 밖의 오류와 응답 없음: 고른 좌석은 그대로 두고 문구만 보여 준다. 그동안 잡힌 고른 좌석은 요청이 끝나면 뺀다.
  return withNotice(state, [code]);
}

/**
 * 막혀 있지 않으면 미뤄 둔 일을 한다. 선점 요청 중에는 하지 않고 응답을 처리한 뒤에 한다(spec 7.2 '선점 요청 중').
 * - 서버가 시작을 알렸으면 시작한 공연으로 막는다: 고른 좌석을 비우고, 떠 있던 안내를 지우고 시작 안내만 보인다.
 * - 고른 좌석이 '선택 불가'(HELD·SOLD)가 됐으면 그 좌석만 빼고 잡힘 안내를 떠 있던 안내 아래 줄에 더하거나 고친다.
 */
function settle(state: SeatScreenState): SeatScreenState {
  if (state.screen.status !== 'ready' || state.holding || state.started) return state;
  if (state.startedNotified) {
    // 시작한 공연은 다시 줄을 서도 거절되므로 입장이 끝났다는 안내와 '다시 줄 서기'도 지운다.
    return withNotice({ ...state, started: true, selectedIds: NO_SEATS, notice: null, admissionEnded: null }, ['PERFORMANCE_STARTED']);
  }
  const takenIds = state.screen.performance.seats
    .filter((seat) => state.selectedIds.has(seat.id) && seat.status !== 'AVAILABLE')
    .map((seat) => seat.id);
  if (takenIds.length === 0) return state;
  const selectedIds = without(state.selectedIds, takenIds);
  if (state.notice === null) {
    return { ...state, selectedIds, notice: { id: state.noticeCount + 1, codes: [], takenIds }, noticeCount: state.noticeCount + 1 };
  }
  return { ...state, selectedIds, notice: { ...state.notice, takenIds: [...state.notice.takenIds, ...takenIds] } };
}

/** 안내를 새로 보인다. 화면에 보이지 않는 code(AUTH_REQUIRED, 결정 0132)만 있으면 안내를 지운다. */
function withNotice(state: SeatScreenState, codes: ApiErrorCode[]): SeatScreenState {
  const shown = codes.filter(isShownOnScreen);
  if (shown.length === 0) return { ...state, notice: null };
  return { ...state, notice: { id: state.noticeCount + 1, codes: shown, takenIds: [] }, noticeCount: state.noticeCount + 1 };
}

/** 모아 둔 알림 중 아직 반영하지 않은 것을 받은 순서대로 배치도에 반영한다. 그릴 공연 상세가 없으면 남겨 둔다. */
function showLog(state: SeatScreenState): SeatScreenState {
  if (state.screen.status !== 'ready') return state;
  const pending = state.log.filter((entry) => entry.index >= state.shown);
  if (pending.length === 0) return state;
  const performance = pending.reduce((current, entry) => withSeats(current, entry.seats), state.screen.performance);
  return { ...state, screen: { status: 'ready', performance }, shown: state.received };
}

/** 더는 반영할 일이 없는 알림을 버린다: 이미 반영했고, 기다리는 어느 요청보다 먼저 받은 것 */
function trimLog(state: SeatScreenState): SeatScreenState {
  const keepFrom = Math.min(state.shown, ...state.requests.map((request) => request.from));
  const log = state.log.filter((entry) => entry.index >= keepFrom);
  return log.length === state.log.length ? state : { ...state, log };
}

/** 좌석 상태를 바꾼 공연 상세. 좌석 목록에 없는 좌석은 무시한다. */
function withSeats(performance: PerformanceDetail, changes: SeatStatusItem[]): PerformanceDetail {
  const statuses = new Map(changes.map((change) => [change.id, change.status]));
  return {
    ...performance,
    seats: performance.seats.map((seat) => {
      const status = statuses.get(seat.id);
      return status === undefined || status === seat.status ? seat : { ...seat, status };
    }),
  };
}

function without(ids: ReadonlySet<number>, removed: number[]): ReadonlySet<number> {
  const next = new Set(ids);
  for (const id of removed) next.delete(id);
  return next;
}
