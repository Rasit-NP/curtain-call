import { useEffect, useId, useRef, useState, type FormEvent } from 'react';
import { errorMessage, isShownOnScreen } from '../../api/errorMessages';
import { ApiError, type ApiErrorCode } from '../../api/errors';
import { giftReservation } from '../../api/reservations';
import type { ReservationDetail, SeatRef } from '../../api/types';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { TextField } from '../../components/TextField';
import { formatDateTime, formatSeats, seatName } from '../../format';
import { isValidNickname, NICKNAME_HINT } from '../signup/signupRules';
import styles from './ReservationDetailPage.module.css';

/** 1단계 제목(spec 7.12) */
const NICKNAME_STEP_TITLE = '예매 선물하기';

/** 좌석 버튼이 있는데 고른 좌석이 없을 때 묶음 아래 문구(spec 7.12, 결정 0660의 3번 ②) */
const SEAT_REQUIRED = '선물할 좌석을 골라 주세요.';

/**
 * 2석 이상인데 나눠 선물할 수 없는 결제일 때 좌석 자리의 안내(spec 7.12, 결정 0660의 6번).
 * 7.6의 SPLIT_GIFT_NOT_ALLOWED 문구는 사람이 정한 이 안내 문장을 그대로 쓴 것이라 같은 곳에서 가져온다(결정 0664의 8번).
 */
const SPLIT_NOT_ALLOWED_NOTICE = errorMessage('SPLIT_GIFT_NOT_ALLOWED');

/** 2단계의 안내 두 줄(spec 7.12, 결정 0660의 3번 ③). 1석·통째·나눠 선물 모두 같다. */
const CONFIRM_GUIDE = ['선물한 좌석은 내 예매에서 빠지고 되돌릴 수 없습니다.', '받는 분이 취소하면 그 좌석의 금액은 내게 환불됩니다.'];

/**
 * 선물 응답 중 1단계로 돌아가 예매를 다시 불러올 code(spec 7.12, 결정 0664의 11번). 좌석이 지난 것이라 다시 골라야 하는 경우다.
 * 고른 좌석은 비우고 닉네임은 그대로 둔다.
 */
const RELOAD_CODES = ['RESERVATION_CHANGED', 'SPLIT_GIFT_NOT_ALLOWED'] as const;

type ReloadCode = (typeof RELOAD_CODES)[number];

function isReloadCode(code: ApiErrorCode): code is ReloadCode {
  return (RELOAD_CODES as readonly string[]).includes(code);
}

/** 1단계 칸이 빈칸일 때의 문구(spec 7.12, 결정 0400의 10번) */
const RECIPIENT_REQUIRED = '받는 분 닉네임을 입력해 주세요.';

/**
 * 선물 응답 중 입력을 둔 1단계로 돌아가 닉네임 칸 아래에 문구를 보여 줄 code(spec 7.12). 받는 분을 바꾸면 선물할 수 있는 경우다.
 * RECIPIENT_NOT_FOUND·GIFT_TO_SELF는 7.6 문구, HOLD_LIMIT_EXCEEDED는 내 한도가 아니라 받는 사람의 한도라 선물 창 전용 문구다(spec 7.6 아래).
 */
const BACK_TO_NICKNAME: Partial<Record<ApiErrorCode, string>> = {
  RECIPIENT_NOT_FOUND: errorMessage('RECIPIENT_NOT_FOUND'),
  GIFT_TO_SELF: errorMessage('GIFT_TO_SELF'),
  HOLD_LIMIT_EXCEEDED: '받는 분이 이 공연에서 가질 수 있는 좌석(4석)을 넘어 선물할 수 없습니다.',
};

/**
 * 선물 응답 중 창을 닫고 상세 화면에 보여 줄 code(spec 7.12). 받는 분을 바꿔도 이 예매는 선물할 수 없는 경우다.
 * 화면이 어떻게 바꿀지(CLOSED, 선물받은 예매, 404 문구, 입장한 예매로 다시 불러오기)는 예매 상세가 정한다.
 */
const CLOSING_CODES = ['PERFORMANCE_STARTED', 'REGIFT_NOT_ALLOWED', 'NOT_FOUND', 'RESERVATION_CHECKED_IN'] as const;

export type GiftClosingCode = (typeof CLOSING_CODES)[number];

function isClosingCode(code: ApiErrorCode): code is GiftClosingCode {
  return (CLOSING_CODES as readonly string[]).includes(code);
}

type Step = 'nickname' | 'confirm';

/** 2단계 창 안의 오류 문구. id가 바뀌면 같은 문구라도 새로 그려 화면 읽기 프로그램이 다시 읽는다. */
interface SendError {
  id: number;
  code: ApiErrorCode;
}

/** 1단계 좌석 자리 아래의 다시 불러온 까닭(RESERVATION_CHANGED·SPLIT_GIFT_NOT_ALLOWED). id가 바뀌면 같은 문구라도 새로 그린다. */
interface ReloadNotice {
  id: number;
  code: ReloadCode;
}

/**
 * 다음에 그린 뒤 초점을 줄 곳. id가 바뀌면 같은 곳이라도 다시 옮긴다.
 * first: 첫 좌석 버튼(없으면 닉네임 칸). 예매를 다시 불러오는 중이면 닉네임 칸에 두었다가 불러온 뒤 다시 정한다.
 */
interface FocusRequest {
  target: 'nickname' | 'back' | 'first';
  id: number;
}

/** 좌석 버튼(고르는 자리)을 보여 줄지: 2석 이상이고 나눠 선물할 수 있는 결제(spec 7.12, 결정 0664의 9번). */
function hasSeatChoice(reservation: ReservationDetail): boolean {
  return reservation.seats.length >= 2 && reservation.splittable;
}

/** 받는 분 닉네임 칸 검사(회원가입의 닉네임 칸과 같은 규칙, spec 6.11·7.10). 맞으면 null, 아니면 칸 아래 문구다. */
function checkRecipient(value: string): string | null {
  if (value === '') return RECIPIENT_REQUIRED;
  // 규칙에 맞지 않을 뿐이면 안내 글자 자체를 오류로 바꿔 보여 준다(회원가입과 같다).
  return isValidNickname(value) ? null : NICKNAME_HINT;
}

export interface GiftDialogProps {
  /** 선물할 예매. 거절(RELOAD_CODES) 뒤 예매 상세가 다시 불러오는 동안은 null이다. */
  reservation: ReservationDetail | null;
  /** '닫기'·Esc(요청 중이 아닐 때) */
  onClose: () => void;
  /** 선물 요청을 보낼 때(나눠 선물 뒤 안내를 지운다, spec 7.12) */
  onSend: () => void;
  /**
   * 선물 응답 204. recipient는 보낸 받는 분 닉네임(NFC), seats는 보낸 좌석(API 순서), whole은 모든 좌석을 보냈는지(통째 선물)다.
   * 화면이 떠 있을 때만 부른다.
   */
  onGifted: (recipient: string, seats: SeatRef[], whole: boolean) => void;
  /** 창을 닫을 선물 응답(409 PERFORMANCE_STARTED, 409 REGIFT_NOT_ALLOWED, 404 NOT_FOUND). 화면이 떠 있을 때만 부른다. */
  onRejected: (code: GiftClosingCode) => void;
  /** 예매를 다시 불러올 선물 응답(409 RESERVATION_CHANGED, 409 SPLIT_GIFT_NOT_ALLOWED). 창은 1단계로 돌아가 열려 있다. 화면이 떠 있을 때만 부른다. */
  onStale: () => void;
  /** 창이 닫힐 때 여는 버튼을 누를 수 없게 됐거나 없어졌으면 초점을 줄 곳(결정 0380) */
  returnFocusFallback: () => HTMLElement | null;
}

/**
 * 예매 선물 창(spec 7.12, R10). 앱 안의 창 하나를 두 단계로 쓴다(결정 0400·0402·0660·0664).
 * - 1단계 '예매 선물하기': 좌석 자리(2석 이상이고 나눠 선물할 수 있으면 '선물할 좌석' 버튼 묶음, 나눌 수 없으면 안내, 1석이면 없음),
 *   받는 분 닉네임 칸, '닫기'·'다음'. '다음'(칸에서 Enter 포함)을 누를 때 좌석과 닉네임을 함께 검사하고 초점을 위에서 첫 오류에 둔다.
 *   맞으면 서버에 묻지 않고 2단계로 간다. 처음 초점은 첫 좌석 버튼(없으면 칸)이다.
 * - 2단계 '{닉네임}님에게 선물할까요?': 공연 제목, 일시·장소, 보내는 좌석, 일부를 골랐으면 내게 남는 좌석, 안내 두 줄, '이전'·'선물하기'.
 *   초점은 되돌리기 쉬운 '이전'이다. '선물하기'가 seatIds를 담아 요청을 보내고 자동으로 다시 보내지 않는다. 요청 중에는 두 버튼을 막고(Esc도) '예매를 선물하는 중입니다.'를 보여 준다.
 * - 응답: 204와 창을 닫는 응답은 예매 상세에 넘긴다. RECIPIENT_NOT_FOUND·GIFT_TO_SELF·HOLD_LIMIT_EXCEEDED는 입력을 둔 1단계 칸 아래에,
 *   RESERVATION_CHANGED·SPLIT_GIFT_NOT_ALLOWED는 고른 좌석을 비운 1단계의 좌석 자리 아래에 두고 예매 상세가 다시 불러온다(결정 0664의 11번, 0680).
 *   그 밖의 오류와 응답 없음은 2단계 버튼 위에 보여 주고 '선물하기'를 다시 누를 수 있게 둔다(다시 누르면 문구를 지운다). 401 AUTH_REQUIRED는 그리지 않고 공통 처리에 맡긴다(결정 0132).
 * - 요청 중에 화면을 떠나면 이 창도 사라진다. 떠난 뒤 온 응답으로는 아무것도 하지 않는다(결정 0132).
 * 닫았다가 다시 열면 아무 좌석도 고르지 않은 빈 칸의 1단계부터다(예매 상세가 창을 새로 만든다).
 */
export function GiftDialog({ reservation, onClose, onSend, onGifted, onRejected, onStale, returnFocusFallback }: GiftDialogProps) {
  const seatsLabelId = useId();
  const seatErrorId = useId();
  const [step, setStep] = useState<Step>('nickname');
  const [nickname, setNickname] = useState('');
  // 고른 좌석의 id. 좌석 버튼이 있을 때만 쓴다.
  const [selected, setSelected] = useState<ReadonlySet<number>>(() => new Set());
  // 좌석 버튼이 있는데 고르지 않고 '다음'을 눌렀다. 좌석을 하나 고르면 지운다.
  const [seatError, setSeatError] = useState(false);
  // 1단계 칸 아래 문구. 화면 검사 문구와 1단계로 돌아온 선물 응답의 문구가 같은 자리를 쓴다.
  const [message, setMessage] = useState<string | null>(null);
  const [reloadNotice, setReloadNotice] = useState<ReloadNotice | null>(null);
  const [sending, setSending] = useState(false);
  const [sendError, setSendError] = useState<SendError | null>(null);
  const [focusRequest, setFocusRequest] = useState<FocusRequest | null>(null);
  const counter = useRef(0);
  const nicknameRef = useRef<HTMLInputElement>(null);
  const firstSeatRef = useRef<HTMLButtonElement>(null);
  const backRef = useRef<HTMLButtonElement>(null);
  // 다시 불러오는 동안 미뤄 둔 'first' 요청과, 그때 닉네임 칸에 있던 값
  const deferredFirst = useRef<{ id: number; value: string } | null>(null);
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

  // 단계가 바뀌거나 요청이 끝난 뒤에는 새로 그린 요소(막혔다가 풀린 버튼 포함)에 초점을 준다.
  // 'first'는 다시 불러오는 동안(reservation이 null) 닉네임 칸에 두고, 불러온 뒤 첫 좌석 버튼(없으면 닉네임 칸)으로 옮긴다.
  // 다만 기다리는 동안 사용자가 칸을 고쳐 쓰거나 다른 곳으로 초점을 옮겼으면 그대로 둔다(결정 0683).
  useEffect(() => {
    if (focusRequest === null) return;
    if (focusRequest.target === 'back') {
      backRef.current?.focus();
      return;
    }
    const field = nicknameRef.current;
    if (focusRequest.target === 'nickname') {
      field?.focus();
      return;
    }
    if (reservation === null) {
      field?.focus();
      deferredFirst.current = { id: focusRequest.id, value: field?.value ?? '' };
      return;
    }
    const deferred = deferredFirst.current;
    deferredFirst.current = null;
    if (deferred !== null && deferred.id === focusRequest.id && (document.activeElement !== field || field?.value !== deferred.value)) return;
    (firstSeatRef.current ?? field)?.focus();
  }, [focusRequest, reservation]);

  function nextId(): number {
    counter.current += 1;
    return counter.current;
  }

  function focusOn(target: FocusRequest['target']) {
    setFocusRequest({ target, id: nextId() });
  }

  /** ApiError가 아닌 예외는 코드 실수이므로 삼키지 않고 라우터의 오류 화면으로 넘긴다(useLoad와 같다). */
  function crash(error: unknown) {
    setFatal(() => {
      throw error;
    });
  }

  function handleChange(value: string) {
    setNickname(value);
    // 문구가 떠 있으면 고치는 동안 바로 다시 검사한다. 선물 응답의 문구도 칸을 고치면 사라진다(회원가입의 서버 오류와 같다).
    if (message !== null) setMessage(checkRecipient(value));
  }

  function toggleSeat(id: number) {
    const next = new Set(selected);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    setSelected(next);
    // 좌석을 하나 고르면 좌석 문구가 사라진다(spec 7.12). 다시 모두 풀어도 '다음'을 누를 때까지 다시 띄우지 않는다.
    if (next.size > 0) setSeatError(false);
  }

  function next(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    // 다시 불러오는 중에는 '다음'이 막혀 있다. 칸에서 Enter를 눌러도 같다.
    if (reservation === null) return;
    const seatMissing = hasSeatChoice(reservation) && selected.size === 0;
    const checked = checkRecipient(nickname);
    setSeatError(seatMissing);
    setMessage(checked);
    if (seatMissing) {
      focusOn('first');
      return;
    }
    if (checked !== null) {
      focusOn('nickname');
      return;
    }
    // 다시 고른 좌석으로 넘어가면 다시 불러온 까닭은 지운다(결정 0681).
    setReloadNotice(null);
    setStep('confirm');
    focusOn('back');
  }

  function back() {
    setSendError(null);
    setStep('nickname');
    focusOn('nickname');
  }

  async function send(current: ReservationDetail, seats: SeatRef[]) {
    if (inFlight.current) return;
    inFlight.current = true;
    setSendError(null);
    setSending(true);
    onSend();
    const recipient = nickname.normalize('NFC');
    try {
      await giftReservation(
        current.id,
        recipient,
        seats.map((seat) => seat.id),
      );
      // 요청 중에 떠났으면 옮기지 않는다. 선물이 됐으면 내 예매에서 빠져 있다(결정 0132). 예매 상세가 창을 닫으므로 막아 둔 채로 둔다.
      if (mounted.current) onGifted(recipient, seats, seats.length === current.seats.length);
      return;
    } catch (error) {
      if (!(error instanceof ApiError)) {
        crash(error);
        return;
      }
      if (!mounted.current) return;
      if (isClosingCode(error.code)) {
        // 예매 상세가 창을 닫는다.
        onRejected(error.code);
        return;
      }
      const backMessage = BACK_TO_NICKNAME[error.code];
      if (backMessage !== undefined) {
        setStep('nickname');
        setMessage(backMessage);
        focusOn('nickname');
      } else if (isReloadCode(error.code)) {
        // 좌석이 지난 것이다. 고른 좌석을 비우고 닉네임은 둔 1단계로 돌아가, 예매 상세가 다시 불러온 좌석으로 좌석 자리를 다시 그린다.
        setStep('nickname');
        setSelected(new Set());
        setSeatError(false);
        setReloadNotice({ id: nextId(), code: error.code });
        focusOn('first');
        onStale();
      } else {
        // 그 밖의 오류와 응답 없음: 2단계에 머물러 다시 보낼 수 있다(같은 받는 분·같은 좌석이면 이미 선물됐어도 204, spec 6.15).
        if (isShownOnScreen(error.code)) setSendError({ id: nextId(), code: error.code });
        focusOn('back');
      }
    }
    inFlight.current = false;
    setSending(false);
  }

  const recipient = nickname.normalize('NFC');

  // 2단계는 선물 응답을 기다리는 동안에만 열려 있고, 그동안 예매 상세는 다시 불러오지 않는다(reservation이 null이 아니다).
  if (step === 'confirm' && reservation !== null) {
    const { performance } = reservation;
    const choosing = hasSeatChoice(reservation);
    // 보낼 좌석: 고른 좌석(API 순서), 좌석 버튼이 없으면 이 예매의 모든 좌석(spec 7.12).
    const sendSeats = choosing ? reservation.seats.filter((seat) => selected.has(seat.id)) : reservation.seats;
    const keptSeats = reservation.seats.filter((seat) => !sendSeats.includes(seat));
    return (
      <Dialog title={`${recipient}님에게 선물할까요?`} busy={sending} onClose={onClose} returnFocusFallback={returnFocusFallback}>
        <div className={styles.confirm}>
          <p className={styles.confirmTitle}>{performance.title}</p>
          <p>
            {formatDateTime(performance.startsAt)} · {performance.venue}
          </p>
          <p>보내는 좌석 {formatSeats(sendSeats)}</p>
          {keptSeats.length > 0 && <p>내게 남는 좌석 {formatSeats(keptSeats)}</p>}
        </div>
        <div className={styles.giftWarning}>
          {CONFIRM_GUIDE.map((line) => (
            <p key={line}>{line}</p>
          ))}
        </div>
        {sending && (
          <p role="status" className={styles.status}>
            예매를 선물하는 중입니다.
          </p>
        )}
        {sendError !== null && (
          <p key={sendError.id} role="alert" className={styles.alert}>
            {errorMessage(sendError.code)}
          </p>
        )}
        <div className={styles.dialogActions}>
          {/* 되돌릴 수 없는 일을 확인하는 단계라 되돌리기 쉬운 쪽에 초점을 둔다(결정 0402). */}
          <Button ref={backRef} size="lg" disabled={sending} onClick={back}>
            이전
          </Button>
          <Button variant="primary" size="lg" disabled={sending} onClick={() => void send(reservation, sendSeats)}>
            선물하기
          </Button>
        </div>
      </Dialog>
    );
  }

  const choosing = reservation !== null && hasSeatChoice(reservation);
  const splitNoticeShown = reservation !== null && reservation.seats.length >= 2 && !reservation.splittable;
  // 나눌 수 없다는 거절 뒤 좌석 자리에 같은 문장이 이미 있으면 다시 보이지 않는다(결정 0680의 1번). 다시 불러오는 동안은 까닭을 보이지 않는다.
  const reloadMessage =
    reservation === null || reloadNotice === null || (reloadNotice.code === 'SPLIT_GIFT_NOT_ALLOWED' && splitNoticeShown) ? null : reloadNotice;

  return (
    <Dialog title={NICKNAME_STEP_TITLE} busy={sending} onClose={onClose} returnFocusFallback={returnFocusFallback}>
      <form className={styles.giftForm} noValidate onSubmit={next}>
        {reservation === null && (
          <p role="status" className={styles.status}>
            불러오는 중입니다.
          </p>
        )}
        {choosing && (
          <div
            role="group"
            aria-labelledby={seatsLabelId}
            aria-describedby={seatError ? seatErrorId : undefined}
            className={styles.giftSeatField}
          >
            <p id={seatsLabelId} className={styles.giftSeatLabel}>
              선물할 좌석
            </p>
            <div className={styles.giftSeats}>
              {reservation.seats.map((seat, index) => (
                <Button
                  key={seat.id}
                  ref={index === 0 ? firstSeatRef : undefined}
                  className={styles.giftSeat}
                  aria-pressed={selected.has(seat.id)}
                  onClick={() => toggleSeat(seat.id)}
                  data-autofocus={index === 0 ? true : undefined}
                >
                  {seatName(seat)}
                </Button>
              ))}
            </div>
            {seatError && (
              <p id={seatErrorId} className={styles.giftSeatError}>
                {SEAT_REQUIRED}
              </p>
            )}
          </div>
        )}
        {splitNoticeShown &&
          (reloadNotice?.code === 'SPLIT_GIFT_NOT_ALLOWED' ? (
            // 나눌 수 없다는 거절로 다시 불러왔으면 같은 문장을 읽어 준다(결정 0683). 보이는 문장은 그대로 하나다.
            <p key={reloadNotice.id} role="alert" className={styles.giftSeatNotice}>
              {SPLIT_NOT_ALLOWED_NOTICE}
            </p>
          ) : (
            <p className={styles.giftSeatNotice}>{SPLIT_NOT_ALLOWED_NOTICE}</p>
          ))}
        {reloadMessage !== null && (
          <p key={reloadMessage.id} role="alert" className={styles.alert}>
            {errorMessage(reloadMessage.code)}
          </p>
        )}
        <TextField
          ref={nicknameRef}
          label="받는 분 닉네임"
          type="text"
          name="recipientNickname"
          autoComplete="off"
          autoCapitalize="none"
          autoCorrect="off"
          spellCheck={false}
          value={nickname}
          onChange={(event) => handleChange(event.target.value)}
          // 규칙에 맞지 않을 뿐이면 안내 글자를 오류로(빨간색) 바꾸고, 따로 문구가 있으면 안내 글자 아래에 더한다(회원가입과 같다).
          hint={message === NICKNAME_HINT ? undefined : NICKNAME_HINT}
          error={message ?? undefined}
          data-autofocus={choosing ? undefined : true}
        />
        <div className={styles.dialogActions}>
          <Button size="lg" onClick={onClose}>
            닫기
          </Button>
          <Button type="submit" variant="primary" size="lg" disabled={reservation === null}>
            다음
          </Button>
        </div>
      </form>
    </Dialog>
  );
}
