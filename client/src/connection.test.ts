import { readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  createConnection,
  DISCONNECT_MS,
  HEARTBEAT_MS,
  PSEUDO_KEY,
  TOKEN_KEY,
  type Connection,
  type ConnectionEvent,
  type SocketLike,
} from './connection';
import type { TableView } from './protocol';
import { createStore, type Store, type Versioned } from './store';

// The fixtures are the source of truth (AD-6): they are read from disk, never copied.
const FIXTURES_DIR = resolve(process.env.FIXTURES_DIR ?? join(import.meta.dirname, '../../protocol/fixtures'));
const fixture = (name: string): string => readFileSync(join(FIXTURES_DIR, name), 'utf8');
const WELCOME = fixture('welcome.json');
const PING = fixture('ping.json');
const PSEUDO_TAKEN = fixture('rejected-pseudo-taken.json');
const FIXTURE_TOKEN: string = JSON.parse(WELCOME).sessionToken;
const TABLE_CREATED = fixture('table-created.json');
const SEAT_TAKEN = fixture('rejected-seat-taken.json');
const WATCHER_VIEW = fixture('table-view-watcher.json');
const BIDDING_VIEW = fixture('table-view-bidding.json');
const TABLE_EXIT_CLOSED = fixture('table-exit-closed.json');
const WELCOME_SEATED = fixture('welcome-seated.json');
const ALREADY_SEATED = fixture('rejected-already-seated.json');
const UNKNOWN_TABLE = fixture('rejected-unknown-table.json');
const TABLE_FULL = fixture('rejected-table-full.json');
const TABLE_EXIT_LEFT = fixture('table-exit-left.json');
const SEATED_TABLE: string = JSON.parse(WELCOME_SEATED).tableId;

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
let store: Store<Versioned, TableView>;
let cmdCounter: number;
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
  store = createStore<Versioned, TableView>();
  cmdCounter = 0;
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
    newCmdId: () => `cmd-${++cmdCounter}`,
  });
});

afterEach(() => {
  connection.stop();
  vi.useRealTimers();
});

describe('first visit', () => {
  it('without a stored pseudo: needsPseudo and no socket', () => {
    connection.start();
    expect(status()).toBe('needsPseudo');
    expect(sockets).toHaveLength(0);

    connection.start('   ');
    expect(status()).toBe('needsPseudo');
    expect(sockets).toHaveLength(0);
  });

  it('sends hello with the typed pseudo and no token, then stores both on welcome', () => {
    connection.start('  Camille ');
    expect(status()).toBe('connecting');
    last().open();

    expect(last().sent).toEqual([{ type: 'hello', pseudo: 'Camille', watchSeats: [] }]);
    expect(storage.items.size).toBe(0);

    last().receive(WELCOME);

    expect(status()).toBe('connected');
    expect(storage.getItem(TOKEN_KEY)).toBe(FIXTURE_TOKEN);
    expect(storage.getItem(PSEUDO_KEY)).toBe('Camille');
  });
});

describe('return visit', () => {
  it('hello carries the stored token and pseudo', () => {
    storage.setItem(TOKEN_KEY, 'old-token');
    storage.setItem(PSEUDO_KEY, 'Camille');
    connection.start('Camille');
    last().open();

    expect(last().sent).toEqual([{ type: 'hello', pseudo: 'Camille', sessionToken: 'old-token', watchSeats: [] }]);
  });

  it('replaces the token when welcome brings a different one', () => {
    storage.setItem(TOKEN_KEY, 'old-token');
    storage.setItem(PSEUDO_KEY, 'Camille');
    connection.start('Camille');
    connectAndWelcome();

    expect(storage.getItem(TOKEN_KEY)).toBe(FIXTURE_TOKEN);
    expect(storage.getItem(PSEUDO_KEY)).toBe('Camille');
  });
});

describe('watchSeats (entry 9)', () => {
  function connectionWatching(read: () => readonly ('N' | 'E' | 'S' | 'W')[]): Connection {
    return createConnection({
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
      newCmdId: () => `cmd-${++cmdCounter}`,
      watchSeats: read,
    });
  }

  it('the hello carries the seats of the page, read once at the first start, on every reconnection', () => {
    const read = vi.fn(() => ['E'] as const);
    const watching = connectionWatching(read);
    try {
      watching.start('Camille');
      last().open();
      expect(last().sent).toEqual([{ type: 'hello', pseudo: 'Camille', watchSeats: ['E'] }]);
      last().receive(WELCOME);

      last().serverClose();
      vi.advanceTimersByTime(1_000);
      last().open();
      expect(last().sent).toEqual([
        { type: 'hello', pseudo: 'Camille', sessionToken: FIXTURE_TOKEN, watchSeats: ['E'] },
      ]);
      expect(read).toHaveBeenCalledTimes(1);
    } finally {
      watching.stop();
    }
  });

  it('without seats the hello follows every seat', () => {
    const watching = connectionWatching(() => []);
    try {
      watching.start('Camille');
      last().open();
      expect(last().sent).toEqual([{ type: 'hello', pseudo: 'Camille', watchSeats: [] }]);
    } finally {
      watching.stop();
    }
  });
});

describe('heartbeat', () => {
  it('sends ping every second while connected', () => {
    connection.start('Camille');
    const socket = connectAndWelcome();

    vi.advanceTimersByTime(HEARTBEAT_MS * 3);
    expect(socket.pings()).toBe(3);
  });

  it('stays connected while the server keeps pinging', () => {
    connection.start('Camille');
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
    connection.start('Camille');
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
      pseudo: 'Camille',
      sessionToken: FIXTURE_TOKEN,
      watchSeats: [],
    });
  });

  it('a socket that never answers is lost after 4 s too', () => {
    connection.start('Camille');
    vi.advanceTimersByTime(DISCONNECT_MS);
    expect(status()).toBe('lost');
    expect(sockets[0].closed).toBe(true);
  });
});

describe('socket closed', () => {
  it('a close event sets lost and reconnects', () => {
    connection.start('Camille');
    connectAndWelcome().serverClose();

    expect(status()).toBe('lost');
    vi.advanceTimersByTime(1_000);
    expect(sockets).toHaveLength(2);
    expect(status()).toBe('lost'); // the alert stays up while reconnecting
    connectAndWelcome();
    expect(status()).toBe('connected');
  });

  it('events of an older socket are ignored', () => {
    connection.start('Camille');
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
    connection.start('Camille');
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
    connection.start('Camille');
    last().open();
    last().receive(PSEUDO_TAKEN);

    expect(status()).toBe('rejected');
    expect(last().closed).toBe(true);
    vi.advanceTimersByTime(60_000);
    expect(sockets).toHaveLength(1);
    expect(status()).toBe('rejected');
  });

  it('a later start() with another pseudo after rejected opens a new socket and stores that pseudo', () => {
    connection.start('Camille');
    last().open();
    last().receive(PSEUDO_TAKEN);
    expect(storage.getItem(PSEUDO_KEY)).toBeNull();

    connection.start('Dominique');
    expect(sockets).toHaveLength(2);
    expect(status()).toBe('connecting');
    last().open();
    expect(last().sent[0]).toEqual({ type: 'hello', pseudo: 'Dominique', watchSeats: [] });
    last().receive(WELCOME);
    expect(storage.getItem(PSEUDO_KEY)).toBe('Dominique');
  });

  it('a stored pseudo that is taken brings the pseudo screen back', () => {
    storage.setItem(PSEUDO_KEY, 'Camille');
    connection.start();
    last().open();
    last().receive(PSEUDO_TAKEN);

    expect(status()).toBe('rejected');
  });
});

describe('stop', () => {
  it('closes the socket and never reconnects', () => {
    connection.start('Camille');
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
        newCmdId: () => `${pseudo}-cmd`,
      });
    const tabA = makeTab('Alice');
    const tabB = makeTab('Bob');
    tabA.start('Alice');
    const socketA = last();
    tabB.start('Bob');
    const socketB = last();
    socketA.open();
    socketB.open();

    socketA.receive(WELCOME);
    // Same fixture message, another token: the second tab got its own session.
    socketB.receive(JSON.stringify({ ...JSON.parse(WELCOME), sessionToken: 'token-of-tab-b' }));

    expect(storage.getItem(TOKEN_KEY)).toBe('token-of-tab-b');
    expect(storage.getItem(PSEUDO_KEY)).toBe('Bob');
    tabA.stop();
    tabB.stop();
  });
});

describe('table commands', () => {
  it('send adds a fresh cmdId and returns it, only while connected', () => {
    connection.start('Camille');
    expect(connection.send({ type: 'createTable' })).toBeNull();
    const socket = connectAndWelcome();

    expect(connection.send({ type: 'createTable' })).toBe('cmd-1');
    expect(connection.send({ type: 'takeSeat', tableId: 't-1', seat: 'S' })).toBe('cmd-2');
    expect(socket.sent.slice(1)).toEqual([
      { type: 'createTable', cmdId: 'cmd-1' },
      { type: 'takeSeat', cmdId: 'cmd-2', tableId: 't-1', seat: 'S' },
    ]);

    socket.serverClose();
    expect(connection.send({ type: 'createTable' })).toBeNull();
  });

  it('tableCreated, command refusals and table exits go to the subscribers', () => {
    const events: ConnectionEvent[] = [];
    const unsubscribe = connection.subscribe((event) => events.push(event));
    connection.start('Camille');
    const socket = connectAndWelcome();

    socket.receive(TABLE_CREATED);
    socket.receive(SEAT_TAKEN);
    socket.receive(TABLE_EXIT_CLOSED);
    unsubscribe();
    socket.receive(TABLE_CREATED);

    expect(events).toEqual([JSON.parse(TABLE_CREATED), JSON.parse(SEAT_TAKEN), JSON.parse(TABLE_EXIT_CLOSED)]);
    expect(status()).toBe('connected');
  });

  it('table views go to the store: the watcher slot without seat, the seat slot with one', () => {
    connection.start('Camille');
    const socket = connectAndWelcome();

    socket.receive(WATCHER_VIEW);
    expect(store.getSnapshot().watcherView).toEqual(JSON.parse(WATCHER_VIEW));

    socket.receive(BIDDING_VIEW);
    expect(store.getSnapshot().tableViews.S).toEqual(JSON.parse(BIDDING_VIEW));
    expect(store.getSnapshot().watcherView).toBeNull();
  });
});

describe('seated table (entry 7)', () => {
  const seatedTableId = () => store.getSnapshot().seatedTableId;
  const withTable = (raw: string, tableId: string): string => JSON.stringify({ ...JSON.parse(raw), tableId });

  it('welcome sets the seated table from its tableId, and a welcome without one clears it', () => {
    connection.start('Camille');
    const socket = last();
    socket.open();
    socket.receive(WELCOME_SEATED);
    expect(seatedTableId()).toBe(SEATED_TABLE);

    socket.serverClose();
    vi.advanceTimersByTime(1_000);
    last().open();
    last().receive(WELCOME);
    expect(seatedTableId()).toBeNull();
  });

  it('ALREADY_SEATED with its tableId sets the seated table and still reaches the subscribers', () => {
    const events: ConnectionEvent[] = [];
    connection.subscribe((event) => events.push(event));
    connection.start('Camille');
    const socket = connectAndWelcome();

    socket.receive(ALREADY_SEATED);

    expect(seatedTableId()).toBe(JSON.parse(ALREADY_SEATED).tableId);
    expect(events).toEqual([JSON.parse(ALREADY_SEATED)]);
  });

  it('a seat view sets the seated table', () => {
    connection.start('Camille');
    const socket = connectAndWelcome();

    socket.receive(BIDDING_VIEW);

    expect(seatedTableId()).toBe(JSON.parse(BIDDING_VIEW).tableId);
  });

  it('a tableExit of the seated table clears it; of another table, it does not', () => {
    connection.start('Camille');
    const socket = last();
    socket.open();
    socket.receive(WELCOME_SEATED);

    socket.receive(withTable(TABLE_EXIT_CLOSED, 'another'));
    expect(seatedTableId()).toBe(SEATED_TABLE);
    socket.receive(withTable(TABLE_EXIT_LEFT, SEATED_TABLE));
    expect(seatedTableId()).toBeNull();
  });

  it('UNKNOWN_TABLE for an openTable of the seated table clears it', () => {
    connection.start('Camille');
    const socket = last();
    socket.open();
    socket.receive(WELCOME_SEATED);

    const other = connection.send({ type: 'openTable', tableId: 'another' });
    socket.receive(JSON.stringify({ ...JSON.parse(UNKNOWN_TABLE), cmdId: other }));
    expect(seatedTableId()).toBe(SEATED_TABLE);

    const mine = connection.send({ type: 'openTable', tableId: SEATED_TABLE });
    socket.receive(JSON.stringify({ ...JSON.parse(UNKNOWN_TABLE), cmdId: mine }));
    expect(seatedTableId()).toBeNull();
  });

  it('TABLE_FULL for an openTable of the seated table clears it', () => {
    connection.start('Camille');
    const socket = last();
    socket.open();
    socket.receive(WELCOME_SEATED);

    const other = connection.send({ type: 'openTable', tableId: 'another' });
    socket.receive(JSON.stringify({ ...JSON.parse(TABLE_FULL), cmdId: other }));
    expect(seatedTableId()).toBe(SEATED_TABLE);

    const mine = connection.send({ type: 'openTable', tableId: SEATED_TABLE });
    socket.receive(JSON.stringify({ ...JSON.parse(TABLE_FULL), cmdId: mine }));
    expect(seatedTableId()).toBeNull();
  });

  it('a watcher view of the seated table clears it', () => {
    connection.start('Camille');
    const socket = last();
    socket.open();
    socket.receive(WELCOME_SEATED);

    socket.receive(withTable(WATCHER_VIEW, SEATED_TABLE));

    expect(seatedTableId()).toBeNull();
  });
});
