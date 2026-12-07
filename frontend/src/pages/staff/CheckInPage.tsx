import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, useParams } from 'react-router';
import { errorMessage } from '../../api/errorMessages';
import { ApiError, type ApiErrorCode } from '../../api/errors';
import {
  alreadyCheckedInAtOf,
  checkIn,
  getCheckInPerformances,
  wrongPerformanceOf,
  type Ticket,
  type WrongPerformance,
} from '../../api/staff';
import type { CheckIn } from '../../api/types';
import { Button } from '../../components/Button';
import { LoadStatus } from '../../components/LoadStatus';
import { TextField } from '../../components/TextField';
import { useLoad } from '../../components/useLoad';
import { formatDateTime, formatSeats, formatTime } from '../../format';
import { STAFF_PATH } from '../../paths';
import styles from './CheckInPage.module.css';
import { openRearCamera, stopCamera } from './camera';
import { loadQrDecoder, startQrReader, type FrameDecoder } from './qrReader';
import { formatReservationNumber, isEntryCode, RESERVATION_NUMBER_DIGITS } from './ticketInput';
import { StaffOnlyNotice, StaffScreen } from './StaffOnly';

/**
 * 직원 화면: 입장 처리(/staff/performances/:performanceId, spec 7.14, R15, 결정 0722·0724·0734·0735).
 * 고른 회차는 회차 목록(6.18)에서 찾는다. 목록에 없으면 NOT_FOUND 문구와 '회차 바꾸기'만 보인다.
 * 카메라와 입장 처리는 CheckInDesk가 맡는다. 요청이 403 FORBIDDEN이면 Desk를 지워(카메라가 꺼진다) 직원만 쓸 수 있다는 문구를 보인다.
 */
export function CheckInPage() {
  return (
    <StaffScreen>
      <CheckInLoader />
    </StaffScreen>
  );
}

function CheckInLoader() {
  const { performanceId = '' } = useParams();
  const state = useLoad(getCheckInPerformances);
  const [forbidden, setForbidden] = useState(false);
  const onForbidden = useCallback(() => setForbidden(true), []);

  if (forbidden || (state.status === 'error' && state.code === 'FORBIDDEN')) return <StaffOnlyNotice />;
  if (state.status !== 'success') return <LoadStatus state={state} />;

  const performance = state.data.find((candidate) => String(candidate.id) === performanceId);
  if (performance === undefined) {
    return (
      <>
        <p role="alert" className={styles.notice}>
          {errorMessage('NOT_FOUND')}
        </p>
        <ChangePerformanceLink />
      </>
    );
  }
  return (
    <>
      <div className={styles.performance}>
        <div className={styles.performanceText}>
          <p className={styles.performanceTitle}>{performance.title}</p>
          <p className={styles.performanceWhen}>{`${formatDateTime(performance.startsAt)} · ${performance.venue}`}</p>
        </div>
        <ChangePerformanceLink />
      </div>
      <CheckInDesk performanceId={performanceId} onForbidden={onForbidden} />
    </>
  );
}

function ChangePerformanceLink({ primary = false }: { primary?: boolean }) {
  return (
    <Link className={primary ? styles.changePrimary : styles.change} to={STAFF_PATH}>
      회차 바꾸기
    </Link>
  );
}

type CameraState = 'off' | 'starting' | 'on' | 'unavailable';

/** 결과 자리의 내용. ok: 입장 완료, rejected: 입장할 수 없음(표의 거절, 회차의 거절), error: 그 밖의 오류(7.6 문구만) */
type Result =
  | { kind: 'ok'; checkIn: CheckIn }
  | { kind: 'rejected'; message: string; changePerformance: boolean }
  | { kind: 'error'; message: string };

/** 표의 거절: '입장할 수 없습니다'와 이유, 아래 버튼 '다음 표 찍기' */
const TICKET_REJECTIONS: readonly ApiErrorCode[] = [
  'TICKET_NOT_FOUND',
  'TICKET_REPLACED',
  'TICKET_CANCELED',
  'WRONG_PERFORMANCE',
  'ALREADY_CHECKED_IN',
];
/** 회차의 거절: 어떤 표를 찍어도 같으므로 아래 버튼이 '회차 바꾸기'다(결정 0722의 4번). */
const PERFORMANCE_REJECTIONS: readonly ApiErrorCode[] = ['CHECK_IN_CLOSED', 'NOT_FOUND'];

function resultOf(error: ApiError): Result {
  const wrong = wrongPerformanceOf(error);
  if (wrong !== null) {
    return { kind: 'rejected', message: `다른 회차의 표입니다 (${whenAndWhere(wrong)})`, changePerformance: false };
  }
  const checkedInAt = alreadyCheckedInAtOf(error);
  if (checkedInAt !== null) {
    return { kind: 'rejected', message: `이미 입장한 표입니다 (${formatTime(checkedInAt)} 입장)`, changePerformance: false };
  }
  if (TICKET_REJECTIONS.includes(error.code)) {
    return { kind: 'rejected', message: errorMessage(error.code), changePerformance: false };
  }
  if (PERFORMANCE_REJECTIONS.includes(error.code)) {
    return { kind: 'rejected', message: errorMessage(error.code), changePerformance: true };
  }
  return { kind: 'error', message: errorMessage(error.code) };
}

function whenAndWhere(performance: WrongPerformance): string {
  return `${formatDateTime(performance.startsAt)} · ${performance.venue}`;
}

/**
 * 카메라(QR 코드)와 예매번호 칸으로 표를 입장 처리한다.
 * - 카메라는 '카메라 켜기'를 눌러야 연다. 읽기는 카메라가 켜져 있고, 결과가 없고, 요청 중이 아닐 때만 돈다(결과가 떠 있는 동안 같은 QR 코드를 다시 읽지 않는다).
 * - 화면을 떠나면(카메라를 여는 중이었어도) 카메라를 끈다. 떠난 뒤 온 응답은 버린다.
 * - 켜 둔 카메라를 브라우저가 끊으면(앱 바꿈, 권한 회수, 다른 앱이 가져감) 카메라를 쓸 수 없다는 안내와 '카메라 켜기'를 보인다(결정 0724의 3번).
 * - 예매번호로 보낸 결과가 오면 초점을 칸에 두고, 입장 완료면 칸을 비우며, 그 밖이면 번호를 남긴 채 전체 선택한다(결정 0724의 1번).
 *   그래야 다음 번호를 바로 치고, 같은 번호를 Enter로 다시 보내 방금 뜬 입장 완료가 '이미 입장'으로 바뀌지 않는다.
 * - '다음 표 찍기'를 누르면 카메라 화면이 보일 때는 카메라 화면에, 없으면 예매번호 칸에 초점을 둔다(결정 0734·0735). 휴대폰은 칸에 초점이 가면 키패드를 띄운다.
 */
function CheckInDesk({ performanceId, onForbidden }: { performanceId: string; onForbidden: () => void }) {
  const [cameraState, setCameraState] = useState<CameraState>('off');
  const [result, setResult] = useState<Result | null>(null);
  const [pending, setPending] = useState(false);
  const [number, setNumber] = useState('');
  const [throwError, setThrowError] = useState<unknown>(null);
  if (throwError !== null) throw throwError;

  const mounted = useRef(true);
  const pendingRef = useRef(false);
  const streamRef = useRef<MediaStream | null>(null);
  const decoderRef = useRef<FrameDecoder | null>(null);
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const cameraButtonRef = useRef<HTMLButtonElement | null>(null);
  const numberRef = useRef<HTMLInputElement | null>(null);
  /**
   * 예매번호로 보낸 결과가 온 뒤 칸에 할 일: 비우고 초점(clear), 남긴 채 전체 선택(select)과 보낸 번호. 카메라 결과는 칸을 건드리지 않는다(null).
   * 요청 중에 칸을 고쳐 치기 시작했으면(칸이 보낸 번호와 다름) 친 글자를 비우거나 선택하지 않고 초점만 둔다.
   */
  const numberAfterResult = useRef<{ action: 'clear' | 'select'; sent: string } | null>(null);
  /** '다음 표 찍기'를 눌러 결과가 사라진 뒤 초점을 옮길지(결정 0734·0735). */
  const focusAfterNextTicket = useRef(false);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
      if (streamRef.current !== null) stopCamera(streamRef.current);
      streamRef.current = null;
    };
  }, []);

  const submit = useCallback(
    (ticket: Ticket) => {
      const sent = 'reservationNumber' in ticket ? ticket.reservationNumber : null;
      if (pendingRef.current) return;
      pendingRef.current = true;
      setPending(true);
      const settle = (next: Result | null) => {
        pendingRef.current = false;
        if (!mounted.current) return;
        setPending(false);
        if (next === null) return;
        if (sent !== null) {
          numberAfterResult.current = { action: next.kind === 'ok' ? 'clear' : 'select', sent };
          if (next.kind === 'ok') setNumber((current) => (current === sent ? '' : current));
        }
        setResult(next);
      };
      checkIn(performanceId, ticket).then(
        (done) => settle({ kind: 'ok', checkIn: done }),
        (error: unknown) => {
          if (!(error instanceof ApiError)) {
            settle(null);
            if (mounted.current) setThrowError(error);
            return;
          }
          if (error.code === 'FORBIDDEN') {
            settle(null);
            if (mounted.current) onForbidden();
            return;
          }
          // 401 AUTH_REQUIRED는 공통 처리가 로그인 화면으로 보낸다(그러면 이 화면이 사라져 카메라가 꺼진다).
          settle(error.code === 'AUTH_REQUIRED' ? null : resultOf(error));
        },
      );
    },
    [performanceId, onForbidden],
  );

  const onQrText = useCallback(
    (text: string) => {
      if (isEntryCode(text)) {
        submit({ entryCode: text });
      } else {
        // 다른 QR 코드: 서버에 묻지 않고 확인할 수 없는 표로 거절한다(spec 7.14).
        setResult({ kind: 'rejected', message: errorMessage('TICKET_NOT_FOUND'), changePerformance: false });
      }
    },
    [submit],
  );

  // 카메라 화면을 그린 뒤 스트림을 넣는다.
  useEffect(() => {
    const video = videoRef.current;
    if (cameraState !== 'on' || video === null || streamRef.current === null) return;
    video.srcObject = streamRef.current;
    void video.play().catch(() => undefined);
  }, [cameraState]);

  // 읽기는 카메라가 켜져 있고, 결과가 없고, 요청 중이 아닐 때만 돈다.
  const reading = cameraState === 'on' && result === null && !pending;
  useEffect(() => {
    const video = videoRef.current;
    const decoder = decoderRef.current;
    if (!reading || video === null || decoder === null) return;
    return startQrReader(video, decoder, onQrText);
  }, [reading, onQrText]);

  useEffect(() => {
    const after = numberAfterResult.current;
    const input = numberRef.current;
    if (result === null || after === null || input === null) return;
    numberAfterResult.current = null;
    input.focus();
    if (after.action === 'select' && input.value === after.sent) input.select();
  }, [result]);

  // '다음 표 찍기' 뒤 초점(결정 0734·0735): 카메라 화면이 보이면 카메라 화면(휴대폰 키패드가 뜨지 않게), 없으면(꺼짐, 켜는 중, 쓸 수 없음 안내) 예매번호 칸.
  // 결과 자리가 사라진 뒤에 옮겨, 브라우저가 초점 요소를 보이게 맞추는 스크롤이 사라질 결과 아래 자리를 기준으로 하지 않게 한다.
  useEffect(() => {
    if (result !== null || !focusAfterNextTicket.current) return;
    focusAfterNextTicket.current = false;
    (videoRef.current ?? numberRef.current)?.focus();
  }, [result]);

  const turnOnCamera = async () => {
    setCameraState('starting');
    let stream: MediaStream;
    try {
      decoderRef.current ??= await loadQrDecoder();
      stream = await openRearCamera();
    } catch {
      if (mounted.current) setCameraState('unavailable');
      return;
    }
    if (!mounted.current) {
      // 여는 동안 화면을 떠났다. 늦게 열린 카메라를 바로 끈다.
      stopCamera(stream);
      return;
    }
    streamRef.current = stream;
    for (const track of stream.getTracks()) {
      // 브라우저가 끊었을 때만 온다(직원이 끈 stop()에는 오지 않는다). 이미 다른 스트림으로 바꿨으면 무시한다.
      track.addEventListener('ended', () => {
        if (!mounted.current || streamRef.current !== stream) return;
        stopCamera(stream);
        streamRef.current = null;
        setCameraState('unavailable');
      });
    }
    setCameraState('on');
  };

  const turnOffCamera = () => {
    if (streamRef.current !== null) stopCamera(streamRef.current);
    streamRef.current = null;
    setCameraState('off');
    cameraButtonRef.current?.focus();
  };

  const digits = number.replace(/\D/g, '');
  const canConfirm = digits.length === RESERVATION_NUMBER_DIGITS && !pending;

  const onSubmitNumber = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!canConfirm || pendingRef.current) return;
    submit({ reservationNumber: formatReservationNumber(digits) });
  };

  const nextTicket = () => {
    focusAfterNextTicket.current = true;
    setResult(null);
    setNumber('');
  };

  return (
    <>
      {result !== null && (
        <div className={styles.resultArea}>
          <ResultBox result={result} />
          {result.kind === 'rejected' && result.changePerformance ? (
            <ChangePerformanceLink primary />
          ) : (
            <Button variant="primary" size="lg" block disabled={pending} onClick={nextTicket}>
              다음 표 찍기
            </Button>
          )}
        </div>
      )}
      <div className={styles.camera}>
        {cameraState === 'on' && (
          // tabIndex -1: Tab 순서에 들지 않고 '다음 표 찍기' 뒤에만 초점을 받는다(결정 0735).
          <video ref={videoRef} className={styles.video} aria-label="카메라 화면" tabIndex={-1} muted playsInline autoPlay />
        )}
        {/* 알림 영역은 처음부터 비워 두고 글만 넣는다. 글과 함께 새로 붙인 영역은 많은 화면 읽기 프로그램이 읽지 않는다. */}
        <div aria-live="polite">
          {cameraState === 'unavailable' && (
            <p className={styles.cameraNotice}>카메라를 쓸 수 없습니다. 브라우저에서 카메라를 허용하거나 예매번호로 확인해 주세요.</p>
          )}
        </div>
        <Button
          ref={cameraButtonRef}
          disabled={cameraState === 'starting'}
          onClick={cameraState === 'on' ? turnOffCamera : () => void turnOnCamera()}
        >
          {cameraState === 'on' ? '카메라 끄기' : '카메라 켜기'}
        </Button>
      </div>
      <form className={styles.numberForm} onSubmit={onSubmitNumber}>
        <TextField
          ref={numberRef}
          className={styles.numberField}
          label="예매번호"
          inputMode="numeric"
          autoComplete="off"
          value={number}
          onChange={(event) => setNumber(formatReservationNumber(event.target.value))}
        />
        <Button type="submit" variant="primary" disabled={!canConfirm}>
          확인
        </Button>
      </form>
    </>
  );
}

function ResultBox({ result }: { result: Result }) {
  if (result.kind === 'ok') {
    const { reservationNumber, seats } = result.checkIn;
    return (
      <div role="status" className={styles.success}>
        <p className={styles.resultTitle}>입장 완료</p>
        <p>{`예매번호 ${reservationNumber}`}</p>
        <p>{`좌석 ${formatSeats(seats)} · ${seats.length}매`}</p>
      </div>
    );
  }
  if (result.kind === 'rejected') {
    return (
      <div role="alert" className={styles.rejected}>
        <p className={styles.resultTitle}>입장할 수 없습니다</p>
        <p>{result.message}</p>
      </div>
    );
  }
  return (
    <div role="alert" className={styles.error}>
      <p>{result.message}</p>
    </div>
  );
}
