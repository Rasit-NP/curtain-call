import { useCallback, useEffect, useEffectEvent, useId, useRef, useState } from 'react';
import { Link, useBlocker, useLocation, useNavigate, useParams, type BlockerFunction } from 'react-router';
import { errorMessage, isShownOnScreen } from '../../api/errorMessages';
import { ApiError, NO_RESPONSE, type ApiErrorCode } from '../../api/errors';
import { getHold, releaseHoldOnLeave } from '../../api/holds';
import { confirmPayment, preparePayment } from '../../api/payments';
import { leaveQueueOnLeave } from '../../api/queue';
import type { Hold, PaymentConfirmRequest, PaymentPreparation, PaymentResult, PerformanceSummary, SeatRef } from '../../api/types';
import { getAccessToken } from '../../auth/tokenStorage';
import { Button } from '../../components/Button';
import { LoadStatus } from '../../components/LoadStatus';
import { Poster } from '../../components/Poster';
import { useLoad } from '../../components/useLoad';
import { formatDateTime, formatPrice, formatSeats } from '../../format';
import { registerLeaveGuard } from '../../navigation/leaveGuard';
import { HOME_PATH, isFromSeatSelect, performancePath, RESERVATIONS_PATH } from '../../paths';
import { CHECKOUT_CANCELED_CODE, checkoutReturnOf, checkoutReturnUrls, type CheckoutReturn } from './checkoutReturn';
import { FakeCheckoutDialog } from './FakeCheckoutDialog';
import styles from './PaymentPage.module.css';
import { isCheckoutCanceled, openTossCheckout } from './tossCheckout';

/**
 * 결제·예매 확인 화면 라우트(/holds/:holdId, 로그인 필요, spec 7.3). 가드(RequireAuth) 아래에 둔다(R6).
 * 주소의 선점이 바뀌면 결제 상태가 남지 않도록 선점마다 화면을 새로 만든다. 결제창에서 돌아온 결과(쿼리)만 바뀌면 같은 화면이다.
 */
export function PaymentRoute() {
  const { holdId = '' } = useParams();
  return <PaymentPage key={holdId} holdId={holdId} />;
}

/**
 * 화면의 안내 한 줄. id가 바뀌면 같은 문구라도 새로 그려 화면 읽기 프로그램이 다시 읽는다.
 * - role: 오류·막힘은 alert, '결제를 취소했습니다.'는 status(spec 7.3)
 * - yieldsToExpired: 결제창 실패 주소의 안내. 선점이 이미 EXPIRED로 오면 이 안내 대신 만료 안내를 보여 준다(spec 7.3).
 */
interface Notice {
  id: number;
  message: string;
  role: 'alert' | 'status';
  yieldsToExpired?: boolean;
}

/** 결제 승인 응답의 선점 만료(409 HOLD_EXPIRED) 문구. 결제창에서 결제를 마쳤어도 돈이 나가지 않았음을 알린다(spec 7.3, 결정 0570의 3번 ④). */
const EXPIRED_AFTER_CHECKOUT = '좌석 선점 시간(5분)이 지나 결제하지 않았습니다. 좌석을 다시 선택해 주세요.';
const CANCELED_MESSAGE = '결제를 취소했습니다.';

/**
 * 결제창 실패 주소의 안내(spec 7.3). 구매자가 취소하거나 창을 닫았으면 '결제를 취소했습니다.', 그 밖의 code(카드 거절 등)는 결제 거절 문구다.
 * 토스가 붙인 message는 보여 주지 않는다. 문구는 화면이 정한다(spec 3.1). 선점이 이미 EXPIRED면 만료 안내에 자리를 내준다.
 */
function failNotice(code: string | null, id: number): Notice {
  return code === CHECKOUT_CANCELED_CODE
    ? { id, message: CANCELED_MESSAGE, role: 'status', yieldsToExpired: true }
    : { id, message: errorMessage('PAYMENT_FAILED'), role: 'alert', yieldsToExpired: true };
}

/**
 * 승인 결과를 모르는 응답(spec 7.3). 같은 주문 번호로 다시 보내면 안전하므로 '결제하기' 자리에 '다시 시도'를 둔다(R5, 결정 0574의 A).
 * 500도 토스 승인 뒤의 우리 쪽 오류일 수 있어 넣는다. 본문에 code가 없는 502·503·504는 API 클라이언트가 NO_RESPONSE로 넘긴다(결정 0133).
 */
const UNKNOWN_RESULT_CODES: ReadonlySet<ApiErrorCode> = new Set(['PAYMENT_GATEWAY_ERROR', 'INTERNAL_ERROR', NO_RESPONSE]);

/**
 * 선점을 불러와 보여 주고 '결제하기'로 결제 준비 → 결제창(토스 또는 가짜) → 돌아와서 결제 승인을 한다(spec 1·7.3, 결정 0130·0131·0570·0574).
 * - 남은 시간은 보여 주지 않고 시간을 세지 않는다. 만료는 서버만 판단한다(R3): 선점이 EXPIRED로 오거나 결제 준비·승인이 409 HOLD_EXPIRED면
 *   만료 안내를 보여 주고 '결제하기'를 남긴 채 막는다(R4). 409 PERFORMANCE_STARTED도 같은 모양으로 막고 '공연 목록' 링크를 더한다(R7).
 * - 결제창은 주소에 결과를 붙여 같은 화면으로 돌려보낸다. 성공이면 곧바로 승인을 한 번 보내고, 결과를 처리한 뒤 주소에서 결과를 지운다(replace).
 *   승인 결과를 모르면 주소를 그대로 두고 '다시 시도'로 같은 세 값을 다시 보낸다(R5). 멱등 키는 서버가 만든 주문 번호라 화면은 만들지 않는다.
 * - 결제가 승인되기 전에 앱 안의 다른 화면으로 가면 선점을 해제한 뒤 이동한다. 떠나는지는 라우터 이동(useBlocker, 경로가 바뀔 때만)과
 *   로그아웃 확인(registerLeaveGuard)으로 판단한다. 결제창으로 오가는 것(쿼리만 바뀜, 토스로의 페이지 이동)은 떠나는 것이 아니다.
 *   useEffect 정리 함수로 판단하면 StrictMode에서 들어오자마자 해제된다.
 * - 결제 화면에 있는 동안에도 그 공연의 입장은 그대로다(R12). 그 공연의 좌석 선택 화면이 아닌 곳으로 떠나면(로그아웃 포함) 해제 뒤 대기열 나가기도 보낸다.
 *   좌석 선택 화면으로 돌아가면 입장 5분 안에는 다시 기다리지 않는다. 결제가 승인되면 서버가 반납하므로 보내지 않는다(spec 7.3 '입장 반납').
 * - 401 AUTH_REQUIRED는 따로 처리하지 않고 공통 처리에 맡긴다(결정 0043). 그때는 토큰이 지워져 해제하지 않고,
 *   로그인 화면은 결과가 붙은 주소 그대로 돌려보내 다시 로그인하면 같은 값으로 승인을 다시 보낸다.
 */
function PaymentPage({ holdId }: { holdId: string }) {
  const titleId = useId();
  const navigate = useNavigate();
  const location = useLocation();
  const load = useCallback(() => getHold(holdId), [holdId]);
  const state = useLoad(load);
  // 결제창이 돌려보낸 주소로 들어왔으면(토스 결제창에서 돌아옴, 새로고침, 다시 로그인) 그 결과로 시작한다.
  // 성공이면 처음부터 승인 요청 중이고(아래 effect가 보낸다), 실패면 처음부터 안내를 보여 준다.
  const [initialReturn] = useState<CheckoutReturn | null>(() => checkoutReturnOf(location.search));
  const confirmsOnEntry = initialReturn?.kind === 'success' && initialReturn.confirm !== null;
  const [paying, setPaying] = useState(confirmsOnEntry);
  const [leaving, setLeaving] = useState(false);
  // 결제 준비·승인 응답으로 알게 된 상태: 만료(409 HOLD_EXPIRED), 선점 없음(404 NOT_FOUND), 이미 시작한 공연(409 PERFORMANCE_STARTED)
  const [expiredByPayment, setExpiredByPayment] = useState(false);
  const [gone, setGone] = useState(false);
  const [started, setStarted] = useState(false);
  const [paid, setPaid] = useState<PaymentResult | null>(null);
  const [notice, setNotice] = useState<Notice | null>(() =>
    initialReturn?.kind === 'fail' ? failNotice(initialReturn.code, 1) : null,
  );
  // 결과를 모르는 승인의 세 값. 있으면 '결제하기' 대신 '다시 시도'가 이 값으로 승인을 다시 보낸다.
  const [retry, setRetry] = useState<PaymentConfirmRequest | null>(null);
  // 열린 가짜 결제창(결제 준비 응답의 gateway가 FAKE)
  const [fakeCheckout, setFakeCheckout] = useState<PaymentPreparation | null>(null);
  const noticeCount = useRef(1);
  // 렌더링 밖(이동 확인, 비동기 응답)에서 읽는 상태. 버튼이 막히기 전(다시 그리기 전)에 들어온 두 번째 클릭도 막는다.
  const payingRef = useRef(confirmsOnEntry);
  const leavingRef = useRef(false);
  // 결제가 승인됐거나 해제를 마쳤다. 그 뒤의 이동은 막지 않는다.
  const settledRef = useRef(false);
  // 불러온 선점의 공연 번호. 떠날 때 그 공연의 대기열을 나간다. 불러오지 못했으면 모르므로 보내지 않는다.
  const performanceIdRef = useRef<number | null>(null);
  // 들어올 때의 결제창 결과를 처리했다. StrictMode가 effect를 한 번 더 실행해도 승인을 한 번만 보낸다(spec 7.3 '구현 주의').
  const handledEntry = useRef(false);
  const [, setFatal] = useState<null>(null);

  const returnUrls = checkoutReturnUrls(Number(holdId), window.location.origin);

  /** ApiError가 아닌 예외는 코드 실수이므로 삼키지 않고 라우터의 오류 화면으로 넘긴다(useLoad와 같다). */
  function crash(error: unknown) {
    setFatal(() => {
      throw error;
    });
  }

  function show(message: string, role: Notice['role'] = 'alert', yieldsToExpired = false) {
    noticeCount.current += 1;
    setNotice({ id: noticeCount.current, message, role, yieldsToExpired });
  }

  function showError(code: ApiErrorCode) {
    // AUTH_REQUIRED는 로그인 화면만 문구를 보여 준다(결정 0132).
    if (isShownOnScreen(code)) show(errorMessage(code));
  }

  function startPaying(): boolean {
    if (payingRef.current || leavingRef.current || settledRef.current) return false;
    payingRef.current = true;
    setPaying(true);
    setNotice(null);
    return true;
  }

  function stopPaying() {
    payingRef.current = false;
    setPaying(false);
  }

  /** 주소에서 결제창 결과를 지운다. 같은 화면 안의 주소 바꾸기라 떠나는 것이 아니고, 기록 state(좌석 선택 화면에서 옴)는 그대로 둔다. */
  function clearReturn() {
    void navigate({ pathname: location.pathname, search: '' }, { replace: true, state: location.state });
  }

  /** 결제 준비·승인의 오류 중 화면 상태를 바꾸는 응답(spec 7.3). 문구는 부르는 쪽이 보여 준다. */
  function applyBlockingError(code: ApiErrorCode) {
    if (code === 'HOLD_EXPIRED') setExpiredByPayment(true);
    if (code === 'NOT_FOUND') setGone(true);
    if (code === 'PERFORMANCE_STARTED') setStarted(true);
  }

  useEffect(() => {
    if (state.status === 'success') performanceIdRef.current = state.data.performance.id;
  }, [state]);

  /**
   * 화면을 떠나기 전에 부른다. 떠나도 되면 true, 지금은 떠나면 안 되면 false다(결정 0131).
   * nextPath는 가려는 경로다(로그아웃이면 없다). 그 공연의 좌석 선택 화면이 아니면 해제 뒤 대기열 나가기를 보낸다(응답은 기다리지 않는다).
   * - 결제가 승인됐거나 해제를 마쳤으면, 또는 저장된 토큰이 없으면(AUTH_REQUIRED, 로그아웃 뒤) 해제 없이 떠난다.
   * - 결제 준비·승인 요청 중이거나 이미 해제 중이면 떠나지 않는다. 결제와 해제가 경쟁하지 않고 사용자가 결과를 보고 떠나게 한다.
   * - 그 밖에는 해제를 보내고 응답(또는 실패)을 받은 뒤 떠난다. 그동안 '결제하기'를 막는다.
   */
  const releaseBeforeLeaving = useCallback(
    async (nextPath?: string): Promise<boolean> => {
      if (settledRef.current || getAccessToken() === null) return true;
      if (payingRef.current || leavingRef.current) return false;
      leavingRef.current = true;
      setLeaving(true);
      await releaseHoldOnLeave(holdId);
      const performanceId = performanceIdRef.current;
      if (performanceId !== null && nextPath !== performancePath(performanceId)) leaveQueueOnLeave(performanceId);
      settledRef.current = true;
      return true;
    },
    [holdId],
  );

  // 라우터 이동(뒤로가기, 링크, 헤더 메뉴, '뒤로 가기')은 막아 두고 releaseBeforeLeaving으로 판단한다.
  // 같은 화면 안의 이동(경로가 같음: 결제창 결과 붙이기·지우기)과 해제가 필요 없는 이동은 막지 않는다.
  const shouldBlock = useCallback<BlockerFunction>(
    ({ currentLocation, nextLocation }) =>
      currentLocation.pathname !== nextLocation.pathname && !settledRef.current && getAccessToken() !== null,
    [],
  );
  const blocker = useBlocker(shouldBlock);
  const blockerRef = useRef(blocker);
  const handlingBlock = useRef(false);

  useEffect(() => {
    blockerRef.current = blocker;
  });

  useEffect(() => {
    if (blocker.state !== 'blocked' || handlingBlock.current) return;
    handlingBlock.current = true;
    void releaseBeforeLeaving(blocker.location.pathname).then((ok) => {
      handlingBlock.current = false;
      // 기다리는 동안 다른 이동(예: AUTH_REQUIRED 공통 처리)이 이 막음을 풀었을 수 있으므로 지금 막음을 다시 본다.
      const current = blockerRef.current;
      if (current.state !== 'blocked') return;
      if (ok) current.proceed();
      else current.reset();
    });
  }, [blocker, releaseBeforeLeaving]);

  // 로그아웃은 토큰을 지운 뒤 이동하므로, 토큰을 지우기 전에 이 화면에 먼저 묻는다(spec 7.8).
  useEffect(() => registerLeaveGuard(() => releaseBeforeLeaving()), [releaseBeforeLeaving]);

  /** '결제하기': 결제 준비(새 주문) → gateway에 따라 토스 결제창 또는 가짜 결제창(spec 7.3). */
  async function pay(hold: Hold) {
    if (!startPaying()) return;
    let preparation: PaymentPreparation;
    try {
      preparation = await preparePayment(hold.id);
    } catch (error) {
      stopPaying();
      if (!(error instanceof ApiError)) {
        crash(error);
        return;
      }
      applyBlockingError(error.code);
      showError(error.code);
      return;
    }
    if (preparation.gateway === 'FAKE') {
      stopPaying();
      setFakeCheckout(preparation);
      return;
    }
    // 토스 결제창이 열려 있는 동안(돌아올 주소로 옮기기 전까지)은 처리 중 문구를 그대로 둔다.
    try {
      if (preparation.clientKey === null) throw new Error('결제 준비 응답에 토스 화면용 키가 없습니다.');
      await openTossCheckout({
        clientKey: preparation.clientKey,
        orderId: preparation.orderId,
        orderName: preparation.orderName,
        amount: preparation.amount,
        ...returnUrls,
      });
      stopPaying();
    } catch (error) {
      stopPaying();
      // 결제창을 닫은 것은 오류가 아니라 결제창에서 취소한 것과 같다. 그 밖에는 결제창을 열지 못한 것이다(결정 0574의 B).
      if (isCheckoutCanceled(error)) show(CANCELED_MESSAGE, 'status');
      else show(errorMessage('PAYMENT_GATEWAY_ERROR'));
    }
  }

  /** 결제 승인. 결제창이 돌려보낸 세 값 그대로, 또는 '다시 시도'의 같은 값으로 보낸다(spec 7.3). */
  function confirm(request: PaymentConfirmRequest) {
    if (startPaying()) void sendConfirm(request);
  }

  /** 승인 요청을 보내고 응답대로 바꾼다. 부르기 전에 요청 중(startPaying)이어야 한다. */
  async function sendConfirm(request: PaymentConfirmRequest) {
    try {
      const result = await confirmPayment(request);
      settledRef.current = true;
      setRetry(null);
      setPaid(result);
      clearReturn();
    } catch (error) {
      if (!(error instanceof ApiError)) {
        crash(error);
        return;
      }
      if (UNKNOWN_RESULT_CODES.has(error.code)) {
        // 같은 값으로 다시 보내도록 주소의 결과를 지우지 않는다(새로고침해도 같은 값으로 다시 보낸다).
        setRetry(request);
        showError(error.code);
        return;
      }
      // 로그인 화면은 결과가 붙은 지금 주소로 돌려보내므로 주소를 그대로 둔다(공통 처리, spec 3.3).
      if (error.code === 'AUTH_REQUIRED') return;
      setRetry(null);
      applyBlockingError(error.code);
      if (error.code === 'HOLD_EXPIRED') show(EXPIRED_AFTER_CHECKOUT);
      else showError(error.code);
      clearReturn();
    } finally {
      stopPaying();
    }
  }

  /**
   * 결제창이 돌려보낸 결과를 처리한다. 성공이면 곧바로 승인을 보내고(버튼을 다시 누르지 않는다), 실패는 승인 없이 안내만 보여 준다
   * (토스 인증이 끝나지 않아 돈이 나가지 않았다). 승인을 보내지 않는 결과는 곧바로 주소에서 지운다.
   */
  function handleReturn(returned: CheckoutReturn) {
    if (returned.kind === 'success' && returned.confirm !== null) {
      confirm(returned.confirm);
      return;
    }
    if (returned.kind === 'fail') {
      noticeCount.current += 1;
      setNotice(failNotice(returned.code, noticeCount.current));
    }
    clearReturn();
  }

  // 결제창이 돌려보낸 주소로 들어왔으면(상태는 처음부터 그 결과다) 승인을 보내거나 주소에서 결과를 지운다.
  const handleEntryReturn = useEffectEvent(() => {
    if (handledEntry.current || initialReturn === null) return;
    handledEntry.current = true;
    if (confirmsOnEntry && initialReturn.kind === 'success' && initialReturn.confirm !== null) {
      void sendConfirm(initialReturn.confirm);
    } else {
      clearReturn();
    }
  });

  useEffect(() => {
    handleEntryReturn();
  }, []);

  /** 가짜 결제창의 버튼: 결제창을 닫고 토스처럼 돌아올 주소로 옮긴다. 같은 화면 안의 이동이라 해제하지 않는다. */
  function returnFromFakeCheckout(path: string) {
    setFakeCheckout(null);
    void navigate(path, { replace: true, state: location.state });
    const returned = checkoutReturnOf(new URL(path, window.location.origin).search);
    if (returned !== null) handleReturn(returned);
  }

  /**
   * '뒤로 가기': 그 공연의 좌석 선택 화면으로 돌아간다(결정 0130). 좌석 선택 화면에서 왔으면 브라우저 뒤로가기처럼 기록을 되돌리고,
   * 아니면(주소로 바로 들어옴, 로그인 뒤 돌아옴, 토스 결제창에서 돌아옴) 지금 기록을 좌석 선택 화면으로 바꾼다. 어느 쪽이든 라우터 이동이라 해제를 거친다.
   */
  function goBack(hold: Hold) {
    if (isFromSeatSelect(location.state)) void navigate(-1);
    else void navigate(performancePath(hold.performance.id), { replace: true });
  }

  if (paid !== null) {
    const { reservation } = paid;
    return (
      <section className={styles.page} aria-labelledby={titleId}>
        <h1 id={titleId}>예매 완료</h1>
        <p role="status" className={styles.done}>
          예매가 완료되었습니다.
        </p>
        <Booking performance={reservation.performance} seats={reservation.seats} amount={reservation.amount} />
        <Link to={RESERVATIONS_PATH}>내 예매</Link>
      </section>
    );
  }

  const hold = state.status === 'success' ? state.data : null;
  const expiredOnLoad = hold?.status === 'EXPIRED';
  const expired = expiredOnLoad || expiredByPayment;
  // 들어올 때 이미 만료됐으면 처음부터 만료 안내를 보여 준다(R3). 결제창 실패 주소의 안내보다 만료 안내가 먼저다(spec 7.3).
  const expiredNotice: Notice = { id: 0, message: errorMessage('HOLD_EXPIRED'), role: 'alert' };
  const shownNotice: Notice | null =
    notice !== null && !(expiredOnLoad && notice.yieldsToExpired) ? notice : expiredOnLoad ? expiredNotice : null;

  return (
    <section className={styles.page} aria-labelledby={titleId}>
      <h1 id={titleId}>결제</h1>
      <LoadStatus state={state} />
      {state.status === 'error' && state.code === 'NOT_FOUND' && <Link to={RESERVATIONS_PATH}>내 예매</Link>}
      {/* 결제창에서 돌아온 승인은 선점을 불러오기 전에도 보내므로, 처리 중 문구는 선점을 그리기 전에도 보여 준다. */}
      {hold === null && paying && <p role="status">결제를 처리하는 중입니다.</p>}
      {hold !== null && (
        <>
          <Booking performance={hold.performance} seats={hold.seats} amount={hold.amount} />
          <p className={styles.guide}>선택한 좌석은 5분 동안 잡아 둡니다. 5분 안에 결제해 주세요.</p>
          <p className={styles.guide}>테스트 결제라 실제로 돈이 나가지 않습니다.</p>
          {paying && <p role="status">결제를 처리하는 중입니다.</p>}
          {shownNotice !== null && (
            <p
              key={shownNotice.id}
              role={shownNotice.role}
              className={shownNotice.role === 'alert' ? styles.alert : styles.notice}
            >
              {shownNotice.message}
            </p>
          )}
          {gone && <Link to={RESERVATIONS_PATH}>내 예매</Link>}
          {/* 이 공연은 다시 골라도 예매할 수 없으므로 다른 공연을 고르러 가게 한다(R7). 떠날 때 선점 해제는 다른 이동과 같다. */}
          {started && <Link to={HOME_PATH}>공연 목록</Link>}
          <div className={styles.actions}>
            <Button size="lg" disabled={paying || leaving} onClick={() => goBack(hold)}>
              뒤로 가기
            </Button>
            {retry !== null ? (
              <Button variant="primary" size="lg" disabled={paying || leaving} onClick={() => void confirm(retry)}>
                다시 시도
              </Button>
            ) : (
              !gone && (
                <Button
                  variant="primary"
                  size="lg"
                  disabled={expired || started || paying || leaving}
                  onClick={() => void pay(hold)}
                >
                  결제하기
                </Button>
              )
            )}
          </div>
        </>
      )}
      {fakeCheckout !== null && (
        <FakeCheckoutDialog preparation={fakeCheckout} {...returnUrls} onReturn={returnFromFakeCheckout} />
      )}
    </section>
  );
}

interface BookingProps {
  performance: PerformanceSummary;
  seats: SeatRef[];
  amount: number;
}

/**
 * 공연 제목, 일시·장소, 좌석, 금액과 그 옆의 작은 포스터. 내 예매 화면의 항목과 같은 모양이다(결정 0131·0300).
 * 포스터는 제목이 글자로 옆에 있어 대체 글을 비운 꾸밈 그림이다.
 */
function Booking({ performance, seats, amount }: BookingProps) {
  return (
    <div className={styles.booking}>
      <Poster src={performance.posterUrl} alt="" />
      <div className={styles.bookingText}>
        <h2 className={styles.title}>{performance.title}</h2>
        <p className={styles.detail}>
          {formatDateTime(performance.startsAt)} · {performance.venue}
        </p>
        <p className={styles.detail}>좌석 {formatSeats(seats)}</p>
        <p className={styles.detail}>금액 {formatPrice(amount)}</p>
      </div>
    </div>
  );
}
