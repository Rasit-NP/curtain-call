import { expect, test } from '@playwright/test';
import { OTHER_USER, USER, type NewAccount } from './support/accounts';
import { availableSeatsOf, findCrowdedPerformance, leaveQueue, resetData, signUp, tryHoldWithoutQueue } from './support/api';
import { approveFakeCheckout, choosePerformance, logIn, screenRegion, seatButton, seatList, won } from './support/ui';

// 시나리오 14(대응표 'E2E 시나리오 대응'): 화면으로 줄 서서 기다리다 입장해 예매, 줄을 건너뛴 선점은 거절(R12·R13, Issue #159)

test.beforeEach(async ({ request }) => {
  await resetData(request);
});

/** 줄을 채우는 다른 사용자들. 시드의 다른 사용자 하나와 회원가입 API로 만드는 둘이다(결정 0320). 브라우저 없이 API로만 행동한다. */
const QUEUE_FANS: NewAccount[] = [
  { username: 'queue-fan1', password: 'queue-pass1', nickname: '줄선관객하나' },
  { username: 'queue-fan2', password: 'queue-pass2', nickname: '줄선관객둘' },
];

const ADMITTED_GUIDE = '입장 후 5분 안에 좌석을 선택해 주세요.';

test("R12·R13: 줄을 서지 않은 선점은 거절되고, 화면으로 들어가면 '다음 차례입니다'로 기다리다 앞사람이 나가면 새로고침 없이 입장해 같은 좌석을 예매한다", async ({
  page,
  request,
}) => {
  for (const fan of QUEUE_FANS) await signUp(request, fan);
  // 다른 사용자들을 차례로 줄 세워 입장 인원을 채운 회차를 찾는다. 기다렸던 사람은 나가 있어 다음에 줄 서는 사람이 맨 앞이다.
  const { performance, admitted } = await findCrowdedPerformance(request, [OTHER_USER, ...QUEUE_FANS], 2);
  const seats = performance.availableSeats.slice(0, 2);
  const seatIds = seats.map((seat) => seat.id);

  // 줄을 서지 않은 사용자의 API 선점은 거절되고 좌석이 잡히지 않는다(R13).
  expect(await tryHoldWithoutQueue(request, USER, performance.id, seatIds), '줄을 서지 않은 선점').toEqual({
    status: 409,
    code: 'ADMISSION_REQUIRED',
  });
  expect((await availableSeatsOf(request, performance.id)).map((seat) => seat.id), '거절 뒤 빈 좌석').toEqual(
    expect.arrayContaining(seatIds),
  );

  // 화면으로 들어가면 좌석 선택 화면이 줄을 서고, 입장 인원이 차 있어 배치도 대신 대기 표시를 보여 준다(spec 7.2, 7.13).
  await logIn(page, USER);
  await choosePerformance(page, performance);
  const seatScreen = screenRegion(page, '좌석 선택');
  await expect(seatScreen.getByRole('heading', { name: performance.title, level: 2 })).toBeVisible();
  const waiting = seatScreen.getByRole('status').filter({ hasText: '입장을 기다리고 있습니다' });
  await expect(waiting).toContainText('다음 차례입니다');
  await expect(waiting).toContainText('앞사람이 좌석 선택을 마치면 바로 입장합니다.');
  await expect(seatScreen.getByRole('button', { name: '대기 취소' })).toBeVisible();
  await expect(seatScreen.getByRole('group', { name: '좌석' })).toHaveCount(0);
  await expect(seatScreen.getByText(ADMITTED_GUIDE, { exact: true })).toHaveCount(0);

  // 앞사람 하나가 나가면(입장 반납) 다음 순서 확인(3초마다)에서 입장해, 새로고침 없이 그 자리에서 배치도로 바뀐다(R12).
  let loads = 0;
  page.on('load', () => {
    loads += 1;
  });
  await leaveQueue(request, admitted[0], performance.id);
  // 고정 대기가 아니라, 3초 간격의 순서 확인 뒤 열리는 배치도를 기본(5초)보다 긴 시간 동안 기다린다.
  await expect(seatButton(page, seats[0], '선택 가능')).toBeVisible({ timeout: 15_000 });
  await expect(seatScreen.getByText(ADMITTED_GUIDE, { exact: true })).toBeVisible();
  await expect(waiting).toHaveCount(0);
  expect(loads, '입장할 때 페이지를 다시 불러온 횟수').toBe(0);

  // 입장한 뒤에는 API로 거절됐던 같은 좌석을 화면으로 선점하고 결제해 예매한다(R13).
  for (const seat of seats) {
    await seatButton(page, seat, '선택 가능').click();
    await expect(seatButton(page, seat, '선택됨')).toBeVisible();
  }
  await seatScreen.getByRole('button', { name: '좌석 선택 완료' }).click();
  await expect(page).toHaveURL(/\/holds\/\d+$/);
  const paymentScreen = screenRegion(page, '결제');
  await expect(paymentScreen.getByText(`좌석 ${seatList(seats)}`, { exact: true })).toBeVisible();
  await paymentScreen.getByRole('button', { name: '결제하기', exact: true }).click();
  await approveFakeCheckout(page);
  const doneScreen = screenRegion(page, '예매 완료');
  await expect(doneScreen.getByRole('status')).toHaveText('예매가 완료되었습니다.');
  await expect(doneScreen.getByText(`좌석 ${seatList(seats)}`, { exact: true })).toBeVisible();
  await expect(doneScreen.getByText(`금액 ${won(performance.price * seats.length)}`, { exact: true })).toBeVisible();
});
