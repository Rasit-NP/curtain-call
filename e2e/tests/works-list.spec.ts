import { expect, test } from '@playwright/test';
import { USER } from './support/accounts';
import { listWorks, resetData } from './support/api';
import { logInOnLoginScreen, screenRegion, sessionLinks, workCard } from './support/ui';

// 시나리오 8(대응표 'E2E 시나리오 대응'): 작품별 공연 목록(Issue #97). 실제 백엔드의 작품 목록 API(#96)로 그린 공연 목록에서
// 작품 카드의 회차 버튼을 누르면 그 회차의 좌석 선택 화면이 열린다.

test.beforeEach(async ({ request }) => {
  await resetData(request);
});

test('R6: 작품 카드의 회차 버튼을 누르면 로그인 화면을 거쳐 그 회차의 좌석 선택 화면이 열린다', async ({ page, request }) => {
  const works = await listWorks(request);

  // 작품마다 카드 하나가 API 순서대로 있고, 카드 안의 회차 버튼은 그 작품의 회차를 API 순서대로 가리킨다(spec 7.7).
  await page.goto('/');
  const cards = screenRegion(page, '공연 목록').getByRole('article');
  await expect(cards).toHaveCount(works.length);
  for (const [index, work] of works.entries()) {
    await expect(cards.nth(index).getByRole('heading', { level: 2 })).toHaveText(work.title);
    const links = sessionLinks(cards.nth(index));
    await expect(links).toHaveCount(work.performances.length);
    for (const [order, performance] of work.performances.entries()) {
      await expect(links.nth(order)).toHaveAttribute('href', `/performances/${performance.id}`);
    }
  }

  // 회차가 둘 이상인 작품의 마지막 회차를 누른다(첫 회차가 아니어도 그 회차로 가는지 본다).
  const work = works.find((candidate) => candidate.performances.length >= 2);
  if (work === undefined) throw new Error(`회차가 둘 이상인 작품이 없다(작품 ${works.length}개)`);
  const last = work.performances.length - 1;
  await sessionLinks(workCard(page, work.title)).nth(last).click();

  // R6: 로그인하지 않았으면 로그인 화면으로 가고, 로그인하면 그 회차의 좌석 선택 화면으로 돌아온다(spec 7.1).
  await expect(page).toHaveURL(/\/login$/);
  await logInOnLoginScreen(page, USER);
  await expect(page).toHaveURL(new RegExp(`/performances/${work.performances[last].id}$`));
  const seatScreen = screenRegion(page, '좌석 선택');
  await expect(seatScreen.getByRole('heading', { name: work.title, level: 2 })).toBeVisible();
  await expect(seatScreen.getByRole('group', { name: '좌석' }).getByRole('button').first()).toBeVisible();
});
