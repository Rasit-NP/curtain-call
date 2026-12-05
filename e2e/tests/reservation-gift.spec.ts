import { expect, test } from '@playwright/test';
import { USER, type NewAccount } from './support/accounts';
import { findPerformance, getReservationDetail, resetData, signUp, tryLogIn } from './support/api';
import { appDialog, approveFakeCheckout, choosePerformance, headerUserName, logIn, logOut, mainMenu, screenRegion, seatButton, seatList, seatName, won } from './support/ui';

// 시나리오 11(대응표 'E2E 시나리오 대응'): R10 예매 선물하기(Issue #116, 결정 0400·0403·0430). 좌석 골라 선물하기(Issue #167) 뒤로는 2석을 모두 골라 통째로 선물한다(결정 0682).

/** 선물을 받는 사람. 준비로 먼저 있어야 하는 계정이라 회원가입 API로 만들고, 닉네임은 테스트가 정한다(결정 0320). */
const RECIPIENT: NewAccount = { username: 'gift-recipient', password: 'gift-pass1', nickname: '선물받는관객' };

/** text로 시작하는 글자(정규식의 특수 문자는 그대로 읽는다) */
function startsWith(text: string): RegExp {
  return new RegExp(`^${text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}`);
}

test.beforeEach(async ({ request }) => {
  await resetData(request);
});

test("R10: 화면으로 예매 → 예매 상세 → 선물 창 두 단계로 선물하면 보낸 사람의 내 예매에서 빠지고, 받는 사람의 내 예매 카드·티켓 카드에 '…님이 보낸 선물'이 보이며 다시 선물할 수 없고, 받는 사람이 취소하면 결제한 보낸 사람에게 환불된다는 안내가 보인다(R9)", async ({
  page,
  request,
}) => {
  // 초기화가 내일부터의 공연을 만들므로 고른 공연은 늘 취소 마감(시작 20분 전) 전이다(결정 0235).
  const performance = await findPerformance(request, 2);
  const seats = performance.availableSeats.slice(0, 2);
  const seatsText = `좌석 ${seatList(seats)}`;
  const amountText = won(performance.price * seats.length);
  // 보낸 사람(USER)의 닉네임은 시드 값을 가정하지 않고 로그인 API의 응답으로 안다(결정 0320).
  const sender = (await tryLogIn(request, USER)).nickname;
  expect(sender, '보낸 사람의 닉네임').not.toBeNull();
  const giftTag = `${sender}님이 보낸 선물`;
  await signUp(request, RECIPIENT);

  // 보낸 사람이 화면으로 예매한다: 로그인 → 작품 카드 → 날짜 → 시간 → 2석 → '좌석 선택 완료' → '결제하기' → 예매 완료 → 내 예매(시나리오 1·10과 같다)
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

  // 보낸 사람의 내 예매(spec 7.4): 직접 예매한 카드에는 선물 꼬리표가 없다.
  await expect(page).toHaveURL(/\/reservations$/);
  const myScreen = screenRegion(page, '내 예매');
  const cards = myScreen.getByRole('listitem');
  await expect(cards).toHaveCount(1);
  const card = cards.getByRole('link');
  await expect(card.getByRole('heading', { name: performance.title })).toBeVisible();
  await expect(card.getByText(/님이 보낸 선물$/)).toHaveCount(0);
  // 카드의 `일시 · 장소` 줄을 선물 창·받는 사람의 카드와 맞춰 본다. 날짜·시간 표기는 E2E가 다시 만들지 않는다(결정 0345).
  const cardTimeAndVenue = card.getByText(/ · /);
  await expect(cardTimeAndVenue).toHaveCount(1);
  const timeAndVenue = (await cardTimeAndVenue.textContent())!.trim();
  await card.click();

  // 보낸 사람의 예매 상세(spec 7.12): 예매번호는 서버가 무작위로 만들므로 실제 서버의 예매 상세 값과 맞춘다. 선물받은 예매가 아니라 '선물하기'를 누를 수 있다.
  await expect(page).toHaveURL(/\/reservations\/\d+$/);
  const reservationId = Number(new URL(page.url()).pathname.split('/').pop());
  const before = await getReservationDetail(request, USER, reservationId);
  expect(before.seats.map((seat) => seat.id), '예매한 좌석').toEqual(seats.map((seat) => seat.id));
  expect(before.giftedBy, '선물하기 전의 giftedBy').toBeNull();
  // 가짜 토스의 카드 결제는 일부 취소가 되는 결제라 선물 창에서 좌석을 고른다(spec 5, 7.12).
  expect(before.splittable, '나눠 선물할 수 있는 결제').toBe(true);
  const numberText = `예매번호 ${before.reservationNumber}`;

  const detailScreen = screenRegion(page, '예매 상세');
  const ticket = detailScreen.getByRole('article', { name: performance.title, exact: true });
  await expect(ticket.getByText(numberText, { exact: true })).toBeVisible();
  await expect(ticket.getByText(/님이 보낸 선물$/)).toHaveCount(0);
  await expect(detailScreen.getByRole('alert')).toHaveCount(0);
  const giftButton = detailScreen.getByRole('button', { name: '선물하기', exact: true });
  await expect(giftButton).toBeEnabled();

  // 선물 창 1단계('예매 선물하기'): '선물할 좌석' 버튼(아무것도 고르지 않음, 초점은 첫 좌석) → 두 좌석을 모두 고름(통째 선물)
  // → 받는 분 닉네임 칸(칸 아래 안내 글자)에 받는 사람의 닉네임 → '다음'
  await giftButton.click();
  const nicknameStep = appDialog(page, '예매 선물하기');
  const seatGroup = nicknameStep.getByRole('group', { name: '선물할 좌석', exact: true });
  const giftSeats = seatGroup.getByRole('button');
  await expect(giftSeats).toHaveText(seats.map(seatName));
  await expect(giftSeats.first()).toBeFocused();
  for (const seat of seats) {
    const button = seatGroup.getByRole('button', { name: seatName(seat), exact: true });
    await expect(button).toHaveAttribute('aria-pressed', 'false');
    await button.click();
    await expect(button).toHaveAttribute('aria-pressed', 'true');
  }
  const nicknameField = nicknameStep.getByLabel('받는 분 닉네임', { exact: true });
  await expect(nicknameField).toHaveAccessibleDescription('한글·영문·숫자 2~10자');
  await nicknameField.fill(RECIPIENT.nickname);
  await nicknameStep.getByRole('button', { name: '다음', exact: true }).click();

  // 2단계('{닉네임}님에게 선물할까요?'): 공연 제목, 일시·장소(내 예매 카드와 같은 글자), 보내는 좌석(모두 골라 내게 남는 좌석 줄은 없음), 안내 두 줄. 초점은 '이전'이다.
  const confirmStep = appDialog(page, `${RECIPIENT.nickname}님에게 선물할까요?`);
  await expect(nicknameStep).toHaveCount(0);
  await expect(confirmStep.getByText(performance.title, { exact: true })).toBeVisible();
  await expect(confirmStep.getByText(timeAndVenue, { exact: true })).toBeVisible();
  await expect(confirmStep.getByText(`보내는 좌석 ${seatList(seats)}`, { exact: true })).toBeVisible();
  await expect(confirmStep.getByText(/^내게 남는 좌석/)).toHaveCount(0);
  await expect(confirmStep.getByText('선물한 좌석은 내 예매에서 빠지고 되돌릴 수 없습니다.', { exact: true })).toBeVisible();
  await expect(confirmStep.getByText('받는 분이 취소하면 그 좌석의 금액은 내게 환불됩니다.', { exact: true })).toBeVisible();
  await expect(confirmStep.getByRole('button', { name: '이전', exact: true })).toBeFocused();
  await confirmStep.getByRole('button', { name: '선물하기', exact: true }).click();

  // 보낸 사람의 내 예매로 돌아와 선물 안내가 보이고, 그 예매 카드는 없다(남은 예매가 없으니 빈 목록 문구도 함께, spec 7.4).
  await expect(page).toHaveURL(/\/reservations$/);
  await expect(confirmStep).toHaveCount(0);
  await expect(myScreen.getByRole('status').filter({ hasText: '선물했습니다.' })).toHaveText(
    `${RECIPIENT.nickname}님에게 예매를 선물했습니다.`,
  );
  await expect(myScreen.getByRole('status').filter({ hasText: '예매 내역이 없습니다.' })).toBeVisible();
  await expect(myScreen.getByRole('listitem')).toHaveCount(0);

  // 실제 서버에서도 그 예매는 받는 사람의 것이 됐고, 보낸 사람이 giftedBy이며 예매번호·좌석·금액은 그대로다(spec 6.14·6.15).
  const after = await getReservationDetail(request, RECIPIENT, reservationId);
  expect(after.giftedBy, '받는 사람이 본 giftedBy').toBe(sender);
  expect(after.reservationNumber, '선물 뒤 예매번호').toBe(before.reservationNumber);
  expect(after.seats.map((seat) => seat.id), '선물 뒤 좌석').toEqual(before.seats.map((seat) => seat.id));
  expect(after.amount, '선물 뒤 금액').toBe(performance.price * seats.length);

  // 받는 사람으로 로그인 → 헤더의 '내 예매'
  await logOut(page);
  await logIn(page, RECIPIENT);
  await expect(headerUserName(page, RECIPIENT.nickname)).toBeVisible();
  await mainMenu(page).getByRole('link', { name: '내 예매', exact: true }).click();

  // 받는 사람의 내 예매: 카드의 공연 제목 위에 '{보낸 사람}님이 보낸 선물'이 있고, 카드의 글자라 링크 이름도 그것으로 시작한다(spec 7.4).
  // 일시·장소, 좌석, 금액은 보낸 사람이 본 것과 같다.
  await expect(page).toHaveURL(/\/reservations$/);
  await expect(myScreen.getByRole('listitem')).toHaveCount(1);
  const giftedCard = myScreen.getByRole('listitem').getByRole('link');
  await expect(giftedCard).toHaveAccessibleName(startsWith(giftTag));
  await expect(giftedCard.getByText(giftTag, { exact: true })).toBeVisible();
  await expect(giftedCard.getByRole('heading', { name: performance.title })).toBeVisible();
  await expect(giftedCard.getByText(timeAndVenue, { exact: true })).toBeVisible();
  await expect(giftedCard.getByText(seatsText, { exact: true })).toBeVisible();
  await expect(giftedCard.getByText(`금액 ${amountText}`, { exact: true })).toBeVisible();
  await giftedCard.click();

  // 받는 사람의 예매 상세: 같은 예매(주소의 id)이고, 티켓 카드의 예매번호 아래에 꼬리표가 있으며 예매번호·좌석·금액은 보낸 사람이 본 것과 같다.
  // '선물하기'는 남아 있지만 누를 수 없고 버튼 아래에 다시 선물 안내가 보인다. '예매 취소'는 누를 수 있다(spec 7.12 표).
  await expect(page).toHaveURL(new RegExp(`/reservations/${reservationId}$`));
  await expect(ticket.getByText(numberText, { exact: true })).toBeVisible();
  await expect(ticket.getByText(giftTag, { exact: true })).toBeVisible();
  await expect(ticket.getByText(seatsText, { exact: true })).toBeVisible();
  await expect(ticket.getByText(`금액 ${amountText}`, { exact: true })).toBeVisible();
  await expect(giftButton).toBeDisabled();
  await expect(detailScreen.getByRole('alert')).toHaveText('선물받은 예매는 다시 선물할 수 없습니다.');
  const cancelButton = detailScreen.getByRole('button', { name: '예매 취소', exact: true });
  await expect(cancelButton).toBeEnabled();

  // 받는 사람의 취소: 확인 창의 환불 금액 아래에 결제한 사람(보낸 사람)이 보인다(R9, R10).
  await cancelButton.click();
  const confirm = appDialog(page, '예매를 취소할까요?');
  await expect(confirm.getByText(performance.title, { exact: true })).toBeVisible();
  await expect(confirm.getByText(`환불 금액 ${amountText}`, { exact: true })).toBeVisible();
  await expect(confirm.getByText(`환불은 결제한 ${sender}님에게 됩니다.`, { exact: true })).toBeVisible();
  await confirm.getByRole('button', { name: '예매 취소', exact: true }).click();

  // 받는 사람의 내 예매로 돌아와 '결제한 {보낸 사람}님에게' 환불된다는 안내가 보이고, 그 예매 카드는 없다(spec 7.4).
  await expect(page).toHaveURL(/\/reservations$/);
  await expect(confirm).toHaveCount(0);
  await expect(myScreen.getByRole('status').filter({ hasText: '예매를 취소했습니다.' })).toHaveText(
    `예매를 취소했습니다. 결제한 ${sender}님에게 ${amountText}이 환불됩니다.`,
  );
  await expect(myScreen.getByRole('status').filter({ hasText: '예매 내역이 없습니다.' })).toBeVisible();
  await expect(myScreen.getByRole('listitem')).toHaveCount(0);
});
