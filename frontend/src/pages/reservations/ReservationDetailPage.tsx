import { useCallback, useEffect, useId, useRef, useState } from 'react';
import { QRCodeSVG } from 'qrcode.react';
import { Link, useNavigate, useParams } from 'react-router';
import { errorMessage, isShownOnScreen } from '../../api/errorMessages';
import { ApiError, type ApiErrorCode } from '../../api/errors';
import { cancelReservation, getReservation } from '../../api/reservations';
import type { Cancellation, ReservationDetail, SeatRef } from '../../api/types';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { LoadStatus } from '../../components/LoadStatus';
import { Poster } from '../../components/Poster';
import { SeatMap } from '../../components/SeatMap';
import type { LoadState } from '../../components/useLoad';
import { formatDateTime, formatPrice, formatSeats, formatSeatsWithObjectParticle, seatName } from '../../format';
import { RESERVATIONS_PATH, reservationsNoticeState } from '../../paths';
import { GiftDialog, type GiftClosingCode } from './GiftDialog';
import styles from './ReservationDetailPage.module.css';

/** 화면 맨 아래에 늘 보여 주는 안내 목록(spec 7.12) */
const GUIDE = [
  '공연 시작 20분 전까지 이 화면에서 예매를 취소할 수 있습니다.',
  '공연 시작 20분 전부터 공연 시작 전까지는 현장에서 취소할 수 있습니다.',
  '취소하면 이 예매의 금액이 환불됩니다.',
  '공연 시작 전까지 다른 회원에게 닉네임으로 좌석을 골라 선물할 수 있습니다. 선물받은 예매는 다시 선물할 수 없습니다.',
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
 * 입장한 예매(checkedInAt이 있음)의 버튼 아래 안내(spec 7.12, R15). 7.6의 RESERVATION_CHECKED_IN 문구와 같다.
 * 위 표(취소 가능 여부·선물받은 예매)보다 먼저 보고 이 안내 하나만 보인다(결정 0704의 12번).
 */
const CHECKED_IN_NOTICE = errorMessage('RESERVATION_CHECKED_IN');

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

/** 나눠 선물 뒤 버튼 아래 안내(spec 7.12). id가 바뀌면 같은 문구라도 새로 그린다. */
interface GiftedNotice {
  id: number;
  text: string;
}

/**
 * 예매 상세를 불러오고, 취소·선물 응답 뒤 다시 불러온다(spec 7.12). 다시 불러오는 동안은 처음처럼 loading이라 지난 좌석을 보이지 않는다(결정 0680의 2번).
 * 나중에 보낸 불러오기의 응답만 쓰고, 화면을 떠난 뒤 온 응답은 버린다. ApiError가 아닌 예외는 라우터의 오류 화면으로 넘긴다(useLoad와 같다).
 */
function useReservationDetail(reservationId: string): [LoadState<ReservationDetail>, () => void] {
  const [state, setState] = useState<LoadState<ReservationDetail>>({ status: 'loading' });
  const latest = useRef(0);

  const fetchDetail = useCallback(() => {
    latest.current += 1;
    const request = latest.current;
    getReservation(reservationId).then(
      (data) => {
        if (latest.current === request) setState({ status: 'success', data });
      },
      (error: unknown) => {
        if (latest.current !== request) return;
        if (error instanceof ApiError) {
          setState({ status: 'error', code: error.code });
        } else {
          setState(() => {
            throw error;
          });
        }
      },
    );
  }, [reservationId]);

  useEffect(() => {
    fetchDetail();
    return () => {
      // 떠난 뒤 온 응답은 버린다.
      latest.current += 1;
    };
  }, [fetchDetail]);

  const reload = useCallback(() => {
    setState({ status: 'loading' });
    fetchDetail();
  }, [fetchDetail]);

  return [state, reload];
}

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
  const [state, reload] = useReservationDetail(reservationId);
  const [dialog, setDialog] = useState<OpenDialog>(null);
  const [canceling, setCanceling] = useState(false);
  // 취소·선물 응답(409)으로 알게 된 취소 가능 여부. 있으면 불러온 cancellation 대신 쓴다.
  const [closedBy, setClosedBy] = useState<Exclude<Cancellation, 'AVAILABLE'> | null>(null);
  // 선물 응답(409 REGIFT_NOT_ALLOWED)으로 알게 된 '선물받은 예매'. 보낸 사람은 모르므로 꼬리표는 쓰지 않는다(결정 0402).
  const [regiftBlocked, setRegiftBlocked] = useState(false);
  const [notice, setNotice] = useState<Notice | null>(null);
  const [giftedNotice, setGiftedNotice] = useState<GiftedNotice | null>(null);
  const noticeCount = useRef(0);
  // 창이 닫힐 때 여는 버튼('예매 취소'·'선물하기')을 누를 수 없게 됐으면 이 안내로 초점을 옮긴다.
  const alertRef = useRef<HTMLDivElement>(null);
  // 나눠 선물 뒤 다시 불러오느라 '선물하기'가 사라지면 이 안내로 초점을 옮긴다.
  const giftedRef = useRef<HTMLParagraphElement>(null);
  // 선물 창을 다시 불러오는 동안 열어 두면 '선물하기'가 새로 그려진다. 창이 닫힐 때 새 버튼으로 초점을 돌려준다.
  const giftButtonRef = useRef<HTMLButtonElement>(null);
  // 창을 닫고 다시 불러올 때 초점을 줄 안내(나눠 선물 안내, 취소의 '예매 내용이 바뀌었습니다'). 불러오기가 끝날 때까지 남겨 둔다.
  const pendingFocus = useRef<'gifted' | 'alert' | 'gift' | null>(null);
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

  // 창을 닫고 다시 불러오면 다시 불러오는 동안 여는 버튼이 사라지거나(느린 응답) 그대로 남아(빠른 응답) 창이 돌려주는 초점이 달라진다.
  // 그래서 창이 초점을 돌려준 뒤(창의 정리가 먼저 돈다) 안내에 초점을 두고, 다시 그린 안내에도 불러오기가 끝날 때까지 다시 둔다(결정 0681).
  useEffect(() => {
    const target = pendingFocus.current;
    if (target === null) return;
    if (target === 'gift') giftFocusFallback()?.focus();
    else (target === 'gifted' ? giftedRef : alertRef).current?.focus();
    if (state.status !== 'loading') pendingFocus.current = null;
  });

  /** ApiError가 아닌 예외는 코드 실수이므로 삼키지 않고 라우터의 오류 화면으로 넘긴다(useLoad와 같다). */
  function crash(error: unknown) {
    setFatal(() => {
      throw error;
    });
  }

  function nextNoticeId(): number {
    noticeCount.current += 1;
    return noticeCount.current;
  }

  function showNotice(code: ApiErrorCode) {
    // AUTH_REQUIRED는 로그인 화면만 문구를 보여 준다(결정 0132).
    if (!isShownOnScreen(code)) return;
    setNotice({ id: nextNoticeId(), code });
  }

  /** 다시 불러온다. 취소·선물 응답으로 알게 된 상태는 새 응답이 대신한다. */
  function reloadDetail() {
    setClosedBy(null);
    setRegiftBlocked(false);
    reload();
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

  function gifted(recipient: string, seats: SeatRef[], whole: boolean) {
    if (whole) {
      // 통째 선물: 뒤로가기가 선물한 예매의 상세(이제 404)로 돌아가지 않게 지금 기록을 바꾼다.
      void navigate(RESERVATIONS_PATH, { replace: true, state: reservationsNoticeState({ kind: 'gifted', recipient }) });
      return;
    }
    // 나눠 선물: 창을 닫고 상세에 머물러 남은 좌석·금액을 다시 불러오고, 버튼 아래에 보낸 좌석을 알린다(spec 7.12, 결정 0664의 10번).
    setDialog(null);
    setGiftedNotice({ id: nextNoticeId(), text: `${recipient}님에게 ${formatSeatsWithObjectParticle(seats)} 선물했습니다.` });
    pendingFocus.current = 'gifted';
    reloadDetail();
  }

  function giftStale() {
    // 예매가 바뀌었거나 나눌 수 없는 결제였다. 선물 창은 1단계로 열어 둔 채 다시 불러온다(spec 7.12, 결정 0664의 11번).
    reloadDetail();
  }

  function giftRejected(code: GiftClosingCode) {
    setDialog(null);
    if (code === 'PERFORMANCE_STARTED') {
      // 화면을 연 뒤 공연이 시작했다. 두 버튼을 막고 CLOSED와 같이 보여 준다(R7).
      setClosedBy('CLOSED');
    } else if (code === 'RESERVATION_CHECKED_IN') {
      // 상세를 연 뒤 입장 처리됐다. 다시 불러와 입장한 예매로 보인다(취소의 같은 응답과 같다, spec 7.12).
      showNotice(code);
      pendingFocus.current = 'alert';
      reloadDetail();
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
    // 다음 취소·선물 요청을 보내면 나눠 선물 안내를 지운다(spec 7.12).
    setGiftedNotice(null);
    try {
      // 확인 창이 보여 준 좌석을 함께 보내, 그사이 예매가 바뀌었으면 서버가 거절하게 한다(spec 6.13, 결정 0664의 12번).
      await cancelReservation(
        reservation.id,
        reservation.seats.map((seat) => seat.id),
      );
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
      } else if (error.code === 'RESERVATION_CHANGED' || error.code === 'RESERVATION_CHECKED_IN') {
        // 다른 창에서 먼저 나눠 선물했거나 상세를 연 뒤 입장 처리됐다. 다시 불러와 지금 좌석·금액(입장한 예매면 입장 완료)을 보여 주고
        // 버튼 아래에 문구를 보여 준다(spec 7.12, 결정 0664의 12번, 0704의 12번).
        showNotice(error.code);
        pendingFocus.current = 'alert';
        reloadDetail();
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
  // 입장한 예매는 취소·선물할 수 없다(R9·R10·R15). 취소 가능 여부와 관계없다.
  const checkedIn = reservation !== null && reservation.checkedInAt !== null;
  const cancelable = cancellation === 'AVAILABLE' && !checkedIn;
  const giftable = cancellation !== null && cancellation !== 'CLOSED' && !regift && !checkedIn;
  const alert = alertOf(cancellation, regift, notice, checkedIn);

  /**
   * 거절 뒤 다시 불러오는 동안 선물 창을 닫으면 돌려줄 곳이 아직 없다. 불러온 뒤 새로 그린 '선물하기'(쓸 수 없으면 안내)에 초점을 둔다(결정 0683).
   */
  function closeGift() {
    setDialog(null);
    if (state.status === 'loading') pendingFocus.current = 'gift';
  }

  /**
   * 선물 창이 닫힐 때 여는 버튼을 쓸 수 없으면 초점을 줄 곳(결정 0380). 거절 뒤 다시 불러오느라 새로 그린 '선물하기', 버튼 아래 안내 순서다.
   * 나눠 선물 뒤에는 pendingFocus가 안내로 옮긴다.
   */
  function giftFocusFallback(): HTMLElement | null {
    for (const element of [giftButtonRef.current, alertRef.current]) {
      if (focusable(element)) return element;
    }
    return null;
  }

  // 선물 창은 거절 뒤 다시 불러오는 동안에도 열어 둔다(reservation이 null). 다시 불러오기가 실패하면 닫고 상세의 실패처럼 보인다(결정 0664의 11번).
  // 다시 불러온 예매가 입장한 예매면(선물 거절 뒤 그사이 입장 처리됨) 창을 닫는다. 닫히며 초점은 막힌 '선물하기' 대신 입장한 예매 안내로 간다
  // ('입장한 예매' 거절 뒤와 같은 화면, 결정 0725의 7번).
  const giftOpen = dialog === 'gift' && state.status !== 'error' && !checkedIn;

  // 자리는 늘 같은 순서다. 다시 불러오는 동안(카드·버튼이 없음)에는 안내가 '불러오는 중입니다.'·오류 문구 위에 오고,
  // 받은 뒤에는 버튼 아래에 온다. 같은 요소라 다시 그리지 않아 초점과 읽기가 이어진다(결정 0680의 2번).
  return (
    <section className={styles.page} aria-labelledby={titleId}>
      <h1 id={titleId}>예매 상세</h1>
      {reservation !== null && <Ticket reservation={reservation} />}
      {reservation !== null && (
        <div className={styles.actions}>
          <Button disabled={!cancelable} onClick={openCancel}>
            예매 취소
          </Button>
          <Button onClick={() => setDialog('seats')}>좌석 보기</Button>
          <Button ref={giftButtonRef} disabled={!giftable} onClick={openGift}>
            선물하기
          </Button>
        </div>
      )}
      {giftedNotice !== null && (
        <p key={giftedNotice.id} ref={giftedRef} role="status" tabIndex={-1} className={styles.gifted}>
          {giftedNotice.text}
        </p>
      )}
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
      <LoadStatus state={state} />
      {state.status === 'error' && state.code === 'NOT_FOUND' && <Link to={RESERVATIONS_PATH}>내 예매</Link>}
      {reservation !== null && (
        <ul className={styles.guide}>
          {GUIDE.map((line) => (
            <li key={line}>{line}</li>
          ))}
        </ul>
      )}
      {dialog === 'cancel' && reservation !== null && (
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
      {dialog === 'seats' && reservation !== null && <SeatView reservation={reservation} onClose={() => setDialog(null)} />}
      {giftOpen && (
        <GiftDialog
          reservation={reservation}
          onClose={closeGift}
          onSend={() => setGiftedNotice(null)}
          onGifted={gifted}
          onRejected={giftRejected}
          onStale={giftStale}
          returnFocusFallback={giftFocusFallback}
        />
      )}
    </section>
  );
}

/** 창이 닫힐 때 초점을 줄 수 있는 요소인지(Dialog의 규칙과 같다: 문서에 있고 막히지 않음) */
function focusable(element: HTMLElement | null): element is HTMLElement {
  return element !== null && element.isConnected && !(element instanceof HTMLButtonElement && element.disabled);
}

/**
 * 버튼 아래의 안내(role="alert", spec 7.12 표). 줄마다 하나씩, 버튼 순서대로 둔다(결정 0402·0420).
 * - 입장한 예매: '입장한 예매는 취소하거나 선물할 수 없습니다.' 하나만(시작한 공연·선물받은 예매여도, 결정 0704의 12번).
 *   입장한 예매라는 거절 뒤 다시 불러오면 그 응답의 문구도 같은 문장이라 한 줄만 남는다.
 * - CLOSED: '시작한 공연은 취소하거나 선물할 수 없습니다.' 하나만(선물받은 예매여도).
 * - ON_SITE면 현장 취소 안내, 선물받은 예매면 다시 선물 안내, 그 아래에 마지막 취소·선물 응답의 문구.
 * key가 바뀌면 같은 문구라도 새로 그려 화면 읽기 프로그램이 다시 읽는다.
 */
function alertOf(
  cancellation: Cancellation | null,
  regift: boolean,
  notice: Notice | null,
  checkedIn: boolean,
): { key: string; lines: string[] } | null {
  if (checkedIn) return { key: 'CHECKED_IN', lines: [CHECKED_IN_NOTICE] };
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
 * 티켓 카드(spec 7.12): 흐린 포스터 배경 위에 예매번호, 큰 제목, 큰 일시, 장소·매수·좌석·금액, 절취선 아래 입장 QR 코드. 아래 가장자리는 톱니 모양이다.
 * 제목이 카드에 글자로 있어 포스터는 대체 글을 비운 꾸밈 그림이다(spec 7.5). 관람 등급, 종료 시각, 관 이름은 넣지 않는다.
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
          <EntryPass reservation={reservation} />
        </article>
      </div>
    </div>
  );
}

/**
 * 절취선 아래의 입장 QR 코드(R14, spec 7.12). entryCode를 화면에서 QR 코드로 그리고(서버에 그림을 요청하지 않는다, 결정 0704의 7번),
 * 값은 글자로 보이지 않는다. 입장한 예매(checkedInAt이 있음)면 같은 자리에 '입장 완료 · {일시}'를 쓴다(R15).
 * 나누기·선물로 입장 코드가 바뀌어도 따로 알리지 않고, 다시 불러온 상세의 새 값으로 그린다.
 */
function EntryPass({ reservation }: { reservation: ReservationDetail }) {
  if (reservation.checkedInAt !== null) {
    return (
      <div className={styles.entry}>
        <p className={styles.checkedIn}>입장 완료 · {formatDateTime(reservation.checkedInAt)}</p>
      </div>
    );
  }
  return (
    <div className={styles.entry}>
      {/* 여백(marginSize)은 QR 코드 규격의 빈칸 4칸이다. 크기는 CSS가 정한다(약 160px). */}
      <QRCodeSVG className={styles.qr} value={reservation.entryCode} level="M" marginSize={4} role="img" aria-label="입장 QR 코드" />
      <p className={styles.entryGuide}>입장할 때 직원에게 이 QR 코드를 보여 주세요.</p>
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
