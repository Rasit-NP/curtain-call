import { expect, test, type Locator, type Page } from '@playwright/test';
import type { NewAccount } from './support/accounts';
import { findPerformance, resetData, signUp, tryLogIn } from './support/api';
import { approveFakeCheckout, headerUserName, logIn, mainMenu, screenRegion, seatButton, seatList, signUpOnSignupScreen } from './support/ui';

// 시나리오 7(대응표 'E2E 시나리오 대응'): 회원가입(Issue #92). 화면으로 가입해 예매까지(R6), 아이디·닉네임 중복(R8)을 실제 서버로 본다.
// 같은 아이디·닉네임의 동시 가입(R8 동시성)은 백엔드 테스트가 맡는다.

const USERNAME_TAKEN = '이미 사용 중인 아이디입니다.';
const NICKNAME_TAKEN = '이미 사용 중인 닉네임입니다.';

test.beforeEach(async ({ request }) => {
  await resetData(request);
});

/**
 * 칸의 설명이 이 문구로 끝난다. 칸 아래의 글자(안내 글자, 그 아래 문구)는 칸의 설명(aria-describedby)으로 이어져 있어(TextField),
 * 설명으로 보면 문구가 '그 칸 아래'에 있는지를 칸마다 가려 볼 수 있다.
 */
function endsWithMessage(message: string): RegExp {
  return new RegExp(`${message.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}$`);
}

/** 가입되지 않아 화면이 그대로다: 회원가입 화면에 남고, 헤더는 로그인 전 그대로다. */
async function expectStillSignedOut(page: Page): Promise<void> {
  await expect(page).toHaveURL(/\/signup$/);
  await expect(mainMenu(page).getByRole('link', { name: '로그인', exact: true })).toBeVisible();
  await expect(mainMenu(page).getByRole('button', { name: '로그아웃', exact: true })).toHaveCount(0);
}

test('R6: 로그인하지 않고 좌석 선택 화면에 들어가 로그인 화면의 회원가입 링크로 가입하면, 그 화면으로 돌아와 헤더에 닉네임이 보이고 예매까지 할 수 있다', async ({
  page,
  request,
}) => {
  const performance = await findPerformance(request, 2);
  const seats = performance.availableSeats.slice(0, 2);
  const seatsText = `좌석 ${seatList(seats)}`;
  const account: NewAccount = { username: 'first-fan', password: 'first-pass1', nickname: '첫관람객' };

  // 가드가 로그인 화면으로 보낸다(시나리오 4와 같다).
  await page.goto(`/performances/${performance.id}`);
  await expect(page).toHaveURL(/\/login$/);
  // 로그인 화면 아래의 회원가입 링크. 헤더에도 같은 이름의 링크가 있어 화면 영역으로 좁힌다.
  await screenRegion(page, '로그인').getByRole('link', { name: '회원가입', exact: true }).click();
  await expect(page).toHaveURL(/\/signup$/);

  await signUpOnSignupScreen(page, account);

  // 곧바로 로그인된 상태로, 가드가 보낸 원래 좌석 선택 화면에 돌아온다(spec 6.11, 7.10).
  await expect(page).toHaveURL(new RegExp(`/performances/${performance.id}$`));
  const seatScreen = screenRegion(page, '좌석 선택');
  await expect(seatScreen.getByRole('heading', { name: performance.title, level: 2 })).toBeVisible();
  await expect(headerUserName(page, account.nickname)).toBeVisible();
  await expect(mainMenu(page).getByRole('button', { name: '로그아웃', exact: true })).toBeVisible();
  await expect(mainMenu(page).getByRole('link', { name: '로그인', exact: true })).toHaveCount(0);

  // 가입한 계정으로 선점 → 결제 → 예매 완료 → 내 예매(시나리오 1과 같은 흐름)
  for (const seat of seats) {
    await seatButton(page, seat, '선택 가능').click();
    await expect(seatButton(page, seat, '선택됨')).toBeVisible();
  }
  await seatScreen.getByRole('button', { name: '좌석 선택 완료' }).click();

  await expect(page).toHaveURL(/\/holds\/\d+$/);
  const paymentScreen = screenRegion(page, '결제');
  await expect(paymentScreen.getByText(seatsText, { exact: true })).toBeVisible();
  await paymentScreen.getByRole('button', { name: '결제하기' }).click();
  await approveFakeCheckout(page);

  const doneScreen = screenRegion(page, '예매 완료');
  await expect(doneScreen.getByRole('status')).toHaveText('예매가 완료되었습니다.');
  await doneScreen.getByRole('link', { name: '내 예매' }).click();

  await expect(page).toHaveURL(/\/reservations$/);
  const reservations = screenRegion(page, '내 예매').getByRole('listitem');
  await expect(reservations).toHaveCount(1);
  await expect(reservations.getByRole('heading', { name: performance.title })).toBeVisible();
  await expect(reservations.getByText(seatsText, { exact: true })).toBeVisible();
});

test('화면으로 가입한 계정으로 로그아웃한 뒤 다시 로그인하면 헤더에 같은 닉네임이 보인다', async ({ page }) => {
  // 영문 대소문자가 섞인 닉네임. 입력한 대소문자 그대로 저장하고 보여 준다(spec 6.11).
  const account: NewAccount = { username: 'return-fan', password: 'return-pass1', nickname: 'Return관객' };

  await page.goto('/signup');
  await signUpOnSignupScreen(page, account);

  // 돌아갈 화면이 없으면 공연 목록으로 간다(spec 7.10).
  await expect(screenRegion(page, '공연 목록')).toBeVisible();
  await expect(page).toHaveURL(/\/$/);
  await expect(headerUserName(page, account.nickname)).toBeVisible();

  // 로그아웃하면 "OO님"이 사라지고 로그인 전 헤더가 된다(spec 7.8).
  await mainMenu(page).getByRole('button', { name: '로그아웃', exact: true }).click();
  await expect(mainMenu(page).getByRole('link', { name: '로그인', exact: true })).toBeVisible();
  await expect(headerUserName(page, account.nickname)).toHaveCount(0);

  // 같은 계정으로 다시 로그인하면 로그인 응답의 닉네임으로 같은 "OO님"이 보인다(spec 6.1, 7.8).
  await logIn(page, account);
  await expect(headerUserName(page, account.nickname)).toBeVisible();
});

test('R8: 이미 있는 아이디로 가입하면 아이디 칸 아래에 문구가 보이고 가입되지 않으며, 아이디를 고쳐 다시 가입하면 가입된다', async ({
  page,
  request,
}) => {
  // 먼저 가입한 다른 사용자. 브라우저를 더 띄우지 않고 API로 만든다(e2e/CLAUDE.md).
  const existing: NewAccount = { username: 'taken-id', password: 'taken-pass1', nickname: '먼저온관객' };
  await signUp(request, existing);
  const attempt: NewAccount = { username: existing.username, password: 'later-pass1', nickname: '나중온관객' };

  await page.goto('/signup');
  await signUpOnSignupScreen(page, attempt);

  // 문구는 아이디 칸 아래에 보이고, 커서도 아이디 칸으로 옮긴다. 닉네임 칸이나 버튼 위 한 곳(alert)에는 없다(spec 7.10).
  const signupScreen = screenRegion(page, '회원가입');
  const usernameField = signupScreen.getByLabel('아이디', { exact: true });
  const nicknameField = signupScreen.getByLabel('닉네임', { exact: true });
  await expectTakenMessage(usernameField, USERNAME_TAKEN);
  await expect(signupScreen.getByText(USERNAME_TAKEN, { exact: true })).toBeVisible();
  await expect(nicknameField).not.toHaveAccessibleDescription(endsWithMessage(USERNAME_TAKEN));
  await expect(signupScreen.getByRole('alert')).toHaveCount(0);

  // 가입되지 않았다: 화면이 그대로이고, 서버에도 그 계정이 없으며(로그인 401), 먼저 있던 계정은 비밀번호·닉네임이 그대로다.
  await expectStillSignedOut(page);
  expect(await tryLogIn(request, attempt), '거절된 가입의 아이디·비밀번호로 로그인').toEqual({ status: 401, nickname: null });
  expect(await tryLogIn(request, existing), '먼저 있던 계정으로 로그인').toEqual({ status: 200, nickname: existing.nickname });

  // 아이디를 고치면 문구가 사라지고, 다시 가입하면 가입된다. 거절된 가입이 닉네임을 차지하지 않았다.
  await usernameField.fill('later-id');
  await expect(signupScreen.getByText(USERNAME_TAKEN, { exact: true })).toHaveCount(0);
  await signupScreen.getByRole('button', { name: '가입하기', exact: true }).click();
  await expect(screenRegion(page, '공연 목록')).toBeVisible();
  await expect(headerUserName(page, attempt.nickname)).toBeVisible();
});

test('R8: 이미 있는 닉네임이나 대소문자만 다른 닉네임으로 가입하면 닉네임 칸 아래에 문구가 보이고 가입되지 않는다', async ({
  page,
  request,
}) => {
  const existing: NewAccount = { username: 'first-kim', password: 'first-pass1', nickname: 'CurtainKim' };
  await signUp(request, existing);
  const attempt: NewAccount = { username: 'second-kim', password: 'second-pass1', nickname: existing.nickname };

  await page.goto('/signup');
  await signUpOnSignupScreen(page, attempt);

  // 같은 닉네임: 문구는 닉네임 칸 아래에 보이고 커서도 닉네임 칸으로 옮긴다. 아이디 칸이나 버튼 위 한 곳(alert)에는 없다(spec 7.10).
  const signupScreen = screenRegion(page, '회원가입');
  const usernameField = signupScreen.getByLabel('아이디', { exact: true });
  const nicknameField = signupScreen.getByLabel('닉네임', { exact: true });
  await expectTakenMessage(nicknameField, NICKNAME_TAKEN);
  await expect(usernameField).not.toHaveAccessibleDescription(endsWithMessage(NICKNAME_TAKEN));
  await expect(signupScreen.getByRole('alert')).toHaveCount(0);

  // 대소문자만 다른 닉네임도 같은 닉네임이다(R8, spec 2.2). 닉네임을 고치면 문구가 사라지고, 다시 가입하면 서버가 다시 거절한다.
  await nicknameField.fill('curtainKIM');
  await expect(signupScreen.getByText(NICKNAME_TAKEN, { exact: true })).toHaveCount(0);
  await signupScreen.getByRole('button', { name: '가입하기', exact: true }).click();
  await expectTakenMessage(nicknameField, NICKNAME_TAKEN);
  await expect(signupScreen.getByRole('alert')).toHaveCount(0);

  // 가입되지 않았다: 화면이 그대로이고, 서버에도 그 계정이 없다(로그인 401).
  await expectStillSignedOut(page);
  expect(await tryLogIn(request, attempt), '거절된 가입의 아이디·비밀번호로 로그인').toEqual({ status: 401, nickname: null });
});

/** 서버의 중복 문구(R8)가 그 칸 아래에 있고(칸의 설명), 칸이 오류 상태이며, 커서가 그 칸에 있다(spec 7.10). */
async function expectTakenMessage(field: Locator, message: string): Promise<void> {
  await expect(field).toHaveAccessibleDescription(endsWithMessage(message));
  await expect(field).toHaveAttribute('aria-invalid', 'true');
  await expect(field).toBeFocused();
}
