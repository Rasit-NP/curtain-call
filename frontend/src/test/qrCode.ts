import { BinaryBitmap, HybridBinarizer, QRCodeReader, RGBLuminanceSource } from '@zxing/library';

// 티켓의 QR 코드가 담은 글자를 푸는 테스트 도우미(결정 0721의 2번).
// 화면이 그린 SVG(그리기 라이브러리 qrcode.react)의 칸을 읽어, 그리기와 다른 라이브러리(@zxing/library)로 푼다.
// 같은 라이브러리로 기대값을 다시 그려 비교하지 않는다(검사 대상이 기준값이 된다).
// SVG를 읽지 못하거나 풀지 못하면 예외를 던진다(통과로 잘못 나오지 않게).

/** 칸 하나를 몇 화소로 키울지와, 둘레에 더할 빈칸(QR 코드 규격의 여백 4칸) */
const SCALE = 4;
const QUIET_ZONE = 4;

/** QR 코드 그림(svg, 또는 svg를 감싼 요소)이 담은 글자 */
export function decodeQrSvg(element: Element): string {
  const svg = element instanceof SVGSVGElement ? element : element.querySelector('svg');
  if (svg === null) throw new Error('QR 코드 그림(svg)을 찾지 못했습니다.');
  const modules = readModules(svg);
  const size = modules.length + QUIET_ZONE * 2;
  const pixels = new Uint8ClampedArray(size * SCALE * size * SCALE).fill(255);
  modules.forEach((row, y) =>
    row.forEach((dark, x) => {
      if (!dark) return;
      for (let dy = 0; dy < SCALE; dy += 1) {
        for (let dx = 0; dx < SCALE; dx += 1) {
          pixels[((y + QUIET_ZONE) * SCALE + dy) * size * SCALE + (x + QUIET_ZONE) * SCALE + dx] = 0;
        }
      }
    }),
  );
  const bitmap = new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(pixels, size * SCALE, size * SCALE)));
  return new QRCodeReader().decode(bitmap).getText();
}

/**
 * svg의 칸(true = 검은 칸). 크기는 viewBox('0 0 N N')에서 읽고, 검은 칸은 마지막 path의 가로 줄 조각
 * ('M{x} {y}h{n}v1H{x}z' 또는 'M{x},{y} h{n}v1H{x}z')에서 읽는다. 여백(marginSize)도 viewBox에 들어 있어 칸으로 읽힌다.
 */
function readModules(svg: SVGSVGElement): boolean[][] {
  const viewBox = (svg.getAttribute('viewBox') ?? '').trim().split(/\s+/).map(Number);
  if (viewBox.length !== 4 || viewBox[2] !== viewBox[3] || !Number.isInteger(viewBox[2]) || viewBox[2] <= 0) {
    throw new Error(`QR 코드 그림의 viewBox를 읽지 못했습니다: ${svg.getAttribute('viewBox')}`);
  }
  const size = viewBox[2];
  const paths = svg.querySelectorAll('path');
  const d = paths[paths.length - 1]?.getAttribute('d') ?? '';
  const modules = Array.from({ length: size }, () => Array.from({ length: size }, () => false));
  const pattern = /M(\d+)[ ,](\d+)\s*h(\d+)v1H\d+z/g;
  let count = 0;
  for (const match of d.matchAll(pattern)) {
    const [x, y, width] = [Number(match[1]), Number(match[2]), Number(match[3])];
    if (y >= size || x + width > size) throw new Error(`QR 코드 그림의 칸이 viewBox 밖에 있습니다: ${match[0]}`);
    for (let i = 0; i < width; i += 1) modules[y][x + i] = true;
    count += 1;
  }
  if (count === 0) throw new Error('QR 코드 그림에서 검은 칸을 읽지 못했습니다.');
  return modules;
}
