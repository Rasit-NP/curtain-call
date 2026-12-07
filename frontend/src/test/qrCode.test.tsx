import { render } from '@testing-library/react';
import { QRCodeSVG } from 'qrcode.react';
import { describe, expect, it } from 'vitest';
import { decodeQrSvg } from './qrCode';

// 테스트 도우미 decodeQrSvg 자체의 시험(결정 0721). 기대값은 테스트가 적은 글자다.

describe('QR 코드 그림 풀기(테스트 도우미)', () => {
  it.each([['CC1-3F2A9C0E5B7D41E8A0C6D2B4F1E9A7C3'], ['https://example.com/other'], ['A']])('그린 글자 %s를 그대로 풀어 낸다', (text) => {
    const { container } = render(<QRCodeSVG value={text} marginSize={4} />);

    expect(decodeQrSvg(container)).toBe(text);
  });

  it('svg가 없으면 예외를 던진다', () => {
    const { container } = render(<p>QR 없음</p>);

    expect(() => decodeQrSvg(container)).toThrow('svg');
  });

  it('검은 칸이 없으면 예외를 던진다(통과로 잘못 나오지 않는다)', () => {
    const { container } = render(
      <svg viewBox="0 0 25 25">
        <path d="M0,0 h25v25H0z" />
        <path d="" />
      </svg>,
    );

    expect(() => decodeQrSvg(container)).toThrow();
  });

  it('칸 일부가 지워진 그림은 다른 글자로 풀지 않고 예외를 던진다', () => {
    const { container } = render(<QRCodeSVG value="CC1-3F2A9C0E5B7D41E8A0C6D2B4F1E9A7C3" marginSize={4} />);
    const paths = container.querySelectorAll('path');
    const last = paths[paths.length - 1];
    // 왼쪽 위 찾기 무늬(finder pattern)가 있는 줄들을 지운다.
    last.setAttribute('d', (last.getAttribute('d') ?? '').replace(/M\d+[ ,](4|5|6|7|8|9|10)\s*h\d+v1H\d+z/g, ''));

    expect(() => decodeQrSvg(container)).toThrow();
  });
});
