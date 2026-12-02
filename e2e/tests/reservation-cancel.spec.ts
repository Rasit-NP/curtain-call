import { expect, test } from '@playwright/test';
import { OTHER_USER, USER } from './support/accounts';
import { findPerformance, getReservationDetail, holdSeats, resetData, seatStatus } from './support/api';
import { appDialog, approveFakeCheckout, choosePerformance, logIn, screenRegion, seatButton, seatList, seatName, won } from './support/ui';

// 시나리오 10(대응표 'E2E 시나리오 대응'): R9 예매 취소(Issue #108, 결정 0360·0363·0390)

test.beforeEach(async ({ request }) => {
  await resetData(request);
});

test('R9: 화면으로 예매 → 내 예매 카드 → 예매 상세(티켓 카드, 좌석 보기의 내 좌석) → 예매 취소(확인 창) → 내 예매에 취소 안내만 남고, 그 좌석은 다시 고를 수 있으며 다른 사용자가 선점할 수 있다(R1)', async ({
  page,
  request,
}) => {
  // 초기화가 내일부터의 공연을 만들므로 고른 공연은 늘 취소 마감(시작 20분 전) 전이다(결정 0235).
  const performance = await findPerformance(request, 2);
  const seats = performance.availableSeats.slice(0, 2);
  const seatsText = `좌석 ${seatList(seats)}`;
  const amountText = won(performance.price * seats.length);

  // 화면으로 예매한다: 로그인 → 작품 카드 → 날짜 → 시간 → 2석 → '좌석 선택 완료' → '결제하기' → 예매 완료 → 내 예매(시나리오 1과 같다)
  await logIn(page, USER);
  await choosePerformance(page, performance);
  await expect(page).toHaveURL(new RegExp(`/performances/${performance.id}$`));
  for (const seat of seats) {
    await seatButton(page, seat, '선택 가능').click();
    await expect(seatButton(page, seat, '선택됨')).toBeVisible();
  }
  await screenRegion(page, '좌석 선택').getByRole('button', { name: '좌석 선택 완료' }).click();
  await screenRegion(page, '결제').getByRole('button', { name: '결제하기' }).click();
  await approveFakeCheckout(page);
  const doneScreen = screenRegion(page, '예매 완료');
  await expect(doneScreen.getByRole('status')).toHaveText('예매가 완료되었습니다.');
  await doneScreen.getByRole('link', { name: '내 예매' }).click();

  // 내 예매(spec 7.4): 예매 카드 전체가 예매 상세 링크다.
  await expect(page).toHaveURL(/\/reservations$/);
  const myScreen = screenRegion(page, '내 예매');
  const cards = myScreen.getByRole('listitem');
  await expect(cards).toHaveCount(1);
  const card = cards.getByRole('link');
  await expect(card.getByRole('heading', { name: performance.title })).toBeVisible();
  await expect(card.getByText(seatsText, { exact: true })).toBeVisible();
  await expect(card.getByText(`금액 ${amountText}`, { exact: true })).toBeVisible();
  // 카드의 `일시 · 장소` 줄을 확인 창과 맞춰 본다. 날짜·시간 표기는 E2E가 다시 만들지 않는다(결정 0345).
  const cardTimeAndVenue = card.getByText(/ · /);
  await expect(cardTimeAndVenue).toHaveCount(1);
  const timeAndVenue = (await cardTimeAndVenue.textContent())!.trim();
  await card.click();

  // 예매 상세(spec 7.12): 티켓 카드의 값을 실제 서버의 예매 상세와 맞춰 본다.
  await expect(page).toHaveURL(/\/reservations\/\d+$/);
  const reservationId = Number(new URL(page.url()).pathname.split('/').pop());
  const detail = await getReservationDetail(request, USER, reservationId);
  expect(detail.seats.map((seat) => seat.id), '예매한 좌석').toEqual(seats.map((seat) => seat.id));
  expect(detail.amount, '예매 금액').toBe(performance.price * seats.length);
  expect(detail.cancellation, '취소할 수 있음').toBe('AVAILABLE');
  expect(timeAndVenue.endsWith(` · ${detail.performance.venue}`), `카드의 일시·장소 '${timeAndVenue}'`).toBe(true);
  const startsAtText = timeAndVenue.slice(0, -` · ${detail.performance.venue}`.length);

  const detailScreen = screenRegion(page, '예매 상세');
  const ticket = detailScreen.getByRole('article', { name: performance.title, exact: true });
  await expect(ticket.getByText(`예매번호 ${detail.reservationNumber}`, { exact: true })).toBeVisible();
  await expect(ticket.getByRole('heading', { name: performance.title, level: 2 })).toBeVisible();
  await expect(ticket.getByText(startsAtText, { exact: true })).toBeVisible();
  await expect(ticket.getByText(`장소 ${detail.performance.venue}`, { exact: true })).toBeVisible();
  await expect(ticket.getByText(`매수 ${seats.length}매`, { exact: true })).toBeVisible();
  await expect(ticket.getByText(seatsText, { exact: true })).toBeVisible();
  await expect(ticket.getByText(`금액 ${amountText}`, { exact: true })).toBeVisible();

  // 좌석 보기: 실제 서버의 배치도(seatMap) 전체를 그리고, 예매한 두 좌석(좌석 id로 찾는다)만 '내 좌석'이다.
  await detailScreen.getByRole('button', { name: '좌석 보기', exact: true }).click();
  const seatView = appDialog(page, '좌석 보기');
  const seatMap = seatView.getByRole('group', { name: '좌석', exact: true });
  await expect(seatMap.getByRole('img')).toHaveCount(detail.seatMap.length);
  for (const seat of seats) {
    await expect(seatMap.getByRole('img', { name: `${seatName(seat)} 내 좌석`, exact: true })).toBeVisible();
  }
  await expect(seatMap.getByRole('img', { name: / 내 좌석$/ })).toHaveCount(seats.length);
  await seatView.getByRole('button', { name: '닫기', exact: true }).click();
  await expect(seatView).toHaveCount(0);

  // 취소 전에는 두 좌석이 판매됐다(SOLD). 아래에서 취소가 이 좌석을 돌려주는지 본다.
  for (const seat of seats) {
    expect(await seatStatus(request, performance.id, seat.id), `취소 전 ${seatName(seat)}`).toBe('SOLD');
  }

  // '예매 취소' → 앱 안의 확인 창(공연 제목, 일시·장소, 좌석, 환불 금액) → 창의 '예매 취소'
  await detailScreen.getByRole('button', { name: '예매 취소', exact: true }).click();
  const confirm = appDialog(page, '예매를 취소할까요?');
  await expect(confirm.getByText(performance.title, { exact: true })).toBeVisible();
  await expect(confirm.getByText(timeAndVenue, { exact: true })).toBeVisible();
  await expect(confirm.getByText(seatsText, { exact: true })).toBeVisible();
  await expect(confirm.getByText(`환불 금액 ${amountText}`, { exact: true })).toBeVisible();
  await confirm.getByRole('button', { name: '예매 취소', exact: true }).click();

  // 내 예매로 돌아와 취소 안내가 보이고, 그 예매 카드는 없다(남은 예매가 없으니 빈 목록 문구도 함께, spec 7.4).
  await expect(page).toHaveURL(/\/reservations$/);
  await expect(confirm).toHaveCount(0);
  await expect(myScreen.getByRole('status').filter({ hasText: '예매를 취소했습니다.' })).toHaveText(
    `예매를 취소했습니다. ${amountText}이 환불됩니다.`,
  );
  await expect(myScreen.getByRole('status').filter({ hasText: '예매 내역이 없습니다.' })).toBeVisible();
  await expect(myScreen.getByRole('listitem')).toHaveCount(0);

  // 빈 목록의 '공연 목록' 링크로 가서 그 공연의 좌석 선택 화면을 열면, 취소한 좌석을 다시 고를 수 있다(R9).
  await myScreen.getByRole('link', { name: '공연 목록', exact: true }).click();
  await choosePerformance(page, performance);
  await expect(page).toHaveURL(new RegExp(`/performances/${performance.id}$`));
  for (const seat of seats) {
    await seatButton(page, seat, '선택 가능').click();
    await expect(seatButton(page, seat, '선택됨')).toBeVisible();
  }

  // 취소로 풀린 좌석을 다른 사용자가 선점하면 성공한다(R1, holdSeats가 201을 확인한다).
  await holdSeats(
    request,
    OTHER_USER,
    performance.id,
    seats.map((seat) => seat.id),
  );
  for (const seat of seats) {
    expect(await seatStatus(request, performance.id, seat.id), `다른 사용자가 선점한 ${seatName(seat)}`).toBe('HELD');
  }
});
