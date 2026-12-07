// E2E(TypeScript)의 기다림 시험이 이 모듈을 불러 쓰기 위한 타입. 구현은 check-in-wait.js다(k6는 이 파일을 읽지 않는다).
export declare const CHECK_IN_MIN_LEAD_MS: number;
export declare function checkInWaitMs(startsAtMs: number, nowMs: number): number;
export declare function obtainCheckInTrial<T extends { startsAt: string }>(deps: {
  fetchTrial: () => T;
  now: () => number;
  sleep: (ms: number) => void;
  log: (message: string) => void;
}): T;
