import { expect, test } from '@playwright/test';
import { OTHER_USER, USER } from './support/accounts';
import { availableSeatsOf, holdSeats, koreaDayKey, listWorks, performanceDays, resetData, type ListedWork } from './support/api';
import { dateButtons, expectSeatCount, logIn, logInOnLoginScreen, screenRegion, timeLinks, workCard, workStrip, workStripLink } from './support/ui';

// 시나리오 8(대응표 'E2E 시나리오 대응'): 작품별 공연 목록과 작품 화면(Issue #97). 실제 백엔드의 작품 목록 API(#96)로
// 공연 목록의 작품 카드 → 작품 화면의 날짜 → 시간을 고르면 그 회차의 좌석 선택 화면이 열린다.
// 시간 버튼마다 그 회차의 남은 좌석 수가 작품 목록 API 값 그대로 보이고, 다른 사용자가 2석을 선점한 뒤 작품 화면을 다시 열면 2 줄어든다(Issue #127).
// 시나리오 9: 작품 화면 위쪽의 포스터 줄에서 다른 작품 고르기(Issue #100). 작품을 바꿔도 같은 날짜가 골라져 있고, 뒤로가기는 이전 작품과 그 날짜로 간다.

test.beforeEach(async ({ request }) => {
  await resetData(request);
});

test('R6: 작품 카드 → 날짜 → 시간을 고르면 로그인 화면을 거쳐 그 회차의 좌석 선택 화면이 열린다', async ({ page, request }) => {
  const works = await listWorks(request);

  // 공연 목록: 작품마다 카드 하나가 API 순서대로 있고, 카드는 그 작품 화면 링크다(spec 7.7).
  await page.goto('/');
  const cards = screenRegion(page, '공연 목록').getByRole('link');
  await expect(cards).toHaveCount(works.length);
  for (const [index, work] of works.entries()) {
    await expect(cards.nth(index)).toHaveAccessibleName(work.title);
    await expect(cards.nth(index)).toHaveAttribute('href', `/works/${work.id}`);
  }

  // 날짜가 둘 이상인 작품의 작품 화면: 날짜 띠는 회차가 있는 날만이고 처음에는 가장 이른 날이 골라져 있다(spec 7.11).
  const work = works.find((candidate) => performanceDays(candidate).length >= 2);
  if (work === undefined) throw new Error(`회차가 이틀 이상인 작품이 없다(작품 ${works.length}개)`);
  const days = performanceDays(work);
  await workCard(page, work.title).click();
  await expect(page).toHaveURL(new RegExp(`/works/${work.id}$`));
  await expect(screenRegion(page, '회차 선택').getByRole('heading', { name: work.title, level: 2 })).toBeVisible();
  const dates = dateButtons(page);
  await expect(dates).toHaveCount(days.length);
  await expect(dates.first()).toHaveAttribute('aria-pressed', 'true');
  await expect(timeLinks(page)).toHaveCount(days[0].length);

  // 마지막 날을 고르면 그날의 시간 버튼이 그날의 회차를 순서대로 가리킨다. 마지막 시간을 누른다(첫 회차가 아니어도 그 회차로 가는지 본다).
  const lastDay = days[days.length - 1];
  await dates.last().click();
  await expect(dates.last()).toHaveAttribute('aria-pressed', 'true');
  await expect(dates.first()).toHaveAttribute('aria-pressed', 'false');
  const times = timeLinks(page);
  await expect(times).toHaveCount(lastDay.length);
  for (const [order, performance] of lastDay.entries()) {
    await expect(times.nth(order)).toHaveAttribute('href', `/performances/${performance.id}`);
    // 남은 좌석 수(#127): 작품 목록 API가 준 값 그대로다('76/100석', 0이면 '매진').
    await expectSeatCount(times.nth(order), performance.remainingSeats, performance.totalSeats);
  }
  const target = lastDay[lastDay.length - 1];

  // 다른 사용자가 마지막 회차의 빈 좌석 2석을 선점한다. 작품 화면의 숫자는 실시간으로 바뀌지 않고, 다시 열면(고른 날짜는 주소에 있다) 2 줄어든다(spec 7.11).
  const before = target.remainingSeats;
  expect(before, '마지막 회차의 남은 좌석').toBeGreaterThanOrEqual(2);
  await holdSeats(request, OTHER_USER, target.id, (await availableSeatsOf(request, target.id)).slice(0, 2).map((seat) => seat.id));
  await page.reload();
  await expect(dateButtons(page).last()).toHaveAttribute('aria-pressed', 'true');
  await expectSeatCount(timeLinks(page).last(), before - 2, target.totalSeats);
  await timeLinks(page).last().click();

  // R6: 로그인하지 않았으면 로그인 화면으로 가고, 로그인하면 그 회차의 좌석 선택 화면으로 돌아온다(spec 7.1).
  await expect(page).toHaveURL(/\/login$/);
  await logInOnLoginScreen(page, USER);
  await expect(page).toHaveURL(new RegExp(`/performances/${target.id}$`));
  const seatScreen = screenRegion(page, '좌석 선택');
  await expect(seatScreen.getByRole('heading', { name: work.title, level: 2 })).toBeVisible();
  await expect(seatScreen.getByRole('group', { name: '좌석' }).getByRole('button').first()).toBeVisible();
});

/**
 * 두 작품이 함께 가진 날 중, 바꿀 작품(to)의 첫 날이 아닌 날. 작품을 바꾼 뒤 그 날짜가 골라져 있으면 '가장 이른 날로 돌아감'과 구별된다.
 * 날짜는 한국 날짜로 묶은 날짜 띠의 위치(fromDateIndex, toDateIndex)와 주소의 날짜(dayKey)로 준다.
 */
function findSharedDay(works: ListedWork[]) {
  for (const from of works) {
    for (const to of works) {
      if (to.id === from.id) continue;
      const toDays = performanceDays(to);
      for (const [fromDateIndex, fromDay] of performanceDays(from).entries()) {
        const dayKey = koreaDayKey(fromDay[0].startsAt);
        const toDateIndex = toDays.findIndex((day) => koreaDayKey(day[0].startsAt) === dayKey);
        if (toDateIndex > 0) return { from, to, dayKey, fromDateIndex, toDateIndex, toDay: toDays[toDateIndex] };
      }
    }
  }
  throw new Error(`첫 날이 아닌 날을 함께 가진 두 작품이 없다(작품 ${works.length}개)`);
}

test('작품 화면의 포스터 줄에서 다른 작품을 누르면 그 작품의 같은 날짜 시간이 보이고, 시간을 누르면 그 회차의 좌석 선택 화면이 열린다(뒤로가기는 이전 작품과 그 날짜로)', async ({
  page,
  request,
}) => {
  const works = await listWorks(request);
  const { from, to, dayKey, fromDateIndex, toDateIndex, toDay } = findSharedDay(works);
  const dateQuery = (workId: number) => new RegExp(`/works/${workId}\\?date=${dayKey}$`);
  // 시간을 누르면 곧바로 좌석 선택 화면이 열리도록 먼저 로그인한다(로그인 화면을 거치는 것은 시나리오 8이 본다).
  await logIn(page, USER);
  await page.goto(`/works/${from.id}`);

  // 포스터 줄: 모든 작품이 작품 목록 API 순서로 있고, 지금 작품만 골라져 있다(spec 7.11).
  const posters = workStrip(page).getByRole('link');
  await expect(posters).toHaveCount(works.length);
  for (const [index, work] of works.entries()) {
    await expect(posters.nth(index)).toHaveAccessibleName(work.title);
    if (work.id === from.id) await expect(posters.nth(index)).toHaveAttribute('aria-current', 'page');
    else await expect(posters.nth(index)).not.toHaveAttribute('aria-current');
  }

  // 날짜를 고르면 주소에 담긴다.
  const fromDate = dateButtons(page).nth(fromDateIndex);
  await fromDate.click();
  await expect(fromDate).toHaveAttribute('aria-pressed', 'true');
  await expect(page).toHaveURL(dateQuery(from.id));
  const chosenDate = await fromDate.getAttribute('aria-label');

  // 다른 작품의 포스터: 주소가 그 작품이 되고, 같은 날짜가 골라져 있으며(그 작품의 첫 날이 아니다), 시간 버튼이 그날 그 작품의 회차다.
  await workStripLink(page, to.title).click();
  await expect(page).toHaveURL(dateQuery(to.id));
  await expect(screenRegion(page, '회차 선택').getByRole('heading', { name: to.title, level: 2 })).toBeVisible();
  await expect(workStripLink(page, to.title)).toHaveAttribute('aria-current', 'page');
  const toDate = dateButtons(page).nth(toDateIndex);
  await expect(toDate).toHaveAttribute('aria-pressed', 'true');
  await expect(toDate).toHaveAccessibleName(chosenDate!);
  await expect(dateButtons(page).first()).toHaveAttribute('aria-pressed', 'false');
  const times = timeLinks(page);
  await expect(times).toHaveCount(toDay.length);
  for (const [order, performance] of toDay.entries()) {
    await expect(times.nth(order)).toHaveAttribute('href', `/performances/${performance.id}`);
  }

  // 뒤로가기는 이전 작품과 그때 고른 날짜로, 앞으로가기는 바꾼 작품과 그 날짜로 간다.
  await page.goBack();
  await expect(page).toHaveURL(dateQuery(from.id));
  await expect(screenRegion(page, '회차 선택').getByRole('heading', { name: from.title, level: 2 })).toBeVisible();
  await expect(dateButtons(page).nth(fromDateIndex)).toHaveAttribute('aria-pressed', 'true');
  await page.goForward();
  await expect(page).toHaveURL(dateQuery(to.id));
  await expect(dateButtons(page).nth(toDateIndex)).toHaveAttribute('aria-pressed', 'true');

  // 마지막 시간을 누르면 그 회차의 좌석 선택 화면이 열린다.
  const target = toDay[toDay.length - 1];
  await timeLinks(page).last().click();
  await expect(page).toHaveURL(new RegExp(`/performances/${target.id}$`));
  const seatScreen = screenRegion(page, '좌석 선택');
  await expect(seatScreen.getByRole('heading', { name: to.title, level: 2 })).toBeVisible();
  await expect(seatScreen.getByRole('group', { name: '좌석' }).getByRole('button').first()).toBeVisible();

  // 좌석 선택에서 뒤로 돌아오면 고른 날짜가 그대로다.
  await page.goBack();
  await expect(page).toHaveURL(dateQuery(to.id));
  await expect(dateButtons(page).nth(toDateIndex)).toHaveAttribute('aria-pressed', 'true');
});
