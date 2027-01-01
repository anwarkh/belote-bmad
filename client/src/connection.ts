// The only owner of the WebSocket (AD-15, AD-9): hello with the stored token, heartbeat, silence detection,
// reconnection with the same token, table commands. Components never touch the socket: they read the store and send
// commands through `send`.
import {
  parseServerMessage,
  type ClientMessage,
  type CommandInput,
  type Hello,
  type Rejected,
  type Seat,
  type TableCommand,
  type TableCreated,
  type TableExit,
  type TableView,
} from './protocol';
import { tableIdOf, watchSeatOf } from './router';
import { store as appStore, type ConnectionStatus, type Store, type Versioned } from './store';

/** Mirrors the server's `belote.app.Timing`. */
export const HEARTBEAT_MS = 1_000;
export const DISCONNECT_MS = 4_000;
/** Delay before each reconnection attempt: 1 s, 2 s, then 4 s at most. Reset on `welcome`. */
export const RECONNECT_DELAYS_MS: readonly number[] = [1_000, 2_000, 4_000];

export const TOKEN_KEY = 'belote.sessionToken';
export const PSEUDO_KEY = 'belote.pseudo';

/** The part of a browser `WebSocket` the connection uses. */
export type SocketLike = {
  send(data: string): void;
  close(): void;
  onopen: ((event: Event) => void) | null;
  onmessage: ((event: MessageEvent) => void) | null;
  onclose: ((event: CloseEvent) => void) | null;
  onerror: ((event: Event) => void) | null;
};

export type TimerId = unknown;

export type Timers = {
  setTimeout(callback: () => void, ms: number): TimerId;
  clearTimeout(id: TimerId): void;
  setInterval(callback: () => void, ms: number): TimerId;
  clearInterval(id: TimerId): void;
};

export type KeyValueStorage = {
  getItem(key: string): string | null;
  setItem(key: string, value: string): void;
};

export type ConnectionDeps = {
  store: Pick<
    Store<Versioned, TableView>,
    'getSnapshot' | 'setConnectionStatus' | 'applyTableView' | 'setSeatedTableId'
  >;
  openSocket: () => SocketLike;
  storage: KeyValueStorage;
  timers: Timers;
  newCmdId: () => string;
  /**
   * The seats this page follows, sent as `hello.watchSeats` (entry 9): read once, at the first `start()`. Absent or
   * empty: every seat the session holds.
   */
  watchSeats?: () => readonly Seat[];
};

/**
 * What the screens hear besides views: a created table, the refusal of one of their commands, or a table that let
 * this connection go (`tableExit`, entry 6).
 */
export type ConnectionEvent = TableCreated | (Rejected & { cmdId: string }) | TableExit;

export type Connection = {
  /**
   * Connects with `pseudo`, or with the stored one. Without either, the status becomes `needsPseudo` and nothing is
   * opened: the pseudo screen calls `start` again with the typed pseudo.
   */
  start(pseudo?: string): void;
  stop(): void;
  /**
   * Sends a table command with a fresh `cmdId`, returned. Returns `null` when not connected: a command is never
   * queued nor sent again after a reconnection (AD-14), the next view tells what happened.
   */
  send(command: CommandInput): string | null;
  subscribe(listener: (event: ConnectionEvent) => void): () => void;
};

export function createConnection({
  store,
  openSocket,
  storage,
  timers,
  newCmdId,
  watchSeats,
}: ConnectionDeps): Connection {
  // Each socket is one generation. Callbacks from an older generation are ignored (client-side TimerToken).
  let generation = 0;
  let running = false;
  let status: ConnectionStatus = 'connecting';
  let socket: SocketLike | null = null;
  let silenceTimer: TimerId | null = null;
  let heartbeat: TimerId | null = null;
  let reconnectTimer: TimerId | null = null;
  let attempt = 0;
  let chosen: string | null = null; // the pseudo of this start(): typed, or the stored one
  let lastOpen: { cmdId: string; tableId: string } | null = null; // the last openTable sent
  let watched: Seat[] | null = null; // the hello's watchSeats, read at the first start()
  const listeners = new Set<(event: ConnectionEvent) => void>();

  function read(key: string): string | null {
    try {
      return storage.getItem(key);
    } catch {
      return null;
    }
  }

  function write(key: string, value: string): void {
    try {
      storage.setItem(key, value);
    } catch {
      // storage unavailable: the session only lives as long as this page
    }
  }

  function setStatus(next: ConnectionStatus): void {
    status = next;
    store.setConnectionStatus(next);
  }

  function emit(event: ConnectionEvent): void {
    for (const listener of [...listeners]) listener(event);
  }

  function send(target: SocketLike, message: ClientMessage): void {
    try {
      target.send(JSON.stringify(message));
    } catch {
      // the socket is closing: its close event triggers the reconnection
    }
  }

  function armSilence(gen: number): void {
    if (silenceTimer !== null) timers.clearTimeout(silenceTimer);
    silenceTimer = timers.setTimeout(() => {
      if (gen === generation) lose();
    }, DISCONNECT_MS);
  }

  /** Drops the current socket and its timers. Its late events are ignored from now on. */
  function teardown(): void {
    generation++;
    if (silenceTimer !== null) timers.clearTimeout(silenceTimer);
    if (heartbeat !== null) timers.clearInterval(heartbeat);
    if (reconnectTimer !== null) timers.clearTimeout(reconnectTimer);
    silenceTimer = heartbeat = reconnectTimer = null;
    const old = socket;
    socket = null;
    if (old !== null) {
      old.onopen = old.onmessage = old.onclose = old.onerror = null;
      try {
        old.close();
      } catch {
        // already closed
      }
    }
  }

  function lose(): void {
    teardown();
    setStatus('lost');
    const delay = RECONNECT_DELAYS_MS[Math.min(attempt, RECONNECT_DELAYS_MS.length - 1)];
    attempt++;
    const gen = generation;
    reconnectTimer = timers.setTimeout(() => {
      if (gen === generation && running) connect(false);
    }, delay);
  }

  function onMessage(gen: number, current: SocketLike, data: unknown): void {
    armSilence(gen); // any frame proves the server is alive
    const message = parseServerMessage(String(data));
    if (message === null) return;
    switch (message.type) {
      case 'welcome': {
        if (read(TOKEN_KEY) !== message.sessionToken) write(TOKEN_KEY, message.sessionToken);
        if (chosen !== null && read(PSEUDO_KEY) !== chosen) write(PSEUDO_KEY, chosen);
        attempt = 0;
        store.setSeatedTableId(message.tableId ?? null); // entry 7: where this session sits, if anywhere
        setStatus('connected');
        if (heartbeat === null) {
          heartbeat = timers.setInterval(() => {
            if (gen === generation) send(current, { type: 'ping' });
          }, HEARTBEAT_MS);
        }
        return;
      }
      case 'rejected':
        if (message.code === 'ALREADY_SEATED' && message.tableId !== undefined) {
          store.setSeatedTableId(message.tableId);
        } else if (
          (message.code === 'UNKNOWN_TABLE' || message.code === 'TABLE_FULL') &&
          lastOpen !== null &&
          message.cmdId === lastOpen.cmdId &&
          lastOpen.tableId === store.getSnapshot().seatedTableId
        ) {
          store.setSeatedTableId(null); // the remembered table is gone or not ours: the home offers to create one
        }
        if (message.cmdId !== undefined) {
          emit({ ...message, cmdId: message.cmdId });
        } else if (message.code === 'PSEUDO_TAKEN' && status !== 'connected') {
          teardown();
          running = false;
          chosen = null;
          setStatus('rejected'); // the pseudo screen comes back, with « pseudo déjà pris »
        }
        return;
      case 'tableExit':
        if (message.tableId === store.getSnapshot().seatedTableId) store.setSeatedTableId(null);
        emit(message);
        return;
      case 'tableCreated':
        emit(message);
        return;
      case 'tableView':
        store.applyTableView(message.seat ?? null, message);
        return;
      case 'ping':
        return;
    }
  }

  /** After a loss the status stays `lost` until `welcome`: only the first connect after `start()` shows `connecting`. */
  function connect(initial: boolean): void {
    teardown();
    if (initial) setStatus('connecting');
    const gen = generation;
    let current: SocketLike;
    try {
      current = openSocket();
    } catch {
      lose();
      return;
    }
    socket = current;
    armSilence(gen);
    current.onopen = () => {
      if (gen !== generation) return;
      const token = read(TOKEN_KEY);
      const sent = chosen ?? '';
      const seats = [...(watched ?? [])];
      const hello: Hello = token
        ? { type: 'hello', pseudo: sent, sessionToken: token, watchSeats: seats }
        : { type: 'hello', pseudo: sent, watchSeats: seats };
      send(current, hello);
    };
    current.onmessage = (event) => {
      if (gen === generation) onMessage(gen, current, event.data);
    };
    current.onclose = () => {
      if (gen === generation) lose();
    };
    current.onerror = () => {
      // a close event always follows
    };
  }

  return {
    start(pseudo) {
      if (running) return;
      watched ??= [...(watchSeats?.() ?? [])];
      const typed = pseudo?.trim();
      chosen = typed || read(PSEUDO_KEY) || null;
      if (chosen === null) {
        setStatus('needsPseudo');
        return;
      }
      running = true;
      attempt = 0;
      connect(true);
    },
    stop() {
      running = false;
      teardown();
    },
    send(command) {
      if (status !== 'connected' || socket === null) return null;
      const cmdId = newCmdId();
      if (command.type === 'openTable') lastOpen = { cmdId, tableId: command.tableId };
      send(socket, { ...command, cmdId } as TableCommand);
      return cmdId;
    },
    subscribe(listener) {
      listeners.add(listener);
      return () => {
        listeners.delete(listener);
      };
    },
  };
}

function socketUrl(): string {
  const scheme = window.location.protocol === 'https:' ? 'wss' : 'ws';
  return `${scheme}://${window.location.host}/ws`;
}

/** The app-wide connection. Nothing touches `window` until `start()`. */
export const connection: Connection = createConnection({
  store: appStore,
  openSocket: () => new WebSocket(socketUrl()),
  storage: {
    getItem: (key) => window.localStorage.getItem(key),
    setItem: (key, value) => window.localStorage.setItem(key, value),
  },
  timers: {
    setTimeout: (callback, ms) => window.setTimeout(callback, ms),
    clearTimeout: (id) => window.clearTimeout(id as number),
    setInterval: (callback, ms) => window.setInterval(callback, ms),
    clearInterval: (id) => window.clearInterval(id as number),
  },
  newCmdId: nextCmdId,
  // `/t/{tableId}?seat=E` follows that seat only (entry 9); read once, at load.
  watchSeats: () => {
    const seat = tableIdOf(window.location.pathname) !== null ? watchSeatOf(window.location.search) : null;
    return seat === null ? [] : [seat];
  },
});

let cmdPrefix: string | null = null;
let cmdCounter = 0;

/** Unique within this page: a random prefix drawn on first use, then a counter. */
function nextCmdId(): string {
  cmdPrefix ??= Array.from(window.crypto.getRandomValues(new Uint8Array(6)), (b) => b.toString(16).padStart(2, '0')).join(
    '',
  );
  return `${cmdPrefix}-${++cmdCounter}`;
}
