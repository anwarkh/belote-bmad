// The single client store (AD-15): no library, read by React through `useSyncExternalStore`.
import { useSyncExternalStore } from 'react';
import type { Seat, TableView } from './protocol';

/** `needsPseudo`: no pseudo is stored, the pseudo screen must be filled before connecting. */
export type ConnectionStatus = 'needsPseudo' | 'connecting' | 'connected' | 'lost' | 'rejected';

/** Any full view sent by the server (AD-6): it is only replaced by a strictly greater `version`. */
export type Versioned = { version: number };

/** A full view of one table. */
export type TableVersioned = Versioned & { tableId: string };

export type StoreState<L extends Versioned = Versioned, T extends TableVersioned = TableVersioned> = {
  readonly lobbyView: L | null;
  /** The views of the seats this session holds at the current table (AD-13). */
  readonly tableViews: Readonly<Partial<Record<Seat, T>>>;
  /** The view without a seat, while this connection watches the current table unseated. */
  readonly watcherView: T | null;
  readonly connectionStatus: ConnectionStatus;
  /** A message for the home screen, set when a table lets this connection go or refuses its link (entry 6). */
  readonly notice: string | null;
  /**
   * The table this session is seated at, as last heard (entry 7): from `welcome`, an `ALREADY_SEATED` refusal or a
   * seat view. The home screen offers to go back to it. It may be stale across tabs: its link then ends on the
   * watcher view or on `UNKNOWN_TABLE`.
   */
  readonly seatedTableId: string | null;
};

export type Store<L extends Versioned = Versioned, T extends TableVersioned = TableVersioned> = {
  getSnapshot(): StoreState<L, T>;
  subscribe(listener: () => void): () => void;
  setConnectionStatus(status: ConnectionStatus): void;
  /** Returns whether the view was taken (strictly newer than the held one, or none held). */
  applyLobbyView(view: L): boolean;
  /**
   * Takes a view of `seat`, or the watcher view when `seat` is `null`, under the version rule of its slot. A view of
   * another table first drops every held table view; a seat view drops the watcher view and makes its table the
   * seated one; a watcher view of the seated table clears it. Returns whether the view was taken.
   */
  applyTableView(seat: Seat | null, view: T): boolean;
  /** Drops every table view (leaving the table screen). */
  clearTableViews(): void;
  /** Sets the home notice, or clears it with `null` once it has been read. */
  setNotice(notice: string | null): void;
  /** Sets the table this session is seated at, or `null` when it holds none (entry 7). */
  setSeatedTableId(tableId: string | null): void;
};

function isNewer(held: Versioned | null | undefined, incoming: Versioned): boolean {
  return held == null || incoming.version > held.version;
}

export function createStore<L extends Versioned = Versioned, T extends TableVersioned = TableVersioned>(): Store<
  L,
  T
> {
  const noViews: Readonly<Partial<Record<Seat, T>>> = Object.freeze({});
  let state: StoreState<L, T> = Object.freeze({
    lobbyView: null,
    tableViews: noViews,
    watcherView: null,
    connectionStatus: 'connecting',
    notice: null,
    seatedTableId: null,
  });
  const listeners = new Set<() => void>();

  function replace(next: StoreState<L, T>): void {
    state = Object.freeze(next);
    for (const listener of [...listeners]) {
      listener();
    }
  }

  function currentTableId(): string | null {
    return state.watcherView?.tableId ?? Object.values(state.tableViews)[0]?.tableId ?? null;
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
      const current = currentTableId();
      const base = current !== null && current !== view.tableId ? { ...state, tableViews: noViews, watcherView: null } : state;
      if (seat === null) {
        if (!isNewer(base.watcherView, view)) return false;
        // A watcher view of the remembered table: this session no longer sits there (entry 7).
        const seatedTableId = base.seatedTableId === view.tableId ? null : base.seatedTableId;
        replace({ ...base, watcherView: view, seatedTableId });
      } else {
        if (!isNewer(base.tableViews[seat], view)) return false;
        // A seated connection gets seat views only from now on: its watcher view is stale. A seat view of an older
        // version is a seat the session no longer holds (it changed seat): every held seat gets each version.
        const kept = Object.fromEntries(
          Object.entries(base.tableViews).filter(([, held]) => held !== undefined && held.version >= view.version),
        ) as Partial<Record<Seat, T>>;
        replace({
          ...base,
          watcherView: null,
          tableViews: Object.freeze({ ...kept, [seat]: view }),
          seatedTableId: view.tableId,
        });
      }
      return true;
    },
    clearTableViews() {
      if (state.watcherView !== null || Object.keys(state.tableViews).length > 0) {
        replace({ ...state, tableViews: noViews, watcherView: null });
      }
    },
    setNotice(notice) {
      if (notice !== state.notice) {
        replace({ ...state, notice });
      }
    },
    setSeatedTableId(tableId) {
      if (tableId !== state.seatedTableId) {
        replace({ ...state, seatedTableId: tableId });
      }
    },
  };
}

/** The app-wide store. The lobby view has no protocol type yet (lobby list: a later entry). */
export const store: Store<Versioned, TableView> = createStore<Versioned, TableView>();

/** Reads a slice of the app-wide store. The selector must return a stable value for an unchanged snapshot. */
export function useStore<S>(selector: (state: StoreState<Versioned, TableView>) => S): S {
  return useSyncExternalStore(store.subscribe, () => selector(store.getSnapshot()));
}
