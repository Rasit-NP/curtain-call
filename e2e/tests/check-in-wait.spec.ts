import { expect, test } from '@playwright/test';
import * as k6Wait from '../../load/lib/check-in-wait.js';
import {
  CHECK_IN_MIN_LEAD_MS,
  checkInWaitMs,
  extendedTimeout,
  obtainTrialPerformance,
  type TrialPerformance,
} from './support/checkIn';

// 입장 처리 시험 회차의 자정 근처 기다림(spec 6.9, 결정 0705의 9번·0731의 4번)을 흉내 낸 시계로 본다. 브라우저와 서버를 쓰지 않는 계산 시험이라
// 데이터 초기화(beforeEach)가 없다. 실제 자정 기다림은 그 시각에 돌 때만 일어나므로, 기다리는 도우미에 시계·잠자기·API·시간 제한을 바꿔 끼워 본다.
// 같은 판단을 하는 짝 둘(E2E의 support/checkIn.ts, k6의 load/lib/check-in-wait.js)을 같은 경우로 본다. load/에는 시험 실행기가 없고,
// 한 시험이 둘을 함께 보면 둘이 어긋나는 것도 잡는다(Issue #179 리뷰).

/** 한국 시간 그날 hh:mm:ss의 시각(밀리초). 2026-12-07(월)을 기준으로 한다. */
function korea(hhmmss: string, day = 7): number {
  return Date.parse(`2026-12-${String(day).padStart(2, '0')}T${hhmmss}+09:00`);
}

/** 그날(한국) 23:59에 시작하는 시험 회차 */
function trialOn(day: number): TrialPerformance {
  return { id: day, title: '시험 작품', venue: '시험 공연장', startsAt: new Date(korea('23:59:00', day)).toISOString(), price: 30000 };
}

/** 흉내 낸 바깥 일. 시계는 sleep만큼 흐르고, 시험 API는 부른 때의 한국 날짜의 23:59 회차를 준다(spec 6.9). answers를 주면 차례로 그 날의 회차를 준다. */
function fakeWorld(startAt: number, answers?: number[]) {
  let now = startAt;
  const calls: number[] = [];
  const slept: number[] = [];
  const extended: number[] = [];
  const fetchTrial = (): TrialPerformance => {
    calls.push(now);
    const day = answers?.shift() ?? new Date(now + 9 * 60 * 60 * 1000).getUTCDate();
    return trialOn(day);
  };
  const world = {
    now: () => now,
    sleep: (ms: number) => {
      slept.push(ms);
      now += ms;
    },
  };
  return { world, fetchTrial, calls, slept, extended };
}

type Fake = ReturnType<typeof fakeWorld>;

/** 짝 둘. E2E는 비동기이고 시간 제한을 늘리며, k6는 동기이고 시간 제한을 늘리지 않는다(setupTimeout 15분, 결정 0711의 4번). */
const pairs: { name: string; extendsTimeout: boolean; obtain: (fake: Fake) => Promise<TrialPerformance> }[] = [
  {
    name: 'E2E',
    extendsTimeout: true,
    obtain: (fake) =>
      obtainTrialPerformance({
        fetchTrial: async () => fake.fetchTrial(),
        now: fake.world.now,
        sleep: async (ms) => fake.world.sleep(ms),
        extendTimeout: (ms) => fake.extended.push(ms),
        log: () => undefined,
      }),
  },
  {
    name: 'k6',
    extendsTimeout: false,
    obtain: async (fake) =>
      k6Wait.obtainCheckInTrial({ fetchTrial: fake.fetchTrial, now: fake.world.now, sleep: fake.world.sleep, log: () => undefined }),
  },
];

test('입장 처리 시험 회차: 시작까지 10분 이상 남았으면 기다리지 않고, 10분보다 짧으면(시작한 뒤 포함) 그 날이 끝난 뒤 5초까지 기다린다(E2E·k6 같음)', () => {
  const startsAt = korea('23:59:00');
  for (const [name, waitMs, minLead] of [
    ['E2E', checkInWaitMs, CHECK_IN_MIN_LEAD_MS],
    ['k6', k6Wait.checkInWaitMs, k6Wait.CHECK_IN_MIN_LEAD_MS],
  ] as const) {
    expect(waitMs(startsAt, korea('23:48:59')), `${name}: 시작 10분 1초 전`).toBe(0);
    expect(waitMs(startsAt, korea('23:49:00')), `${name}: 시작 10분 전(정각)`).toBe(0);
    expect(waitMs(startsAt, korea('23:49:00') + 1), `${name}: 시작까지 10분에서 1ms 모자람`).toBe(korea('00:00:05', 8) - (korea('23:49:00') + 1));
    expect(waitMs(startsAt, korea('23:55:00')), `${name}: 23:55에서 0:00:05까지 5분 5초`).toBe(5 * 60 * 1000 + 5 * 1000);
    expect(waitMs(startsAt, korea('23:59:30')), `${name}: 시작한 뒤`).toBe(35 * 1000);
    expect(waitMs(startsAt, korea('00:00:05', 8)), `${name}: 그 날이 끝난 뒤 5초(기다리지 않고 다시 부른다)`).toBe(0);
    expect(minLead, `${name}: 10분`).toBe(10 * 60 * 1000);
  }
});

for (const pair of pairs) {
  test(`입장 처리 시험 회차(${pair.name}): 낮에는 한 번 부르고 기다리지 않으며 시간 제한도 그대로다`, async () => {
    const fake = fakeWorld(korea('14:00:00'));
    expect(await pair.obtain(fake)).toEqual(trialOn(7));
    expect(fake.calls).toHaveLength(1);
    expect(fake.slept).toEqual([]);
    expect(fake.extended).toEqual([]);
  });

  test(`입장 처리 시험 회차(${pair.name}): 23:55에는 0:00:05까지 기다린 뒤 다시 불러 다음 날 회차를 쓴다`, async () => {
    const fake = fakeWorld(korea('23:55:00'));
    expect(await pair.obtain(fake)).toEqual(trialOn(8));
    const waited = korea('00:00:05', 8) - korea('23:55:00');
    expect(fake.slept).toEqual([waited]);
    expect(fake.extended, '시간 제한은 E2E만 기다리기 전에 늘린다').toEqual(pair.extendsTimeout ? [waited] : []);
    expect(fake.calls).toEqual([korea('23:55:00'), korea('00:00:05', 8)]);
  });

  test(`입장 처리 시험 회차(${pair.name}): 응답이 늦어 자정을 넘겨 받은 지난 회차(이미 시작함)는 쓰지 않고, 기다리지 않고 다시 불러 그 날의 회차를 쓴다`, async () => {
    // 23:59:59에 보낸 요청이 늦게 와 0:00:06에 전날 23:59 회차를 받은 경우
    const fake = fakeWorld(korea('00:00:06', 8), [7]);
    expect(await pair.obtain(fake)).toEqual(trialOn(8));
    expect(fake.calls).toHaveLength(2);
    expect(fake.slept).toEqual([]);
    expect(fake.extended).toEqual([]);
  });

  test(`입장 처리 시험 회차(${pair.name}): 기다린 뒤에도 시작까지 10분보다 짧게 남은 회차를 받으면 실패한다`, async () => {
    // 서버가 날짜가 바뀌지 않은 회차를 다시 준 경우(시계가 어긋남)
    const fake = fakeWorld(korea('23:55:00'), [7, 7]);
    await expect(pair.obtain(fake)).rejects.toThrow('기다린 뒤에도 시험 회차');
  });
}

test('입장 처리 시험 회차: 시간 제한은 기다림만큼 늘리되, 0(시간 제한 없음)이면 그대로 둔다', () => {
  expect(extendedTimeout(30_000, 605_000)).toBe(635_000);
  expect(extendedTimeout(0, 605_000), '--debug·PWDEBUG·--timeout=0').toBe(0);
});
