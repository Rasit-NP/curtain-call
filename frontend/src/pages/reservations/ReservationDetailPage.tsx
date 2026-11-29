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
import { RESERVATIONS_PATH, reservationsNoticeState } from '../../paths';
import { GiftDialog, type GiftClosingCode } from './GiftDialog';
import styles from './ReservationDetailPage.module.css';

/** 화면 맨 아래에 늘 보여 주는 안내 목록(spec 7.12) */
const GUIDE = [
  '공연 시작 20분 전까지 이 화면에서 예매를 취소할 수 있습니다.',
  '공연 시작 20분 전부터 공연 시작 전까지는 현장에서 취소할 수 있습니다.',
  '취소하면 결제 금액 전액이 환불됩니다.',
  '공연 시작 전까지 다른 회원에게 닉네임으로 예매를 선물할 수 있습니다. 선물받은 예매는 다시 선물할 수 없습니다.',
];

/**
 * '예매 취소'를 누를 수 없을 때 버튼 아래에 보여 주는 안내(spec 7.12 표). ON_SITE는 7.6의 CANCEL_DEADLINE_PASSED 문구다.
 * CLOSED는 '예매 취소'와 '선물하기'를 모두 막으므로 안내도 둘을 함께 말한다. 7.6의 PERFORMANCE_STARTED 문구('예매할 수 없습니다')는
 * 예매 상세 화면에 맞지 않아 쓰지 않는다(spec 7.6).
 */
const CANCELLATION_NOTICE: Record<Exclude<Cancellation, 'AVAILABLE'>, string> = {
  ON_SITE: errorMessage('CANCEL_DEADLINE_PASSED'),
  CLOSED: '시작한 공연은 취소하거나 선물할 수 없습니다.',
};

/** 선물받은 예매의 '선물하기'를 누를 수 없을 때 버튼 아래에 보여 주는 안내(spec 7.12 표, R10). 7.6의 REGIFT_NOT_ALLOWED 문구다. */
const REGIFT_NOTICE = errorMessage('REGIFT_NOT_ALLOWED');

/**
 * 예매 상세 화면 라우트(/reservations/:reservationId, 로그인 필요, spec 7.12). 가드(RequireAuth) 아래에 둔다(R6).
 * 주소의 예매가 바뀌면 안내 문구와 창이 남지 않도록 예매마다 화면을 새로 만든다.
 */
export function ReservationDetailRoute() {
  const { reservationId = '' } = useParams();
  return <ReservationDetailPage key={reservationId} reservationId={reservationId} />;
}

/** 취소·선물 응답의 안내 문구(spec 7.6). id가 바뀌면 같은 문구라도 새로 그려 화면 읽기 프로그램이 다시 읽는다. */
interface Notice {
  id: number;
  code: ApiErrorCode;
}

type OpenDialog = 'cancel' | 'seats' | 'gift' | null;

/**
 * 예매 하나를 티켓 모양으로 보여 주고, 예매 취소(R9)·좌석 보기·선물하기(R10)를 둔다(spec 7.12, 결정 0360·0362·0400·0402).
 * - '예매 취소'·'선물하기'를 누를 수 있는지는 서버가 준 cancellation과 giftedBy로만 정한다. 기기 시계로 다시 판단하지 않는다(R9, R10).
 *   취소 응답이 409면 그 응답대로 바꾼다(CANCEL_DEADLINE_PASSED → ON_SITE, PERFORMANCE_STARTED → CLOSED, R7). 402는 문구만 보여 주고 다시 취소할 수 있다.
 *   선물 응답 409 PERFORMANCE_STARTED도 CLOSED로 바꾼다.
 * - 취소는 확인 창, 선물은 두 단계 선물 창(GiftDialog)을 거친다. 요청 중에는 창의 버튼을 막지만 화면을 떠나는 것은 막지 않는다
 *   (다시 보내도 204, spec 6.13·6.15). 204면 내 예매로 지금 기록을 바꿔 옮기고 안내를 넘긴다. 떠난 뒤 온 응답으로는 옮기지 않는다(결정 0132).
 * - 선물받은 예매(giftedBy가 있음)는 티켓 카드에 꼬리표를 두고 '선물하기'를 막으며, 취소 확인 창과 취소 뒤 안내에 환불받는 사람(결제한 사람)을 적는다.
 * - 401 AUTH_REQUIRED는 따로 처리하지 않고 공통 처리에 맡긴다(결정 0043).
 */
function ReservationDetailPage({ reservationId }: { reservationId: string }) {
  const titleId = useId();
  const navigate = useNavigate();
  const load = useCallback(() => getReservation(reservationId), [reservationId]);
  const state = useLoad(load);
  const [dialog, setDialog] = useState<OpenDialog>(null);
  const [canceling, setCanceling] = useState(false);
  // 취소·선물 응답(409)으로 알게 된 취소 가능 여부. 있으면 불러온 cancellation 대신 쓴다.
  const [closedBy, setClosedBy] = useState<Exclude<Cancellation, 'AVAILABLE'> | null>(null);
  // 선물 응답(409 REGIFT_NOT_ALLOWED)으로 알게 된 '선물받은 예매'. 보낸 사람은 모르므로 꼬리표는 쓰지 않는다(결정 0402).
  const [regiftBlocked, setRegiftBlocked] = useState(false);
  const [notice, setNotice] = useState<Notice | null>(null);
  const noticeCount = useRef(0);
  // 창이 닫힐 때 여는 버튼('예매 취소'·'선물하기')을 누를 수 없게 됐으면 이 안내로 초점을 옮긴다.
  const alertRef = useRef<HTMLDivElement>(null);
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

  function openGift() {
    // 취소와 같이 새로 요청하러 가면 이전 응답의 안내 문구를 지운다(결정 0420).
    setNotice(null);
    setDialog('gift');
  }

  function gifted(recipient: string) {
    // 뒤로가기가 선물한 예매의 상세(이제 404)로 돌아가지 않게 지금 기록을 바꾼다.
    void navigate(RESERVATIONS_PATH, { replace: true, state: reservationsNoticeState({ kind: 'gifted', recipient }) });
  }

  function giftRejected(code: GiftClosingCode) {
    setDialog(null);
    if (code === 'PERFORMANCE_STARTED') {
      // 화면을 연 뒤 공연이 시작했다. 두 버튼을 막고 CLOSED와 같이 보여 준다(R7).
      setClosedBy('CLOSED');
    } else if (code === 'REGIFT_NOT_ALLOWED') {
      // 선물받은 예매다. '선물하기'를 막고 다시 선물 안내를 보여 준다. 상세를 다시 불러오지 않는다(결정 0402).
      // 화면이 선물할 수 있다고 본 예매(giftedBy가 null)가 나중에 선물받은 예매가 되는 일은 없어 실제로는 생기지 않는다.
      setRegiftBlocked(true);
    } else {
      // 404 NOT_FOUND: 취소의 404와 같은 자리에 문구와 '내 예매' 링크를 보여 준다.
      showNotice(code);
    }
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
        await navigate(RESERVATIONS_PATH, {
          replace: true,
          // 선물받은 예매면 환불은 결제한 사람(보낸 사람)에게 간다(R10).
          state: reservationsNoticeState({ kind: 'canceled', amount: reservation.amount, payer: reservation.giftedBy }),
        });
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
  // 선물받은 예매는 다시 선물할 수 없다(R10). 선물 응답으로 알게 된 경우도 같다.
  const regift = (reservation !== null && reservation.giftedBy !== null) || regiftBlocked;
  const giftable = cancellation !== null && cancellation !== 'CLOSED' && !regift;
  const alert = alertOf(cancellation, regift, notice);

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
            <Button disabled={!giftable} onClick={openGift}>
              선물하기
            </Button>
          </div>
          {alert !== null && (
            <div key={alert.key} ref={alertRef} role="alert" tabIndex={-1} className={styles.alert}>
              {alert.lines.map((line) => (
                <p key={line}>{line}</p>
              ))}
            </div>
          )}
          {cancellation !== 'CLOSED' && notice?.code === 'NOT_FOUND' && (
            <Link className={styles.link} to={RESERVATIONS_PATH}>
              내 예매
            </Link>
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
                {reservation.giftedBy !== null && <p>환불은 결제한 {reservation.giftedBy}님에게 됩니다.</p>}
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
          {dialog === 'gift' && (
            <GiftDialog
              reservation={reservation}
              onClose={() => setDialog(null)}
              onGifted={gifted}
              onRejected={giftRejected}
              returnFocusFallback={() => alertRef.current}
            />
          )}
        </>
      )}
    </section>
  );
}

/**
 * 버튼 아래의 안내(role="alert", spec 7.12 표). 줄마다 하나씩, 버튼 순서대로 둔다(결정 0402·0420).
 * - CLOSED: '시작한 공연은 취소하거나 선물할 수 없습니다.' 하나만(선물받은 예매여도).
 * - ON_SITE면 현장 취소 안내, 선물받은 예매면 다시 선물 안내, 그 아래에 마지막 취소·선물 응답의 문구.
 * key가 바뀌면 같은 문구라도 새로 그려 화면 읽기 프로그램이 다시 읽는다.
 */
function alertOf(cancellation: Cancellation | null, regift: boolean, notice: Notice | null): { key: string; lines: string[] } | null {
  if (cancellation === 'CLOSED') return { key: 'CLOSED', lines: [CANCELLATION_NOTICE.CLOSED] };
  const keys: string[] = [];
  const lines: string[] = [];
  if (cancellation === 'ON_SITE') {
    keys.push('ON_SITE');
    lines.push(CANCELLATION_NOTICE.ON_SITE);
  }
  if (regift) {
    keys.push('REGIFT');
    lines.push(REGIFT_NOTICE);
  }
  if (notice !== null) {
    keys.push(`notice-${notice.id}`);
    lines.push(errorMessage(notice.code));
  }
  return lines.length === 0 ? null : { key: keys.join(' '), lines };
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
          {/* 선물받은 예매(R10): 예매번호 아래, 제목 위(결정 0402) */}
          {reservation.giftedBy !== null && <p className={styles.giftTag}>{reservation.giftedBy}님이 보낸 선물</p>}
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
