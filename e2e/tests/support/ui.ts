import { expect, type Locator, type Page, type Request } from '@playwright/test';
import type { Account, NewAccount } from './accounts';
import type { ChosenPerformance, Seat } from './api';

/**
 * 화면 도우미. 요소는 역할과 이름으로 찾는다(e2e/CLAUDE.md). 이름은 명세 7장과 frontend/CLAUDE.md '화면과 접근성'의 것이다.
 */

/** 좌석 버튼의 상태 이름(spec 7.2) */
export type SeatState = '선택 가능' | '선택됨' | '선택 불가';

/** 좌석 표시 이름(spec 2.1): {row}{number}, 예: A3 */
export function seatName(seat: Pick<Seat, 'row' | 'number'>): string {
  return `${seat.row}${seat.number}`;
}

/** 좌석을 표시 이름으로 쉼표로 이은 것(spec 7.3·7.4의 '좌석 A1, A2'). seats는 좌석 순서여야 한다. */
export function seatList(seats: Pick<Seat, 'row' | 'number'>[]): string {
  return seats.map(seatName).join(', ');
}

/**
 * 좌석 목록에 목적격 조사를 붙인 것(spec 7.12 나눠 선물 안내, 결정 0680의 4번): 마지막 좌석 번호를 읽는 소리(한자어 수)로
 * 끝 숫자가 0·1·3·6·7·8이면 '을'(일, 삼, 십…), 2·4·5·9면 '를'(이, 사, 오, 구)이다. 예: `A1, A3을`, `A3, A4를`, `B10을`.
 * 화면의 함수를 가져오지 않고 명세의 규칙으로 따로 만든다(화면이 틀리면 E2E가 잡게).
 */
export function seatListWithObjectParticle(seats: Pick<Seat, 'row' | 'number'>[]): string {
  const lastDigit = seats[seats.length - 1].number % 10;
  return `${seatList(seats)}${[0, 1, 3, 6, 7, 8].includes(lastDigit) ? '을' : '를'}`;
}

/** 좌석 버튼. 접근성 이름은 '{표시 이름} {상태}'다(spec 7.2). */
export function seatButton(page: Page, seat: Seat, state: SeatState): Locator {
  return page.getByRole('button', { name: `${seatName(seat)} ${state}`, exact: true });
}

/** 화면 제목(h1)이 이름인 화면 영역. 헤더의 같은 이름 링크(예: '내 예매')와 구별할 때 쓴다. */
export function screenRegion(page: Page, title: string): Locator {
  return page.getByRole('region', { name: title, exact: true });
}

/** 공연 목록 화면의 작품 카드. 카드 전체가 작품 화면 링크이고 이름은 작품 제목이다(spec 7.7). */
export function workCard(page: Page, title: string): Locator {
  return screenRegion(page, '공연 목록').getByRole('link', { name: title, exact: true });
}

/** 작품 화면(회차 선택)의 날짜 띠 버튼들. 회차가 있는 날만 날짜순이고, 고른 날짜는 aria-pressed="true"다(spec 7.11). */
export function dateButtons(page: Page): Locator {
  return screenRegion(page, '회차 선택').getByRole('group', { name: '날짜', exact: true }).getByRole('button');
}

/** 작품 화면(회차 선택)에서 고른 날의 시간 버튼(좌석 선택 화면 링크)들. 시간순이다(spec 7.11). */
export function timeLinks(page: Page): Locator {
  return screenRegion(page, '회차 선택').getByRole('list', { name: '시간', exact: true }).getByRole('link');
}

/** 작품 화면(회차 선택) 위쪽의 포스터 줄(이름이 '작품'인 navigation, #100). 모든 작품의 포스터가 작품 목록 API 순서로 있다(spec 7.11). */
export function workStrip(page: Page): Locator {
  return screenRegion(page, '회차 선택').getByRole('navigation', { name: '작품', exact: true });
}

/** 포스터 줄의 작품 링크. 이름은 작품 제목이고, 지금 작품은 aria-current="page"다(spec 7.11). */
export function workStripLink(page: Page, title: string): Locator {
  return workStrip(page).getByRole('link', { name: title, exact: true });
}

/**
 * 지금 화면이 공연 목록일 때 performance를 화면으로 고른다: 작품 카드 → 날짜 버튼 → 시간 버튼(spec 7.7, 7.11).
 * 시간 버튼을 누른 뒤의 화면(좌석 선택, 또는 로그인하지 않았으면 로그인)은 부르는 쪽이 본다.
 */
export async function choosePerformance(page: Page, performance: ChosenPerformance): Promise<void> {
  await workCard(page, performance.title).click();
  await expect(screenRegion(page, '회차 선택').getByRole('heading', { name: performance.title, level: 2 })).toBeVisible();
  const date = dateButtons(page).nth(performance.dateIndex);
  await date.click();
  await expect(date).toHaveAttribute('aria-pressed', 'true');
  await timeLinks(page).nth(performance.timeIndex).click();
}

/** 지금 화면이 로그인 화면일 때 account로 로그인한다. 헤더가 '로그아웃'으로 바뀔 때까지 기다린다(spec 7.1, 7.8). */
export async function logInOnLoginScreen(page: Page, account: Account): Promise<void> {
  await page.getByLabel('아이디', { exact: true }).fill(account.username);
  await page.getByLabel('비밀번호', { exact: true }).fill(account.password);
  await page.getByRole('button', { name: '로그인', exact: true }).click();
  await expect(page.getByRole('button', { name: '로그아웃', exact: true })).toBeVisible();
}

/** 로그인 화면(/login)으로 가서 account로 로그인한다. 돌아갈 화면이 없으므로 공연 목록(/)으로 간다. */
export async function logIn(page: Page, account: Account): Promise<void> {
  await page.goto('/login');
  await logInOnLoginScreen(page, account);
}

/**
 * 지금 화면이 회원가입 화면일 때 네 칸을 채우고 '가입하기'를 누른다(spec 7.10). 비밀번호 확인은 비밀번호와 같게 넣는다.
 * 가입이 거절되는 경우(R8)에도 쓰므로 결과를 기다리지 않는다. 결과는 부르는 쪽이 본다.
 */
export async function signUpOnSignupScreen(page: Page, account: NewAccount): Promise<void> {
  const signupScreen = screenRegion(page, '회원가입');
  await signupScreen.getByLabel('아이디', { exact: true }).fill(account.username);
  await signupScreen.getByLabel('비밀번호', { exact: true }).fill(account.password);
  await signupScreen.getByLabel('비밀번호 확인', { exact: true }).fill(account.password);
  await signupScreen.getByLabel('닉네임', { exact: true }).fill(account.nickname);
  await signupScreen.getByRole('button', { name: '가입하기', exact: true }).click();
}

/** 공통 헤더의 메뉴(spec 7.8) */
export function mainMenu(page: Page): Locator {
  return page.getByRole('navigation', { name: '주 메뉴' });
}

/** 헤더의 '로그아웃'을 누른다. 공연 목록으로 가고 헤더가 '로그인'으로 바뀔 때까지 기다린다(spec 7.8). */
export async function logOut(page: Page): Promise<void> {
  await mainMenu(page).getByRole('button', { name: '로그아웃', exact: true }).click();
  await expect(mainMenu(page).getByRole('link', { name: '로그인', exact: true })).toBeVisible();
}

/** 헤더의 "OO님"(spec 7.8). 보이는 닉네임은 좁은 화면에서 '…'으로 줄 수 있어(결정 0291) 전체 "OO님"인 title로 찾는다. */
export function headerUserName(page: Page, nickname: string): Locator {
  return mainMenu(page).getByTitle(`${nickname}님`, { exact: true });
}

/** 금액 표기(spec 7.5): `30,000원`. 세 자리마다 쉼표를 찍고 '원'을 붙인다. */
export function won(amount: number): string {
  return `${amount.toLocaleString('ko-KR')}원`;
}

/**
 * 작품 화면 시간 버튼의 남은 좌석 수 글자(spec 7.11, #127): `76/100석`, 남은 좌석이 0이면 `매진`.
 * 접근성 이름에는 남은 좌석과 전체 좌석을 구별한 `76/100석(남은 좌석 76석, 전체 100석)`이 들어간다(결정 0490).
 */
export function seatCount(remainingSeats: number, totalSeats: number): { text: string; label: string } {
  if (remainingSeats === 0) return { text: '매진', label: '매진' };
  const text = `${remainingSeats}/${totalSeats}석`;
  return { text, label: `${text}(남은 좌석 ${remainingSeats}석, 전체 ${totalSeats}석)` };
}

/**
 * 시간 버튼(time)이 남은 좌석 수를 보여 준다: 그 글자가 버튼 안에 따로 보이고, 접근성 이름에 들어 있다.
 * 이름은 '날짜 시간 좌석 수[ 장소 가격]'이므로 앞뒤의 띄어쓰기로 다른 숫자(예: 74와 4)와 구별한다.
 */
export async function expectSeatCount(time: Locator, remainingSeats: number, totalSeats: number): Promise<void> {
  const { text, label } = seatCount(remainingSeats, totalSeats);
  await expect(time.getByText(text, { exact: true })).toBeVisible();
  await expect(time).toHaveAccessibleName(new RegExp(` ${escapeRegExp(label)}( |$)`));
}

export function escapeRegExp(text: string): string {
  return text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

/** 앱 안의 창(role="dialog", 이름은 창 제목, 결정 0380). 화면 영역 밖(body 끝)에 그려지므로 화면 전체에서 찾는다. */
export function appDialog(page: Page, title: string): Locator {
  return page.getByRole('dialog', { name: title, exact: true });
}

/**
 * 결제 화면의 '결제하기' 뒤에 뜨는 가짜 결제창(spec 7.3, 결정 0573)에서 '승인'을 누른다. E2E의 백엔드(e2e 프로필)는 가짜 토스라
 * 결제 준비가 gateway FAKE를 주고 화면이 토스 결제창 대신 이 창을 띄운다. 승인하면 토스처럼 성공 주소로 돌아와 화면이 결제 승인을 보낸다.
 */
export async function approveFakeCheckout(page: Page): Promise<void> {
  await appDialog(page, '가짜 결제창').getByRole('button', { name: '승인', exact: true }).click();
}

/**
 * 좌석 선택 화면이 좌석 알림에 연결되고(200 text/event-stream) 그 연결로 공연 상세를 다시 불러와 맞출 때(spec 7.2 '맞추기')까지 기다리는 함수를 준다.
 * 화면을 열기 전에 불러 둔다(연결과 맞추기 요청을 놓치지 않게). 맞춘 뒤의 좌석 변화는 좌석 알림으로만 화면에 닿는다(폴링 없음, spec 7.2).
 * 연결보다 먼저 시작한 공연 상세 요청(화면을 열 때의 그리기용)은 맞추기가 아니라 세지 않는다.
 */
export function watchSeatEventsSync(page: Page, performanceId: number): () => Promise<void> {
  const eventsPath = `/api/performances/${performanceId}/seat-events`;
  const detailPath = `/api/performances/${performanceId}`;
  let opened = false;
  const syncRequests: Request[] = [];
  page.on('response', (response) => {
    if (new URL(response.url()).pathname === eventsPath && response.status() === 200) opened = true;
  });
  page.on('request', (request) => {
    if (opened && request.method() === 'GET' && new URL(request.url()).pathname === detailPath) syncRequests.push(request);
  });
  return async () => {
    await expect
      .poll(
        async () => {
          for (const request of syncRequests) {
            if ((await request.response())?.ok()) return true;
          }
          return false;
        },
        { message: `공연 ${performanceId}의 좌석 알림 연결(200)과 그 뒤의 공연 상세(맞추기)` },
      )
      .toBe(true);
  };
}
