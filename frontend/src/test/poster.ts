import { within } from '@testing-library/react';
import { expect } from 'vitest';

/**
 * element 안의 공연 포스터. 네 화면 모두 포스터 옆에 제목이 글자로 있어 대체 글을 비운 꾸밈 그림(alt="")으로 두므로(결정 0300),
 * 역할이 img가 아니라 presentation이다. 화면 읽기 프로그램에는 그림으로 드러나지 않는다.
 */
export function posterIn(element: HTMLElement): HTMLElement {
  return within(element).getByRole('presentation');
}

/**
 * 포스터가 posterUrl(또는 기본 이미지) 주소를 대체 글 없이 보여 주고, 그림(img 역할)으로 드러나지 않는다.
 * img 역할을 가진 <img> 요소가 없어야 한다. 예매 상세의 입장 QR 코드(이름 있는 svg 그림, R14)는 포스터가 아니라 따로 본다(#176).
 */
export function expectDecorativePoster(element: HTMLElement, src: string): void {
  const poster = posterIn(element);
  expect(poster).toHaveAttribute('src', src);
  expect(poster).toHaveAttribute('alt', '');
  expect(within(element).queryAllByRole('img').filter((image) => image.tagName === 'IMG')).toEqual([]);
}
