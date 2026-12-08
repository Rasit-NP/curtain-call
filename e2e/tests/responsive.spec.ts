import { expect, test, type Locator, type Page } from '@playwright/test';
import { OTHER_USER, QUEUE_FANS, STAFF, USER, type NewAccount } from './support/accounts';
import {
  findCrowdedPerformance,
  getReservationDetail,
  holdSeats,
  koreaDayKey,
  joinQueue,
  leaveQueue,
  listPerformances,
  listMyReservations,
  listWorks,
  reserveSeats,
  resetData,
  signUp,
  type Seat,
} from './support/api';
import {
  appDialog,
  approveFakeCheckout,
  dateButtons,
  escapeRegExp,
  logIn,
  logOut,
  screenRegion,
  seatButton,
  seatList,
  seatListWithObjectParticle,
  seatName,
  timeLinks,
  workStrip,
} from './support/ui';
import { captureQr, clearCamera, installFakeCamera } from './support/camera';
import { checkInTrialPerformance, koreaTime, readOnCamera, REJECTION } from './support/checkIn';

// 시나리오 5(대응표 'E2E 시나리오 대응'): 휴대폰 폭(360px)의 반응형(Issue #84, 결정 0281·0285)

test.use({ viewport: { width: 360, height: 740 } });

test.beforeEach(async ({ request }) => {
  await resetData(request);
});

/**
 * 가로 스크롤이 생긴 곳. 문서 전체와, 안에서 가로로 스크롤하는 상자(overflow-x가 auto·scroll) 모두 내용 폭이 보이는 폭을 넘지 않아야 한다.
 * 요소를 찾아 조작하는 것이 아니라 화면 전체를 재는 것이라 page.evaluate로 모든 요소를 훑는다.
 * allowed 안의 상자는 옆으로 넘기는 것이 동작인 곳이라 뺀다(작품 화면 위쪽의 포스터 줄, #100). 문서 전체는 늘 잰다.
 */
async function horizontalOverflow(page: Page, allowed?: Locator): Promise<string[]> {
  const allowedElement = allowed === undefined ? null : await allowed.elementHandle();
  return page.evaluate((allowedRoot) => {
    const found: string[] = [];
    const root = document.documentElement;
    if (root.scrollWidth > root.clientWidth) found.push(`문서: 내용 ${root.scrollWidth}px > 화면 ${root.clientWidth}px`);
    for (const element of document.body.querySelectorAll<HTMLElement>('*')) {
      if (allowedRoot?.contains(element)) continue;
      const { overflowX } = getComputedStyle(element);
      if ((overflowX === 'auto' || overflowX === 'scroll') && element.scrollWidth > element.clientWidth) {
        const name = element.getAttribute('aria-label') ?? element.className;
        found.push(`${element.tagName.toLowerCase()}(${name}): 내용 ${element.scrollWidth}px > 상자 ${element.clientWidth}px`);
      }
    }
    return found;
  }, allowedElement);
}

async function expectNoHorizontalScroll(page: Page, screen: string, allowed?: Locator): Promise<void> {
  expect(await horizontalOverflow(page, allowed), `${screen}: 가로 스크롤`).toEqual([]);
}

/** element의 상자가 화면 폭 밖으로 나갔으면(왼쪽·오른쪽 끝) 그 위치. 안에서 옆으로 넘기는 상자(포스터 줄)는 상자 자체만 잰다. */
async function outsideScreen(element: Locator): Promise<string | null> {
  return element.evaluate((found) => {
    const box = found.getBoundingClientRect();
    const width = document.documentElement.clientWidth;
    return box.left < 0 || box.right > width ? `왼쪽 ${box.left}px, 오른쪽 ${box.right}px (화면 ${width}px)` : null;
  });
}

/**
 * elements 중 화면 폭을 넘거나(왼쪽·오른쪽 끝이 화면 밖), 글자가 상자보다 길어 넘친 것의 이름(#97: 작품 카드, 날짜 버튼, 시간 버튼).
 * 상자가 넘친 글자를 잘라 숨기면 문서의 가로 스크롤로는 드러나지 않아, 요소마다 크기·위치를 잰다.
 */
async function overflowing(elements: Locator): Promise<string[]> {
  return elements.evaluateAll((found: HTMLElement[]) =>
    found
      .filter((element) => {
        const box = element.getBoundingClientRect();
        return box.left < 0 || box.right > document.documentElement.clientWidth || element.scrollWidth > element.clientWidth;
      })
      .map((element) => element.getAttribute('aria-label') ?? element.textContent ?? ''),
  );
}

/**
 * 헤더의 항목. '로그아웃'은 버튼, "OO님"은 글자(마우스를 올리면 보이는 전체 닉네임이 title이다, 결정 0291), 나머지는 링크다.
 */
function headerItem(nav: Locator, name: string): Locator {
  if (name === '로그아웃') return nav.getByRole('button', { name, exact: true });
  if (name.endsWith('님')) return nav.getByTitle(name, { exact: true });
  return nav.getByRole('link', { name, exact: true });
}

/** 헤더의 항목(브랜드, 메뉴)이 한 줄에 있다: 세로 가운데가 모두 같다(결정 0281). */
async function expectHeaderInOneRow(page: Page, items: string[]): Promise<void> {
  const nav = page.getByRole('navigation', { name: '주 메뉴' });
  const centers: number[] = [];
  for (const name of items) {
    const box = await headerItem(nav, name).boundingBox();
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

  // 로그인 전: 공연 목록(작품 카드, #97), 작품마다 작품 화면(날짜 띠와 시간 버튼, #97), 로그인
  const works = await listWorks(request);
  await page.goto('/');
  const cards = screenRegion(page, '공연 목록').getByRole('link');
  await expect(cards).toHaveCount(works.length);
  await expectHeaderInOneRow(page, ['커튼콜', '내 예매', '로그인']);
  await expectNoHorizontalScroll(page, '공연 목록');
  expect(await overflowing(cards), '공연 목록: 화면 폭을 넘거나 글자가 넘친 작품 카드').toEqual([]);

  for (const work of works) {
    await page.goto(`/works/${work.id}`);
    await expect(dateButtons(page).first()).toBeVisible();
    // 위쪽 포스터 줄(#100): 줄 안에서만 옆으로 넘기고 화면 전체에는 가로 스크롤이 없다. 줄은 화면 폭 안에 있고, 끝까지 넘기면 마지막 포스터가 다 보인다.
    const strip = workStrip(page);
    await expect(strip.getByRole('link')).toHaveCount(works.length);
    await expectNoHorizontalScroll(page, `회차 선택(${work.title})`, strip);
    expect(await outsideScreen(strip.getByRole('list')), `회차 선택(${work.title}): 포스터 줄이 화면 폭을 넘음`).toBeNull();
    await strip.getByRole('link').last().scrollIntoViewIfNeeded();
    await expect(strip.getByRole('link').last()).toBeInViewport({ ratio: 1 });
    await expectNoHorizontalScroll(page, `회차 선택(${work.title}, 포스터 줄을 끝까지 넘김)`, strip);
    expect(await overflowing(dateButtons(page)), `회차 선택(${work.title}): 넘친 날짜 버튼`).toEqual([]);
    // 시간 버튼에는 남은 좌석 수('76/100석' 또는 '매진', #127)가 붙어 있고, 그 글자까지 버튼 안에 든다.
    await expect(timeLinks(page).first()).toHaveAccessibleName(/ (\d+\/\d+석\(남은 좌석 \d+석, 전체 \d+석\)|매진)( |$)/);
    expect(await overflowing(timeLinks(page)), `회차 선택(${work.title}): 넘친 시간 버튼`).toEqual([]);
  }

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
  // 가짜 결제창(spec 7.3, 결정 0573): 창이 화면 폭 안이고, 창 안에 가로 스크롤이 없으며, 세 버튼이 넘치지 않는다.
  const fakeCheckout = appDialog(page, '가짜 결제창');
  await expect(fakeCheckout.getByRole('button', { name: '결제 취소', exact: true })).toBeFocused();
  await expectNoHorizontalScroll(page, '가짜 결제창');
  expect(await outsideScreen(fakeCheckout), '가짜 결제창: 창이 화면 폭을 넘음').toBeNull();
  expect(await overflowing(fakeCheckout.getByRole('button')), '가짜 결제창: 넘친 버튼').toEqual([]);
  await approveFakeCheckout(page);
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

/**
 * 배치도의 마지막 줄(화면에서 가장 아래 줄) 좌석 중 다른 요소에 가려진 것의 이름. 좌석의 가운데와 아래 끝을 눌렀을 때 그 좌석이 아닌 것이 맞으면 가려진 것이다.
 * 화면 밖에 있어도 가려진 것으로 본다(누를 수 없다). 겹침을 재는 것이라 이 검사만 locator.evaluate로 요소의 위치를 본다.
 */
async function coveredLastRowSeats(seatGroup: Locator): Promise<string[]> {
  return seatGroup.evaluate((group) => {
    const seats = [...group.querySelectorAll<HTMLElement>('button')];
    const lastBottom = Math.max(...seats.map((seat) => seat.getBoundingClientRect().bottom));
    return seats
      .filter((seat) => Math.abs(seat.getBoundingClientRect().bottom - lastBottom) < 1)
      .filter((seat) => {
        const box = seat.getBoundingClientRect();
        const x = box.left + box.width / 2;
        return [box.top + box.height / 2, box.bottom - 1].some((y) => {
          const hit = document.elementFromPoint(x, y);
          return hit === null || !seat.contains(hit);
        });
      })
      .map((seat) => seat.getAttribute('aria-label') ?? seat.textContent ?? '');
  });
}

test('360px 폭: 좌석 선택의 고른 좌석·합계·좌석 선택 완료는 화면 아래 고정 바로 늘 보이고, 끝까지 스크롤하면 마지막 좌석 줄을 가리지 않는다(Issue #89)', async ({
  page,
  request,
}) => {
  // 배치도가 한 화면에 다 들어가지 않는 작은 휴대폰(360×640)에서 본다.
  await page.setViewportSize({ width: 360, height: 640 });
  const performances = await listPerformances(request);
  const perVenue = [...new Map(performances.map((performance) => [performance.venue, performance])).values()];
  expect(perVenue.length, '공연장 수').toBeGreaterThanOrEqual(2);
  await logIn(page, USER);

  for (const performance of perVenue) {
    await page.goto(`/performances/${performance.id}`);
    const seatScreen = screenRegion(page, '좌석 선택');
    const seatGroup = seatScreen.getByRole('group', { name: '좌석' });
    await expect(seatGroup.getByRole('button').first()).toBeVisible();
    const submit = seatScreen.getByRole('button', { name: '좌석 선택 완료' });
    const summary = seatScreen.getByText(/^선택한 좌석 /);
    const total = seatScreen.getByText(/^합계 /);
    const scrollable = await page.evaluate(() => document.documentElement.scrollHeight - window.innerHeight);
    expect(scrollable, `좌석 선택(${performance.venue}): 화면보다 길어 스크롤해야 한다`).toBeGreaterThan(0);

    // 맨 위: 스크롤하지 않아도 바가 화면 안에 다 보인다.
    for (const part of [summary, total, submit]) await expect(part).toBeInViewport({ ratio: 1 });

    // 좌석을 고르면 바의 고른 좌석·합계가 바로 바뀐다(스크롤하지 않고 본다).
    const seats = performance.availableSeats.slice(0, 5);
    expect(seats.length, `좌석 선택(${performance.venue}): 빈 좌석 수`).toBe(5);
    for (const seat of seats.slice(0, 4)) await seatButton(page, seat, '선택 가능').click();
    await expect(summary).toHaveText(`선택한 좌석 ${seatList(seats.slice(0, 4))}`);
    await expect(summary).toBeInViewport({ ratio: 1 });
    // 5번째 좌석의 안내 문구도 바 안(합계와 버튼 사이)에 나타나 바가 커진다(결정 0301). 가장 큰 바로 끝까지 스크롤해 본다.
    await seatButton(page, seats[4], '선택 가능').click();
    const notice = seatScreen.getByRole('alert');
    await expect(notice).toBeInViewport({ ratio: 1 });

    // 끝까지 스크롤: 바는 그대로 보이고, 마지막 좌석 줄을 가리지 않는다.
    await page.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight));
    await expect
      .poll(() => page.evaluate(() => Math.ceil(window.scrollY + window.innerHeight) >= document.documentElement.scrollHeight))
      .toBe(true);
    for (const part of [summary, total, notice, submit]) await expect(part).toBeInViewport({ ratio: 1 });
    expect(await coveredLastRowSeats(seatGroup), `좌석 선택(${performance.venue}): 바에 가려진 마지막 줄 좌석`).toEqual([]);
    await expectNoHorizontalScroll(page, `좌석 선택(${performance.venue}, 끝까지 스크롤)`);
  }
});

/** 글자가 상자보다 길어 잘렸는지('…'으로 줄었는지). 배치를 재는 것이라 page.evaluate처럼 요소의 크기를 직접 본다. */
async function isTruncated(text: Locator): Promise<boolean> {
  return text.evaluate((element) => element.scrollWidth > element.clientWidth);
}

test('360px 폭: 회원가입 화면에 가로 스크롤이 없고, 10자 닉네임으로 로그인한 헤더도 한 줄이며 닉네임만 줄어든다(Issue #87)', async ({
  page,
  request,
}) => {
  // 회원가입 화면: 처음, 그리고 모든 칸에 문구가 뜬 뒤(가장 긴 문구까지)
  await page.goto('/signup');
  const signupScreen = screenRegion(page, '회원가입');
  await expect(signupScreen.getByLabel('아이디', { exact: true })).toBeVisible();
  await expectHeaderInOneRow(page, ['커튼콜', '내 예매', '로그인', '회원가입']);
  await expectNoHorizontalScroll(page, '회원가입');

  await signupScreen.getByLabel('아이디', { exact: true }).fill('Curtain');
  await signupScreen.getByLabel('비밀번호', { exact: true }).fill('ㅔㅁㄴㄴㅈㅐㄱㅇ');
  await signupScreen.getByRole('button', { name: '가입하기', exact: true }).click();
  await expect(signupScreen.getByText('비밀번호에 한글이 들어 있습니다. 한/영 전환을 확인해 주세요.')).toBeVisible();
  await expectNoHorizontalScroll(page, '회원가입(칸 아래 문구)');

  // 닉네임이 가장 긴(10자, 한글) 계정으로 로그인한 헤더
  const nickname = '커튼콜을사랑하는관객';
  const account = { username: 'long-nickname', password: 'long-pass1', nickname };
  await signUp(request, account);
  await logIn(page, account);
  await expectHeaderInOneRow(page, ['커튼콜', '내 예매', `${nickname}님`, '로그아웃']);
  await expectNoHorizontalScroll(page, '10자 닉네임으로 로그인한 공연 목록');
  const nav = page.getByRole('navigation', { name: '주 메뉴' });
  const shownName = nav.getByTitle(`${nickname}님`, { exact: true });
  const visibleNickname = shownName.getByText(nickname, { exact: true });
  expect(await isTruncated(visibleNickname), '360px에서 닉네임이 줄어듦').toBe(true);
  // '님'은 줄이지 않고 남긴다(예: '커튼콜을사랑…님').
  await expect(shownName.getByText('님', { exact: true })).toBeVisible();
  expect(await isTruncated(shownName.getByText('님', { exact: true })), "'님'은 줄지 않음").toBe(false);

  // 넓은 화면에서는 줄이지 않는다.
  await page.setViewportSize({ width: 1280, height: 800 });
  await expectHeaderInOneRow(page, ['커튼콜', '내 예매', `${nickname}님`, '로그아웃']);
  expect(await isTruncated(visibleNickname), '1280px에서 닉네임이 줄지 않음').toBe(false);
});

/**
 * element가 자기를 잘라 내는 조상 상자(overflow-x가 visible이 아닌 것) 밖으로 나갔으면 그 위치. 잘려 숨은 부분은 문서의 가로 스크롤로 드러나지 않는다
 * (예: 예매 상세의 티켓 카드를 올린 무대는 흐린 포스터가 번지지 않게 overflow: hidden이다, 결정 0381).
 */
async function clippedByAncestor(element: Locator): Promise<string | null> {
  return element.evaluate((found) => {
    const box = found.getBoundingClientRect();
    for (let parent = found.parentElement; parent !== null; parent = parent.parentElement) {
      if (getComputedStyle(parent).overflowX === 'visible') continue;
      const area = parent.getBoundingClientRect();
      if (box.left < area.left - 0.5 || box.right > area.right + 0.5) {
        return `${parent.tagName.toLowerCase()}(${parent.className}): 요소 ${box.left}~${box.right}px, 잘라 내는 상자 ${area.left}~${area.right}px`;
      }
    }
    return null;
  });
}

/** elements(같은 줄에 있어야 하는 것들)의 세로 가운데가 모두 같은지. 다르면 그 이름과 가운데 위치. */
async function notInOneRow(elements: Locator): Promise<string[]> {
  return elements.evaluateAll((found: HTMLElement[]) => {
    const centers = found.map((element) => {
      const box = element.getBoundingClientRect();
      return { name: element.textContent ?? '', center: box.top + box.height / 2 };
    });
    return centers.filter(({ center }) => Math.abs(center - centers[0].center) > 2).map(({ name, center }) => `${name}: ${center}px`);
  });
}

test('360px 폭: 예매 상세(티켓 카드, 버튼 세 개가 한 줄)와 확인 창, 공연장마다 좌석 보기 창에 가로 스크롤이 없다(Issue #108)', async ({
  page,
  request,
}) => {
  // 공연장마다 배치도가 다르므로(칸 수, 통로) 공연장마다 첫 공연을 예매해 그 예매 상세를 연다. 예매는 화면이 아니라 API로 만든다(결정 0390).
  const performances = await listPerformances(request);
  const perVenue = [...new Map(performances.map((performance) => [performance.venue, performance])).values()];
  expect(perVenue.length, '공연장 수').toBeGreaterThanOrEqual(2);
  const reservations: { venue: string; id: number }[] = [];
  for (const performance of perVenue) {
    const seatIds = performance.availableSeats.slice(0, 2).map((seat) => seat.id);
    reservations.push({ venue: performance.venue, id: await reserveSeats(request, USER, performance.id, seatIds) });
  }
  await logIn(page, USER);

  for (const { venue, id } of reservations) {
    const detail = await getReservationDetail(request, USER, id);
    await page.goto(`/reservations/${id}`);
    const detailScreen = screenRegion(page, '예매 상세');
    const ticket = detailScreen.getByRole('article', { name: detail.performance.title, exact: true });
    await expect(ticket).toBeVisible();
    await expectNoHorizontalScroll(page, `예매 상세(${venue})`);
    // 티켓 카드는 무대(overflow: hidden) 밖으로 나가면 잘려 숨어 문서의 가로 스크롤로는 드러나지 않는다. 카드 자체를 잰다.
    expect(await overflowing(ticket), `예매 상세(${venue}): 화면 폭을 넘거나 글자가 넘친 티켓 카드`).toEqual([]);
    expect(await clippedByAncestor(ticket), `예매 상세(${venue}): 무대에 잘린 티켓 카드`).toBeNull();
    // 버튼 세 개는 한 줄에 있고, 화면 폭을 넘거나 글자가 넘치지 않는다(spec 7.12).
    const actions = detailScreen.getByRole('button');
    await expect(actions).toHaveText(['예매 취소', '좌석 보기', '선물하기']);
    expect(await notInOneRow(actions), `예매 상세(${venue}): 한 줄이 아닌 버튼`).toEqual([]);
    expect(await overflowing(actions), `예매 상세(${venue}): 화면 폭을 넘거나 글자가 넘친 버튼`).toEqual([]);

    // 확인 창: 창이 화면 폭 안이고, 창 안에 가로 스크롤이 없으며, 두 버튼이 넘치지 않는다. 닫기만 한다.
    await detailScreen.getByRole('button', { name: '예매 취소', exact: true }).click();
    const confirm = appDialog(page, '예매를 취소할까요?');
    await expect(confirm.getByRole('button', { name: '닫기', exact: true })).toBeFocused();
    await expectNoHorizontalScroll(page, `확인 창(${venue})`);
    expect(await outsideScreen(confirm), `확인 창(${venue}): 창이 화면 폭을 넘음`).toBeNull();
    expect(await overflowing(confirm.getByRole('button')), `확인 창(${venue}): 넘친 버튼`).toEqual([]);
    await confirm.getByRole('button', { name: '닫기', exact: true }).click();
    await expect(confirm).toHaveCount(0);

    // 좌석 보기 창: 이 공연장의 배치도 전체가 창 안에 가로 스크롤 없이 들어간다(배치도 안 스크롤도 없음, 결정 0380).
    await detailScreen.getByRole('button', { name: '좌석 보기', exact: true }).click();
    const seatView = appDialog(page, '좌석 보기');
    const seatMap = seatView.getByRole('group', { name: '좌석', exact: true });
    await expect(seatMap.getByRole('img')).toHaveCount(detail.seatMap.length);
    await expect(seatMap.getByRole('img', { name: / 내 좌석$/ })).toHaveCount(detail.seats.length);
    await expectNoHorizontalScroll(page, `좌석 보기(${venue})`);
    expect(await outsideScreen(seatView), `좌석 보기(${venue}): 창이 화면 폭을 넘음`).toBeNull();
    expect(await overflowing(seatMap.getByRole('img')), `좌석 보기(${venue}): 화면 폭을 넘거나 글자가 넘친 좌석`).toEqual([]);
    await seatView.getByRole('button', { name: '닫기', exact: true }).click();
    await expect(seatView).toHaveCount(0);
  }
});

/** 예매 상세 맨 아래에 늘 보이는 안내 네 줄(spec 7.12). 네 번째 줄이 선물 안내다(#113). */
const DETAIL_GUIDE = [
  '공연 시작 20분 전까지 이 화면에서 예매를 취소할 수 있습니다.',
  '공연 시작 20분 전부터 공연 시작 전까지는 현장에서 취소할 수 있습니다.',
  '취소하면 이 예매의 금액이 환불됩니다.',
  '공연 시작 전까지 다른 회원에게 닉네임으로 좌석을 골라 선물할 수 있습니다. 선물받은 예매는 다시 선물할 수 없습니다.',
];

test("360px 폭: 선물 창의 두 단계(좌석 버튼 4개, 내게 남는 좌석 줄), 나눠 선물 뒤 상세의 선물 안내, '…님이 보낸 선물'이 있는 내 예매 카드·티켓 카드, 예매 상세 아래 안내 네 줄에 가로 스크롤이 없다(Issue #116·#170)", async ({
  page,
  request,
}) => {
  // 닉네임이 가장 긴(10자, 한글) 보낸 사람과 받는 사람: 꼬리표, 선물 창 2단계 제목, 선물 안내(나눠 선물 안내 포함), 확인 창의 환불 안내가 가장 길어진다.
  // 배치를 보려는 준비 계정이라 회원가입 API로 만든다(결정 0320).
  const sender: NewAccount = { username: 'long-sender', password: 'long-pass1', nickname: '커튼콜을사랑하는관객' };
  const recipient: NewAccount = { username: 'long-recipient', password: 'long-pass2', nickname: '선물을받는소극장관객' };
  await signUp(request, sender);
  await signUp(request, recipient);
  // 공연장마다 작품(제목)과 장소 이름이 달라 카드·창의 글자 길이가 다르므로, 공연장마다 첫 공연을 API로 예매한다(결정 0390과 같다).
  // 한 사용자가 가질 수 있는 가장 많은 4석으로 예매해 선물 창 1단계의 좌석 버튼이 가장 많아지게 한다(Issue #170, 결정 0691).
  const performances = await listPerformances(request);
  const perVenue = [...new Map(performances.map((performance) => [performance.venue, performance])).values()];
  expect(perVenue.length, '공연장 수').toBeGreaterThanOrEqual(2);
  const reservations: { venue: string; id: number; seats: Seat[] }[] = [];
  for (const performance of perVenue) {
    const seats = performance.availableSeats.slice(0, 4);
    reservations.push({ venue: performance.venue, id: await reserveSeats(request, sender, performance.id, seats.map((seat) => seat.id)), seats });
  }

  // 보낸 사람: 공연장마다 예매 상세(아래 안내 네 줄) → 선물 창 1단계(좌석 버튼 4개, 처음, 빈칸 문구) → 뒤 세 좌석 → 2단계(보내는 좌석·내게 남는 좌석)
  // → '선물하기' → 상세에 머문 나눠 선물 안내 → 남은 1석을 통째로 선물 → 내 예매의 선물 안내
  await logIn(page, sender);
  for (const { venue, id, seats } of reservations) {
    await page.goto(`/reservations/${id}`);
    const detailScreen = screenRegion(page, '예매 상세');
    const guide = detailScreen.getByRole('listitem');
    await expect(guide).toHaveText(DETAIL_GUIDE);
    await expectNoHorizontalScroll(page, `예매 상세(${venue})`);
    expect(await overflowing(guide), `예매 상세(${venue}): 화면 폭을 넘거나 글자가 넘친 안내`).toEqual([]);

    await detailScreen.getByRole('button', { name: '선물하기', exact: true }).click();
    const nicknameStep = appDialog(page, '예매 선물하기');
    const nicknameField = nicknameStep.getByLabel('받는 분 닉네임', { exact: true });
    // 4석 예매라 '선물할 좌석' 버튼이 4개이고 초점은 첫 좌석이다(Issue #167·#170). 좌석 버튼은 아래 '넘친 버튼' 검사에 함께 든다.
    const seatGroup = nicknameStep.getByRole('group', { name: '선물할 좌석', exact: true });
    const giftSeats = seatGroup.getByRole('button');
    await expect(giftSeats).toHaveText(seats.map(seatName));
    await expect(giftSeats.first()).toBeFocused();
    await expectNoHorizontalScroll(page, `선물 창 1단계(${venue})`);
    expect(await outsideScreen(nicknameStep), `선물 창 1단계(${venue}): 창이 화면 폭을 넘음`).toBeNull();
    expect(await overflowing(nicknameStep.getByRole('button')), `선물 창 1단계(${venue}): 넘친 버튼`).toEqual([]);
    // 좌석을 고르지 않고 빈칸으로 '다음': 좌석 묶음 아래와 안내 글자 아래에 문구가 하나씩 더 뜬다(창이 가장 길어지는 1단계, spec 7.12).
    await nicknameStep.getByRole('button', { name: '다음', exact: true }).click();
    await expect(nicknameStep.getByText('선물할 좌석을 골라 주세요.', { exact: true })).toBeVisible();
    await expect(nicknameField).toHaveAccessibleDescription('한글·영문·숫자 2~10자 받는 분 닉네임을 입력해 주세요.');
    await expectNoHorizontalScroll(page, `선물 창 1단계(${venue}, 칸 아래 문구)`);
    expect(await outsideScreen(nicknameStep), `선물 창 1단계(${venue}, 칸 아래 문구): 창이 화면 폭을 넘음`).toBeNull();
    expect(await overflowing(nicknameStep.getByRole('button')), `선물 창 1단계(${venue}, 칸 아래 문구): 넘친 버튼`).toEqual([]);

    // 뒤 세 좌석을 골라 나눠 선물한다: 2단계에 '보내는 좌석'(3석)과 '내게 남는 좌석'(1석) 두 줄이 생기고, 나눠 선물 안내에 좌석 셋이 들어 가장 길어진다.
    const sent = seats.slice(1);
    const kept = seats.slice(0, 1);
    for (const seat of sent) {
      const button = seatGroup.getByRole('button', { name: seatName(seat), exact: true });
      await button.click();
      await expect(button).toHaveAttribute('aria-pressed', 'true');
    }
    await nicknameField.fill(recipient.nickname);
    await nicknameStep.getByRole('button', { name: '다음', exact: true }).click();
    const confirmStep = appDialog(page, `${recipient.nickname}님에게 선물할까요?`);
    await expect(confirmStep.getByRole('button', { name: '이전', exact: true })).toBeFocused();
    const seatLines = confirmStep.getByText(/^(보내는|내게 남는) 좌석 /);
    await expect(seatLines).toHaveText([`보내는 좌석 ${seatList(sent)}`, `내게 남는 좌석 ${seatList(kept)}`]);
    await expectNoHorizontalScroll(page, `선물 창 2단계(${venue}, 나눠 선물)`);
    expect(await outsideScreen(confirmStep), `선물 창 2단계(${venue}, 나눠 선물): 창이 화면 폭을 넘음`).toBeNull();
    expect(await overflowing(confirmStep.getByRole('heading')), `선물 창 2단계(${venue}, 나눠 선물): 넘친 제목`).toEqual([]);
    expect(await overflowing(seatLines), `선물 창 2단계(${venue}, 나눠 선물): 넘친 좌석 줄`).toEqual([]);
    expect(await overflowing(confirmStep.getByRole('button')), `선물 창 2단계(${venue}, 나눠 선물): 넘친 버튼`).toEqual([]);
    await confirmStep.getByRole('button', { name: '선물하기', exact: true }).click();

    // 나눠 선물 뒤 상세에 머물러 남은 1석과 버튼 아래 선물 안내를 보여 준다(spec 7.12). 안내·버튼 세 개·티켓 카드가 넘치지 않는다.
    await expect(confirmStep).toHaveCount(0);
    const splitNotice = detailScreen.getByRole('status').filter({ hasText: '선물했습니다.' });
    await expect(splitNotice).toHaveText(`${recipient.nickname}님에게 ${seatListWithObjectParticle(sent)} 선물했습니다.`);
    const splitTicket = detailScreen.getByRole('article');
    await expect(splitTicket.getByText(`좌석 ${seatList(kept)}`, { exact: true })).toBeVisible();
    await expectNoHorizontalScroll(page, `예매 상세(${venue}, 나눠 선물 안내)`);
    expect(await overflowing(splitNotice), `예매 상세(${venue}): 화면 폭을 넘거나 글자가 넘친 나눠 선물 안내`).toEqual([]);
    expect(await clippedByAncestor(splitNotice), `예매 상세(${venue}): 잘린 나눠 선물 안내`).toBeNull();
    const actions = detailScreen.getByRole('button');
    await expect(actions).toHaveText(['예매 취소', '좌석 보기', '선물하기']);
    expect(await notInOneRow(actions), `예매 상세(${venue}, 나눠 선물 안내): 한 줄이 아닌 버튼`).toEqual([]);
    expect(await overflowing(splitTicket), `예매 상세(${venue}, 나눠 선물 안내): 넘친 티켓 카드`).toEqual([]);

    // 남은 1석은 좌석 자리 없이(spec 7.12) 통째로 선물한다(받는 사람의 내 예매에 공연장마다 카드가 둘).
    await actions.filter({ hasText: '선물하기' }).click();
    // 창이 열려 닉네임 칸에 초점이 온 뒤에 좌석 자리가 없는지 본다(창이 열리기 전이면 '없음'이 저절로 맞는다).
    await expect(nicknameField).toBeFocused();
    await expect(seatGroup).toHaveCount(0);
    await nicknameField.fill(recipient.nickname);
    await nicknameStep.getByRole('button', { name: '다음', exact: true }).click();
    await expect(confirmStep.getByText(`보내는 좌석 ${seatList(kept)}`, { exact: true })).toBeVisible();
    await confirmStep.getByRole('button', { name: '선물하기', exact: true }).click();

    const myScreen = screenRegion(page, '내 예매');
    const notice = myScreen.getByRole('status').filter({ hasText: '선물했습니다.' });
    await expect(notice).toHaveText(`${recipient.nickname}님에게 예매를 선물했습니다.`);
    await expectNoHorizontalScroll(page, `내 예매(${venue}의 선물 안내)`);
    expect(await overflowing(notice), `내 예매(${venue}): 화면 폭을 넘거나 글자가 넘친 선물 안내`).toEqual([]);
  }

  // 받는 사람: 내 예매(꼬리표가 있는 카드가 공연장마다 둘) → 받은 예매마다(공연장마다 나눠 받은 3석과 통째로 받은 1석) 예매 상세(꼬리표가 있는 티켓 카드, 다시 선물 안내, 아래 안내 네 줄)
  // → 확인 창(환불받는 사람). 좌석 줄이 가장 긴 3석 티켓 카드도 재려고 받은 예매를 모두 연다(Issue #170 리뷰).
  await logOut(page);
  await logIn(page, recipient);
  await page.goto('/reservations');
  const myScreen = screenRegion(page, '내 예매');
  // 공연장마다 나눠 받은 예매(3석)와 통째로 받은 원래 예매(1석)로 카드가 둘이다.
  const cards = myScreen.getByRole('listitem').getByRole('link');
  await expect(cards).toHaveCount(reservations.length * 2);
  const cardTags = myScreen.getByText(`${sender.nickname}님이 보낸 선물`, { exact: true });
  await expect(cardTags).toHaveCount(reservations.length * 2);
  await expectNoHorizontalScroll(page, '받는 사람의 내 예매');
  expect(await overflowing(cards), '받는 사람의 내 예매: 화면 폭을 넘거나 글자가 넘친 카드').toEqual([]);
  expect(await overflowing(cardTags), '받는 사람의 내 예매: 화면 폭을 넘거나 글자가 넘친 꼬리표').toEqual([]);
  for (let index = 0; index < reservations.length * 2; index += 1) {
    expect(await clippedByAncestor(cardTags.nth(index)), `받는 사람의 내 예매: 잘린 꼬리표 ${index + 1}`).toBeNull();
  }

  const received = await listMyReservations(request, recipient);
  // 공연장마다 받은 예매는 3석(나눠 선물)과 1석(남은 1석 통째 선물) 둘이다.
  expect(received.map((reservation) => reservation.seats.length).sort(), '받는 사람의 예매별 좌석 수').toEqual(
    reservations.flatMap(() => [1, 3]).sort(),
  );
  for (const { id, seats } of received) {
    const detail = await getReservationDetail(request, recipient, id);
    const venue = `${detail.performance.venue}, ${seats.length}석`;
    await page.goto(`/reservations/${id}`);
    const detailScreen = screenRegion(page, '예매 상세');
    const ticket = detailScreen.getByRole('article', { name: detail.performance.title, exact: true });
    const ticketTag = ticket.getByText(`${sender.nickname}님이 보낸 선물`, { exact: true });
    await expect(ticketTag).toBeVisible();
    await expect(ticket.getByText(`좌석 ${seatList(seats)}`, { exact: true })).toBeVisible();
    await expect(detailScreen.getByRole('alert')).toHaveText('선물받은 예매는 다시 선물할 수 없습니다.');
    await expect(detailScreen.getByRole('listitem')).toHaveText(DETAIL_GUIDE);
    await expectNoHorizontalScroll(page, `받은 예매의 예매 상세(${venue})`);
    expect(await overflowing(ticket), `받은 예매의 예매 상세(${venue}): 화면 폭을 넘거나 글자가 넘친 티켓 카드`).toEqual([]);
    expect(await clippedByAncestor(ticket), `받은 예매의 예매 상세(${venue}): 무대에 잘린 티켓 카드`).toBeNull();
    expect(await overflowing(ticketTag), `받은 예매의 예매 상세(${venue}): 글자가 넘친 꼬리표`).toEqual([]);
    expect(await clippedByAncestor(ticketTag), `받은 예매의 예매 상세(${venue}): 잘린 꼬리표`).toBeNull();
    const actions = detailScreen.getByRole('button');
    await expect(actions).toHaveText(['예매 취소', '좌석 보기', '선물하기']);
    expect(await notInOneRow(actions), `받은 예매의 예매 상세(${venue}): 한 줄이 아닌 버튼`).toEqual([]);
    expect(await overflowing(actions), `받은 예매의 예매 상세(${venue}): 화면 폭을 넘거나 글자가 넘친 버튼`).toEqual([]);
    expect(await overflowing(detailScreen.getByRole('listitem')), `받은 예매의 예매 상세(${venue}): 넘친 안내`).toEqual([]);

    // 받은 예매의 확인 창: 환불 금액 아래에 결제한 사람(10자 닉네임)이 더해진다. 닫기만 한다.
    await detailScreen.getByRole('button', { name: '예매 취소', exact: true }).click();
    const confirm = appDialog(page, '예매를 취소할까요?');
    await expect(confirm.getByText(`환불은 결제한 ${sender.nickname}님에게 됩니다.`, { exact: true })).toBeVisible();
    await expectNoHorizontalScroll(page, `받은 예매의 확인 창(${venue})`);
    expect(await outsideScreen(confirm), `받은 예매의 확인 창(${venue}): 창이 화면 폭을 넘음`).toBeNull();
    expect(await overflowing(confirm.getByRole('button')), `받은 예매의 확인 창(${venue}): 넘친 버튼`).toEqual([]);
    await confirm.getByRole('button', { name: '닫기', exact: true }).click();
    await expect(confirm).toHaveCount(0);
  }
});

/** 좌석 알림 경로(spec 6.16). 끊김 안내를 띄우려고 이 경로만 막는다(시나리오 2와 같은 방법, 결정 0463·0470). */
const SEAT_EVENTS = '**/api/performances/*/seat-events';

const DISCONNECTED = '실시간 좌석 반영이 끊겼습니다. 다시 연결하는 중입니다.';

test('360px 폭: 좌석 선택의 끊김 안내(배치도 위)와 두 줄 안내(다른 안내 + 잡힘 안내, 아래 고정 바 안)가 가로로 넘치거나 잘리지 않는다(Issue #124)', async ({
  page,
  request,
}) => {
  const performances = await listPerformances(request);
  const perVenue = [...new Map(performances.map((performance) => [performance.venue, performance])).values()];
  expect(perVenue.length, '공연장 수').toBeGreaterThanOrEqual(2);
  await logIn(page, USER);

  // 끊김 안내: 이 화면에서만 좌석 알림 경로를 막으면, 화면을 연 지 5초가 넘을 때 배치도 위에 뜬다(spec 7.2 '끊김 안내').
  // 안내는 배치도 위의 화면 폭 한 줄 상자라 공연장마다 같은 글자·폭이므로 첫 공연장에서만 본다(5초를 실제로 기다린다, 결정 0470).
  const seatEventRequests: string[] = [];
  await page.route(SEAT_EVENTS, async (route) => {
    seatEventRequests.push(route.request().url());
    await route.abort();
  });
  await page.goto(`/performances/${perVenue[0].id}`);
  const firstScreen = screenRegion(page, '좌석 선택');
  await expect(firstScreen.getByRole('group', { name: '좌석' }).getByRole('button').first()).toBeVisible();
  await expect.poll(() => seatEventRequests.length).toBeGreaterThan(0);
  const disconnected = firstScreen.getByRole('status').filter({ hasText: DISCONNECTED });
  // 고정 대기가 아니라, 5초 뒤 뜨는 안내를 기본(5초)보다 긴 시간 동안 기다린다.
  await expect(disconnected).toHaveText(DISCONNECTED, { timeout: 15_000 });
  await expect(disconnected).toBeInViewport({ ratio: 1 });
  await expectNoHorizontalScroll(page, `좌석 선택(${perVenue[0].venue}, 끊김 안내)`);
  expect(await overflowing(disconnected), `좌석 선택(${perVenue[0].venue}): 화면 폭을 넘거나 글자가 넘친 끊김 안내`).toEqual([]);
  expect(await clippedByAncestor(disconnected), `좌석 선택(${perVenue[0].venue}): 잘린 끊김 안내`).toBeNull();
  await page.unroute(SEAT_EVENTS);

  // 두 줄 안내: 4석을 고르고 5번째를 눌러 한도 안내를 띄운 뒤, 다른 사용자가 고른 좌석 하나를 선점하면 그 아래 줄에 잡힘 안내가 더해진다(spec 7.2, 결정 0440 11번).
  // 잡힌 좌석의 이름과 바에 남은 좌석 글자가 공연장마다 달라 공연장마다 본다. 좌석 알림은 막지 않는다.
  for (const performance of perVenue) {
    const seats = performance.availableSeats.slice(0, 5);
    expect(seats.length, `좌석 선택(${performance.venue}): 빈 좌석 수`).toBe(5);
    await page.goto(`/performances/${performance.id}`);
    const seatScreen = screenRegion(page, '좌석 선택');
    for (const seat of seats.slice(0, 4)) {
      await seatButton(page, seat, '선택 가능').click();
      await expect(seatButton(page, seat, '선택됨')).toBeVisible();
    }
    await seatButton(page, seats[4], '선택 가능').click();
    const notice = seatScreen.getByRole('alert');
    const limitLine = notice.getByText('한 공연에서 최대 4석까지 예매할 수 있습니다.', { exact: true });
    await expect(limitLine).toBeVisible();

    const taken = seats[1];
    await holdSeats(request, OTHER_USER, performance.id, [taken.id]);
    const takenLine = notice.getByText(`${seatName(taken)} 좌석을 다른 고객이 먼저 선택해 선택에서 뺐습니다.`, { exact: true });
    await expect(takenLine).toBeVisible();
    await expect(seatButton(page, taken, '선택 불가')).toBeDisabled();
    const remaining = seats.slice(0, 4).filter((seat) => seat.id !== taken.id);
    await expect(seatScreen.getByText(`선택한 좌석 ${seatList(remaining)}`, { exact: true })).toBeVisible();

    // 잡힘 안내는 한도 안내를 지우지 않고 그 아래 줄에 더해진다.
    await expect(limitLine, `좌석 선택(${performance.venue}): 잡힘 안내 뒤에도 남은 한도 안내`).toBeVisible();
    const limitBox = await limitLine.boundingBox();
    const takenBox = await takenLine.boundingBox();
    expect(takenBox!.y, `좌석 선택(${performance.venue}): 잡힘 안내가 한도 안내 아래 줄`).toBeGreaterThanOrEqual(limitBox!.y + limitBox!.height);

    // 맨 위와 끝까지 스크롤한 뒤: 두 줄 안내와 바의 버튼이 화면 안에 다 보이고, 넘치거나 잘리지 않는다.
    const submit = seatScreen.getByRole('button', { name: '좌석 선택 완료' });
    for (const where of ['맨 위', '끝까지 스크롤']) {
      if (where === '끝까지 스크롤') {
        await page.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight));
        await expect
          .poll(() => page.evaluate(() => Math.ceil(window.scrollY + window.innerHeight) >= document.documentElement.scrollHeight))
          .toBe(true);
      }
      const label = `좌석 선택(${performance.venue}, 두 줄 안내, ${where})`;
      for (const part of [notice, submit]) await expect(part).toBeInViewport({ ratio: 1 });
      await expectNoHorizontalScroll(page, label);
      expect(await overflowing(notice), `${label}: 화면 폭을 넘거나 글자가 넘친 안내`).toEqual([]);
      for (const line of [limitLine, takenLine]) {
        expect(await overflowing(line), `${label}: 글자가 넘친 줄`).toEqual([]);
        expect(await clippedByAncestor(line), `${label}: 잘린 줄`).toBeNull();
      }
    }
  }
});

test("R12: 360px 폭: 대기 표시('내 앞에 1명'·'다음 차례입니다')와 '대기 취소'가 가로로 넘치거나 잘리지 않는다(Issue #159)", async ({ page, request }) => {
  for (const fan of QUEUE_FANS) await signUp(request, fan);
  // 입장 인원을 채운 회차에서 기다렸던 사람이 다시 줄을 서면 맨 앞에 선다. 그 뒤에 화면으로 들어온 사용자는 '내 앞에 1명'이다(spec 7.13).
  const { performance, waited } = await findCrowdedPerformance(request, [OTHER_USER, ...QUEUE_FANS], 1);
  expect(await joinQueue(request, waited, performance.id), '앞에 다시 줄 선 사람').toEqual({ status: 'WAITING', ahead: 0 });
  await logIn(page, USER);
  await page.goto(`/performances/${performance.id}`);
  const seatScreen = screenRegion(page, '좌석 선택');
  const display = seatScreen.getByRole('status').filter({ hasText: '입장을 기다리고 있습니다' });
  const cancel = seatScreen.getByRole('button', { name: '대기 취소' });

  const views = [
    { position: '내 앞에 1명', hint: '차례가 되면 좌석 선택 화면이 열립니다.' },
    { position: '다음 차례입니다', hint: '앞사람이 좌석 선택을 마치면 바로 입장합니다.' },
  ];
  for (const [index, view] of views.entries()) {
    if (index === 1) await leaveQueue(request, waited, performance.id);
    // 고정 대기가 아니라, 3초 간격의 순서 확인 뒤 바뀌는 표시를 기본(5초)보다 긴 시간 동안 기다린다.
    await expect(display).toContainText(view.position, { timeout: 15_000 });
    const label = `대기 표시(${view.position})`;
    await expectNoHorizontalScroll(page, label);
    for (const part of [display, cancel]) {
      await expect(part).toBeInViewport({ ratio: 1 });
      expect(await overflowing(part), `${label}: 화면 폭을 넘거나 글자가 넘친 상자`).toEqual([]);
    }
    for (const text of ['입장을 기다리고 있습니다', view.position, view.hint]) {
      const line = display.getByText(text, { exact: true });
      expect(await overflowing(line), `${label}: 글자가 넘친 줄 '${text}'`).toEqual([]);
      expect(await clippedByAncestor(line), `${label}: 잘린 줄 '${text}'`).toBeNull();
    }
  }
});

/** 360px 직원 화면에서 회차 고르기의 긴 줄을 재려고 회차 목록 응답에 더하는 회차의 제목·장소(결정 0732). 실제 데이터에는 이만큼 긴 이름이 없다. */
const LONG_TITLE = '아주 긴 제목의 작품이 회차 고르기 화면에서 줄을 바꾸는지 보는 시험 공연';
const LONG_VENUE = '대학로 아주 긴 이름의 소극장 지하 이층 커튼홀';

test("R15: 360px 폭: 예매 상세의 입장 QR 코드 카드, 직원 화면의 회차 고르기(긴 제목·장소, 공연장마다 같은 날 19:30·23:55 두 회차)와 입장 처리(카메라를 켠 상태, 긴 '다른 회차' 거절, 회차 문제 거절의 '회차 바꾸기')에 가로 스크롤이 없다(Issue #179, #186)", async ({
  page,
  request,
}) => {
  // 표는 이름이 가장 긴 공연장의 내일 이후 회차로 만든다('다른 회차의 표입니다 (일시 · 장소)'가 가장 길게). 시험 회차를 만들기 전에 찾는다.
  const performances = await listPerformances(request);
  const ticketPerformance = performances
    .filter((performance) => performance.availableSeats.length >= 2)
    .reduce((longest, performance) => (performance.venue.length > longest.venue.length ? performance : longest));
  const seats = ticketPerformance.availableSeats.slice(0, 2);
  const reservationId = await reserveSeats(request, USER, ticketPerformance.id, seats.map((seat) => seat.id));
  const trial = await checkInTrialPerformance(request);
  expect(ticketPerformance.id, '표의 회차는 시험 회차가 아님').not.toBe(trial.id);
  const detail = await getReservationDetail(request, USER, reservationId);
  await installFakeCamera(page.context());

  // 관객: 예매 상세의 입장 QR 코드 카드(티켓 카드의 절취선 아래, spec 7.12)
  await logIn(page, USER);
  await page.goto(`/reservations/${reservationId}`);
  const ticket = screenRegion(page, '예매 상세').getByRole('article', { name: detail.performance.title, exact: true });
  const qrCode = ticket.getByRole('img', { name: '입장 QR 코드', exact: true });
  const qrGuide = ticket.getByText('입장할 때 직원에게 이 QR 코드를 보여 주세요.', { exact: true });
  await expect(qrCode).toBeVisible();
  await expect(qrGuide).toBeVisible();
  await expectNoHorizontalScroll(page, '예매 상세(입장 QR 코드)');
  expect(await overflowing(ticket), '예매 상세: 화면 폭을 넘거나 글자가 넘친 티켓 카드').toEqual([]);
  for (const [label, part] of [['QR 코드', qrCode], ['QR 코드 안내', qrGuide]] as const) {
    expect(await outsideScreen(part), `예매 상세: 화면 폭을 넘은 ${label}`).toBeNull();
    expect(await clippedByAncestor(part), `예매 상세: 잘린 ${label}`).toBeNull();
  }
  expect(await overflowing(qrGuide), '예매 상세: 글자가 넘친 QR 코드 안내').toEqual([]);
  const qr = await captureQr(qrCode);
  await logOut(page);

  // 직원: 회차 고르기. 실제 회차 목록 응답에 긴 제목·장소의 회차 하나와, 공연장마다 그날 19:30·23:55 두 회차(#186, 운영의 평일 하루)를 더해 긴 줄과 긴 목록을 잰다(누르지 않는다).
  // E2E는 오늘 회차를 시험 회차 하나만 만들므로(공연 주기 생성은 내일부터) 같은 날 여러 회차는 응답에 더해서만 볼 수 있다.
  const trialDay = koreaDayKey(trial.startsAt);
  const venues = [...new Map(performances.map((performance) => [performance.venue, performance.title])).entries()];
  const sameDayShows = venues.flatMap(([venue, title], index) =>
    [`${trialDay}T10:30:00Z`, `${trialDay}T14:55:00Z`].map((startsAt, time) => ({
      ...trial,
      id: trial.id + 2_000_000 + index * 2 + time,
      title,
      venue,
      startsAt,
    })),
  );
  expect(sameDayShows.length, '공연장마다 두 회차').toBeGreaterThanOrEqual(8);
  // 실제 회차 목록의 길이. 시험 회차를 받으려고 자정을 넘겨 기다렸으면(23:49 이후 시작) 그날의 실제 회차(공연장마다 19:30·23:55)도 들어 있어 시험 회차 하나로 가정하지 않는다.
  let listedCount = -1;
  await page.route('**/api/staff/performances', async (route) => {
    const response = await route.fetch();
    const listed = (await response.json()) as { id: number }[];
    listedCount = listed.length;
    await route.fulfill({
      response,
      json: [...listed, { ...trial, id: trial.id + 1_000_000, title: LONG_TITLE, venue: LONG_VENUE }, ...sameDayShows],
    });
  });
  await logIn(page, STAFF);
  await expect(page).toHaveURL(/\/staff$/);
  const staffScreen = screenRegion(page, '입장 처리');
  const choices = staffScreen.getByRole('link');
  await expect(choices.filter({ hasText: LONG_TITLE })).toBeVisible();
  await expect(choices.filter({ hasText: trial.title })).not.toHaveCount(0);
  expect(listedCount, '실제 회차 목록(시험 회차 포함)').toBeGreaterThanOrEqual(1);
  await expect(choices).toHaveCount(listedCount + 1 + sameDayShows.length);
  // 더한 회차마다 '{제목} · {시각} · {장소}' 링크가 그 회차로 간다. 같은 이름의 실제 회차가 있을 수 있어(위) 이름이 같은 링크들의 주소 가운데 더한 회차의 주소를 찾는다.
  for (const show of sameDayShows) {
    const name = `${show.title} · ${koreaTime(show.startsAt)} · ${show.venue}`;
    const sameName = staffScreen.getByRole('link', { name, exact: true });
    const hrefs: (string | null)[] = [];
    for (let index = 0; index < (await sameName.count()); index += 1) hrefs.push(await sameName.nth(index).getAttribute('href'));
    expect(hrefs, `더한 회차 ${name}`).toContain(`/staff/performances/${show.id}`);
  }
  await expectNoHorizontalScroll(page, '회차 고르기');
  expect(await overflowing(choices), '회차 고르기: 화면 폭을 넘거나 글자가 넘친 회차 링크').toEqual([]);
  await page.unroute('**/api/staff/performances');

  // 입장 처리: 카메라를 켠 상태
  await choices.filter({ hasText: `${trial.title} · ${koreaTime(trial.startsAt)} · ${trial.venue}` }).click();
  await expect(page).toHaveURL(new RegExp(`/staff/performances/${trial.id}$`));
  await staffScreen.getByRole('button', { name: '카메라 켜기', exact: true }).click();
  const video = staffScreen.getByLabel('카메라 화면', { exact: true });
  const cameraOff = staffScreen.getByRole('button', { name: '카메라 끄기', exact: true });
  await expect(video).toBeVisible();
  await expect(cameraOff).toBeVisible();
  // 영상이 실제로 흐르는 상태(첫 장면이 그려짐)를 잰다.
  await expect.poll(() => video.evaluate((element) => (element as HTMLVideoElement).videoWidth), { message: '카메라 영상의 폭' }).toBeGreaterThan(0);
  const cameraParts = [video, cameraOff, staffScreen.getByRole('textbox', { name: '예매번호' })];
  const expectCheckInScreen = async (label: string, parts: Locator[]) => {
    await expectNoHorizontalScroll(page, label);
    for (const part of [...cameraParts, ...parts]) {
      expect(await outsideScreen(part), `${label}: 화면 폭을 넘은 요소`).toBeNull();
      expect(await overflowing(part), `${label}: 글자가 넘친 요소`).toEqual([]);
    }
  };
  await expectCheckInScreen('입장 처리(카메라 켬)', []);

  // 긴 '다른 회차' 거절: 카메라로 관객의 QR 코드를 읽는다(표는 다른 회차).
  await readOnCamera(page, qr, detail.entryCode);
  const rejected = staffScreen.getByRole('alert');
  const wrongPerformance = rejected.getByText(new RegExp(`^다른 회차의 표입니다 \\(.+ · ${escapeRegExp(ticketPerformance.venue)}\\)$`));
  await expect(wrongPerformance).toBeVisible();
  const nextButton = staffScreen.getByRole('button', { name: '다음 표 찍기', exact: true });
  await expect(video).toBeVisible();
  await expectCheckInScreen("입장 처리('다른 회차' 거절)", [rejected, nextButton]);
  expect(await clippedByAncestor(wrongPerformance), "입장 처리: 잘린 '다른 회차' 문구").toBeNull();

  // 회차 문제 거절: 실제 데이터로는 화면이 연 오늘 회차가 '입장 시간이 아님'이 될 수 없어, 이 요청만 그 응답(spec 6.18)으로 바꾼다.
  await clearCamera(page);
  await nextButton.click();
  await expect(rejected).toHaveCount(0);
  await page.route('**/api/staff/performances/*/check-ins', (route) =>
    route.fulfill({
      status: 409,
      contentType: 'application/problem+json',
      json: { status: 409, code: 'CHECK_IN_CLOSED', detail: '이 회차는 입장 시간이 아닙니다.' },
    }),
  );
  const numberField = staffScreen.getByRole('textbox', { name: '예매번호' });
  await numberField.fill(detail.reservationNumber.replaceAll('-', ''));
  await expect(numberField).toHaveValue(detail.reservationNumber);
  await staffScreen.getByRole('button', { name: '확인', exact: true }).click();
  await expect(rejected.getByText(REJECTION.checkInClosed, { exact: true })).toBeVisible();
  const changeLinks = staffScreen.getByRole('link', { name: '회차 바꾸기', exact: true });
  await expect(changeLinks).toHaveCount(2);
  await expect(nextButton).toHaveCount(0);
  await expect(video).toBeVisible();
  await expectCheckInScreen("입장 처리(회차 문제 거절의 '회차 바꾸기')", [rejected, changeLinks.last()]);
  await page.unroute('**/api/staff/performances/*/check-ins');
});
