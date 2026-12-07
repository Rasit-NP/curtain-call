/**
 * 카메라 장면에서 QR 코드를 읽는 고리(spec 7.14, 결정 0720·0721).
 * - loadQrDecoder: @zxing/browser를 카메라를 켤 때 동적 import하고, <video>의 지금 장면을 캔버스에 옮겨 푸는 함수를 돌려준다.
 *   @zxing/browser의 decodeFromStream은 멈출 때 스트림까지 끝내므로 쓰지 않고, 카메라를 켜고 끄는 일은 camera.ts가 따로 맡는다.
 * - startQrReader: 곧바로 한 번, 그 뒤 QR_READ_INTERVAL_MS마다 장면을 풀어 보고, 글자를 찾으면 한 번만 넘기고 멈춘다.
 *   돌려준 함수를 부르면 멈추고, 그 뒤에는 풀지도 넘기지도 않는다. 다음 표는 화면이 다시 시작한다.
 */

/** <video>의 지금 장면에서 QR 코드 글자를 찾는다. 없으면 null이다. */
export type FrameDecoder = (video: HTMLVideoElement) => string | null;

export const QR_READ_INTERVAL_MS = 250;

export async function loadQrDecoder(): Promise<FrameDecoder> {
  const { BrowserQRCodeReader } = await import('@zxing/browser');
  const reader = new BrowserQRCodeReader();
  const canvas = document.createElement('canvas');
  return (video) => {
    const width = video.videoWidth;
    const height = video.videoHeight;
    if (video.readyState < HTMLMediaElement.HAVE_CURRENT_DATA || width === 0 || height === 0) return null;
    const context = canvas.getContext('2d');
    if (context === null) return null;
    canvas.width = width;
    canvas.height = height;
    context.drawImage(video, 0, 0, width, height);
    try {
      return reader.decodeFromCanvas(canvas).getText();
    } catch {
      // 장면에 QR 코드가 없거나 읽지 못함(NotFoundException 등). 다음 장면을 본다.
      return null;
    }
  };
}

export function startQrReader(video: HTMLVideoElement, decode: FrameDecoder, onText: (text: string) => void): () => void {
  let timer: ReturnType<typeof setTimeout> | null = null;
  let stopped = false;

  const tick = () => {
    timer = null;
    if (stopped) return;
    const text = decode(video);
    if (text !== null) {
      stopped = true;
      onText(text);
      return;
    }
    timer = setTimeout(tick, QR_READ_INTERVAL_MS);
  };

  timer = setTimeout(tick, 0);
  return () => {
    stopped = true;
    if (timer !== null) clearTimeout(timer);
    timer = null;
  };
}
