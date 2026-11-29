import { expect, test } from '@playwright/test';
import { USER } from './support/accounts';
import { listWorks, performanceDays, resetData } from './support/api';
import { dateButtons, logInOnLoginScreen, screenRegion, timeLinks, workCard } from './support/ui';

// 시나리오 8(대응표 'E2E 시나리오 대응'): 작품별 공연 목록과 작품 화면(Issue #97). 실제 백엔드의 작품 목록 API(#96)로
// 공연 목록의 작품 카드 → 작품 화면의 날짜 → 시간을 고르면 그 회차의 좌석 선택 화면이 열린다.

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
  }
  const target = lastDay[lastDay.length - 1];
  await times.last().click();

  // R6: 로그인하지 않았으면 로그인 화면으로 가고, 로그인하면 그 회차의 좌석 선택 화면으로 돌아온다(spec 7.1).
  await expect(page).toHaveURL(/\/login$/);
  await logInOnLoginScreen(page, USER);
  await expect(page).toHaveURL(new RegExp(`/performances/${target.id}$`));
  const seatScreen = screenRegion(page, '좌석 선택');
  await expect(seatScreen.getByRole('heading', { name: work.title, level: 2 })).toBeVisible();
  await expect(seatScreen.getByRole('group', { name: '좌석' }).getByRole('button').first()).toBeVisible();
});
