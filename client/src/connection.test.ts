import { readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  createConnection,
  DISCONNECT_MS,
  HEARTBEAT_MS,
  PSEUDO_KEY,
  provisionalPseudo,
  TOKEN_KEY,
  type Connection,
  type SocketLike,
} from './connection';
import { createStore, type Store } from './store';

// The fixtures are the source of truth (AD-6): they are read from disk, never copied.
const FIXTURES_DIR = resolve(process.env.FIXTURES_DIR ?? join(import.meta.dirname, '../../protocol/fixtures'));
const fixture = (name: string): string => readFileSync(join(FIXTURES_DIR, name), 'utf8');
const WELCOME = fixture('welcome.json');
const PING = fixture('ping.json');
const PSEUDO_TAKEN = fixture('rejected-pseudo-taken.json');
const FIXTURE_TOKEN: string = JSON.parse(WELCOME).sessionToken;

class FakeSocket implements SocketLike {
  sent: unknown[] = [];
  closed = false;
  onopen: SocketLike['onopen'] = null;
  onmessage: SocketLike['onmessage'] = null;
  onclose: SocketLike['onclose'] = null;
  onerror: SocketLike['onerror'] = null;

  send(data: string): void {
    this.sent.push(JSON.parse(data));
  }
  close(): void {
    this.closed = true;
  }
  open(): void {
    this.onopen?.(new Event('open'));
  }
  receive(raw: string): void {
    this.onmessage?.({ data: raw } as MessageEvent);
  }
  serverClose(): void {
    this.onclose?.({} as CloseEvent);
  }
  pings(): number {
    return this.sent.filter((m) => (m as { type: string }).type === 'ping').length;
  }
}

class MemoryStorage {
  readonly items = new Map<string, string>();
  getItem(key: string): string | null {
    return this.items.get(key) ?? null;
  }
  setItem(key: string, value: string): void {
    this.items.set(key, value);
  }
}

let sockets: FakeSocket[];
let storage: MemoryStorage;
let store: Store;
let connection: Connection;

const last = (): FakeSocket => sockets[sockets.length - 1];
const status = () => store.getSnapshot().connectionStatus;

function connectAndWelcome(): FakeSocket {
  const socket = last();
  socket.open();
  socket.receive(WELCOME);
  return socket;
}

beforeEach(() => {
  vi.useFakeTimers();
  sockets = [];
  storage = new MemoryStorage();
  store = createStore();
  connection = createConnection({
    store,
    openSocket: () => {
      const socket = new FakeSocket();
      sockets.push(socket);
      return socket;
    },
    storage,
    timers: {
      setTimeout: (callback, ms) => setTimeout(callback, ms),
      clearTimeout: (id) => clearTimeout(id as ReturnType<typeof setTimeout>),
      setInterval: (callback, ms) => setInterval(callback, ms),
      clearInterval: (id) => clearInterval(id as ReturnType<typeof setInterval>),
    },
    randomPseudo: () => 'invité-ab12',
  });
});

afterEach(() => {
  connection.stop();
  vi.useRealTimers();
});

describe('first visit', () => {
  it('sends hello with a provisional pseudo and no token, then stores both on welcome', () => {
    connection.start();
    expect(status()).toBe('connecting');
    last().open();

    expect(last().sent).toEqual([{ type: 'hello', pseudo: 'invité-ab12', watchSeats: [] }]);
    expect(storage.items.size).toBe(0);

    last().receive(WELCOME);

    expect(status()).toBe('connected');
    expect(storage.getItem(TOKEN_KEY)).toBe(FIXTURE_TOKEN);
    expect(storage.getItem(PSEUDO_KEY)).toBe('invité-ab12');
  });

  it('builds the provisional pseudo from 4 base36 characters', () => {
    expect(provisionalPseudo()).toMatch(/^invité-[0-9a-z]{4}$/);
  });
});

describe('return visit', () => {
  it('hello carries the stored token and pseudo', () => {
    storage.setItem(TOKEN_KEY, 'old-token');
    storage.setItem(PSEUDO_KEY, 'Camille');
    connection.start();
    last().open();

    expect(last().sent).toEqual([{ type: 'hello', pseudo: 'Camille', sessionToken: 'old-token', watchSeats: [] }]);
  });

  it('replaces the token when welcome brings a different one', () => {
    storage.setItem(TOKEN_KEY, 'old-token');
    storage.setItem(PSEUDO_KEY, 'Camille');
    connection.start();
    connectAndWelcome();

    expect(storage.getItem(TOKEN_KEY)).toBe(FIXTURE_TOKEN);
    expect(storage.getItem(PSEUDO_KEY)).toBe('Camille');
  });
});

describe('heartbeat', () => {
  it('sends ping every second while connected', () => {
    connection.start();
    const socket = connectAndWelcome();

    vi.advanceTimersByTime(HEARTBEAT_MS * 3);
    expect(socket.pings()).toBe(3);
  });

  it('stays connected while the server keeps pinging', () => {
    connection.start();
    const socket = connectAndWelcome();

    for (let i = 0; i < 10; i++) {
      vi.advanceTimersByTime(HEARTBEAT_MS);
      socket.receive(PING);
    }
    expect(status()).toBe('connected');
    expect(sockets).toHaveLength(1);
  });
});

describe('silence', () => {
  it('after 4 s without a message: lost, socket closed, reconnect with the same token', () => {
    connection.start();
    const first = connectAndWelcome();

    vi.advanceTimersByTime(DISCONNECT_MS - 1);
    expect(status()).toBe('connected');
    vi.advanceTimersByTime(1);

    expect(status()).toBe('lost');
    expect(first.closed).toBe(true);

    vi.advanceTimersByTime(1_000);
    expect(sockets).toHaveLength(2);
    last().open();
    expect(last().sent[0]).toEqual({
      type: 'hello',
      pseudo: 'invité-ab12',
      sessionToken: FIXTURE_TOKEN,
      watchSeats: [],
    });
  });

  it('a socket that never answers is lost after 4 s too', () => {
    connection.start();
    vi.advanceTimersByTime(DISCONNECT_MS);
    expect(status()).toBe('lost');
    expect(sockets[0].closed).toBe(true);
  });
});

describe('socket closed', () => {
  it('a close event sets lost and reconnects', () => {
    connection.start();
    connectAndWelcome().serverClose();

    expect(status()).toBe('lost');
    vi.advanceTimersByTime(1_000);
    expect(sockets).toHaveLength(2);
    expect(status()).toBe('lost'); // the alert stays up while reconnecting
    connectAndWelcome();
    expect(status()).toBe('connected');
  });

  it('events of an older socket are ignored', () => {
    connection.start();
    const first = connectAndWelcome();
    const firstOnClose = first.onclose;
    const firstOnMessage = first.onmessage;
    first.serverClose();
    vi.advanceTimersByTime(1_000);
    connectAndWelcome();
    expect(status()).toBe('connected');

    firstOnClose?.({} as CloseEvent);
    firstOnMessage?.({ data: PSEUDO_TAKEN } as MessageEvent);
    vi.advanceTimersByTime(HEARTBEAT_MS);

    expect(status()).toBe('connected');
    expect(sockets).toHaveLength(2);
    expect(first.pings()).toBe(0);
  });
});

describe('reconnect', () => {
  it('retries after 1 s, 2 s, then 4 s at most, and resets on welcome', () => {
    connection.start();
    const delays: number[] = [];
    let elapsed = 0;
    const loseAndMeasure = () => {
      const count = sockets.length;
      last().serverClose();
      elapsed = 0;
      while (sockets.length === count) {
        vi.advanceTimersByTime(100);
        elapsed += 100;
      }
      delays.push(elapsed);
    };

    for (let i = 0; i < 4; i++) loseAndMeasure();
    expect(delays).toEqual([1_000, 2_000, 4_000, 4_000]);

    connectAndWelcome();
    loseAndMeasure();
    expect(delays.at(-1)).toBe(1_000);
  });
});

describe('pseudo taken', () => {
  it('rejected PSEUDO_TAKEN: status rejected, no automatic retry', () => {
    connection.start();
    last().open();
    last().receive(PSEUDO_TAKEN);

    expect(status()).toBe('rejected');
    expect(last().closed).toBe(true);
    vi.advanceTimersByTime(60_000);
    expect(sockets).toHaveLength(1);
    expect(status()).toBe('rejected');
  });

  it('a later start() after rejected opens a new socket', () => {
    connection.start();
    last().open();
    last().receive(PSEUDO_TAKEN);

    connection.start();
    expect(sockets).toHaveLength(2);
    expect(status()).toBe('connecting');
  });
});

describe('stop', () => {
  it('closes the socket and never reconnects', () => {
    connection.start();
    const socket = connectAndWelcome();
    connection.stop();

    expect(socket.closed).toBe(true);
    vi.advanceTimersByTime(60_000);
    expect(sockets).toHaveLength(1);
  });
});

describe('two first-visit tabs sharing one storage', () => {
  it('stores the token and pseudo from the same welcome', () => {
    const makeTab = (pseudo: string) =>
      createConnection({
        store: createStore(),
        openSocket: () => {
          const socket = new FakeSocket();
          sockets.push(socket);
          return socket;
        },
        storage,
        timers: {
          setTimeout: (callback, ms) => setTimeout(callback, ms),
          clearTimeout: (id) => clearTimeout(id as ReturnType<typeof setTimeout>),
          setInterval: (callback, ms) => setInterval(callback, ms),
          clearInterval: (id) => clearInterval(id as ReturnType<typeof setInterval>),
        },
        randomPseudo: () => pseudo,
      });
    const tabA = makeTab('invité-aaaa');
    const tabB = makeTab('invité-bbbb');
    tabA.start();
    const socketA = last();
    tabB.start();
    const socketB = last();
    socketA.open();
    socketB.open();

    socketA.receive(WELCOME);
    // Same fixture message, another token: the second tab got its own session.
    socketB.receive(JSON.stringify({ ...JSON.parse(WELCOME), sessionToken: 'token-of-tab-b' }));

    expect(storage.getItem(TOKEN_KEY)).toBe('token-of-tab-b');
    expect(storage.getItem(PSEUDO_KEY)).toBe('invité-bbbb');
    tabA.stop();
    tabB.stop();
  });
});
