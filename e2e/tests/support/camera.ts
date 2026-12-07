import { expect, type BrowserContext, type Locator, type Page } from '@playwright/test';

/**
 * E2E의 가짜 카메라(결정 0731). 직원 화면의 `navigator.mediaDevices.getUserMedia`를 페이지 안 캔버스의 영상(`canvas.captureStream()`)으로 바꿔 끼운다.
 * 캔버스에는 테스트가 '카메라 앞에 보인' QR 코드 그림(관객 화면이 그린 svg 그대로)을 그린다. 처음에는 흰 장면이다.
 * 직원 화면의 장면 옮기기와 QR 코드 읽기(@zxing/browser), 입장 처리 요청은 바꾸지 않는다. 바꾸는 것은 장치와 권한뿐이다.
 */

/** 캡처해 둔 QR 코드 그림. 관객 화면의 '입장 QR 코드' svg를 글자로 옮긴 것이다(관객이 화면을 캡처해 둔 것과 같다). */
export interface CapturedQr {
  svg: string;
}

/** 페이지 안에서 가짜 카메라를 다루는 객체의 이름 */
const HANDLE = '__e2eFakeCamera';

/** context의 모든 페이지에서 카메라를 가짜 카메라로 바꾼다. 페이지를 열기 전에 부른다. */
export async function installFakeCamera(context: BrowserContext): Promise<void> {
  await context.addInitScript((handle: string) => {
    const width = 640;
    const height = 480;
    /** QR 코드를 그릴 가장 큰 크기(화소) */
    const size = 320;
    /** 가장 작게 그릴 때 칸 하나의 화소 수 */
    const smallestModule = 2;
    /** 손에 든 카메라처럼 장면마다 바뀌는 위치(가운데에서 화소). 크기와 주기가 달라 크기·위치의 짝이 장면마다 바뀐다. */
    const offsets = [
      [0, 0],
      [7, -5],
      [-6, 4],
    ];
    const canvas = document.createElement('canvas');
    canvas.width = width;
    canvas.height = height;
    const context2d = canvas.getContext('2d');
    if (context2d === null) throw new Error('가짜 카메라의 캔버스를 만들지 못했다');
    /** 지금 보이는 QR 코드를 크기마다 그린 그림(칸 하나가 정수 화소). 비었으면 흰 장면이다. */
    let images: HTMLImageElement[] = [];
    let frame = 0;
    const draw = () => {
      context2d.fillStyle = '#ffffff';
      context2d.fillRect(0, 0, width, height);
      if (images.length === 0) return;
      frame += 1;
      const image = images[frame % images.length];
      const [dx, dy] = offsets[frame % offsets.length];
      context2d.imageSmoothingEnabled = false;
      const left = Math.floor((width - image.width) / 2) + dx;
      const top = Math.floor((height - image.height) / 2) + dy;
      context2d.drawImage(image, left, top, image.width, image.height);
    };
    draw();
    // captureStream은 캔버스가 바뀔 때 장면을 보낸다. 장면마다 다시 그려 영상이 끊기지 않게 한다.
    setInterval(draw, 100);
    const load = (svg: string) =>
      new Promise<HTMLImageElement>((resolve, reject) => {
        const image = new Image();
        image.onload = () => resolve(image);
        image.onerror = () => reject(new Error('가짜 카메라가 QR 코드 그림을 불러오지 못했다'));
        image.src = `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
      });
    const camera = {
      /**
       * 카메라 앞에 그림을 보인다. 그림을 불러오지 못하면 거절한다(아무것도 읽지 못한 채 통과로 잘못 나오지 않게).
       * 칸 하나가 정수 화소인 여러 크기(칸당 smallestModule화소부터 size 이하에서 가장 큰 것까지)로 그려 두고, 장면마다 크기와 위치를 바꾼다
       * (관객 휴대폰을 앞뒤로 움직이는 것과 같다). 읽기 라이브러리가 크게 잡힌 일부 코드를 풀지 못해서다(결정 0731의 6번). 어느 크기로도 못 읽는 코드면 실패한다.
       */
      async show(svg: string): Promise<void> {
        const parsed = new DOMParser().parseFromString(svg, 'image/svg+xml').documentElement;
        const modules = Number((parsed.getAttribute('viewBox') ?? '').trim().split(/\s+/)[2]);
        const largest = Math.floor(size / modules);
        if (!Number.isInteger(modules) || modules <= 0) {
          throw new Error(`QR 코드 그림의 viewBox를 읽지 못했다: ${parsed.getAttribute('viewBox')}`);
        }
        if (largest < 4) {
          throw new Error(`QR 코드가 ${modules}칸이라 ${size}px 안에 칸당 4화소 이상으로 그릴 수 없다`);
        }
        const perModules = Array.from({ length: largest - smallestModule + 1 }, (_, index) => largest - index);
        const sized = perModules.map((perModule) => {
          parsed.setAttribute('width', String(modules * perModule));
          parsed.setAttribute('height', String(modules * perModule));
          return new XMLSerializer().serializeToString(parsed);
        });
        images = await Promise.all(sized.map(load));
        draw();
      },
      /** 카메라 앞을 비운다(흰 장면). */
      clear(): void {
        images = [];
        draw();
      },
    };
    (window as unknown as Record<string, unknown>)[handle] = camera;
    const devices = navigator.mediaDevices as MediaDevices | undefined;
    if (devices === undefined) return;
    devices.getUserMedia = async () => canvas.captureStream(10);
  }, HANDLE);
}

/** 관객 화면의 '입장 QR 코드'(spec 7.12, role="img"인 svg)를 그림 글자로 옮겨 둔다. */
export async function captureQr(qrCode: Locator): Promise<CapturedQr> {
  await expect(qrCode).toBeVisible();
  const svg = await qrCode.evaluate((element) => {
    if (!(element instanceof SVGSVGElement)) throw new Error(`입장 QR 코드가 svg가 아니다: ${element.tagName}`);
    return new XMLSerializer().serializeToString(element);
  });
  return { svg };
}

/**
 * 직원 페이지의 가짜 카메라 앞을 비운다. 다음 관객에게 카메라를 돌리기 전처럼, 앞 표의 QR 코드를 다시 읽지 않게 한다.
 * 영상은 캔버스보다 몇 장면 늦으므로, 비운 뒤 카메라 화면(video)에 새 장면이 세 번 나타날 때까지 기다린다. 그 전에 읽기를 다시 시작하면 앞 표를 또 읽는다.
 */
export async function clearCamera(page: Page): Promise<void> {
  await page.evaluate((handle) => (window as unknown as Record<string, { clear(): void }>)[handle].clear(), HANDLE);
  await page.getByLabel('카메라 화면', { exact: true }).evaluate(async (video) => {
    if (!(video instanceof HTMLVideoElement)) throw new Error(`카메라 화면이 video가 아니다: ${video.tagName}`);
    for (let frame = 0; frame < 3; frame += 1) {
      await new Promise<void>((resolve) => video.requestVideoFrameCallback(() => resolve()));
    }
  });
}

/** 직원 페이지의 가짜 카메라 앞에 qr을 보인다. 카메라가 켜져 있으면 직원 화면의 읽기가 이 그림을 읽는다. */
export async function showOnCamera(page: Page, qr: CapturedQr): Promise<void> {
  await page.evaluate(
    ([handle, svg]) => (window as unknown as Record<string, { show(svg: string): Promise<void> }>)[handle].show(svg),
    [HANDLE, qr.svg] as const,
  );
}
