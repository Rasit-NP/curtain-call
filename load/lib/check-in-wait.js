// 입장 처리 시험 회차를 기다리는 계산(spec 6.9, 결정 0711의 4번). k6 모듈을 쓰지 않는 순수 함수라 Node로도 확인할 수 있다.
//
// 시험 회차는 오늘(한국 날짜) 23:59에 시작한다. 시작까지 10분보다 짧게 남았으면(시작한 뒤 포함) 그 날이 끝날 때(23:59 + 1분 = 0시)에서 5초 더 기다린 뒤 다시 부른다.
// 이미 그 날이 끝난 뒤에 받은 회차(응답이 늦음)면 기다리지 않고 다시 부른다.
// 그러면 다음 날의 회차는 시작까지 23시간 59분 가까이 남고, 입장 가능 시간은 그날 0시부터라 바로 예매하고 입장 처리할 수 있다.

/** 시작까지 이만큼보다 짧게 남은 시험 회차는 쓰지 않는다(예매와 입장 처리가 그날 안에, 회차가 시작하기 전에 끝나게). */
export const CHECK_IN_MIN_LEAD_MS = 10 * 60 * 1000;
/** 시험 회차 시작(23:59)에서 그 날이 끝날 때(0시)까지. */
const TO_MIDNIGHT_MS = 60 * 1000;
/** 0시를 넘긴 뒤 더 기다리는 시간(서버와 k6의 시계가 조금 달라도 날짜가 바뀐 뒤에 부르게). */
const AFTER_MIDNIGHT_MS = 5 * 1000;

/**
 * 시험 회차(시작 startsAtMs)를 지금(nowMs) 써도 되면 0, 아니면 다시 부르기 전에 기다릴 밀리초.
 * 시작까지 CHECK_IN_MIN_LEAD_MS 이상 남았으면 0이다.
 */
export function checkInWaitMs(startsAtMs, nowMs) {
  if (startsAtMs - nowMs >= CHECK_IN_MIN_LEAD_MS) return 0;
  return Math.max(0, startsAtMs + TO_MIDNIGHT_MS + AFTER_MIDNIGHT_MS - nowMs);
}

/**
 * 시험 회차를 얻는다. 바깥 일(시험 API, 시계, 잠자기, 기록)을 받아 판단만 한다. k6 모듈을 쓰지 않아 E2E의 기다림 시험(e2e/tests/check-in-wait.spec.ts)이
 * E2E의 짝(e2e/tests/support/checkIn.ts의 obtainTrialPerformance)과 같은 경우로 이 함수를 확인한다(결정 0731의 4번).
 *
 * @param {{ fetchTrial: () => { startsAt: string }, now: () => number, sleep: (ms: number) => void, log: (message: string) => void }} deps
 */
export function obtainCheckInTrial(deps) {
  const first = deps.fetchTrial();
  // 시작까지 10분 이상 남은 회차만 쓴다. 응답이 늦어 자정을 넘겨 받은 지난 회차(이미 시작함)는 기다림이 0이어도 다시 부른다(#179 리뷰, 들어온 곳 #175).
  if (Date.parse(first.startsAt) - deps.now() >= CHECK_IN_MIN_LEAD_MS) return first;
  const waitMs = checkInWaitMs(Date.parse(first.startsAt), deps.now());
  if (waitMs > 0) {
    deps.log(`입장 처리 시험 회차(${first.startsAt})의 시작이 가까워 ${Math.ceil(waitMs / 1000)}초 기다렸다가 다음 날 회차를 만든다`);
    deps.sleep(waitMs);
  } else {
    deps.log(`입장 처리 시험 회차(${first.startsAt})를 그 날이 끝난 뒤에 받아 다음 날 회차를 다시 만든다`);
  }
  const next = deps.fetchTrial();
  if (Date.parse(next.startsAt) - deps.now() < CHECK_IN_MIN_LEAD_MS) {
    throw new Error(`기다린 뒤에도 시험 회차(${next.startsAt})의 시작까지 10분보다 짧게 남았다`);
  }
  return next;
}
