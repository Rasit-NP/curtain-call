import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { loadQrDecoder, QR_READ_INTERVAL_MS, startQrReader } from './qrReader';

// QR 코드 읽기 고리(결정 0721의 1·4번). 장면을 푸는 함수를 주입해 간격, 한 번만 넘기고 멈춤, 멈춘 뒤 넘기지 않음을 본다.
// 실제 @zxing/browser는 vi.mock으로 바꾼다(jsdom에는 캔버스가 없다). 실제 카메라로 읽는 것은 E2E Issue와 사람의 확인이다.

const decodeFromCanvas = vi.fn<(canvas: HTMLCanvasElement) => { getText: () => string }>();
vi.mock('@zxing/browser', () => ({
  BrowserQRCodeReader: class {
    decodeFromCanvas = decodeFromCanvas;
  },
}));

function readyVideo(width = 640, height = 480): HTMLVideoElement {
  const video = document.createElement('video');
  Object.defineProperty(video, 'readyState', { value: HTMLMediaElement.HAVE_CURRENT_DATA });
  Object.defineProperty(video, 'videoWidth', { value: width });
  Object.defineProperty(video, 'videoHeight', { value: height });
  return video;
}

describe('QR 코드 읽기 고리', () => {
  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
  });

  it('간격마다 한 장면을 풀어 보고, 글자를 찾으면 한 번 넘긴 뒤 더 풀지 않는다', async () => {
    const results = [null, null, 'CC1-A', 'CC1-B'];
    const decode = vi.fn(() => results.shift() ?? null);
    const onText = vi.fn();

    startQrReader(readyVideo(), decode, onText);
    await vi.advanceTimersByTimeAsync(0);
    expect(decode).toHaveBeenCalledTimes(1);
    await vi.advanceTimersByTimeAsync(QR_READ_INTERVAL_MS - 1);
    expect(decode).toHaveBeenCalledTimes(1);
    await vi.advanceTimersByTimeAsync(1);
    expect(decode).toHaveBeenCalledTimes(2);
    await vi.advanceTimersByTimeAsync(QR_READ_INTERVAL_MS * 5);

    expect(decode).toHaveBeenCalledTimes(3);
    expect(onText.mock.calls).toEqual([['CC1-A']]);
  });

  it('멈추면 더 풀지 않고 글자를 넘기지 않는다', async () => {
    const decode = vi.fn(() => null);
    const onText = vi.fn();
    const stop = startQrReader(readyVideo(), decode, onText);
    await vi.advanceTimersByTimeAsync(0);

    stop();
    decode.mockReturnValue('CC1-A' as never);
    await vi.advanceTimersByTimeAsync(QR_READ_INTERVAL_MS * 5);

    expect(decode).toHaveBeenCalledTimes(1);
    expect(onText).not.toHaveBeenCalled();
  });

  it('시작하자마자 멈추면 한 번도 풀지 않는다', async () => {
    const decode = vi.fn(() => 'CC1-A');
    const onText = vi.fn();

    startQrReader(readyVideo(), decode, onText)();
    await vi.advanceTimersByTimeAsync(QR_READ_INTERVAL_MS * 3);

    expect(decode).not.toHaveBeenCalled();
    expect(onText).not.toHaveBeenCalled();
  });
});

describe('장면 풀기(@zxing/browser)', () => {
  const drawImage = vi.fn();

  beforeEach(() => {
    decodeFromCanvas.mockReset();
    drawImage.mockReset();
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({ drawImage } as unknown as CanvasRenderingContext2D);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('카메라 장면을 같은 크기의 캔버스에 옮겨 풀고, 찾은 글자를 돌려준다', async () => {
    decodeFromCanvas.mockReturnValue({ getText: () => 'CC1-A' });
    const decode = await loadQrDecoder();
    const video = readyVideo(640, 480);

    expect(decode(video)).toBe('CC1-A');
    expect(drawImage).toHaveBeenCalledWith(video, 0, 0, 640, 480);
    const canvas = decodeFromCanvas.mock.calls[0][0];
    expect([canvas.width, canvas.height]).toEqual([640, 480]);
  });

  it('캔버스 컨텍스트는 자주 읽는 용도(willReadFrequently)로 한 번만 만들고, 캔버스 크기는 카메라 장면 크기가 바뀔 때만 바꾼다', async () => {
    decodeFromCanvas.mockReturnValue({ getText: () => 'CC1-A' });
    const widthSet = vi.fn();
    const decode = await loadQrDecoder();
    const getContext = vi.mocked(HTMLCanvasElement.prototype.getContext);
    const video = readyVideo(640, 480);

    decode(video);
    const canvas = decodeFromCanvas.mock.calls[0][0];
    const realWidth = Object.getOwnPropertyDescriptor(HTMLCanvasElement.prototype, 'width')!;
    Object.defineProperty(canvas, 'width', {
      get: () => realWidth.get!.call(canvas),
      set: (value: number) => {
        widthSet(value);
        realWidth.set!.call(canvas, value);
      },
    });
    decode(video);
    decode(video);
    decode(readyVideo(1280, 720));

    expect(getContext.mock.calls).toEqual([['2d', { willReadFrequently: true }]]);
    expect(widthSet.mock.calls).toEqual([[1280]]);
    expect([canvas.width, canvas.height]).toEqual([1280, 720]);
    expect(drawImage).toHaveBeenLastCalledWith(expect.anything(), 0, 0, 1280, 720);
  });

  it('장면에 QR 코드가 없으면(풀기가 예외를 던짐) null이다', async () => {
    decodeFromCanvas.mockImplementation(() => {
      throw new Error('NotFoundException');
    });
    const decode = await loadQrDecoder();

    expect(decode(readyVideo())).toBeNull();
  });

  it('카메라 장면이 아직 없으면(크기 0, 데이터 없음) 풀지 않고 null이다', async () => {
    const decode = await loadQrDecoder();
    const empty = document.createElement('video');

    expect(decode(empty)).toBeNull();
    expect(decode(readyVideo(0, 0))).toBeNull();
    expect(decodeFromCanvas).not.toHaveBeenCalled();
  });
});
