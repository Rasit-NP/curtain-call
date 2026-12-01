import { expect, test } from '@playwright/test';
import { OTHER_USER, USER } from './support/accounts';
import { findPerformance, holdSeats, releaseHold, resetData } from './support/api';
import { choosePerformance, logIn, screenRegion, seatButton, seatName, watchSeatEventsSync, won } from './support/ui';

// 시나리오 12(대응표 'E2E 시나리오 대응'): R11 좌석 선택 화면에 다른 사용자의 선점·해제가 새로고침 없이 보인다(Issue #124, 결정 0443·0470)
// 실제 백엔드의 좌석 알림(SSE, LISTEN/NOTIFY)이 Vite 개발 서버의 프록시와 브라우저의 EventSource를 거쳐 화면에 닿는지 본다.
// 1초 모아 보내기, 만료·시작 알림, 새 연결 15초, 끊김 안내 5초, 다시 연결 간격은 시간을 옮겨야 해 백엔드·프론트 테스트가 맡는다(결정 0443).

test.beforeEach(async ({ request }) => {
  await resetData(request);
});

test("R11: 두 좌석을 고른 뒤 다른 사용자가 그중 하나와 고르지 않은 좌석을 선점하면 새로고침 없이 '선택 불가'가 되고 잡힘 안내가 보이며, 해제하면 다시 '선택 가능'이 되고, 남은 좌석으로 결제 화면에 간다", async ({
  page,
  request,
}) => {
  const performance = await findPerformance(request, 3);
  // A·B는 내가 고르는 좌석, C는 고르지 않는 좌석이다.
  const [seatA, seatB, seatC] = performance.availableSeats;
  const takenNotice = `${seatName(seatA)} 좌석을 다른 고객이 먼저 선택해 선택에서 뺐습니다.`;

  await logIn(page, USER);
  const synced = watchSeatEventsSync(page, performance.id);
  await choosePerformance(page, performance);
  await expect(page).toHaveURL(new RegExp(`/performances/${performance.id}$`));
  const seatScreen = screenRegion(page, '좌석 선택');
  // 좌석 알림에 연결해 맞춘 뒤로는 좌석 변화가 알림으로만 온다(폴링 없음). 아래 변화가 맞추기가 아니라 알림으로 왔음을 보려고 먼저 기다린다.
  await synced();

  for (const seat of [seatA, seatB]) {
    await seatButton(page, seat, '선택 가능').click();
    await expect(seatButton(page, seat, '선택됨')).toBeVisible();
  }
  await expect(seatScreen.getByText(`합계 ${won(performance.price * 2)}`, { exact: true })).toBeVisible();

  // 다른 사용자가 A와 C를 한 묶음으로 선점한다(브라우저 없이 API로, e2e/CLAUDE.md).
  const holdId = await holdSeats(request, OTHER_USER, performance.id, [seatA.id, seatC.id]);

  // 새로고침 없이 두 좌석이 '선택 불가'가 된다. 고른 B가 '선택됨'으로 남아 있으니 화면을 새로 불러온 것이 아니다.
  await expect(seatButton(page, seatA, '선택 불가')).toBeDisabled();
  await expect(seatButton(page, seatC, '선택 불가')).toBeDisabled();
  await expect(seatButton(page, seatB, '선택됨')).toBeVisible();
  // 고른 A만 선택에서 빠지고, 합계는 1석으로 줄며, 요약의 안내 자리에 잡힘 안내가 보인다(spec 7.2 '고른 좌석이 잡힘').
  await expect(seatScreen.getByRole('alert')).toHaveText(takenNotice);
  await expect(seatScreen.getByText(`선택한 좌석 ${seatName(seatB)}`, { exact: true })).toBeVisible();
  await expect(seatScreen.getByText(`합계 ${won(performance.price)}`, { exact: true })).toBeVisible();

  // 다른 사용자가 해제하면 새로고침 없이 A·C가 다시 '선택 가능'이 된다. 빠진 A가 다시 골라지지는 않는다.
  await releaseHold(request, OTHER_USER, holdId);
  await expect(seatButton(page, seatA, '선택 가능')).toBeEnabled();
  await expect(seatButton(page, seatC, '선택 가능')).toBeEnabled();
  await expect(seatButton(page, seatB, '선택됨')).toBeVisible();
  await expect(seatScreen.getByText(`선택한 좌석 ${seatName(seatB)}`, { exact: true })).toBeVisible();

  // 남은 B로 '좌석 선택 완료'를 누르면 결제 화면으로 간다(spec 7.2 `201`, 7.3).
  await seatScreen.getByRole('button', { name: '좌석 선택 완료' }).click();
  await expect(page).toHaveURL(/\/holds\/\d+$/);
  const paymentScreen = screenRegion(page, '결제');
  await expect(paymentScreen.getByText(`좌석 ${seatName(seatB)}`, { exact: true })).toBeVisible();
  await expect(paymentScreen.getByText(`금액 ${won(performance.price)}`, { exact: true })).toBeVisible();
});
