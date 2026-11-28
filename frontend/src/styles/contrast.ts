/**
 * WCAG 2.x 대비율 계산(https://www.w3.org/TR/WCAG22/#dfn-contrast-ratio). 디자인 토큰의 대비 검사(tokens.test.ts)가 쓴다.
 * 색은 불투명한 #rgb 또는 #rrggbb만 받는다. 투명도가 있으면 바탕에 따라 대비가 달라져 값만으로 판단할 수 없다.
 */

function channels(hex: string): [number, number, number] {
  const match = /^#([0-9a-f]{3}|[0-9a-f]{6})$/i.exec(hex);
  if (match === null) throw new Error(`#rgb 또는 #rrggbb 색이 아니다: ${hex}`);
  const digits = match[1].length === 3 ? [...match[1]].map((digit) => digit + digit).join('') : match[1];
  return [0, 2, 4].map((start) => parseInt(digits.slice(start, start + 2), 16) / 255) as [number, number, number];
}

/** 상대 휘도(0~1). sRGB 감마를 풀어 선형 값으로 바꾼 뒤 가중합한다. */
export function relativeLuminance(hex: string): number {
  const [r, g, b] = channels(hex).map((value) =>
    value <= 0.04045 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4,
  );
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

/** 두 색의 대비율(1~21). 순서와 상관없다. */
export function contrastRatio(first: string, second: string): number {
  const [lighter, darker] = [relativeLuminance(first), relativeLuminance(second)].sort((a, b) => b - a);
  return (lighter + 0.05) / (darker + 0.05);
}
