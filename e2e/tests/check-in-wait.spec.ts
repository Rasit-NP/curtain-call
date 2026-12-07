import { expect, test } from '@playwright/test';
import {
  CHECK_IN_MIN_LEAD_MS,
  checkInWaitMs,
  extendedTimeout,
  obtainTrialPerformance,
  type TrialDeps,
  type TrialPerformance,
} from './support/checkIn';

// 입장 처리 시험 회차의 자정 근처 기다림(spec 6.9, 결정 0705의 9번·0731의 4번)을 흉내 낸 시계로 본다. 브라우저와 서버를 쓰지 않는 계산 시험이라
// 데이터 초기화(beforeEach)가 없다. 실제 자정 기다림은 그 시각에 돌 때만 일어나므로, 기다리는 도우미에 시계·잠자기·API·시간 제한을 바꿔 끼워 본다.

/** 한국 시간 그날 hh:mm:ss의 시각(밀리초). 2026-12-07(월)을 기준으로 한다. */
function korea(hhmmss: string, day = 7): number {
  return Date.parse(`2026-12-${String(day).padStart(2, '0')}T${hhmmss}+09:00`);
}

/** 그날(한국) 23:59에 시작하는 시험 회차 */
function trialOn(day: number): TrialPerformance {
  return { id: day, title: '시험 작품', venue: '시험 공연장', startsAt: new Date(korea('23:59:00', day)).toISOString(), price: 30000 };
}

/** 흉내 낸 바깥 일. 시계는 sleep만큼 흐르고, 시험 API는 부른 때의 한국 날짜의 23:59 회차를 준다(spec 6.9). */
function fakeDeps(startAt: number) {
  let now = startAt;
  const calls: number[] = [];
  const slept: number[] = [];
  const extended: number[] = [];
  const deps: TrialDeps = {
    fetchTrial: async () => {
      calls.push(now);
      return trialOn(new Date(now + 9 * 60 * 60 * 1000).getUTCDate());
    },
    now: () => now,
    sleep: async (ms) => {
      slept.push(ms);
      now += ms;
    },
    extendTimeout: (ms) => extended.push(ms),
    log: () => undefined,
  };
  return { deps, calls, slept, extended };
}

test('입장 처리 시험 회차: 시작까지 10분 이상 남았으면 기다리지 않고, 10분보다 짧으면(시작한 뒤 포함) 그 날이 끝난 뒤 5초까지 기다린다', () => {
  const startsAt = korea('23:59:00');
  expect(checkInWaitMs(startsAt, korea('23:48:59')), '시작 10분 1초 전').toBe(0);
  expect(checkInWaitMs(startsAt, korea('23:49:00')), '시작 10분 전(정각)').toBe(0);
  expect(checkInWaitMs(startsAt, korea('23:49:00') + 1), '시작까지 10분에서 1ms 모자람').toBe(korea('00:00:05', 8) - (korea('23:49:00') + 1));
  expect(checkInWaitMs(startsAt, korea('23:55:00')), '23:55에서 0:00:05까지 5분 5초').toBe(5 * 60 * 1000 + 5 * 1000);
  expect(checkInWaitMs(startsAt, korea('23:59:30')), '시작한 뒤').toBe(35 * 1000);
  expect(checkInWaitMs(startsAt, korea('00:00:05', 8)), '그 날이 끝난 뒤 5초(기다리지 않고 다시 부른다)').toBe(0);
  expect(CHECK_IN_MIN_LEAD_MS).toBe(10 * 60 * 1000);
});

test('입장 처리 시험 회차: 낮에는 한 번 부르고 기다리지 않으며 시간 제한도 그대로다', async () => {
  const { deps, calls, slept, extended } = fakeDeps(korea('14:00:00'));
  expect(await obtainTrialPerformance(deps)).toEqual(trialOn(7));
  expect(calls).toHaveLength(1);
  expect(slept).toEqual([]);
  expect(extended).toEqual([]);
});

test('입장 처리 시험 회차: 23:55에는 시간 제한을 기다림만큼 늘리고 0:00:05까지 기다린 뒤 다시 불러 다음 날 회차를 쓴다', async () => {
  const { deps, calls, slept, extended } = fakeDeps(korea('23:55:00'));
  expect(await obtainTrialPerformance(deps)).toEqual(trialOn(8));
  const waited = korea('00:00:05', 8) - korea('23:55:00');
  expect(slept).toEqual([waited]);
  expect(extended, '시간 제한은 기다리기 전에 늘린다').toEqual([waited]);
  expect(calls).toEqual([korea('23:55:00'), korea('00:00:05', 8)]);
});

test('입장 처리 시험 회차: 기다린 뒤에도 시작까지 10분보다 짧게 남은 회차를 받으면 실패한다', async () => {
  const { deps } = fakeDeps(korea('23:55:00'));
  // 서버가 날짜가 바뀌지 않은 회차를 다시 준 경우(시계가 어긋남)
  deps.fetchTrial = async () => trialOn(7);
  await expect(obtainTrialPerformance(deps)).rejects.toThrow('기다린 뒤에도 시험 회차');
});

test('입장 처리 시험 회차: 응답이 늦어 자정을 넘겨 받은 지난 회차(이미 시작함)는 쓰지 않고, 기다리지 않고 다시 불러 그 날의 회차를 쓴다', async () => {
  const { deps, calls, slept, extended } = fakeDeps(korea('00:00:06', 8));
  // 23:59:59에 보낸 요청이 늦게 와 전날 23:59 회차를 받은 경우
  let first = true;
  deps.fetchTrial = async () => {
    calls.push(deps.now());
    const day = first ? 7 : 8;
    first = false;
    return trialOn(day);
  };
  expect(await obtainTrialPerformance(deps)).toEqual(trialOn(8));
  expect(calls).toHaveLength(2);
  expect(slept).toEqual([]);
  expect(extended).toEqual([]);
});

test('입장 처리 시험 회차: 시간 제한은 기다림만큼 늘리되, 0(시간 제한 없음)이면 그대로 둔다', () => {
  expect(extendedTimeout(30_000, 605_000)).toBe(635_000);
  expect(extendedTimeout(0, 605_000), '--debug·PWDEBUG·--timeout=0').toBe(0);
});
