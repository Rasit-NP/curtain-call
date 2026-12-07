import { errors, expect, test, type APIRequestContext, type Page, type Request } from '@playwright/test';
import { showOnCamera, type CapturedQr } from './camera';

/**
 * 입장 처리 시험 회차(spec 6.9, 결정 0705의 9번·0731의 4번). e2e 프로필에만 있는 시험 API가 오늘(한국 날짜) 23:59 회차를 만든다.
 * 시작까지 10분보다 짧게 남았으면(한국 23:49 이후) 그 날이 끝날 때까지 기다렸다가 다시 부른다. 계산은 k6의 load/lib/check-in-wait.js와 같다(패키지가 달라 따로 둔다).
 */

/** 시험 API가 준 회차(spec 5 PerformanceSummary) */
export interface TrialPerformance {
  id: number;
  title: string;
  venue: string;
  startsAt: string;
  price: number;
}

/** 시작까지 이만큼보다 짧게 남은 시험 회차는 쓰지 않는다(예매와 입장 처리가 그날 안에, 회차가 시작하기 전에 끝나게). */
export const CHECK_IN_MIN_LEAD_MS = 10 * 60 * 1000;
/** 시험 회차 시작(23:59)에서 그 날이 끝날 때(0시)까지 */
const TO_MIDNIGHT_MS = 60 * 1000;
/** 0시를 넘긴 뒤 더 기다리는 시간(서버와 테스트의 시계가 조금 달라도 날짜가 바뀐 뒤에 부르게) */
const AFTER_MIDNIGHT_MS = 5 * 1000;

/** 시험 회차(시작 startsAtMs)를 지금(nowMs) 써도 되면 0, 아니면 다시 부르기 전에 기다릴 밀리초. */
export function checkInWaitMs(startsAtMs: number, nowMs: number): number {
  if (startsAtMs - nowMs >= CHECK_IN_MIN_LEAD_MS) return 0;
  return Math.max(0, startsAtMs + TO_MIDNIGHT_MS + AFTER_MIDNIGHT_MS - nowMs);
}

/** 기다리는 도우미가 쓰는 바깥 일. 기다림 시험(tests/check-in-wait.spec.ts)이 시계·잠자기·API·시간 제한을 바꿔 끼운다. */
export interface TrialDeps {
  fetchTrial: () => Promise<TrialPerformance>;
  now: () => number;
  sleep: (ms: number) => Promise<void>;
  /** 기다림만큼 지금 테스트의 시간 제한을 늘린다. */
  extendTimeout: (ms: number) => void;
  log: (message: string) => void;
}

/**
 * 시험 회차를 얻는다. 받은 회차의 시작까지 10분 이상 남았을 때만 그 회차를 돌려준다.
 * 10분보다 짧게 남았으면 기다려야 하는 만큼(이미 그 날이 끝났으면 0) 시간 제한을 늘리고 기다린 뒤 다시 부른다.
 * 응답이 늦어 자정을 넘겨 받은 지난 회차(이미 시작함)도 기다림 없이 다시 부른다. 다시 받은 회차도 10분보다 짧게 남았으면 실패한다.
 */
export async function obtainTrialPerformance(deps: TrialDeps): Promise<TrialPerformance> {
  const first = await deps.fetchTrial();
  if (Date.parse(first.startsAt) - deps.now() >= CHECK_IN_MIN_LEAD_MS) return first;
  const waitMs = checkInWaitMs(Date.parse(first.startsAt), deps.now());
  if (waitMs > 0) {
    deps.log(`입장 처리 시험 회차(${first.startsAt})의 시작이 가까워 ${Math.ceil(waitMs / 1000)}초 기다렸다가 다음 날 회차를 만든다`);
    deps.extendTimeout(waitMs);
    await deps.sleep(waitMs);
  } else {
    deps.log(`입장 처리 시험 회차(${first.startsAt})를 그 날이 끝난 뒤에 받아 다음 날 회차를 다시 만든다`);
  }
  const next = await deps.fetchTrial();
  const lead = Date.parse(next.startsAt) - deps.now();
  if (lead < CHECK_IN_MIN_LEAD_MS) {
    throw new Error(`기다린 뒤에도 시험 회차(${next.startsAt})의 시작까지 10분보다 짧게 남았다(${lead}ms)`);
  }
  return next;
}

/** 지금 시간 제한(current, 밀리초)을 ms만큼 늘린 값. 0은 '시간 제한 없음'(--debug, PWDEBUG, --timeout=0)이라 그대로 둔다. */
export function extendedTimeout(current: number, ms: number): number {
  return current === 0 ? 0 : current + ms;
}

/** 시험 API(POST /api/test-support/check-in-performance)를 한 번 부른다. 200이어야 한다. */
export async function callTrialApi(request: APIRequestContext): Promise<TrialPerformance> {
  const response = await request.post('/api/test-support/check-in-performance');
  expect(response.status(), 'POST /api/test-support/check-in-performance').toBe(200);
  return (await response.json()) as TrialPerformance;
}

/**
 * 테스트 안에서 시험 회차를 얻는다. 자정 근처면 그 날이 끝날 때까지(가장 오래 10분 5초) 기다리고, 그만큼 이 테스트의 Playwright 시간 제한을 늘린다.
 * 기다림은 화면을 기다리는 고정 대기가 아니라 명세(6.9)가 정한 시계 기다림이라 Node의 타이머로 한다.
 */
export async function checkInTrialPerformance(request: APIRequestContext): Promise<TrialPerformance> {
  return obtainTrialPerformance({
    fetchTrial: () => callTrialApi(request),
    now: Date.now,
    sleep: (ms) => new Promise((resolve) => setTimeout(resolve, ms)),
    extendTimeout: (ms) => test.setTimeout(extendedTimeout(test.info().timeout, ms)),
    log: (message) => console.log(message),
  });
}

/** 한국 시간(UTC+9, 일광 절약 시간 없음)의 시각 `HH:mm`. 직원 화면의 회차 링크와 '이미 입장' 시각의 꼴이다(spec 7.14). */
export function koreaTime(instant: string): string {
  return new Date(Date.parse(instant) + 9 * 60 * 60 * 1000).toISOString().slice(11, 16);
}

/**
 * 한국 시간의 년·월·일(앞의 0 없음)과 `HH:mm`. 예매 상세의 '입장 완료 · 2026. 12. 20.(일) 18:32'(spec 7.12, 7.5 형식)를 맞춰 볼 때 쓴다.
 * 요일 글자는 E2E가 다시 만들지 않는다(결정 0345).
 */
export function koreaDateParts(instant: string): { year: number; month: number; day: number; time: string } {
  const korea = new Date(Date.parse(instant) + 9 * 60 * 60 * 1000);
  return { year: korea.getUTCFullYear(), month: korea.getUTCMonth() + 1, day: korea.getUTCDate(), time: koreaTime(instant) };
}

/** 입장 처리 화면의 거절 문구(spec 7.6·7.14). 화면 코드를 가져오지 않고 명세에서 옮긴다. */
export const REJECTION = {
  replaced: '예전 QR 코드입니다. 관객에게 앱에서 티켓을 다시 열어 달라고 해 주세요.',
  canceled: '취소한 예매입니다.',
  checkInClosed: '이 회차는 입장 시간이 아닙니다. 회차를 다시 골라 주세요.',
  alreadyCheckedIn: (checkedInAt: string) => `이미 입장한 표입니다 (${koreaTime(checkedInAt)} 입장)`,
} as const;

/** 입장 처리 요청(spec 6.18)의 경로 */
export const CHECK_IN_PATH = /\/api\/staff\/performances\/\d+\/check-ins$/;

/**
 * 카메라 앞에 QR 코드를 보인 뒤 직원 화면이 입장 처리 요청을 보낼 때까지 기다리는 한도. 가짜 카메라는 2.4초마다 모든 크기·위치를 한 번씩 그리고
 * 직원 화면은 250ms마다 읽으므로, 이만큼 지나도 요청이 없으면 못 읽은 것이다(결정 0731의 6번).
 */
export const CAMERA_READ_TIMEOUT_MS = 10_000;

/**
 * 직원 페이지의 카메라 앞에 qr을 보이고, 직원 화면이 읽어 보낸 입장 처리 요청을 준다. 요청 본문은 카메라로 읽은 입장 코드 하나여야 한다(예매번호 칸이 아니다).
 * CAMERA_READ_TIMEOUT_MS 안에 요청이 없으면 '카메라가 읽지 못했다'로 실패한다(결정 0731의 3번).
 */
export async function readOnCamera(page: Page, qr: CapturedQr, expectedEntryCode: string): Promise<Request> {
  const requested = page.waitForRequest((sent) => sent.method() === 'POST' && CHECK_IN_PATH.test(sent.url()), {
    timeout: CAMERA_READ_TIMEOUT_MS,
  });
  // 그림을 넣다가 실패하면 기다림은 버려지므로 처리하지 않은 거절로 남지 않게 한다.
  requested.catch(() => undefined);
  await showOnCamera(page, qr);
  let request: Request;
  try {
    request = await requested;
  } catch (error) {
    if (error instanceof errors.TimeoutError) {
      throw new Error(`카메라가 ${CAMERA_READ_TIMEOUT_MS / 1000}초 동안 QR 코드를 읽지 못했다(입장 처리 요청이 가지 않음)`, { cause: error });
    }
    throw error;
  }
  expect(request.postDataJSON(), '카메라로 읽어 보낸 입장 처리 요청 본문').toEqual({ entryCode: expectedEntryCode });
  return request;
}
