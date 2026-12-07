import { vi } from 'vitest';
import type { FrameDecoder } from '../pages/staff/qrReader';

// 흉내 카메라와 흉내 QR 코드 읽기(결정 0721의 3번). jsdom에는 카메라(getUserMedia)와 캔버스가 없다.
// - 흉내 카메라: navigator.mediaDevices.getUserMedia를 바꿔 끼운다. 테스트가 허용·거절·카메라 없음·지원 안 함을 고르고, 허용을 붙잡아 둘 수 있다.
// - 흉내 읽기: 직원 화면 테스트가 vi.mock('./qrReader')로 fakeQrReaderModule을 쓴다. show(text)는 읽는 중인 읽기에만 글자를 넘긴다.
// - 테스트가 끝날 때(lifecycle.ts) 켜진 채 남은 트랙이나 멈추지 않은 읽기가 있으면 그 테스트를 실패로 만든다.

/**
 * 흉내 카메라 트랙. stop()을 부르면 끝난다(ended). 브라우저처럼 stop()으로 끝낼 때는 'ended' 이벤트를 보내지 않고,
 * 브라우저가 끊을 때(다른 앱이 카메라를 가져감, 권한 회수, camera.disconnect())만 보낸다.
 */
class FakeTrack extends EventTarget {
  readonly kind = 'video';
  readyState: 'live' | 'ended' = 'live';
  stop(): void {
    this.readyState = 'ended';
  }
  /** 브라우저가 트랙을 끊는다. */
  end(): void {
    if (this.readyState === 'ended') return;
    this.readyState = 'ended';
    this.dispatchEvent(new Event('ended'));
  }
}

/** 흉내 카메라 스트림. 화면이 <video>의 srcObject로 넣고, 끌 때 트랙을 모두 멈춘다. */
export class FakeMediaStream {
  readonly tracks = [new FakeTrack()];
  getTracks(): FakeTrack[] {
    return [...this.tracks];
  }
  getVideoTracks(): FakeTrack[] {
    return [...this.tracks];
  }
}

/** getUserMedia의 결과. allow: 허용, deny: 거절(NotAllowedError), none: 카메라 없음(NotFoundError), unsupported: mediaDevices 없음(보안 출처가 아님) */
export type CameraMode = 'allow' | 'deny' | 'none' | 'unsupported';

interface Reader {
  onText: (text: string) => void;
  active: boolean;
}

const state = {
  mode: 'allow' as CameraMode,
  /** getUserMedia에 넘긴 제약 */
  requests: [] as MediaStreamConstraints[],
  streams: [] as FakeMediaStream[],
  readers: [] as Reader[],
  /** 허용을 붙잡아 둘 때 풀 함수들 */
  held: null as Promise<void> | null,
  /** 읽기 라이브러리를 불러오지 못한 것처럼 할지 */
  decoderFails: false,
};

/** 테스트가 쓰는 흉내 카메라 조작 */
export const camera = {
  /** 다음 getUserMedia의 결과를 정한다(기본 allow). */
  setMode(mode: CameraMode): void {
    state.mode = mode;
    installMediaDevices();
  },
  /** 읽기 라이브러리 불러오기가 실패하게 한다(네트워크로 조각을 받지 못함). */
  failDecoderLoad(): void {
    state.decoderFails = true;
  },
  /** 허용 응답을 돌려준 함수를 부를 때까지 붙잡는다(카메라를 켜는 중에 화면을 떠나는 경우). */
  hold(): () => void {
    let release!: () => void;
    state.held = new Promise<void>((resolve) => (release = resolve));
    return release;
  },
  /** getUserMedia에 넘긴 제약들 */
  get requests(): readonly MediaStreamConstraints[] {
    return state.requests;
  },
  /** 브라우저가 켜진 카메라를 저절로 끊는다(앱 바꿈, 권한 회수, 다른 앱이 카메라를 가져감). 끊은 트랙 수를 돌려준다. */
  disconnect(): number {
    const live = state.streams.flatMap((stream) => stream.tracks).filter((track) => track.readyState === 'live');
    for (const track of live) track.end();
    return live.length;
  },
  /** 켜진(끝나지 않은) 트랙 수 */
  liveTracks(): number {
    return state.streams.flatMap((stream) => stream.tracks).filter((track) => track.readyState === 'live').length;
  },
  /** 지금 읽는 중인 읽기 수 */
  activeReaders(): number {
    return state.readers.filter((reader) => reader.active).length;
  },
  /**
   * 카메라 앞에 QR 코드를 보인다. 읽는 중인 읽기에만 글자를 넘기고, 넘긴 수를 돌려준다(멈춘 읽기는 받지 못한다).
   * 진짜 읽기처럼 한 번 넘긴 읽기는 멈춘 것으로 본다.
   */
  show(text: string): number {
    const active = state.readers.filter((reader) => reader.active);
    for (const reader of active) {
      reader.active = false;
      reader.onText(text);
    }
    return active.length;
  },
};

function installMediaDevices(): void {
  if (state.mode === 'unsupported') {
    Object.defineProperty(navigator, 'mediaDevices', { value: undefined, configurable: true });
    return;
  }
  const getUserMedia = vi.fn(async (constraints: MediaStreamConstraints) => {
    state.requests.push(constraints);
    if (state.held !== null) await state.held;
    if (state.mode === 'deny') throw new DOMException('Permission denied', 'NotAllowedError');
    if (state.mode === 'none') throw new DOMException('Requested device not found', 'NotFoundError');
    const stream = new FakeMediaStream();
    state.streams.push(stream);
    return stream as unknown as MediaStream;
  });
  Object.defineProperty(navigator, 'mediaDevices', { value: { getUserMedia }, configurable: true });
}

/** 테스트마다 처음에 둔다(setup.ts의 beforeEach). 기본은 허용이다. */
export function resetCamera(): void {
  state.mode = 'allow';
  state.requests = [];
  state.streams = [];
  state.readers = [];
  state.held = null;
  state.decoderFails = false;
  installMediaDevices();
  // jsdom의 <video>는 play()를 구현하지 않는다(부르면 오류 글을 남긴다).
  HTMLMediaElement.prototype.play = () => Promise.resolve();
}

/** 테스트 끝에 켜진 채 남은 트랙과 멈추지 않은 읽기를 돌려주고 기록을 지운다(lifecycle.ts). */
export function takeLeakedCamera(): string[] {
  const leaked: string[] = [];
  if (camera.liveTracks() > 0) leaked.push(`켜진 카메라 트랙 ${camera.liveTracks()}개`);
  if (camera.activeReaders() > 0) leaked.push(`멈추지 않은 QR 코드 읽기 ${camera.activeReaders()}개`);
  state.streams = [];
  state.readers = [];
  return leaked;
}

/** 흉내 읽기 모듈. 직원 화면 테스트가 vi.mock('…/qrReader', () => fakeQrReaderModule)로 쓴다. */
export const fakeQrReaderModule = {
  loadQrDecoder(): Promise<FrameDecoder> {
    if (state.decoderFails) return Promise.reject(new Error('조각을 불러오지 못했습니다'));
    return Promise.resolve(() => null);
  },
  startQrReader(_video: HTMLVideoElement, _decode: FrameDecoder, onText: (text: string) => void): () => void {
    const reader: Reader = { onText, active: true };
    state.readers.push(reader);
    return () => {
      reader.active = false;
    };
  },
};
