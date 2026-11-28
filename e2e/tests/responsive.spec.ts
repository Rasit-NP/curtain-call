import { expect, test, type Page } from '@playwright/test';
import { USER } from './support/accounts';
import { listPerformances, resetData, type Seat } from './support/api';
import { logIn, screenRegion, seatButton } from './support/ui';

// 시나리오 5(대응표 'E2E 시나리오 대응'): 휴대폰 폭(360px)의 반응형(Issue #84, 결정 0281·0285)

test.use({ viewport: { width: 360, height: 740 } });

test.beforeEach(async ({ request }) => {
  await resetData(request);
});

/**
 * 가로 스크롤이 생긴 곳. 문서 전체와, 안에서 가로로 스크롤하는 상자(overflow-x가 auto·scroll) 모두 내용 폭이 보이는 폭을 넘지 않아야 한다.
 * 요소를 찾아 조작하는 것이 아니라 화면 전체를 재는 것이라 page.evaluate로 모든 요소를 훑는다.
 */
async function horizontalOverflow(page: Page): Promise<string[]> {
  return page.evaluate(() => {
    const found: string[] = [];
    const root = document.documentElement;
    if (root.scrollWidth > root.clientWidth) found.push(`문서: 내용 ${root.scrollWidth}px > 화면 ${root.clientWidth}px`);
    for (const element of document.body.querySelectorAll<HTMLElement>('*')) {
      const { overflowX } = getComputedStyle(element);
      if ((overflowX === 'auto' || overflowX === 'scroll') && element.scrollWidth > element.clientWidth) {
        const name = element.getAttribute('aria-label') ?? element.className;
        found.push(`${element.tagName.toLowerCase()}(${name}): 내용 ${element.scrollWidth}px > 상자 ${element.clientWidth}px`);
      }
    }
    return found;
  });
}

async function expectNoHorizontalScroll(page: Page, screen: string): Promise<void> {
  expect(await horizontalOverflow(page), `${screen}: 가로 스크롤`).toEqual([]);
}

/** 헤더의 항목(브랜드, 메뉴)이 한 줄에 있다: 세로 가운데가 모두 같다(결정 0281). */
async function expectHeaderInOneRow(page: Page, items: string[]): Promise<void> {
  const nav = page.getByRole('navigation', { name: '주 메뉴' });
  const centers: number[] = [];
  for (const name of items) {
    const box = await nav.getByRole(name === '로그아웃' ? 'button' : 'link', { name, exact: true }).boundingBox();
    expect(box, `헤더의 '${name}'`).not.toBeNull();
    centers.push(box!.y + box!.height / 2);
  }
  for (const [index, center] of centers.entries()) {
    expect(Math.abs(center - centers[0]), `'${items[index]}'가 '${items[0]}'와 같은 줄`).toBeLessThanOrEqual(2);
  }
}

test('360px 폭: 모든 화면(공연장마다의 좌석 배치도 포함)에 가로 스크롤이 없고, 헤더는 한 줄이다', async ({ page, request }) => {
  // 공연장마다 좌석 배치가 다르므로(칸 수, 통로) 공연장마다 첫 공연의 좌석 선택 화면을 본다.
  const performances = await listPerformances(request);
  const perVenue = [...new Map(performances.map((performance) => [performance.venue, performance])).values()];
  expect(perVenue.length, '공연장 수').toBeGreaterThanOrEqual(2);

  // 로그인 전: 공연 목록, 로그인
  await page.goto('/');
  await expect(screenRegion(page, '공연 목록').getByRole('link').first()).toBeVisible();
  await expectHeaderInOneRow(page, ['커튼콜', '내 예매', '로그인']);
  await expectNoHorizontalScroll(page, '공연 목록');

  await logIn(page, USER);
  await expectHeaderInOneRow(page, ['커튼콜', '내 예매', '로그아웃']);
  await expectNoHorizontalScroll(page, '로그인 뒤 공연 목록');

  await page.goto('/login');
  await expect(page.getByLabel('아이디', { exact: true })).toBeVisible();
  await expectNoHorizontalScroll(page, '로그인');

  // 좌석 선택(공연장마다)
  let firstSeats: { performanceId: number; seats: Seat[] } | null = null;
  for (const performance of perVenue) {
    await page.goto(`/performances/${performance.id}`);
    const seatScreen = screenRegion(page, '좌석 선택');
    await expect(seatScreen.getByRole('heading', { name: performance.title, level: 2 })).toBeVisible();
    await expect(seatScreen.getByRole('group', { name: '좌석' }).getByRole('button').first()).toBeVisible();
    await expectNoHorizontalScroll(page, `좌석 선택(${performance.venue})`);
    firstSeats ??= { performanceId: performance.id, seats: performance.availableSeats.slice(0, 2) };
  }

  // 결제, 예매 완료
  const { performanceId, seats } = firstSeats!;
  await page.goto(`/performances/${performanceId}`);
  for (const seat of seats) {
    await seatButton(page, seat, '선택 가능').click();
    await expect(seatButton(page, seat, '선택됨')).toBeVisible();
  }
  await screenRegion(page, '좌석 선택').getByRole('button', { name: '좌석 선택 완료' }).click();
  await expect(screenRegion(page, '결제').getByRole('button', { name: '결제하기' })).toBeVisible();
  await expectNoHorizontalScroll(page, '결제');

  await screenRegion(page, '결제').getByRole('button', { name: '결제하기' }).click();
  await expect(screenRegion(page, '예매 완료').getByRole('status')).toHaveText('예매가 완료되었습니다.');
  await expectNoHorizontalScroll(page, '예매 완료');

  // 내 예매, 없는 경로(라우터 오류 화면)
  await page.goto('/reservations');
  await expect(screenRegion(page, '내 예매').getByRole('listitem')).toHaveCount(1);
  await expectNoHorizontalScroll(page, '내 예매');

  await page.goto('/no-such-page');
  await expect(page.getByRole('region', { name: '시연 안내' })).toBeVisible();
  await expectNoHorizontalScroll(page, '없는 경로');
});
