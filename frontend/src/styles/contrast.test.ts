import { describe, expect, it } from 'vitest';
import { contrastRatio, relativeLuminance } from './contrast';

describe('contrastRatio(WCAG 2.x 대비율)', () => {
  it('검정과 흰색은 21:1, 같은 색은 1:1이다', () => {
    expect(contrastRatio('#000000', '#ffffff')).toBeCloseTo(21, 5);
    expect(contrastRatio('#8a1c2b', '#8a1c2b')).toBeCloseTo(1, 5);
  });

  it('두 색의 순서와 상관없이 같은 값이다', () => {
    expect(contrastRatio('#ffffff', '#615758')).toBeCloseTo(contrastRatio('#615758', '#ffffff'), 10);
  });

  it('본문 기준(4.5:1)의 경계: #767676은 흰 바탕에서 넘고 #777777은 넘지 못한다', () => {
    expect(contrastRatio('#767676', '#ffffff')).toBeGreaterThanOrEqual(4.5);
    expect(contrastRatio('#777777', '#ffffff')).toBeLessThan(4.5);
  });

  it('세 자리 색(#rgb)과 대문자도 읽는다', () => {
    expect(contrastRatio('#FFF', '#000')).toBeCloseTo(21, 5);
  });

  it('상대 휘도는 sRGB 감마를 풀어 계산한다(어두운 구간은 선형)', () => {
    expect(relativeLuminance('#ffffff')).toBeCloseTo(1, 10);
    expect(relativeLuminance('#000000')).toBe(0);
    // 0x0a(10/255 ≈ 0.0392)는 0.04045 아래라 12.92로 나누는 구간이다.
    expect(relativeLuminance('#0a0a0a')).toBeCloseTo(10 / 255 / 12.92, 10);
    expect(relativeLuminance('#808080')).toBeCloseTo(0.2158605, 6);
  });

  it('#rgb나 #rrggbb가 아니면 오류다(투명도, 이름, var 참조)', () => {
    expect(() => contrastRatio('#ffffff80', '#000000')).toThrow();
    expect(() => contrastRatio('white', '#000000')).toThrow();
    expect(() => contrastRatio('var(--color-bg)', '#000000')).toThrow();
  });
});
