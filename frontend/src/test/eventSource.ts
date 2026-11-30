/**
 * 흉내 EventSource. jsdom에는 EventSource가 없어 테스트는 이것을 쓴다(결정 0442). setup.ts가 전역 EventSource로 둔다.
 * - 연결은 저절로 열리지 않는다. 테스트가 서버 쪽 일을 open()·emit()·fail()로 일으킨다.
 * - 만든 연결을 모두 기록한다. 테스트가 끝날 때(lifecycle.ts) 닫히지 않은 연결이 남아 있으면 테스트를 실패로 만든다.
 */
export class FakeEventSource extends EventTarget {
  static readonly CONNECTING = 0;
  static readonly OPEN = 1;
  static readonly CLOSED = 2;
  readonly CONNECTING = 0;
  readonly OPEN = 1;
  readonly CLOSED = 2;

  readonly url: string;
  readonly withCredentials: boolean;
  readyState: number = FakeEventSource.CONNECTING;
  onopen: ((event: Event) => void) | null = null;
  onmessage: ((event: MessageEvent) => void) | null = null;
  onerror: ((event: Event) => void) | null = null;

  constructor(url: string | URL, init?: EventSourceInit) {
    super();
    this.url = String(url);
    this.withCredentials = init?.withCredentials ?? false;
    sources.push(this);
  }

  close(): void {
    this.readyState = FakeEventSource.CLOSED;
  }

  get closed(): boolean {
    return this.readyState === FakeEventSource.CLOSED;
  }

  /** 서버가 200 text/event-stream으로 연결을 열었다. */
  open(): void {
    this.expectState(FakeEventSource.CONNECTING, 'open');
    this.readyState = FakeEventSource.OPEN;
    const event = new Event('open');
    this.dispatchEvent(event);
    this.onopen?.(event);
  }

  /** 서버가 이벤트를 보냈다. data가 문자열이 아니면 JSON으로 보낸다(SSE의 data 줄). */
  emit(type: string, data: unknown): void {
    this.expectState(FakeEventSource.OPEN, `emit(${type})`);
    const event = new MessageEvent(type, { data: typeof data === 'string' ? data : JSON.stringify(data) });
    this.dispatchEvent(event);
    if (type === 'message') this.onmessage?.(event);
  }

  /**
   * 연결이 끊겼거나 서버가 거절했다(error 이벤트). 브라우저는 열린 연결이 끊기면 스스로 다시 연결하려고 CONNECTING으로 두고,
   * 거절 응답(200이 아님)이나 text/event-stream이 아닌 응답이면 CLOSED로 둔다. 화면은 어느 쪽이든 직접 닫고 다시 연결한다(spec 7.2).
   */
  fail({ browserRetries = false }: { browserRetries?: boolean } = {}): void {
    if (this.closed) throw new Error(`이미 닫힌 연결에 error를 보냈습니다: ${this.url}`);
    this.readyState = browserRetries ? FakeEventSource.CONNECTING : FakeEventSource.CLOSED;
    const event = new Event('error');
    this.dispatchEvent(event);
    this.onerror?.(event);
  }

  private expectState(state: number, action: string): void {
    if (this.readyState !== state) {
      throw new Error(`${action}: 연결 상태가 ${this.readyState}입니다(기대 ${state}): ${this.url}`);
    }
  }
}

const sources: FakeEventSource[] = [];

/** 이 테스트에서 만든 모든 연결(만든 순서) */
export function eventSources(): readonly FakeEventSource[] {
  return sources;
}

/** 닫히지 않은 연결 */
export function openEventSources(): FakeEventSource[] {
  return sources.filter((source) => !source.closed);
}

/** 닫히지 않은 연결이 하나뿐이면 그것을 돌려준다. 없거나 둘 이상이면 실패한다. */
export function liveEventSource(): FakeEventSource {
  const live = openEventSources();
  if (live.length !== 1) {
    throw new Error(`닫히지 않은 연결이 ${live.length}개입니다: ${live.map((source) => source.url).join(', ')}`);
  }
  return live[0];
}

/** 기록을 비우고, 그때까지 닫히지 않은 연결의 주소를 돌려준다(lifecycle.ts가 테스트 끝에 부른다). */
export function takeLeakedEventSources(): string[] {
  const leaked = openEventSources().map((source) => source.url);
  for (const source of sources) source.close();
  sources.length = 0;
  return leaked;
}
