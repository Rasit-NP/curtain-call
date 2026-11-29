import { expect, test } from '@playwright/test';
import { listWorks, resetData } from './support/api';
import { screenRegion, workCard } from './support/ui';

// 시나리오 6(대응표 'E2E 시나리오 대응'): 공연 포스터(Issue #89). 실제 백엔드가 준 posterUrl(#83)과
// 프론트엔드가 내주는 포스터 파일(#84)의 경로가 맞아, 공연 목록에서 포스터가 실제로 보이는지 본다.
// 공연 목록은 작품마다 카드 하나라(#97) 작품 카드마다 그 작품의 포스터를 본다.

test.beforeEach(async ({ request }) => {
  await resetData(request);
});

test('공연 목록의 포스터는 백엔드가 준 posterUrl의 그림을 실제로 불러온다(그림 크기가 0이 아님)', async ({ page, request }) => {
  const works = await listWorks(request);
  const withPoster = works.filter((work) => work.posterUrl !== null);
  expect(withPoster.length, '포스터가 있는 작품 수').toBeGreaterThanOrEqual(2);

  await page.goto('/');
  await expect(screenRegion(page, '공연 목록').getByRole('article')).toHaveCount(works.length);

  for (const work of withPoster) {
    // 포스터 옆에 제목이 글자로 있어 대체 글을 비운 꾸밈 그림이다(역할 presentation, 결정 0300).
    const poster = workCard(page, work.title).getByRole('presentation');
    await poster.scrollIntoViewIfNeeded();
    // 그림을 다 받았고 크기가 0이 아니다. 받지 못하면 화면이 기본 이미지로 바꾸므로 주소도 그대로인지 본다.
    // 그림의 크기를 재는 것이라 이 검사만 요소를 evaluate로 본다(e2e/CLAUDE.md).
    await expect
      .poll(() => poster.evaluate((image: HTMLImageElement) => image.complete && image.naturalWidth > 0), {
        message: `${work.posterUrl}을 불러옴`,
      })
      .toBe(true);
    await expect(poster).toHaveAttribute('src', work.posterUrl!);
  }
});
