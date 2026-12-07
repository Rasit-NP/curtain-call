import { useCallback, useEffect, useId, useReducer, useRef, useState, type CSSProperties } from 'react';
import { Link, matchPath, useBlocker, useLocation, useNavigate, useParams, type BlockerFunction } from 'react-router';
import { errorMessage } from '../../api/errorMessages';
import { ApiError, type ApiErrorCode } from '../../api/errors';
import { createHold, releaseHoldOnLeave } from '../../api/holds';
import { getPerformance } from '../../api/performances';
import { leaveQueueOnLeave } from '../../api/queue';
import type { PerformanceDetail, Seat } from '../../api/types';
import { getAccessToken } from '../../auth/tokenStorage';
import { useStaff } from '../../auth/useAccessToken';
import { Button } from '../../components/Button';
import { LoadStatus } from '../../components/LoadStatus';
import { Poster } from '../../components/Poster';
import { SeatMap } from '../../components/SeatMap';
import { formatDateTime, formatPrice, formatSeats, seatName } from '../../format';
import { registerLeaveGuard } from '../../navigation/leaveGuard';
import { FROM_SEAT_SELECT_STATE, HOLD_PATH, holdPath, HOME_PATH, isFromWork } from '../../paths';
import { QueueDisplay } from './QueueDisplay';
import { initialSeatScreenState, OPEN_REQUEST_SEQ, seatScreenReducer, type Notice } from './seatScreen';
import styles from './SeatSelectPage.module.css';
import { useQueue } from './useQueue';
import { useSeatEvents } from './useSeatEvents';

/**
 * 좌석 선택 화면 라우트(/performances/:performanceId, 로그인 필요, spec 7.2). 가드(RequireAuth) 아래에 둔다(R6).
 * 주소의 공연이 바뀌면 고른 좌석과 안내 문구, 좌석 알림 연결이 남지 않도록 공연마다 화면을 새로 만든다.
 */
export function SeatSelectRoute() {
  const { performanceId = '' } = useParams();
  return <SeatSelectPage key={performanceId} performanceId={performanceId} />;
}

/**
 * '공연 목록' 링크를 함께 보여 줄 code. 이 공연은 더 볼 것이 없으니 다른 공연을 고르러 가게 한다(spec 7.2).
 * NOT_FOUND: 공연이나 좌석이 없음. PERFORMANCE_STARTED: 이미 시작한 공연이라 예매할 수 없음(R7).
 */
function leadsToList(code: ApiErrorCode): boolean {
  return code === 'NOT_FOUND' || code === 'PERFORMANCE_STARTED';
}

/** 공연 상세 요청의 결과: 받음, 또는 받지 못한 code(코드 실수로 끝났으면 null) */
type DetailResult = 'loaded' | ApiErrorCode | null;

/**
 * 좌석을 1~4석 고르고 '좌석 선택 완료'로 한 번에 선점한다(spec 1·7.2, 결정 0080·0081).
 * - 고르는 동안에는 서버에 아무것도 잡지 않는다. 공연 상세와 좌석 알림은 공개 API라 토큰을 붙이지 않고, 선점 요청에는 붙인다(R6).
 * - 선점 요청은 멱등하지 않아 자동으로 다시 보내지 않는다. 요청과 그 뒤 다시 불러오기가 끝날 때까지 좌석과 완료 버튼을 막는다.
 * - 좌석 알림(R11)에 연결해 바뀐 좌석을 바로 반영하고, 연결이 열릴 때마다 공연 상세로 맞춘다. 고른 좌석이 잡히면 빼고 안내한다.
 *   상태와 그 바뀜은 seatScreen.ts, 연결과 다시 연결은 useSeatEvents.ts에 있다(결정 0442·0460).
 * - 서버가 이미 시작한 공연이라고 알리면(started, 409 PERFORMANCE_STARTED, R7) 고른 좌석을 비우고 모든 좌석을 '선택 불가'로 막는다.
 * - 공연 상세를 받으면 줄을 서고(R12), 입장해야 배치도를 그리고 좌석 알림에 연결한다(R13). 기다리는 동안은 대기 표시다(useQueue.ts, spec 7.13).
 *   '좌석 선택 완료'가 입장이 끝났다고 거절되면 '다시 줄 서기'로 고른 좌석을 비우고 다시 줄을 선다.
 * - 앱 안의 다른 화면으로 떠나면(로그아웃 포함) 줄 나가기·입장 반납을 보낸다. 결제 화면으로 가는 것, 새로고침, 창 닫기는 보내지 않는다.
 *   떠나는지는 라우터 이동(useBlocker)과 로그아웃 확인(registerLeaveGuard)으로 판단한다. effect 정리로 판단하면 StrictMode에서 들어오자마자 나간다(spec 7.2).
 * - 직원 계정(저장한 staff가 true)이면 줄을 서지 않고 배치도·요약 자리에 '직원 계정으로는 예매할 수 없습니다.'만 보여 준다(spec 7.2, R6).
 * - 401 AUTH_REQUIRED는 따로 처리하지 않고 공통 처리에 맡긴다(결정 0043).
 */
function SeatSelectPage({ performanceId }: { performanceId: string }) {
  const titleId = useId();
  const navigate = useNavigate();
  const location = useLocation();
  const [state, dispatch] = useReducer(seatScreenReducer, undefined, initialSeatScreenState);
  // 보낸 공연 상세 요청 수. 화면을 열 때의 요청이 1번이다.
  const requestCount = useRef(OPEN_REQUEST_SEQ);
  // 버튼이 막히기 전(다시 그리기 전)에 들어온 두 번째 클릭을 막는다.
  const inFlight = useRef(false);
  const mounted = useRef(false);
  const [, setFatal] = useState<null>(null);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  /** ApiError가 아닌 예외는 코드 실수이므로 삼키지 않고 라우터의 오류 화면으로 넘긴다(useLoad와 같다). */
  const crash = useCallback((error: unknown) => {
    setFatal(() => {
      throw error;
    });
  }, []);

  // 화면을 열 때 공연 상세를 불러온다(spec 7.2). 화면을 떠난 뒤 온 응답은 버린다(useLoad와 같다).
  useEffect(() => {
    let active = true;
    getPerformance(performanceId).then(
      (detail) => {
        if (active) dispatch({ type: 'detailLoaded', seq: OPEN_REQUEST_SEQ, detail });
      },
      (error: unknown) => {
        if (!active) return;
        if (error instanceof ApiError) {
          dispatch({ type: 'detailFailed', seq: OPEN_REQUEST_SEQ, purpose: 'open', code: error.code });
        } else {
          crash(error);
        }
      },
    );
    return () => {
      active = false;
    };
  }, [performanceId, crash]);

  /**
   * 공연 상세를 다시 불러와 넘긴다(spec 6.3). 알림 연결이 열릴 때(맞추기)와 409 SEAT_ALREADY_HELD 뒤에 부른다.
   * 보낸 차례를 붙여, 늦게 온 응답이 더 나중에 보낸 요청의 응답을 덮지 않게 한다. 화면을 떠난 뒤 온 응답은 버린다.
   */
  async function reloadDetail(purpose: 'sync' | 'reload'): Promise<DetailResult> {
    requestCount.current += 1;
    const seq = requestCount.current;
    dispatch({ type: 'detailRequested', seq });
    try {
      const detail = await getPerformance(performanceId);
      if (mounted.current) dispatch({ type: 'detailLoaded', seq, detail });
      return 'loaded';
    } catch (error) {
      if (!(error instanceof ApiError)) {
        crash(error);
        return null;
      }
      if (mounted.current) dispatch({ type: 'detailFailed', seq, purpose, code: error.code });
      return error.code;
    }
  }

  const { screen } = state;
  // 공연 상세를 받은 뒤에만 줄을 선다. 공연이 없거나 시작했거나 그 밖의 오류면 서지 않고(spec 7.2), 좌석이 없으면 고를 것이 없어 서지 않는다(결정 0631).
  // 직원 계정은 예매하지 않으므로 줄을 서지 않는다(spec 7.2, 3.4, R6). 서버도 직원의 줄 서기를 403으로 거절한다.
  const staff = useStaff();
  const queueEnabled = !staff && screen.status === 'ready' && screen.performance.seats.length > 0;
  const queue = useQueue(performanceId, queueEnabled, {
    // 기다리다 입장하면 공연 상세를 다시 불러온 뒤 배치도를 보여 준다(spec 7.13). 404는 화면을 열 때의 404, 409는 started와 같고,
    // 그 밖의 오류면 가진 좌석으로 배치도를 열어 좌석 알림의 맞추기에 맡긴다(결정 0630의 3번).
    onAdmitted: async (afterWaiting) => {
      if (afterWaiting) await reloadDetail('sync');
    },
  });
  const admitted = queue.view.kind === 'admitted';
  // 한 번이라도 줄을 섰으면 떠날 때 나간다. 줄을 서지 않은 화면(공연 없음 등)은 나갈 자리가 없다.
  const joined = useRef(false);
  useEffect(() => {
    if (queueEnabled) joined.current = true;
  }, [queueEnabled]);

  // 앱 안의 다른 화면으로 가면 줄 나가기·입장 반납을 보내고 곧바로 이동한다(응답을 기다리지 않는다, spec 7.2 '떠날 때의 반납').
  // 결제 화면으로 가는 것은 입장을 가져가므로 빼고, 토큰이 없으면(로그아웃 뒤, AUTH_REQUIRED) 보내지 않는다.
  const shouldBlock = useCallback<BlockerFunction>(
    ({ currentLocation, nextLocation }) =>
      joined.current &&
      currentLocation.pathname !== nextLocation.pathname &&
      matchPath(HOLD_PATH, nextLocation.pathname) === null &&
      getAccessToken() !== null,
    [],
  );
  const blocker = useBlocker(shouldBlock);
  const leaving = useRef(false);
  /**
   * 줄을 선 적이 있으면 나가기를 한 번 보낸다(응답을 기다리지 않는다). 줄 서기와 순서가 뒤집혀 자리가 남거나 보내지 못해도
   * 기다림은 2분, 입장은 5분 뒤 서버가 정리한다(spec 2.6·6.17, 결정 0637).
   */
  const leaveQueue = useCallback(() => {
    if (joined.current) leaveQueueOnLeave(performanceId);
  }, [performanceId]);

  useEffect(() => {
    if (blocker.state !== 'blocked' || leaving.current) return;
    leaving.current = true;
    leaveQueue();
    blocker.proceed();
  }, [blocker, leaveQueue]);

  // 로그아웃은 토큰을 지운 뒤 이동하므로, 토큰을 지우기 전에 나가기를 보낸다(spec 7.8). 로그아웃은 줄 서기 응답을 기다리지 않는다.
  useEffect(
    () =>
      registerLeaveGuard(async () => {
        leaveQueue();
        return true;
      }),
    [leaveQueue],
  );

  /** '대기 취소'·'나가기': 작품 화면에서 왔으면 뒤로가기처럼 작품 화면으로, 아니면 공연 목록으로 간다(spec 7.13, 결정 0614). 나가기는 위의 이동 확인이 보낸다. */
  function exitQueue() {
    if (isFromWork(location.state)) void navigate(-1);
    else void navigate(HOME_PATH);
  }

  /** '다시 줄 서기': 고른 좌석과 안내를 비우고 맨 뒤로 다시 줄을 선다. 배치도가 사라지므로 좌석 알림 연결도 닫힌다(spec 7.2). */
  function rejoin() {
    dispatch({ type: 'rejoined' });
    queue.rejoin();
  }

  // 입장하기 전에는 연결하지 않는다(R13, spec 7.2 '연결'). 좌석을 보여 주지 못하면(404, 그 밖의 오류, 좌석이 없음) 알릴 것이 없고,
  // 시작한 공연이면 서버가 더 알리지 않는다.
  const connected =
    admitted &&
    screen.status !== 'error' &&
    !state.startedNotified &&
    !(screen.status === 'ready' && screen.performance.seats.length === 0);
  const events = useSeatEvents(performanceId, connected, {
    onOpen: (connectionId) => void sync(connectionId),
    onSeats: (seats) => dispatch({ type: 'seatsReceived', seats }),
    onStarted: () => dispatch({ type: 'startedReceived' }),
  });

  /** 연결이 열릴 때마다 공연 상세로 맞춘다. 404와 409 PERFORMANCE_STARTED는 연결을 닫고, 그 밖의 오류는 다시 연결한다(spec 7.2 '맞추기'). */
  async function sync(connectionId: number) {
    const result = await reloadDetail('sync');
    if (result === 'loaded') {
      events.synced(connectionId);
    } else if (result !== null && result !== 'NOT_FOUND' && result !== 'PERFORMANCE_STARTED') {
      events.syncFailed(connectionId);
    }
  }

  async function submit(performance: PerformanceDetail, seatIds: number[]) {
    if (inFlight.current) return;
    inFlight.current = true;
    dispatch({ type: 'holdRequested' });
    try {
      const hold = await createHold({ performanceId: performance.id, seatIds });
      if (mounted.current) {
        // 결제 화면으로 일반 이동(push)한다. 이 화면은 사라지므로(알림 연결도 닫힌다) 막아 둔 채로 둔다.
        // 결제 화면의 '뒤로 가기'가 기록을 되돌려도 되는지 알 수 있게 좌석 선택 화면에서 왔다고 표시한다.
        await navigate(holdPath(hold.id), { state: FROM_SEAT_SELECT_STATE });
      } else {
        // 요청 중에 이 화면을 떠났다. 결제 화면으로 끌고 가지 않고, 결제 전에 떠난 것이므로 선점을 해제한다(spec 1·7.2, 결정 0132).
        await releaseHoldOnLeave(hold.id);
      }
      return;
    } catch (error) {
      if (!(error instanceof ApiError)) {
        crash(error);
        return;
      }
      if (!mounted.current) return;
      dispatch({ type: 'holdRejected', code: error.code });
      // 고른 좌석을 모두 비우고, 다시 불러온 좌석 상태로 잡힌 좌석을 '선택 불가'로 보여 준다(R1).
      if (error.code === 'SEAT_ALREADY_HELD') await reloadDetail('reload');
    }
    inFlight.current = false;
    if (mounted.current) dispatch({ type: 'holdFinished' });
  }

  const performance = screen.status === 'ready' ? screen.performance : null;

  return (
    <section className={styles.page} aria-labelledby={titleId}>
      <h1 id={titleId}>좌석 선택</h1>
      {screen.status !== 'ready' && <LoadStatus state={screen} />}
      {screen.status === 'error' && leadsToList(screen.code) && <Link to={HOME_PATH}>공연 목록</Link>}
      {performance !== null && (
        <>
          {/* 공연 정보 옆의 작은 포스터. 제목이 글자로 옆에 있어 대체 글을 비운 꾸밈 그림이다(결정 0300). */}
          <div className={styles.info}>
            <Poster src={performance.posterUrl} alt="" />
            <div className={styles.infoText}>
              <h2 className={styles.title}>{performance.title}</h2>
              <p className={styles.detail}>
                {formatDateTime(performance.startsAt)} · {performance.venue}
              </p>
              <p className={styles.detail}>1석 {formatPrice(performance.price)}</p>
            </div>
          </div>
          {/* 남은 입장 시간은 보여 주지 않고 세지도 않는다(spec 7.2, 결정 0610의 4번). */}
          {admitted && performance.seats.length > 0 && <p className={styles.guide}>입장 후 5분 안에 좌석을 선택해 주세요.</p>}
          {staff ? (
            <p role="alert" className={styles.staffNotice}>
              직원 계정으로는 예매할 수 없습니다.
            </p>
          ) : performance.seats.length === 0 ? (
            <p role="status">좌석 정보가 없습니다.</p>
          ) : !admitted ? (
            <QueueDisplay view={queue.view} onRejoin={rejoin} onExit={exitQueue} />
          ) : (
            <SeatSelection
              performance={performance}
              selectedIds={state.selectedIds}
              busy={state.holding}
              started={state.started}
              notice={state.notice}
              admissionEnded={state.admissionEnded}
              onRejoin={rejoin}
              disconnected={events.disconnected && !state.started}
              onToggle={(seat) => dispatch({ type: 'seatToggled', seatId: seat.id })}
              onSubmit={(seatIds) => void submit(performance, seatIds)}
            />
          )}
        </>
      )}
    </section>
  );
}

interface SeatSelectionProps {
  performance: PerformanceDetail;
  selectedIds: ReadonlySet<number>;
  busy: boolean;
  /** 이미 시작한 공연(R7). 모든 좌석이 '선택 불가'다. */
  started: boolean;
  notice: Notice | null;
  /** 입장이 끝나 '좌석 선택 완료'가 거절된 code(R13). 있으면 그 문구와 '다시 줄 서기'를 보이고 '좌석 선택 완료'를 막는다. */
  admissionEnded: ApiErrorCode | null;
  onRejoin: () => void;
  /** 좌석 알림이 끊긴 지 5초가 넘었다(spec 7.2 '끊김 안내'). */
  disconnected: boolean;
  onToggle: (seat: Seat) => void;
  onSubmit: (seatIds: number[]) => void;
}

/**
 * 끊김 안내, 무대, 좌석 격자, 범례(배치도)와 고른 좌석·합계, 안내 문구, 완료 버튼(요약). 요약은 휴대폰에서 화면 아래 고정 바,
 * 넓은 화면에서 배치도 오른쪽 칸이다(결정 0300·0301). 읽는 순서는 화면 순서와 같게 배치도 다음에 요약이다.
 */
function SeatSelection({
  performance,
  selectedIds,
  busy,
  started,
  notice,
  admissionEnded,
  onRejoin,
  disconnected,
  onToggle,
  onSubmit,
}: SeatSelectionProps) {
  const { seats } = performance;
  // 좌석 목록은 row, number 오름차순(spec 5)이라, 고른 좌석도 고른 순서가 아니라 좌석 순서가 된다.
  // 선점 요청 중에는 그사이 잡힌 고른 좌석도 응답이 올 때까지 고른 좌석으로 둔다(spec 7.2 '선점 요청 중').
  const selectedSeats = started ? [] : seats.filter((seat) => selectedIds.has(seat.id));
  // 잡힘 안내의 좌석도 좌석 순서로 쓴다(예: 'A3, A5 좌석을…').
  const takenSeats = notice === null ? [] : seats.filter((seat) => notice.takenIds.includes(seat.id));
  return (
    <>
      {/* 행동을 요구하지 않는 상태 알림이라 status다. 안내 문구(alert)와 자리가 달라 섞이지 않는다(결정 0442). */}
      {disconnected && (
        <p role="status" className={styles.disconnected}>
          실시간 좌석 반영이 끊겼습니다. 다시 연결하는 중입니다.
        </p>
      )}
      <div className={styles.layout}>
        {/* 1번째 줄이 무대 쪽이다(spec 2.1, 결정 0051). */}
        <SeatMap
          seats={seats}
          legendLabel="좌석 상태"
          legend={[
            { label: '선택 가능', swatchClassName: styles.available },
            { label: '선택 불가', swatchClassName: styles.unavailable },
          ]}
          renderSeat={(seat, className, style) => (
            <SeatButton
              key={seat.id}
              seat={seat}
              className={className}
              style={style}
              selectable={!started && isSelectable(seat)}
              selected={!started && selectedIds.has(seat.id)}
              busy={busy}
              onToggle={() => onToggle(seat)}
            />
          )}
        />
        <div className={styles.panel}>
          <div className={styles.summary}>
            <p className={styles.selectedSeats}>선택한 좌석 {selectedSeats.length === 0 ? '없음' : formatSeats(selectedSeats)}</p>
            <p className={styles.total}>합계 {formatPrice(performance.price * selectedSeats.length)}</p>
          </div>
          {/* 입장이 끝났다는 안내는 좌석을 고쳐도 남아 맨 위 줄에 두고, 그 아래에 다른 안내를 쌓는다(spec 7.2 '입장이 끝남'). */}
          {(notice !== null || admissionEnded !== null) && (
            <div key={notice?.id ?? 'admission'} role="alert" className={styles.alert}>
              {admissionEnded !== null && <p key="admission">{errorMessage(admissionEnded)}</p>}
              {notice?.codes.map((code, index) => (
                <p key={index}>{errorMessage(code)}</p>
              ))}
              {takenSeats.length > 0 && (
                <p key="taken">{formatSeats(takenSeats)} 좌석을 다른 고객이 먼저 선택해 선택에서 뺐습니다.</p>
              )}
            </div>
          )}
          {admissionEnded !== null && (
            <Button size="lg" block onClick={onRejoin}>
              다시 줄 서기
            </Button>
          )}
          {notice?.codes.some(leadsToList) && (
            <Link className={styles.panelLink} to={HOME_PATH}>
              공연 목록
            </Link>
          )}
          <Button
            variant="primary"
            size="lg"
            block
            disabled={busy || admissionEnded !== null || selectedSeats.length === 0}
            onClick={() => onSubmit(selectedSeats.map((seat) => seat.id))}
          >
            좌석 선택 완료
          </Button>
        </div>
      </div>
    </>
  );
}

interface SeatButtonProps {
  seat: Seat;
  /** 배치도가 주는 칸의 기본 모양과 격자 위치 */
  className: string;
  style: CSSProperties;
  /** 고를 수 있는 좌석인지. 선점됨·판매됨(R1)이거나 이미 시작한 공연(R7)이면 false다. */
  selectable: boolean;
  selected: boolean;
  busy: boolean;
  onToggle: () => void;
}

/**
 * 좌석 버튼. 접근성 이름은 '{표시 이름} {상태}'이고(spec 7.2), 선점됨·판매됨과 시작한 공연의 좌석은 같은 '선택 불가'로 보이며
 * 누를 수 없다(R1, R7). 격자 위치는 배치도(SeatMap)가 gridRow·gridColumn으로 준다.
 * 고른 좌석은 선점 요청 중에 잡혔다는 알림을 받아도 응답이 올 때까지 '선택됨'으로 둔다(spec 7.2 '선점 요청 중').
 */
function SeatButton({ seat, className, style, selectable, selected, busy, onToggle }: SeatButtonProps) {
  const label = selected ? '선택됨' : !selectable ? '선택 불가' : '선택 가능';
  const look = selected ? styles.selected : !selectable ? styles.unavailable : styles.available;
  return (
    <button
      type="button"
      className={`${className} ${styles.seatButton} ${look}`}
      aria-label={`${seatName(seat)} ${label}`}
      disabled={(!selectable && !selected) || busy}
      onClick={onToggle}
      style={style}
    >
      {seatName(seat)}
    </button>
  );
}

function isSelectable(seat: Seat): boolean {
  return seat.status === 'AVAILABLE';
}
