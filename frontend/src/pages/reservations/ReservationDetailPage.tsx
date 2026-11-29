import { useCallback, useEffect, useId, useRef, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { errorMessage, isShownOnScreen } from '../../api/errorMessages';
import { ApiError, type ApiErrorCode } from '../../api/errors';
import { cancelReservation, getReservation } from '../../api/reservations';
import type { Cancellation, ReservationDetail } from '../../api/types';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { LoadStatus } from '../../components/LoadStatus';
import { Poster } from '../../components/Poster';
import { SeatMap } from '../../components/SeatMap';
import { useLoad } from '../../components/useLoad';
import { formatDateTime, formatPrice, formatSeats, seatName } from '../../format';
import { canceledReservationState, RESERVATIONS_PATH } from '../../paths';
import styles from './ReservationDetailPage.module.css';

/** 화면 맨 아래에 늘 보여 주는 안내 목록(spec 7.12) */
const GUIDE = [
  '공연 시작 20분 전까지 이 화면에서 예매를 취소할 수 있습니다.',
  '공연 시작 20분 전부터 공연 시작 전까지는 현장에서 취소할 수 있습니다.',
  '취소하면 결제 금액 전액이 환불됩니다.',
];

/**
 * '예매 취소'를 누를 수 없을 때 버튼 아래에 보여 주는 안내(spec 7.12 표). ON_SITE는 7.6의 CANCEL_DEADLINE_PASSED 문구다.
 * CLOSED에는 7.6의 PERFORMANCE_STARTED 문구('예매할 수 없습니다')를 쓰지 않는다. 취소 화면에 맞지 않기 때문이다(spec 7.6).
 */
const CANCELLATION_NOTICE: Record<Exclude<Cancellation, 'AVAILABLE'>, string> = {
  ON_SITE: errorMessage('CANCEL_DEADLINE_PASSED'),
  CLOSED: '시작한 공연은 취소할 수 없습니다.',
};

/**
 * 예매 상세 화면 라우트(/reservations/:reservationId, 로그인 필요, spec 7.12). 가드(RequireAuth) 아래에 둔다(R6).
 * 주소의 예매가 바뀌면 안내 문구와 창이 남지 않도록 예매마다 화면을 새로 만든다.
 */
export function ReservationDetailRoute() {
  const { reservationId = '' } = useParams();
  return <ReservationDetailPage key={reservationId} reservationId={reservationId} />;
}

/** 취소 응답의 안내 문구(spec 7.6). id가 바뀌면 같은 문구라도 새로 그려 화면 읽기 프로그램이 다시 읽는다. */
interface Notice {
  id: number;
  code: ApiErrorCode;
}

type OpenDialog = 'cancel' | 'seats' | null;

/**
 * 예매 하나를 티켓 모양으로 보여 주고, 예매 취소(R9)·좌석 보기·선물하기(준비 중 안내)를 둔다(spec 7.12, 결정 0360·0362).
 * - '예매 취소'를 누를 수 있는지는 서버가 준 cancellation으로만 정한다. 기기 시계로 마감을 다시 판단하지 않는다(R9).
 *   취소 응답이 409면 그 응답대로 바꾼다(CANCEL_DEADLINE_PASSED → ON_SITE, PERFORMANCE_STARTED → CLOSED, R7). 402는 문구만 보여 주고 다시 취소할 수 있다.
 * - 취소는 확인 창을 거친다. 요청 중에는 창의 버튼을 막지만 화면을 떠나는 것은 막지 않는다(다시 보내도 204, spec 6.13).
 *   204면 내 예매로 지금 기록을 바꿔 옮기고, 그 밖의 응답은 창을 닫고 버튼 아래에 보여 준다. 떠난 뒤 온 응답으로는 옮기지 않는다(결정 0132).
 * - 401 AUTH_REQUIRED는 따로 처리하지 않고 공통 처리에 맡긴다(결정 0043).
 */
function ReservationDetailPage({ reservationId }: { reservationId: string }) {
  const titleId = useId();
  const navigate = useNavigate();
  const load = useCallback(() => getReservation(reservationId), [reservationId]);
  const state = useLoad(load);
  const [dialog, setDialog] = useState<OpenDialog>(null);
  const [canceling, setCanceling] = useState(false);
  // 취소 응답(409)으로 알게 된 취소 가능 여부. 있으면 불러온 cancellation 대신 쓴다.
  const [closedBy, setClosedBy] = useState<Exclude<Cancellation, 'AVAILABLE'> | null>(null);
  const [notice, setNotice] = useState<Notice | null>(null);
  const noticeCount = useRef(0);
  const [giftCount, setGiftCount] = useState(0);
  // 창이 닫힐 때 '예매 취소'를 누를 수 없게 됐으면 이 안내로 초점을 옮긴다.
  const alertRef = useRef<HTMLParagraphElement>(null);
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
  function crash(error: unknown) {
    setFatal(() => {
      throw error;
    });
  }

  function showNotice(code: ApiErrorCode) {
    // AUTH_REQUIRED는 로그인 화면만 문구를 보여 준다(결정 0132).
    if (!isShownOnScreen(code)) return;
    noticeCount.current += 1;
    setNotice({ id: noticeCount.current, code });
  }

  function openCancel() {
    // 다시 누르면 이전 응답의 안내 문구를 지운다(spec 7.12).
    setNotice(null);
    setDialog('cancel');
  }

  async function cancel(reservation: ReservationDetail) {
    if (inFlight.current) return;
    inFlight.current = true;
    setCanceling(true);
    try {
      await cancelReservation(reservation.id);
      // 요청 중에 떠났으면 옮기지 않는다. 취소가 됐으면 내 예매에서 빠져 있다(결정 0132).
      if (mounted.current) {
        // 뒤로가기가 취소한 예매의 상세로 돌아가지 않게 지금 기록을 바꾼다. 이 화면은 사라지므로 막아 둔 채로 둔다.
        await navigate(RESERVATIONS_PATH, { replace: true, state: canceledReservationState(reservation.amount) });
      }
      return;
    } catch (error) {
      if (!(error instanceof ApiError)) {
        crash(error);
        return;
      }
      if (!mounted.current) return;
      setDialog(null);
      if (error.code === 'PERFORMANCE_STARTED') {
        // 시작한 공연은 현장에서도 취소할 수 없다. CLOSED와 같이 보여 준다(R7).
        setClosedBy('CLOSED');
      } else if (error.code === 'CANCEL_DEADLINE_PASSED') {
        // 화면을 연 뒤 마감(시작 20분 전)이 지났다. 현장 취소만 남아 ON_SITE와 같이 보여 준다(R9).
        setClosedBy('ON_SITE');
      } else {
        // 402 REFUND_FAILED, 404, 그 밖의 오류와 응답 없음: 문구만 보여 주고 다시 취소할 수 있게 둔다(이미 취소됐으면 204).
        showNotice(error.code);
      }
    }
    inFlight.current = false;
    setCanceling(false);
  }

  const reservation = state.status === 'success' ? state.data : null;
  const cancellation = closedBy ?? reservation?.cancellation ?? null;
  const alert = alertOf(cancellation, notice);

  return (
    <section className={styles.page} aria-labelledby={titleId}>
      <h1 id={titleId}>예매 상세</h1>
      <LoadStatus state={state} />
      {state.status === 'error' && state.code === 'NOT_FOUND' && <Link to={RESERVATIONS_PATH}>내 예매</Link>}
      {reservation !== null && (
        <>
          <Ticket reservation={reservation} />
          <div className={styles.actions}>
            <Button disabled={cancellation !== 'AVAILABLE'} onClick={openCancel}>
              예매 취소
            </Button>
            <Button onClick={() => setDialog('seats')}>좌석 보기</Button>
            <Button onClick={() => setGiftCount((count) => count + 1)}>선물하기</Button>
          </div>
          {alert !== null && (
            <p key={alert.key} ref={alertRef} role="alert" tabIndex={-1} className={styles.alert}>
              {alert.text}
            </p>
          )}
          {cancellation === 'AVAILABLE' && notice?.code === 'NOT_FOUND' && (
            <Link className={styles.link} to={RESERVATIONS_PATH}>
              내 예매
            </Link>
          )}
          {giftCount > 0 && (
            <p key={giftCount} role="status" className={styles.status}>
              선물하기는 준비 중입니다.
            </p>
          )}
          <ul className={styles.guide}>
            {GUIDE.map((line) => (
              <li key={line}>{line}</li>
            ))}
          </ul>
          {dialog === 'cancel' && (
            <Dialog
              title="예매를 취소할까요?"
              busy={canceling}
              onClose={() => setDialog(null)}
              returnFocusFallback={() => alertRef.current}
            >
              <div className={styles.confirm}>
                <p className={styles.confirmTitle}>{reservation.performance.title}</p>
                <p>
                  {formatDateTime(reservation.performance.startsAt)} · {reservation.performance.venue}
                </p>
                <p>좌석 {formatSeats(reservation.seats)}</p>
                <p className={styles.refund}>환불 금액 {formatPrice(reservation.amount)}</p>
              </div>
              {canceling && (
                <p role="status" className={styles.status}>
                  예매를 취소하는 중입니다.
                </p>
              )}
              <div className={styles.dialogActions}>
                {/* 되돌리기 쉬운 쪽에 먼저 초점을 둔다(결정 0380). */}
                <Button size="lg" disabled={canceling} onClick={() => setDialog(null)} data-autofocus>
                  닫기
                </Button>
                <Button variant="primary" size="lg" disabled={canceling} onClick={() => void cancel(reservation)}>
                  예매 취소
                </Button>
              </div>
            </Dialog>
          )}
          {dialog === 'seats' && <SeatView reservation={reservation} onClose={() => setDialog(null)} />}
        </>
      )}
    </section>
  );
}

/**
 * 버튼 아래의 안내(role="alert"). '예매 취소'를 누를 수 없으면 그 이유(spec 7.12 표)이고, 누를 수 있으면 마지막 취소 응답의 문구다.
 * key가 바뀌면 같은 문구라도 새로 그려 화면 읽기 프로그램이 다시 읽는다.
 */
function alertOf(cancellation: Cancellation | null, notice: Notice | null): { key: string; text: string } | null {
  if (cancellation === 'ON_SITE' || cancellation === 'CLOSED') {
    return { key: cancellation, text: CANCELLATION_NOTICE[cancellation] };
  }
  if (notice !== null) return { key: `notice-${notice.id}`, text: errorMessage(notice.code) };
  return null;
}

/**
 * 티켓 카드(spec 7.12): 흐린 포스터 배경 위에 예매번호, 큰 제목, 큰 일시, 장소·매수·좌석·금액. 아래 가장자리는 톱니 모양이다.
 * 제목이 카드에 글자로 있어 포스터는 대체 글을 비운 꾸밈 그림이다(spec 7.5). QR 코드, 관람 등급, 종료 시각, 관 이름은 넣지 않는다.
 */
function Ticket({ reservation }: { reservation: ReservationDetail }) {
  const titleId = useId();
  const { performance } = reservation;
  return (
    <div className={styles.stage}>
      <Poster className={styles.backdrop} src={performance.posterUrl} alt="" />
      <div className={styles.ticketShadow}>
        <article className={styles.ticket} aria-labelledby={titleId}>
          <p className={styles.number}>
            예매번호 <span className={styles.numberValue}>{reservation.reservationNumber}</span>
          </p>
          <h2 id={titleId} className={styles.title}>
            {performance.title}
          </h2>
          <p className={styles.when}>{formatDateTime(performance.startsAt)}</p>
          {/* dt와 dd 사이의 빈칸은 글자로 읽을 때 '장소 대학로 커튼홀'이 되게 한다. */}
          <dl className={styles.facts}>
            <div>
              <dt>장소</dt> <dd>{performance.venue}</dd>
            </div>
            <div>
              <dt>매수</dt> <dd>{reservation.seats.length}매</dd>
            </div>
            <div>
              <dt>좌석</dt> <dd>{formatSeats(reservation.seats)}</dd>
            </div>
            <div className={styles.amount}>
              <dt>금액</dt> <dd>{formatPrice(reservation.amount)}</dd>
            </div>
          </dl>
        </article>
      </div>
    </div>
  );
}

/**
 * 좌석 보기 창(spec 7.12): '무대', 좌석 격자(seatMap), 범례 '내 좌석', '닫기'. 내 좌석(seats의 id)만 강조하고 다른 좌석은 상태 없이
 * 같은 모양으로 둔다(다른 사용자가 산 좌석을 드러내지 않는다). 좌석은 누를 수 없는 표시라 버튼이 아니라 이름 있는 그림(img)이다.
 * 배치도는 좌석 선택 화면과 같은 컴포넌트라 좁은 화면에서 같은 규칙으로 칸을 줄인다.
 */
function SeatView({ reservation, onClose }: { reservation: ReservationDetail; onClose: () => void }) {
  const mine = new Set(reservation.seats.map((seat) => seat.id));
  return (
    <Dialog title="좌석 보기" wide onClose={onClose}>
      {reservation.seatMap.length > 0 && (
        <SeatMap
          seats={reservation.seatMap}
          legend={[{ label: '내 좌석', swatchClassName: styles.mySeat }]}
          renderSeat={(seat, className, style) => {
            const isMine = mine.has(seat.id);
            return (
              <span
                key={seat.id}
                role="img"
                aria-label={isMine ? `${seatName(seat)} 내 좌석` : seatName(seat)}
                className={`${className} ${isMine ? styles.mySeat : styles.otherSeat}`}
                style={style}
              >
                {seatName(seat)}
              </span>
            );
          }}
        />
      )}
      <Button size="lg" block onClick={onClose} data-autofocus>
        닫기
      </Button>
    </Dialog>
  );
}
