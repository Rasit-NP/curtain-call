import '@testing-library/jest-dom/vitest';
import { afterAll, afterEach, beforeAll, beforeEach } from 'vitest';
import { resetCamera } from './camera';
import { FakeEventSource } from './eventSource';
import { finishFile, finishTest } from './lifecycle';
import { server, UNHANDLED_REQUEST_STRATEGY } from './server';

// jsdom에는 EventSource가 없다. 좌석 선택 화면의 좌석 알림(spec 6.16)은 흉내 EventSource로 연다(결정 0442).
globalThis.EventSource = FakeEventSource as unknown as typeof EventSource;

beforeAll(() => {
  server.listen({ onUnhandledFrame: UNHANDLED_REQUEST_STRATEGY });
});

// jsdom에는 카메라가 없다. 직원 화면(spec 7.14)의 카메라는 흉내 카메라로 연다(결정 0721).
beforeEach(() => {
  resetCamera();
});

afterEach(async () => {
  await finishTest();
});

afterAll(async () => {
  try {
    await finishFile();
  } finally {
    server.close();
  }
});
