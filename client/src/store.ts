// The single client store (AD-15): no library, read by React through `useSyncExternalStore`.
import { useSyncExternalStore } from 'react';
import type { Seat } from './protocol';

export type ConnectionStatus = 'connecting' | 'connected' | 'lost' | 'rejected';

/** Any full view sent by the server (AD-6): it is only replaced by a strictly greater `version`. */
export type Versioned = { version: number };

export type StoreState<L extends Versioned = Versioned, T extends Versioned = Versioned> = {
  readonly lobbyView: L | null;
  readonly tableViews: Readonly<Partial<Record<Seat, T>>>;
  readonly connectionStatus: ConnectionStatus;
};

export type Store<L extends Versioned = Versioned, T extends Versioned = Versioned> = {
  getSnapshot(): StoreState<L, T>;
  subscribe(listener: () => void): () => void;
  setConnectionStatus(status: ConnectionStatus): void;
  /** Returns whether the view was taken (strictly newer than the held one, or none held). */
  applyLobbyView(view: L): boolean;
  /** Returns whether the view was taken (strictly newer than the held one for that seat, or none held). */
  applyTableView(seat: Seat, view: T): boolean;
};

function isNewer(held: Versioned | null | undefined, incoming: Versioned): boolean {
  return held == null || incoming.version > held.version;
}

export function createStore<L extends Versioned = Versioned, T extends Versioned = Versioned>(): Store<L, T> {
  let state: StoreState<L, T> = Object.freeze({
    lobbyView: null,
    tableViews: Object.freeze({}),
    connectionStatus: 'connecting',
  });
  const listeners = new Set<() => void>();

  function replace(next: StoreState<L, T>): void {
    state = Object.freeze(next);
    for (const listener of [...listeners]) {
      listener();
    }
  }

  return {
    getSnapshot: () => state,
    subscribe(listener) {
      listeners.add(listener);
      return () => {
        listeners.delete(listener);
      };
    },
    setConnectionStatus(status) {
      if (status !== state.connectionStatus) {
        replace({ ...state, connectionStatus: status });
      }
    },
    applyLobbyView(view) {
      if (!isNewer(state.lobbyView, view)) return false;
      replace({ ...state, lobbyView: view });
      return true;
    },
    applyTableView(seat, view) {
      if (!isNewer(state.tableViews[seat], view)) return false;
      replace({ ...state, tableViews: Object.freeze({ ...state.tableViews, [seat]: view }) });
      return true;
    },
  };
}

/** The app-wide store. Views have no protocol type yet (epic 3): only their version rule exists. */
export const store: Store = createStore();

/** Reads a slice of the app-wide store. The selector must return a stable value for an unchanged snapshot. */
export function useStore<S>(selector: (state: StoreState) => S): S {
  return useSyncExternalStore(store.subscribe, () => selector(store.getSnapshot()));
}
