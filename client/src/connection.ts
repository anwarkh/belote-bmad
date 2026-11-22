// The only owner of the WebSocket (AD-15, AD-9): hello with the stored token, heartbeat, silence detection,
// reconnection with the same token. Components never touch the socket: they read the store.
import { parseServerMessage, type ClientMessage, type Hello } from './protocol';
import { store as appStore, type ConnectionStatus, type Store } from './store';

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
  store: Pick<Store, 'setConnectionStatus'>;
  openSocket: () => SocketLike;
  storage: KeyValueStorage;
  timers: Timers;
  randomPseudo: () => string;
};

export type Connection = {
  start(): void;
  stop(): void;
};

/** Until the pseudo screen (epic 3): `invité-` plus 4 random base36 characters. */
export function provisionalPseudo(random: () => number = Math.random): string {
  let suffix = '';
  for (let i = 0; i < 4; i++) {
    suffix += Math.floor(random() * 36).toString(36);
  }
  return `invité-${suffix}`;
}

export function createConnection({ store, openSocket, storage, timers, randomPseudo }: ConnectionDeps): Connection {
  // Each socket is one generation. Callbacks from an older generation are ignored (client-side TimerToken).
  let generation = 0;
  let running = false;
  let status: ConnectionStatus = 'connecting';
  let socket: SocketLike | null = null;
  let silenceTimer: TimerId | null = null;
  let heartbeat: TimerId | null = null;
  let reconnectTimer: TimerId | null = null;
  let attempt = 0;
  let provisional: string | null = null;
  let helloPseudo: string | null = null; // the pseudo sent in the current socket's hello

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

  function pseudo(): string {
    const stored = read(PSEUDO_KEY);
    if (stored) return stored;
    provisional ??= randomPseudo();
    return provisional;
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
    helloPseudo = null;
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
        const used = helloPseudo ?? pseudo();
        if (read(PSEUDO_KEY) !== used) write(PSEUDO_KEY, used);
        attempt = 0;
        setStatus('connected');
        if (heartbeat === null) {
          heartbeat = timers.setInterval(() => {
            if (gen === generation) send(current, { type: 'ping' });
          }, HEARTBEAT_MS);
        }
        return;
      }
      case 'rejected':
        if (message.code === 'PSEUDO_TAKEN' && message.cmdId === undefined && status !== 'connected') {
          teardown();
          running = false;
          setStatus('rejected'); // terminal until a later screen restarts the connection
        }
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
      const sent = pseudo();
      helloPseudo = sent;
      const hello: Hello = token
        ? { type: 'hello', pseudo: sent, sessionToken: token, watchSeats: [] }
        : { type: 'hello', pseudo: sent, watchSeats: [] };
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
    start() {
      if (running) return;
      running = true;
      attempt = 0;
      connect(true);
    },
    stop() {
      running = false;
      teardown();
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
  randomPseudo: () => {
    const values = window.crypto.getRandomValues(new Uint32Array(4));
    let i = 0;
    return provisionalPseudo(() => values[i++] / 2 ** 32);
  },
});
