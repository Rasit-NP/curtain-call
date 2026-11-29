import { useEffect, useRef, useState, type FormEvent } from 'react';
import { errorMessage, isShownOnScreen } from '../../api/errorMessages';
import { ApiError, type ApiErrorCode } from '../../api/errors';
import { giftReservation } from '../../api/reservations';
import type { ReservationDetail } from '../../api/types';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { TextField } from '../../components/TextField';
import { formatDateTime, formatSeats } from '../../format';
import { isValidNickname, NICKNAME_HINT } from '../signup/signupRules';
import styles from './ReservationDetailPage.module.css';

/** 1단계 제목(spec 7.12) */
const NICKNAME_STEP_TITLE = '예매 선물하기';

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
 * 화면이 어떻게 바꿀지(CLOSED, 선물받은 예매, 404 문구)는 예매 상세가 정한다.
 */
const CLOSING_CODES = ['PERFORMANCE_STARTED', 'REGIFT_NOT_ALLOWED', 'NOT_FOUND'] as const;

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

/** 다음에 그린 뒤 초점을 줄 곳. id가 바뀌면 같은 곳이라도 다시 옮긴다. */
interface FocusRequest {
  target: 'nickname' | 'back';
  id: number;
}

/** 받는 분 닉네임 칸 검사(회원가입의 닉네임 칸과 같은 규칙, spec 6.11·7.10). 맞으면 null, 아니면 칸 아래 문구다. */
function checkRecipient(value: string): string | null {
  if (value === '') return RECIPIENT_REQUIRED;
  // 규칙에 맞지 않을 뿐이면 안내 글자 자체를 오류로 바꿔 보여 준다(회원가입과 같다).
  return isValidNickname(value) ? null : NICKNAME_HINT;
}

export interface GiftDialogProps {
  reservation: ReservationDetail;
  /** '닫기'·Esc(요청 중이 아닐 때) */
  onClose: () => void;
  /** 선물 응답 204. recipient는 보낸 받는 분 닉네임(NFC)이다. 화면이 떠 있을 때만 부른다. */
  onGifted: (recipient: string) => void;
  /** 창을 닫을 선물 응답(409 PERFORMANCE_STARTED, 409 REGIFT_NOT_ALLOWED, 404 NOT_FOUND). 화면이 떠 있을 때만 부른다. */
  onRejected: (code: GiftClosingCode) => void;
  /** 창이 닫힐 때 '선물하기'를 누를 수 없게 됐으면 초점을 줄 곳(결정 0380) */
  returnFocusFallback: () => HTMLElement | null;
}

/**
 * 예매 선물 창(spec 7.12, R10). 앱 안의 창 하나를 두 단계로 쓴다(결정 0400·0402).
 * - 1단계 '예매 선물하기': 받는 분 닉네임 칸('한글·영문·숫자 2~10자' 안내), '닫기'·'다음'. '다음'(칸에서 Enter 포함)을 누를 때 닉네임 규칙을 검사하고,
 *   문구가 뜬 뒤에는 고치는 동안 다시 검사한다(회원가입과 같다). 맞으면 서버에 묻지 않고 2단계로 간다. 초점은 칸이다.
 * - 2단계 '{닉네임}님에게 선물할까요?': 공연 제목, 일시·장소, 좌석, 되돌릴 수 없다는 안내, '이전'·'선물하기'. 초점은 되돌리기 쉬운 '이전'이다.
 *   '선물하기'가 요청을 보내고 자동으로 다시 보내지 않는다. 요청 중에는 두 버튼을 막고(Esc도) '예매를 선물하는 중입니다.'를 보여 준다.
 * - 응답: 204와 창을 닫는 응답은 예매 상세에 넘긴다. RECIPIENT_NOT_FOUND·GIFT_TO_SELF·HOLD_LIMIT_EXCEEDED는 입력을 둔 1단계 칸 아래에,
 *   그 밖의 오류와 응답 없음은 2단계 버튼 위에 보여 주고
 *   '선물하기'를 다시 누를 수 있게 둔다(다시 누르면 문구를 지운다). 401 AUTH_REQUIRED는 그리지 않고 공통 처리에 맡긴다(결정 0132).
 * - 요청 중에 화면을 떠나면 이 창도 사라진다. 떠난 뒤 온 응답으로는 아무것도 하지 않는다(결정 0132).
 * 닫았다가 다시 열면 빈 칸의 1단계부터다(예매 상세가 창을 새로 만든다).
 */
export function GiftDialog({ reservation, onClose, onGifted, onRejected, returnFocusFallback }: GiftDialogProps) {
  const [step, setStep] = useState<Step>('nickname');
  const [nickname, setNickname] = useState('');
  // 1단계 칸 아래 문구. 화면 검사 문구와 1단계로 돌아온 선물 응답의 문구가 같은 자리를 쓴다.
  const [message, setMessage] = useState<string | null>(null);
  const [sending, setSending] = useState(false);
  const [sendError, setSendError] = useState<SendError | null>(null);
  const [focusRequest, setFocusRequest] = useState<FocusRequest | null>(null);
  const counter = useRef(0);
  const nicknameRef = useRef<HTMLInputElement>(null);
  const backRef = useRef<HTMLButtonElement>(null);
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
  useEffect(() => {
    if (focusRequest === null) return;
    (focusRequest.target === 'nickname' ? nicknameRef : backRef).current?.focus();
  }, [focusRequest]);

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

  function next(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const checked = checkRecipient(nickname);
    setMessage(checked);
    if (checked !== null) {
      focusOn('nickname');
      return;
    }
    setStep('confirm');
    focusOn('back');
  }

  function back() {
    setSendError(null);
    setStep('nickname');
    focusOn('nickname');
  }

  async function send() {
    if (inFlight.current) return;
    inFlight.current = true;
    setSendError(null);
    setSending(true);
    const recipient = nickname.normalize('NFC');
    try {
      await giftReservation(reservation.id, recipient);
      // 요청 중에 떠났으면 옮기지 않는다. 선물이 됐으면 내 예매에서 빠져 있다(결정 0132). 화면이 바뀌므로 막아 둔 채로 둔다.
      if (mounted.current) onGifted(recipient);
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
      } else {
        // 그 밖의 오류와 응답 없음: 2단계에 머물러 다시 보낼 수 있다(같은 받는 분이면 이미 선물됐어도 204, spec 6.15).
        if (isShownOnScreen(error.code)) setSendError({ id: nextId(), code: error.code });
        focusOn('back');
      }
    }
    inFlight.current = false;
    setSending(false);
  }

  const recipient = nickname.normalize('NFC');
  const { performance } = reservation;

  return (
    <Dialog
      title={step === 'nickname' ? NICKNAME_STEP_TITLE : `${recipient}님에게 선물할까요?`}
      busy={sending}
      onClose={onClose}
      returnFocusFallback={returnFocusFallback}
    >
      {step === 'nickname' ? (
        <form className={styles.giftForm} noValidate onSubmit={next}>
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
            data-autofocus
          />
          <div className={styles.dialogActions}>
            <Button size="lg" onClick={onClose}>
              닫기
            </Button>
            <Button type="submit" variant="primary" size="lg">
              다음
            </Button>
          </div>
        </form>
      ) : (
        <>
          <div className={styles.confirm}>
            <p className={styles.confirmTitle}>{performance.title}</p>
            <p>
              {formatDateTime(performance.startsAt)} · {performance.venue}
            </p>
            <p>좌석 {formatSeats(reservation.seats)}</p>
          </div>
          <p className={styles.giftWarning}>
            선물하면 내 예매에서 빠지고 되돌릴 수 없습니다. 받는 분이 예매를 취소하면 결제 금액은 내게 환불됩니다.
          </p>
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
            <Button variant="primary" size="lg" disabled={sending} onClick={() => void send()}>
              선물하기
            </Button>
          </div>
        </>
      )}
    </Dialog>
  );
}
