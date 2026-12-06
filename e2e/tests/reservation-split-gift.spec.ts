import { expect, test, type Page } from '@playwright/test';
import { USER, type NewAccount } from './support/accounts';
import {
  findPerformance,
  getReservationDetail,
  listMyReservations,
  resetData,
  seatStatus,
  signUp,
  tryHoldSeats,
  tryLogIn,
  type Seat,
} from './support/api';
import {
  appDialog,
  approveFakeCheckout,
  choosePerformance,
  headerUserName,
  logIn,
  logOut,
  mainMenu,
  screenRegion,
  seatButton,
  seatList,
  seatListWithObjectParticle,
  seatName,
  won,
} from './support/ui';

// 시나리오 15(대응표 'E2E 시나리오 대응'): R10·R9·R2 좌석 골라 선물하기(Issue #164·#170, 결정 0660·0665·0691).
// 3석 예매에서 한 좌석을 나눠 선물 → 받는 사람의 취소(그 좌석 값만 환불) → 남은 예매에서 다시 한 좌석을 나눠 선물.

/** 선물을 받는 사람. 준비로 먼저 있어야 하는 계정이라 회원가입 API로 만들고, 닉네임은 테스트가 정한다(결정 0320). */
const RECIPIENT: NewAccount = { username: 'split-recipient', password: 'split-pass1', nickname: '나눠받는관객' };

/** 예매번호 형식(spec 2.1 '예매번호'): YYYY-MMDD-NNNN-NNNN */
const RESERVATION_NUMBER = /^\d{4}-\d{4}-\d{4}-\d{4}$/;

test.beforeEach(async ({ request }) => {
  await resetData(request);
});

/**
 * 예매 상세에서 선물 창을 열어 좌석(gift)을 고르고 받는 사람에게 나눠 선물한다: 1단계(좌석 버튼은 예매 좌석 순서, 아무것도 고르지 않음, 초점은 첫 좌석)
 * → gift를 고름 → 닉네임 → '다음' → 2단계(보내는 좌석, 내게 남는 좌석, 안내 두 줄, 초점은 '이전') → '선물하기'(spec 7.12).
 */
async function splitGift(page: Page, held: Seat[], gift: Seat[], recipient: string): Promise<void> {
  const detailScreen = screenRegion(page, '예매 상세');
  await detailScreen.getByRole('button', { name: '선물하기', exact: true }).click();
  const nicknameStep = appDialog(page, '예매 선물하기');
  const seatGroup = nicknameStep.getByRole('group', { name: '선물할 좌석', exact: true });
  await expect(seatGroup.getByRole('button')).toHaveText(held.map(seatName));
  await expect(seatGroup.getByRole('button').first()).toBeFocused();
  for (const seat of gift) {
    const button = seatGroup.getByRole('button', { name: seatName(seat), exact: true });
    await expect(button).toHaveAttribute('aria-pressed', 'false');
    await button.click();
    await expect(button).toHaveAttribute('aria-pressed', 'true');
  }
  await nicknameStep.getByLabel('받는 분 닉네임', { exact: true }).fill(recipient);
  await nicknameStep.getByRole('button', { name: '다음', exact: true }).click();

  const remaining = held.filter((seat) => !gift.includes(seat));
  const confirmStep = appDialog(page, `${recipient}님에게 선물할까요?`);
  await expect(nicknameStep).toHaveCount(0);
  await expect(confirmStep.getByText(`보내는 좌석 ${seatList(gift)}`, { exact: true })).toBeVisible();
  await expect(confirmStep.getByText(`내게 남는 좌석 ${seatList(remaining)}`, { exact: true })).toBeVisible();
  await expect(confirmStep.getByText('선물한 좌석은 내 예매에서 빠지고 되돌릴 수 없습니다.', { exact: true })).toBeVisible();
  await expect(confirmStep.getByText('받는 분이 취소하면 그 좌석의 금액은 내게 환불됩니다.', { exact: true })).toBeVisible();
  await expect(confirmStep.getByRole('button', { name: '이전', exact: true })).toBeFocused();
  await confirmStep.getByRole('button', { name: '선물하기', exact: true }).click();
  await expect(confirmStep).toHaveCount(0);
}

test("R10: 3석 예매의 한 좌석을 나눠 선물하면 보낸 사람은 상세에 머물러 남은 두 좌석·금액과 선물 안내를 보고, 받는 사람에게는 새 예매번호의 '…님이 보낸 선물'(1석 금액)이 생기며 4석 한도에 들고(R2), 받는 사람이 취소하면 결제한 사람에게 1석 금액이 환불되고(R9), 보낸 사람은 남은 좌석을 다시 골라 선물할 수 있다", async ({
  page,
  request,
}) => {
  // 초기화가 내일부터의 공연을 만들므로 고른 공연은 늘 취소 마감(시작 20분 전) 전이다(결정 0235).
  // 3석은 보낸 사람의 예매, 다음 4석은 받는 사람의 4석 한도 확인(R2)에 쓴다.
  const performance = await findPerformance(request, 7);
  const seats = performance.availableSeats.slice(0, 3);
  // 첫 선물은 마지막 좌석, 다시 선물은 가운데 좌석, 첫 좌석이 끝까지 남는다(나뉜 예매가 좌석 순서와 상관없이 나뉘는지도 본다).
  const [kept, regift, firstGift] = seats;
  // 보낸 사람(USER)의 닉네임은 시드 값을 가정하지 않고 로그인 API의 응답으로 안다(결정 0320).
  const sender = (await tryLogIn(request, USER)).nickname;
  expect(sender, '보낸 사람의 닉네임').not.toBeNull();
  const giftTag = `${sender}님이 보낸 선물`;
  await signUp(request, RECIPIENT);

  // 보낸 사람이 화면으로 3석을 예매한다(시나리오 1·11과 같은 흐름) → 내 예매 → 예매 상세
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
  const myScreen = screenRegion(page, '내 예매');
  await expect(myScreen.getByRole('listitem')).toHaveCount(1);
  await myScreen.getByRole('listitem').getByRole('link').click();
  await expect(page).toHaveURL(/\/reservations\/\d+$/);
  const reservationId = Number(new URL(page.url()).pathname.split('/').pop());

  // 결제 금액과 1석 금액은 실제 서버의 값으로 정한다: 나뉘지 않은 예매의 금액이 결제 금액이고(spec 2.2), 1석 금액은 그 ÷ 3이다.
  // 화면이 아니라 API에서 얻으므로 화면의 금액이 틀리면 아래 비교가 잡는다. 공연 가격(작품 목록 API)과도 맞춘다.
  const before = await getReservationDetail(request, USER, reservationId);
  expect(before.seats.map((seat) => seat.id), '예매한 좌석').toEqual(seats.map((seat) => seat.id));
  expect(before.reservationNumber, '보낸 사람의 예매번호 형식').toMatch(RESERVATION_NUMBER);
  expect(before.splittable, '가짜 토스의 카드 결제는 나눠 선물할 수 있다').toBe(true);
  const paidAmount = before.amount;
  expect(paidAmount, '결제 금액(공연 가격 × 3)').toBe(performance.price * 3);
  const seatAmount = paidAmount / 3;

  const detailScreen = screenRegion(page, '예매 상세');
  const ticket = detailScreen.getByRole('article', { name: performance.title, exact: true });
  await expect(ticket.getByText(`예매번호 ${before.reservationNumber}`, { exact: true })).toBeVisible();
  await expect(ticket.getByText(`좌석 ${seatList(seats)}`, { exact: true })).toBeVisible();
  await expect(ticket.getByText(`금액 ${won(paidAmount)}`, { exact: true })).toBeVisible();

  // 첫 나눠 선물: 마지막 좌석 하나를 받는 사람에게
  await splitGift(page, seats, [firstGift], RECIPIENT.nickname);

  // 보낸 사람은 같은 예매 상세에 머물러 남은 두 좌석·두 좌석 금액과 선물 안내를 본다. 예매번호는 그대로다(spec 7.12 나눠 선물 204).
  await expect(page).toHaveURL(new RegExp(`/reservations/${reservationId}$`));
  const giftedNotice = detailScreen.getByRole('status').filter({ hasText: '선물했습니다.' });
  await expect(giftedNotice).toHaveText(`${RECIPIENT.nickname}님에게 ${seatListWithObjectParticle([firstGift])} 선물했습니다.`);
  await expect(ticket.getByText(`예매번호 ${before.reservationNumber}`, { exact: true })).toBeVisible();
  await expect(ticket.getByText('매수 2매', { exact: true })).toBeVisible();
  await expect(ticket.getByText(`좌석 ${seatList([kept, regift])}`, { exact: true })).toBeVisible();
  await expect(ticket.getByText(`금액 ${won(seatAmount * 2)}`, { exact: true })).toBeVisible();
  await expect(detailScreen.getByRole('button', { name: '선물하기', exact: true })).toBeEnabled();

  // 실제 서버: 보낸 사람의 예매는 남은 두 좌석·그 금액(번호 그대로), 받는 사람에게는 그 좌석의 새 예매(새 번호, 1석 금액, giftedBy 보낸 사람)가 생겼다(spec 6.8·6.14).
  const afterFirst = await getReservationDetail(request, USER, reservationId);
  expect(afterFirst.reservationNumber, '나눈 뒤 원래 예매의 예매번호').toBe(before.reservationNumber);
  expect(afterFirst.seats.map((seat) => seat.id), '나눈 뒤 원래 예매의 좌석').toEqual([kept.id, regift.id]);
  expect(afterFirst.amount, '나눈 뒤 원래 예매의 금액').toBe(seatAmount * 2);
  const received = await listMyReservations(request, RECIPIENT);
  expect(received, '받는 사람의 내 예매').toHaveLength(1);
  expect(received[0].id, '받는 사람의 예매는 새 예매').not.toBe(reservationId);
  // 예매번호는 내 예매 목록에 없어(spec 5) 받는 사람의 예매 상세로 본다. 형식(YYYY-MMDD-NNNN-NNNN)도 보아 값이 비었을 때 '다르다'로 통과하지 않게 한다.
  const firstReceived = await getReservationDetail(request, RECIPIENT, received[0].id);
  expect(firstReceived.reservationNumber, '받는 사람의 예매번호 형식').toMatch(RESERVATION_NUMBER);
  expect(firstReceived.reservationNumber, '받는 사람의 예매번호는 새 번호').not.toBe(before.reservationNumber);
  expect(firstReceived.seats.map((seat) => seat.id), '받는 사람의 좌석').toEqual([firstGift.id]);
  expect(firstReceived.amount, '받는 사람의 예매 금액(1석)').toBe(seatAmount);
  expect(firstReceived.giftedBy, '받는 사람이 본 giftedBy').toBe(sender);

  // R2: 나눠 받은 1석은 받는 사람의 4석에 든다. 같은 공연에서 4석을 더 잡으면(1 + 4 = 5석) 거절되고 좌석은 그대로다.
  const extra = performance.availableSeats.slice(3, 7);
  expect(await tryHoldSeats(request, RECIPIENT, performance.id, extra.map((seat) => seat.id)), '받는 사람의 4석 선점').toEqual({
    status: 409,
    code: 'HOLD_LIMIT_EXCEEDED',
  });
  for (const seat of extra) expect(await seatStatus(request, performance.id, seat.id), `${seatName(seat)}의 상태`).toBe('AVAILABLE');

  // 받는 사람으로 로그인 → 내 예매에 그 좌석 카드('…님이 보낸 선물', 1석 금액) → 예매 상세(새 예매번호)
  await logOut(page);
  await logIn(page, RECIPIENT);
  await expect(headerUserName(page, RECIPIENT.nickname)).toBeVisible();
  await mainMenu(page).getByRole('link', { name: '내 예매', exact: true }).click();
  await expect(page).toHaveURL(/\/reservations$/);
  await expect(myScreen.getByRole('listitem')).toHaveCount(1);
  const giftedCard = myScreen.getByRole('listitem').getByRole('link');
  await expect(giftedCard.getByText(giftTag, { exact: true })).toBeVisible();
  await expect(giftedCard.getByRole('heading', { name: performance.title })).toBeVisible();
  await expect(giftedCard.getByText(`좌석 ${seatName(firstGift)}`, { exact: true })).toBeVisible();
  await expect(giftedCard.getByText(`금액 ${won(seatAmount)}`, { exact: true })).toBeVisible();
  await giftedCard.click();

  await expect(page).toHaveURL(new RegExp(`/reservations/${firstReceived.id}$`));
  await expect(ticket.getByText(`예매번호 ${firstReceived.reservationNumber}`, { exact: true })).toBeVisible();
  await expect(ticket.getByText(`예매번호 ${before.reservationNumber}`, { exact: true })).toHaveCount(0);
  await expect(ticket.getByText(giftTag, { exact: true })).toBeVisible();
  await expect(ticket.getByText('매수 1매', { exact: true })).toBeVisible();
  await expect(ticket.getByText(`금액 ${won(seatAmount)}`, { exact: true })).toBeVisible();
  await expect(detailScreen.getByRole('button', { name: '선물하기', exact: true })).toBeDisabled();
  await expect(detailScreen.getByRole('alert')).toHaveText('선물받은 예매는 다시 선물할 수 없습니다.');

  // 받는 사람의 취소(R9): 확인 창의 환불 금액은 1석 금액이고 결제한 보낸 사람에게 환불된다 → 내 예매의 안내와 빈 목록
  await detailScreen.getByRole('button', { name: '예매 취소', exact: true }).click();
  const confirm = appDialog(page, '예매를 취소할까요?');
  await expect(confirm.getByText(`좌석 ${seatName(firstGift)}`, { exact: true })).toBeVisible();
  await expect(confirm.getByText(`환불 금액 ${won(seatAmount)}`, { exact: true })).toBeVisible();
  await expect(confirm.getByText(`환불은 결제한 ${sender}님에게 됩니다.`, { exact: true })).toBeVisible();
  await confirm.getByRole('button', { name: '예매 취소', exact: true }).click();
  await expect(page).toHaveURL(/\/reservations$/);
  await expect(myScreen.getByRole('status').filter({ hasText: '예매를 취소했습니다.' })).toHaveText(
    `예매를 취소했습니다. 결제한 ${sender}님에게 ${won(seatAmount)}이 환불됩니다.`,
  );
  await expect(myScreen.getByRole('status').filter({ hasText: '예매 내역이 없습니다.' })).toBeVisible();
  await expect(myScreen.getByRole('listitem')).toHaveCount(0);

  // 실제 서버: 취소한 좌석만 다시 선점할 수 있게 됐고, 보낸 사람의 남은 예매(두 좌석, 두 좌석 금액)는 그대로다(R9).
  expect(await seatStatus(request, performance.id, firstGift.id), '취소한 좌석').toBe('AVAILABLE');
  for (const seat of [kept, regift]) expect(await seatStatus(request, performance.id, seat.id), `${seatName(seat)}(남은 예매)`).toBe('SOLD');
  const afterCancel = await getReservationDetail(request, USER, reservationId);
  expect(afterCancel.seats.map((seat) => seat.id), '받는 사람의 취소 뒤 남은 예매의 좌석').toEqual([kept.id, regift.id]);
  expect(afterCancel.amount, '받는 사람의 취소 뒤 남은 예매의 금액').toBe(seatAmount * 2);

  // 보낸 사람이 다시 로그인 → 내 예매(남은 예매 하나) → 예매 상세 → 남은 두 좌석 중 하나를 다시 골라 선물
  await logOut(page);
  await logIn(page, USER);
  await mainMenu(page).getByRole('link', { name: '내 예매', exact: true }).click();
  await expect(page).toHaveURL(/\/reservations$/);
  await expect(myScreen.getByRole('listitem')).toHaveCount(1);
  const remainingCard = myScreen.getByRole('listitem').getByRole('link');
  await expect(remainingCard.getByText(/님이 보낸 선물$/)).toHaveCount(0);
  await expect(remainingCard.getByText(`좌석 ${seatList([kept, regift])}`, { exact: true })).toBeVisible();
  await expect(remainingCard.getByText(`금액 ${won(seatAmount * 2)}`, { exact: true })).toBeVisible();
  await remainingCard.click();
  await expect(page).toHaveURL(new RegExp(`/reservations/${reservationId}$`));
  await expect(ticket.getByText(`좌석 ${seatList([kept, regift])}`, { exact: true })).toBeVisible();

  await splitGift(page, [kept, regift], [regift], RECIPIENT.nickname);

  // 남은 한 좌석만 보인다(같은 예매, 번호 그대로, 1석 금액)
  await expect(page).toHaveURL(new RegExp(`/reservations/${reservationId}$`));
  await expect(giftedNotice).toHaveText(`${RECIPIENT.nickname}님에게 ${seatListWithObjectParticle([regift])} 선물했습니다.`);
  await expect(ticket.getByText(`예매번호 ${before.reservationNumber}`, { exact: true })).toBeVisible();
  await expect(ticket.getByText('매수 1매', { exact: true })).toBeVisible();
  await expect(ticket.getByText(`좌석 ${seatName(kept)}`, { exact: true })).toBeVisible();
  await expect(ticket.getByText(`금액 ${won(seatAmount)}`, { exact: true })).toBeVisible();

  // 실제 서버: 받는 사람에게 다시 새 예매(앞의 두 번호와 다름)가 생기고, 보낸 사람의 예매는 남은 한 좌석이다.
  const afterSecond = await getReservationDetail(request, USER, reservationId);
  expect(afterSecond.seats.map((seat) => seat.id), '다시 나눈 뒤 원래 예매의 좌석').toEqual([kept.id]);
  expect(afterSecond.amount, '다시 나눈 뒤 원래 예매의 금액').toBe(seatAmount);
  const receivedAgainList = await listMyReservations(request, RECIPIENT);
  expect(receivedAgainList, '다시 받은 뒤 받는 사람의 내 예매').toHaveLength(1);
  const receivedAgain = await getReservationDetail(request, RECIPIENT, receivedAgainList[0].id);
  expect(receivedAgain.seats.map((seat) => seat.id), '다시 받은 좌석').toEqual([regift.id]);
  expect(receivedAgain.amount, '다시 받은 예매의 금액').toBe(seatAmount);
  expect(receivedAgain.giftedBy, '다시 받은 예매의 giftedBy').toBe(sender);
  expect(receivedAgain.reservationNumber, '다시 받은 예매번호 형식').toMatch(RESERVATION_NUMBER);
  expect(
    [before.reservationNumber, firstReceived.reservationNumber],
    '다시 받은 예매번호는 앞의 두 예매번호와 다르다',
  ).not.toContain(receivedAgain.reservationNumber);
});
