import { expect, test, type Page, type Response } from '@playwright/test';
import { USER } from './support/accounts';
import { findPerformance, resetData } from './support/api';
import {
  appDialog,
  approveFakeCheckout,
  choosePerformance,
  logIn,
  screenRegion,
  seatButton,
  seatList,
  won,
} from './support/ui';

// 시나리오 13(대응표 'E2E 시나리오 대응'): 토스 결제창 취소·카드 거절 뒤 다시 결제

test.beforeEach(async ({ request }) => {
  await resetData(request);
});

/** 결제 준비(POST /api/payments, spec 6.7)의 응답인가. 결제 승인(/api/payments/confirm)은 아니다. */
function isPaymentPreparation(response: Response): boolean {
  return response.request().method() === 'POST' && new URL(response.url()).pathname === '/api/payments';
}

/**
 * 결제 화면의 '결제하기'를 눌러 가짜 결제창이 열릴 때까지 기다리고, 그때 보낸 결제 준비 응답(201)의 주문 번호를 준다(spec 7.3).
 * 결제 준비가 201이면 선점이 아직 유효하다(해제됐으면 404, 만료됐으면 409 HOLD_EXPIRED, spec 6.7).
 */
async function payAndOpenFakeCheckout(page: Page): Promise<string> {
  const [response] = await Promise.all([
    page.waitForResponse(isPaymentPreparation),
    screenRegion(page, '결제').getByRole('button', { name: '결제하기', exact: true }).click(),
  ]);
  expect(response.status(), '결제 준비 POST /api/payments').toBe(201);
  await expect(appDialog(page, '가짜 결제창')).toBeVisible();
  const { orderId } = (await response.json()) as { orderId: string };
  return orderId;
}

test("R4·R5: 가짜 결제창에서 '결제 취소'하거나 '카드 거절'돼도 선점은 그대로라 같은 좌석으로 다시 결제할 수 있고, '승인'하면 그 주문 하나로 예매가 하나 생긴다", async ({
  page,
  request,
}) => {
  const performance = await findPerformance(request, 2);
  const seats = performance.availableSeats.slice(0, 2);
  const seatsText = `좌석 ${seatList(seats)}`;
  // 화면이 보낸 결제 승인의 주문 번호. 결제창이 실패 주소로 돌려보내면 승인을 보내지 않는다(spec 7.3 '결제창에서 돌아옴').
  const confirmedOrders: string[] = [];
  page.on('request', (sent) => {
    if (sent.method() === 'POST' && new URL(sent.url()).pathname === '/api/payments/confirm') {
      confirmedOrders.push((sent.postDataJSON() as { orderId: string }).orderId);
    }
  });

  await logIn(page, USER);
  await choosePerformance(page, performance);
  const seatScreen = screenRegion(page, '좌석 선택');
  await expect(seatScreen.getByRole('heading', { name: performance.title, level: 2 })).toBeVisible();
  for (const seat of seats) {
    await seatButton(page, seat, '선택 가능').click();
    await expect(seatButton(page, seat, '선택됨')).toBeVisible();
  }
  await seatScreen.getByRole('button', { name: '좌석 선택 완료' }).click();

  // 결제 화면(spec 7.3). 결제창에서 돌아와 결과를 처리하면 주소는 결과가 붙지 않은 이 주소로 돌아온다.
  await expect(page).toHaveURL(/\/holds\/\d+$/);
  const holdUrl = page.url();
  const paymentScreen = screenRegion(page, '결제');
  await expect(paymentScreen.getByText(seatsText, { exact: true })).toBeVisible();
  const payButton = paymentScreen.getByRole('button', { name: '결제하기', exact: true });
  const checkout = appDialog(page, '가짜 결제창');

  // 1. 결제창에서 '결제 취소': '결제를 취소했습니다.'(오류가 아니라 status), 선점은 그대로라 '결제하기'를 다시 누를 수 있다.
  const canceledOrder = await payAndOpenFakeCheckout(page);
  await checkout.getByRole('button', { name: '결제 취소', exact: true }).click();
  await expect(checkout).toBeHidden();
  await expect(paymentScreen.getByRole('status')).toHaveText('결제를 취소했습니다.');
  await expect(paymentScreen.getByRole('alert')).toHaveCount(0);
  await expect(page).toHaveURL(holdUrl);
  await expect(payButton).toBeEnabled();

  // 2. 다시 '결제하기'(새 주문) → '카드 거절': 결제 거절 문구, 앞의 취소 안내는 지워지고 선점은 그대로다.
  const declinedOrder = await payAndOpenFakeCheckout(page);
  await checkout.getByRole('button', { name: '카드 거절', exact: true }).click();
  await expect(checkout).toBeHidden();
  await expect(paymentScreen.getByRole('alert')).toHaveText('결제가 승인되지 않았습니다. 다시 시도해 주세요.');
  await expect(paymentScreen.getByRole('status')).toHaveCount(0);
  await expect(page).toHaveURL(holdUrl);
  await expect(payButton).toBeEnabled();

  // 3. 다시 '결제하기'(새 주문) → '승인': 돌아와서 승인을 보내고 예매 완료(spec 7.3).
  const approvedOrder = await payAndOpenFakeCheckout(page);
  await approveFakeCheckout(page);
  const doneScreen = screenRegion(page, '예매 완료');
  await expect(doneScreen.getByRole('status')).toHaveText('예매가 완료되었습니다.');
  await expect(doneScreen.getByText(seatsText, { exact: true })).toBeVisible();
  await expect(doneScreen.getByText(`금액 ${won(performance.price * seats.length)}`, { exact: true })).toBeVisible();

  // '결제하기'마다 새 주문이고, 승인은 '승인'한 주문으로 한 번만 보냈다(취소·거절한 주문은 승인하지 않음, R5).
  expect(new Set([canceledOrder, declinedOrder, approvedOrder]).size, '결제 준비 세 번의 주문 번호').toBe(3);
  expect(confirmedOrders, '결제 승인 요청의 주문 번호').toEqual([approvedOrder]);

  // 내 예매(spec 7.4)에는 예매가 하나다.
  await doneScreen.getByRole('link', { name: '내 예매' }).click();
  await expect(page).toHaveURL(/\/reservations$/);
  const reservations = screenRegion(page, '내 예매').getByRole('listitem');
  await expect(reservations).toHaveCount(1);
  await expect(reservations.getByRole('heading', { name: performance.title })).toBeVisible();
  await expect(reservations.getByText(seatsText, { exact: true })).toBeVisible();
});
