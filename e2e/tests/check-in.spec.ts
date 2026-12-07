import { expect, test, type Browser, type BrowserContext, type Locator, type Page } from '@playwright/test';
import { STAFF, USER, type NewAccount } from './support/accounts';
import {
  cancelReservation,
  findPerformance,
  getReservationDetail,
  giftSeats,
  listMyReservations,
  locatePerformance,
  reserveSeats,
  resetData,
  signUp,
} from './support/api';
import { captureQr, clearCamera, installFakeCamera } from './support/camera';
import {
  CAMERA_READ_TIMEOUT_MS,
  CHECK_IN_PATH,
  checkInTrialPerformance,
  koreaDateParts,
  koreaTime,
  readOnCamera,
  REJECTION,
  type TrialPerformance,
} from './support/checkIn';
import {
  approveFakeCheckout,
  choosePerformance,
  escapeRegExp,
  logIn,
  logOut,
  mainMenu,
  screenRegion,
  seatButton,
  seatList,
} from './support/ui';

// 시나리오 16(대응표 'E2E 시나리오 대응'): R15·R14·R9·R10 입장 QR 코드와 직원용 입장 처리(Issue #173·#179, 결정 0705·0731·0732).
// 관객이 입장 처리 시험 회차(spec 6.9)를 화면으로 예매 → 직원이 카메라로 관객 화면의 QR 코드를 읽어 입장 처리 → 같은 표 다시 → 관객 상세의 입장 완료.
// 카메라는 가짜 카메라(support/camera.ts)다. 관객 화면이 그린 QR 코드 svg를 그대로 영상에 넣고, 직원 화면의 실제 읽기(@zxing/browser)가 읽는다.

/** 선물을 받는 사람. 준비로 먼저 있어야 하는 계정이라 회원가입 API로 만들고, 닉네임은 테스트가 정한다(결정 0320). */
const RECIPIENT: NewAccount = { username: 'entry-recipient', password: 'entry-pass1', nickname: '입장받는관객' };

/** 예매번호 형식(spec 2.1 '예매번호'): YYYY-MMDD-NNNN-NNNN */
const RESERVATION_NUMBER = /^\d{4}-\d{4}-\d{4}-\d{4}$/;

test.beforeEach(async ({ request }) => {
  await resetData(request);
});

/**
 * 가짜 카메라를 단 직원용 브라우저 창(관객과 다른 기기). 테스트 설정의 baseURL을 그대로 쓴다.
 * `browser` 픽스처로 연 창이라 실패하면 Playwright가 이 창의 스크린샷·트레이스도 남긴다(결정 0732의 2번, e2e/CLAUDE.md '작성 규칙'의 예외).
 */
async function openStaffContext(browser: Browser): Promise<BrowserContext> {
  const context = await browser.newContext({ baseURL: test.info().project.use.baseURL });
  await installFakeCamera(context);
  return context;
}

/** 직원이 로그인하면 /staff(회차 고르기)로 가고, 헤더는 '내 예매' 대신 '입장 처리'다(spec 7.1·7.8·7.14, R6). */
async function logInAsStaff(page: Page): Promise<void> {
  await logIn(page, STAFF);
  await expect(page).toHaveURL(/\/staff$/);
  const staffScreen = screenRegion(page, '입장 처리');
  await expect(staffScreen.getByRole('heading', { name: '입장 처리', level: 1 })).toBeVisible();
  await expect(mainMenu(page).getByRole('link', { name: '입장 처리', exact: true })).toBeVisible();
  await expect(mainMenu(page).getByRole('link', { name: '내 예매', exact: true })).toHaveCount(0);
}

/** 회차 고르기에서 시험 회차의 링크('{제목} · {HH:mm} · {장소}')를 눌러 입장 처리 화면으로 간다. 위쪽에 고른 회차의 제목이 보인다(spec 7.14). */
async function chooseCheckInPerformance(page: Page, performance: TrialPerformance): Promise<void> {
  const staffScreen = screenRegion(page, '입장 처리');
  await expect(staffScreen.getByText('입장할 회차를 골라 주세요.', { exact: true })).toBeVisible();
  await staffScreen
    .getByRole('link', { name: `${performance.title} · ${koreaTime(performance.startsAt)} · ${performance.venue}`, exact: true })
    .click();
  await expect(page).toHaveURL(new RegExp(`/staff/performances/${performance.id}$`));
  await expect(staffScreen.getByText(performance.title, { exact: true })).toBeVisible();
  await expect(staffScreen.getByRole('link', { name: '회차 바꾸기', exact: true })).toBeVisible();
}

/** '카메라 켜기'를 눌러 가짜 카메라를 켠다. 카메라 화면이 보이고 버튼이 '카메라 끄기'가 된다(spec 7.14). */
async function turnOnCamera(page: Page): Promise<void> {
  const staffScreen = screenRegion(page, '입장 처리');
  await staffScreen.getByRole('button', { name: '카메라 켜기', exact: true }).click();
  await expect(staffScreen.getByLabel('카메라 화면', { exact: true })).toBeVisible();
  await expect(staffScreen.getByRole('button', { name: '카메라 끄기', exact: true })).toBeVisible();
}

/** 입장 처리 화면의 거절 결과: '입장할 수 없습니다'와 이유 한 줄(spec 7.14) */
async function expectRejected(page: Page, reason: string | RegExp): Promise<void> {
  const rejected = screenRegion(page, '입장 처리').getByRole('alert');
  await expect(rejected.getByText('입장할 수 없습니다', { exact: true })).toBeVisible();
  await expect(typeof reason === 'string' ? rejected.getByText(reason, { exact: true }) : rejected.getByText(reason)).toBeVisible();
}

/**
 * 카메라를 켠 채 '다음 표 찍기'를 눌러 결과를 지운다. 다시 읽기 시작하므로, 카메라 앞을 비운 뒤(clearCamera) 부른다(spec 7.14).
 * 초점은 카메라 화면이고 예매번호 칸이 아니다(휴대폰 키패드가 뜨지 않게, 결정 0734).
 * keyboard면 버튼에 초점을 두고 Enter로 누른다. 키보드로 누른 뒤에는 브라우저가 옮긴 초점도 테두리를 그릴 자리(:focus-visible)라,
 * 카메라 화면에 테두리가 없는지(결정 0735의 8번)를 그때 본다.
 */
async function nextTicket(page: Page, { keyboard = false } = {}): Promise<void> {
  const staffScreen = screenRegion(page, '입장 처리');
  const button = staffScreen.getByRole('button', { name: '다음 표 찍기', exact: true });
  if (keyboard) {
    await button.focus();
    await page.keyboard.press('Enter');
  } else {
    await button.click();
  }
  await expect(staffScreen.getByRole('alert')).toHaveCount(0);
  await expect(staffScreen.getByRole('status')).toHaveCount(0);
  await expectCameraViewFocused(page);
  if (keyboard) await expect(cameraView(page), '키보드로 누른 뒤 카메라 화면의 초점 테두리').toHaveCSS('outline-style', 'none');
}

/**
 * 카메라 화면(<video>). 이름이 바뀌면 이름 확인(toHaveAccessibleName)에서 실패하도록 이름이 아니라 태그로 찾는다.
 * <video>에는 역할이 없어 getByRole로 찾을 수 없어, 이것만 태그로 찾는다.
 */
function cameraView(page: Page): Locator {
  return screenRegion(page, '입장 처리').locator('video');
}

/** 초점이 이름이 '카메라 화면'인 카메라 화면에 있고 예매번호 칸에 없다(결정 0734·0735). 휴대폰 키패드는 자동 검사로 볼 수 없어 초점의 자리로 본다. */
async function expectCameraViewFocused(page: Page): Promise<void> {
  const video = cameraView(page);
  await expect(video).toBeFocused();
  await expect(video).toHaveAccessibleName('카메라 화면');
  await expect(screenRegion(page, '입장 처리').getByRole('textbox', { name: '예매번호', exact: true })).not.toBeFocused();
}

test("R15: 관객이 오늘 회차를 예매해 예매 상세의 QR 코드를 보이면, 직원이 로그인해 그 회차를 고르고 카메라로 읽어 '입장 완료'(예매번호·좌석)가 되고, 같은 표를 다시 찍으면 '이미 입장한 표입니다', 관객 상세는 입장 완료와 막힌 두 버튼이다", async ({
  page,
  request,
  browser,
}) => {
  // 입장 처리할 오늘 회차(자정 근처면 그 날이 끝날 때까지 기다리고 시간 제한을 그만큼 늘린다, 결정 0731의 4번)
  const trial = await checkInTrialPerformance(request);
  const performance = await locatePerformance(request, trial.id);
  const seats = performance.availableSeats.slice(0, 2);
  expect(seats, '시험 회차의 빈 좌석 두 개').toHaveLength(2);

  // 관객이 화면으로 그 회차를 예매한다(시나리오 1과 같은 흐름) → 내 예매 → 예매 상세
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

  // 기준값은 화면을 거치지 않은 예매 상세 API의 값이다(결정 0731의 2번).
  const booked = await getReservationDetail(request, USER, reservationId);
  expect(booked.performance.id, '예매한 회차').toBe(trial.id);
  expect(booked.seats.map((seat) => seat.id), '예매한 좌석').toEqual(seats.map((seat) => seat.id));
  expect(booked.reservationNumber, '예매번호 형식').toMatch(RESERVATION_NUMBER);
  expect(booked.checkedInAt, '입장 처리 전').toBeNull();

  // 예매 상세의 입장 QR 코드와 안내(spec 7.12). 관객이 직원에게 보이는 이 그림을 그대로 가짜 카메라에 넣는다.
  const detailScreen = screenRegion(page, '예매 상세');
  const ticket = detailScreen.getByRole('article', { name: trial.title, exact: true });
  const qr = await captureQr(ticket.getByRole('img', { name: '입장 QR 코드', exact: true }));
  await expect(ticket.getByText('입장할 때 직원에게 이 QR 코드를 보여 주세요.', { exact: true })).toBeVisible();
  await expect(ticket.getByText(booked.entryCode)).toHaveCount(0);

  // 직원(다른 기기): 로그인하면 /staff → 그 회차 → 카메라 켜기 → 관객의 QR 코드를 비춤
  const staffContext = await openStaffContext(browser);
  try {
    const staffPage = await staffContext.newPage();
    await logInAsStaff(staffPage);
    await chooseCheckInPerformance(staffPage, trial);
    await turnOnCamera(staffPage);
    await readOnCamera(staffPage, qr, booked.entryCode);

    const staffScreen = screenRegion(staffPage, '입장 처리');
    const done = staffScreen.getByRole('status');
    await expect(done.getByText('입장 완료', { exact: true })).toBeVisible();
    await expect(done.getByText(`예매번호 ${booked.reservationNumber}`, { exact: true })).toBeVisible();
    await expect(done.getByText(`좌석 ${seatList(seats)} · ${seats.length}매`, { exact: true })).toBeVisible();
    const checkedIn = await getReservationDetail(request, USER, reservationId);
    expect(checkedIn.checkedInAt, '실제 서버에 입장 시각이 기록됨').not.toBeNull();
    // 결과가 떠 있는 동안 같은 QR 코드를 다시 보내지 않는 것(spec 7.14)은 E2E에서 재지 않는다. '보내지 않음'을 보려면 읽기 주기(250ms) 몇 번을
    // 고정 시간으로 기다려야 하는데 E2E는 고정 대기를 쓰지 않는다. 가짜 시계로 주기를 돌리는 프론트엔드 단위 테스트(CheckInPage.test.tsx
    // 'R15: 결과가 떠 있는 동안에는 같은 QR 코드가 카메라 앞에 남아도 읽지 않고…')가 맡는다.

    // '다음 표 찍기' → 카메라가 같은 QR 코드를 다시 읽는다 → '이미 입장한 표입니다 (HH:mm 입장)'(먼저 입장한 시각은 API 값)
    // 같은 QR 코드가 카메라 앞에 그대로라 누르자마자 다시 읽으므로, 결과가 비는 것을 기다리지 않고 요청을 기다린다.
    const again = staffPage.waitForRequest((sent) => sent.method() === 'POST' && CHECK_IN_PATH.test(sent.url()), {
      timeout: CAMERA_READ_TIMEOUT_MS,
    });
    await staffScreen.getByRole('button', { name: '다음 표 찍기', exact: true }).click();
    expect((await again).postDataJSON(), '다시 읽어 보낸 요청 본문').toEqual({ entryCode: booked.entryCode });
    await expectRejected(staffPage, REJECTION.alreadyCheckedIn(checkedIn.checkedInAt!));
    // '다음 표 찍기' 뒤 초점은 카메라 화면이고, 카메라로 읽은 결과가 와도 옮기지 않는다(결정 0734).
    await expectCameraViewFocused(staffPage);
    expect((await getReservationDetail(request, USER, reservationId)).checkedInAt, '입장 시각은 처음 그대로').toBe(checkedIn.checkedInAt);
  } finally {
    await staffContext.close();
  }

  // 관객이 예매 상세를 다시 연다: QR 코드 대신 '입장 완료 · {일시}', 두 버튼을 누를 수 없고 안내 한 줄(spec 7.12)
  await page.reload();
  const reopened = screenRegion(page, '예매 상세').getByRole('article', { name: trial.title, exact: true });
  const { year, month, day, time } = koreaDateParts((await getReservationDetail(request, USER, reservationId)).checkedInAt!);
  await expect(reopened.getByText(new RegExp(`^입장 완료 · ${year}\\. ${month}\\. ${day}\\.\\(.\\) ${time}$`))).toBeVisible();
  await expect(reopened.getByRole('img', { name: '입장 QR 코드', exact: true })).toHaveCount(0);
  await expect(detailScreen.getByRole('button', { name: '예매 취소', exact: true })).toBeDisabled();
  await expect(detailScreen.getByRole('button', { name: '선물하기', exact: true })).toBeDisabled();
  await expect(detailScreen.getByRole('alert')).toHaveText('입장한 예매는 취소하거나 선물할 수 없습니다.');
});

test("R14: 나눠 선물 뒤 원래 예매의 바뀌기 전 QR 코드와 통째 선물 뒤 바뀌기 전 QR 코드는 '예전 QR 코드', 취소한 예매의 QR 코드는 '취소한 예매'로 거절되고, 지금 QR 코드는 다른 회차의 표로 거절된다", async ({
  page,
  request,
  browser,
}) => {
  // 표는 공연 주기 생성의 내일 이후 회차로 만든다(취소 마감·공연 시작에 걸리지 않게). 판정 순서상 예전 코드·취소가 다른 회차보다 먼저라
  // 오늘 회차에서 찍어도 그 이유로 거절된다(spec 6.18, 대응표 16번). 시험 회차를 만들기 전에 찾아 시험 회차를 고르지 않게 한다.
  const ticketPerformance = await findPerformance(request, 3);
  const trial = await checkInTrialPerformance(request);
  expect(ticketPerformance.id, '표의 회차는 시험 회차가 아님').not.toBe(trial.id);
  const seats = ticketPerformance.availableSeats.slice(0, 3);
  await signUp(request, RECIPIENT);
  const reservationId = await reserveSeats(request, USER, ticketPerformance.id, seats.map((seat) => seat.id));
  const ticketTitle = ticketPerformance.title;
  const qrOf = (target: Page) =>
    captureQr(screenRegion(target, '예매 상세').getByRole('article', { name: ticketTitle, exact: true }).getByRole('img', { name: '입장 QR 코드', exact: true }));

  // ① 나눠 선물 전 QR 코드를 캡처해 둔다(관객이 16:00에 캡처해 둔 것처럼, spec R14 예).
  await logIn(page, USER);
  await page.goto(`/reservations/${reservationId}`);
  const beforeSplit = { qr: await qrOf(page), entryCode: (await getReservationDetail(request, USER, reservationId)).entryCode };

  // 마지막 좌석을 나눠 선물한다(API) → 원래 예매는 새 QR 코드를 받는다.
  await giftSeats(request, USER, reservationId, RECIPIENT.nickname, [seats[2].id]);
  const afterSplit = await getReservationDetail(request, USER, reservationId);
  expect(afterSplit.entryCode, '나눠 선물 뒤 원래 예매의 입장 코드는 새 값').not.toBe(beforeSplit.entryCode);
  await page.reload();
  // ② 남은 두 좌석의 지금 QR 코드를 캡처해 둔 뒤 통째로 선물한다 → 받는 사람의 예매가 새 QR 코드를 받는다.
  const beforeWholeGift = { qr: await qrOf(page), entryCode: afterSplit.entryCode };
  await giftSeats(request, USER, reservationId, RECIPIENT.nickname, afterSplit.seats.map((seat) => seat.id));

  // ③ 받는 사람: 나눠 받은 1석 예매의 QR 코드를 캡처하고 그 예매를 취소한다. 통째로 받은 예매의 지금 QR 코드도 캡처한다.
  const received = await listMyReservations(request, RECIPIENT);
  expect(received, '받는 사람의 예매 둘').toHaveLength(2);
  const splitReceived = received.find((reservation) => reservation.id !== reservationId);
  const wholeReceived = received.find((reservation) => reservation.id === reservationId);
  if (splitReceived === undefined || wholeReceived === undefined) throw new Error(`받는 사람의 예매가 나눠 받은 것과 통째로 받은 것이 아니다: ${JSON.stringify(received)}`);
  expect(splitReceived.seats.map((seat) => seat.id), '나눠 받은 예매의 좌석').toEqual([seats[2].id]);
  expect(wholeReceived.seats.map((seat) => seat.id), '통째로 받은 예매의 좌석').toEqual([seats[0].id, seats[1].id]);
  const wholeNow = await getReservationDetail(request, RECIPIENT, wholeReceived.id);
  expect(wholeNow.entryCode, '통째 선물 뒤 입장 코드는 새 값').not.toBe(beforeWholeGift.entryCode);
  await logOut(page);
  await logIn(page, RECIPIENT);
  await page.goto(`/reservations/${splitReceived.id}`);
  const canceled = { qr: await qrOf(page), entryCode: (await getReservationDetail(request, RECIPIENT, splitReceived.id)).entryCode };
  await page.goto(`/reservations/${wholeReceived.id}`);
  const current = { qr: await qrOf(page), entryCode: wholeNow.entryCode };
  await cancelReservation(request, RECIPIENT, splitReceived.id);

  // 직원: 오늘 회차를 고르고 카메라로 차례로 비춘다.
  const staffContext = await openStaffContext(browser);
  try {
    const staffPage = await staffContext.newPage();
    await logInAsStaff(staffPage);
    await chooseCheckInPerformance(staffPage, trial);
    await turnOnCamera(staffPage);

    // 표마다 앞 표의 QR 코드를 카메라 앞에서 치운 뒤 '다음 표 찍기'를 누르고 다음 QR 코드를 비춘다(다음 관객에게 카메라를 돌리는 것).
    await readOnCamera(staffPage, beforeSplit.qr, beforeSplit.entryCode);
    await expectRejected(staffPage, REJECTION.replaced);
    await clearCamera(staffPage);
    await nextTicket(staffPage);
    await readOnCamera(staffPage, beforeWholeGift.qr, beforeWholeGift.entryCode);
    await expectRejected(staffPage, REJECTION.replaced);
    await clearCamera(staffPage);
    await nextTicket(staffPage, { keyboard: true });
    await readOnCamera(staffPage, canceled.qr, canceled.entryCode);
    await expectRejected(staffPage, REJECTION.canceled);
    await clearCamera(staffPage);
    await nextTicket(staffPage);
    // 지금 QR 코드는 예전 코드가 아니라서 판정이 다음으로 넘어가 '다른 회차의 표'다(앞의 거절이 회차 때문이 아님을 보인다).
    await readOnCamera(staffPage, current.qr, current.entryCode);
    await expectRejected(staffPage, new RegExp(`^다른 회차의 표입니다 \\(.+ · ${escapeRegExp(wholeNow.performance.venue)}\\)$`));
  } finally {
    await staffContext.close();
  }
  // 어느 표도 입장하지 않았다.
  expect((await getReservationDetail(request, RECIPIENT, wholeReceived.id)).checkedInAt, '지금 예매는 입장하지 않음').toBeNull();
});
