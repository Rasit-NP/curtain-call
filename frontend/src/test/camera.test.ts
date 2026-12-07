import { describe, expect, it, vi } from 'vitest';
import { camera, fakeQrReaderModule, takeLeakedCamera } from './camera';
import { finishTest } from './lifecycle';

// 흉내 카메라·흉내 읽기 자체의 시험(결정 0721의 3·4번).

const video = document.createElement('video');

describe('흉내 카메라', () => {
  it('허용이면 트랙이 켜진 스트림을 주고 넘긴 제약을 기록하며, 트랙을 멈추면 켜진 트랙이 없다', async () => {
    const stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' } });

    expect(camera.requests).toEqual([{ video: { facingMode: 'environment' } }]);
    expect(camera.liveTracks()).toBe(1);
    stream.getTracks().forEach((track) => track.stop());
    expect(camera.liveTracks()).toBe(0);
  });

  it('끊으면(disconnect) 켜진 트랙마다 ended를 한 번 보내고, stop()으로 끝낸 트랙에는 보내지 않는다', async () => {
    const live = await navigator.mediaDevices.getUserMedia({ video: true });
    const stopped = await navigator.mediaDevices.getUserMedia({ video: true });
    const ended = vi.fn();
    const stoppedEnded = vi.fn();
    live.getTracks()[0].addEventListener('ended', ended);
    stopped.getTracks()[0].addEventListener('ended', stoppedEnded);
    stopped.getTracks()[0].stop();

    expect(camera.disconnect()).toBe(1);
    expect(camera.disconnect()).toBe(0);

    expect(ended).toHaveBeenCalledTimes(1);
    expect(stoppedEnded).not.toHaveBeenCalled();
    expect(camera.liveTracks()).toBe(0);
  });

  it.each([
    ['deny', 'NotAllowedError'],
    ['none', 'NotFoundError'],
  ] as const)('%s면 %s로 거절한다', async (mode, name) => {
    camera.setMode(mode);

    await expect(navigator.mediaDevices.getUserMedia({ video: true })).rejects.toMatchObject({ name });
    expect(camera.liveTracks()).toBe(0);
  });

  it('unsupported면 navigator.mediaDevices가 없다(보안 출처가 아님)', () => {
    camera.setMode('unsupported');

    expect(navigator.mediaDevices).toBeUndefined();
  });

  it('붙잡아 두면 풀 때까지 스트림을 주지 않는다', async () => {
    const release = camera.hold();
    const opened = vi.fn();
    void navigator.mediaDevices.getUserMedia({ video: true }).then(opened);

    await Promise.resolve();
    expect(opened).not.toHaveBeenCalled();
    release();
    await vi.waitFor(() => expect(opened).toHaveBeenCalled());
    (opened.mock.calls[0][0] as MediaStream).getTracks().forEach((track) => track.stop());
  });
});

describe('흉내 읽기', () => {
  it('읽는 중인 읽기에만 글자를 넘기고 넘긴 수를 돌려주며, 한 번 넘긴 읽기는 멈춘 것으로 본다', () => {
    const seen: string[] = [];
    fakeQrReaderModule.startQrReader(video, () => null, (text) => seen.push(text));

    expect(camera.activeReaders()).toBe(1);
    expect(camera.show('A')).toBe(1);
    expect(camera.show('B')).toBe(0);
    expect(seen).toEqual(['A']);
    expect(camera.activeReaders()).toBe(0);
  });

  it('멈춘 읽기는 글자를 받지 못한다', () => {
    const seen: string[] = [];
    const stop = fakeQrReaderModule.startQrReader(video, () => null, (text) => seen.push(text));

    stop();

    expect(camera.show('A')).toBe(0);
    expect(seen).toEqual([]);
  });

  it('읽기 라이브러리 불러오기를 실패하게 할 수 있다', async () => {
    camera.failDecoderLoad();

    await expect(fakeQrReaderModule.loadQrDecoder()).rejects.toThrow();
  });
});

describe('테스트 끝의 검사', () => {
  it('켜진 트랙이 남아 있으면 테스트를 실패로 만든다', async () => {
    await navigator.mediaDevices.getUserMedia({ video: true });

    await expect(finishTest()).rejects.toThrow('켜진 카메라 트랙 1개');
  });

  it('멈추지 않은 읽기가 남아 있으면 테스트를 실패로 만든다', async () => {
    fakeQrReaderModule.startQrReader(video, () => null, () => undefined);

    await expect(finishTest()).rejects.toThrow('멈추지 않은 QR 코드 읽기 1개');
  });

  it('모두 끄고 멈췄으면 남은 것이 없다', async () => {
    const stream = await navigator.mediaDevices.getUserMedia({ video: true });
    const stop = fakeQrReaderModule.startQrReader(video, () => null, () => undefined);
    stream.getTracks().forEach((track) => track.stop());
    stop();

    expect(takeLeakedCamera()).toEqual([]);
  });
});
