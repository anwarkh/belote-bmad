import { describe, expect, it, vi } from 'vitest';
import { createStore, remainingSeconds, viewReceivedAt } from './store';

const view = (version: number, tableId = 't-1') => ({ version, tableId });

describe('store', () => {
  it('starts connecting with no view held', () => {
    const store = createStore();
    expect(store.getSnapshot()).toEqual({
      lobbyView: null,
      tableViews: {},
      watcherView: null,
      connectionStatus: 'connecting',
      notice: null,
      seatedTableId: null,
    });
  });

  it('sets the seated table, notifies a change once, and clears it', () => {
    const store = createStore();
    const listener = vi.fn();
    store.subscribe(listener);

    store.setSeatedTableId('t-1');
    store.setSeatedTableId('t-1');
    expect(store.getSnapshot().seatedTableId).toBe('t-1');
    expect(listener).toHaveBeenCalledOnce();

    store.setSeatedTableId(null);
    expect(store.getSnapshot().seatedTableId).toBeNull();
  });

  it('a seat view makes its table the seated one; a watcher view does not', () => {
    const store = createStore();
    store.applyTableView(null, view(1, 'watched'));
    expect(store.getSnapshot().seatedTableId).toBeNull();

    store.applyTableView('S', view(2, 'mine'));
    expect(store.getSnapshot().seatedTableId).toBe('mine');
    store.clearTableViews();
    expect(store.getSnapshot().seatedTableId).toBe('mine');
  });

  it('a watcher view of the seated table clears it; of another table, it does not', () => {
    const store = createStore();
    store.setSeatedTableId('mine');

    store.applyTableView(null, view(1, 'other'));
    expect(store.getSnapshot().seatedTableId).toBe('mine');
    store.applyTableView(null, view(2, 'mine'));
    expect(store.getSnapshot().seatedTableId).toBeNull();
  });

  it('takes a first view and notifies subscribers', () => {
    const store = createStore();
    const listener = vi.fn();
    store.subscribe(listener);

    expect(store.applyLobbyView({ version: 1 })).toBe(true);
    expect(store.applyTableView('S', view(1))).toBe(true);

    expect(store.getSnapshot().lobbyView).toEqual({ version: 1 });
    expect(store.getSnapshot().tableViews).toEqual({ S: view(1) });
    expect(listener).toHaveBeenCalledTimes(2);
  });

  it('replaces a view only with a strictly greater version', () => {
    const store = createStore();
    store.applyLobbyView({ version: 5 });
    const listener = vi.fn();
    store.subscribe(listener);
    const before = store.getSnapshot();

    expect(store.applyLobbyView({ version: 5 })).toBe(false);
    expect(store.applyLobbyView({ version: 4 })).toBe(false);
    expect(store.getSnapshot()).toBe(before);
    expect(listener).not.toHaveBeenCalled();

    expect(store.applyLobbyView({ version: 6 })).toBe(true);
    expect(store.getSnapshot().lobbyView).toEqual({ version: 6 });
    expect(listener).toHaveBeenCalledOnce();
  });

  it('keeps one version per seat', () => {
    const store = createStore();
    store.applyTableView('S', view(7));
    store.applyTableView('N', view(7));

    expect(store.applyTableView('S', view(7))).toBe(false);
    expect(store.applyTableView('S', view(8))).toBe(true);
    expect(store.applyTableView('N', view(8))).toBe(true);
    expect(store.getSnapshot().tableViews).toEqual({ N: view(8), S: view(8) });
  });

  it('a seat view drops the held views of an older version: the seat left behind by a seat change', () => {
    const store = createStore();
    store.applyTableView('N', view(3));

    expect(store.applyTableView('E', view(4))).toBe(true);
    expect(store.getSnapshot().tableViews).toEqual({ E: view(4) });
  });

  it('an older view of a seat the view still gives to the same pseudo is kept: several seats of a test table', () => {
    const store = createStore();
    const seats = (e?: string) => [
      { seat: 'N' as const, pseudo: 'Camille' },
      { seat: 'E' as const, pseudo: e },
    ];
    store.applyTableView('N', { ...view(3), seats: seats('Camille') });
    store.applyTableView('E', { ...view(3), seats: seats('Camille') });

    store.applyTableView('N', { ...view(4), seats: seats('Camille') });
    expect(Object.keys(store.getSnapshot().tableViews)).toEqual(['N', 'E']);

    // E left: the next view gives it to nobody, so its older view goes.
    store.applyTableView('N', { ...view(5), seats: seats(undefined) });
    expect(Object.keys(store.getSnapshot().tableViews)).toEqual(['N']);
  });

  it('a newer watcher view drops the older seat views: a ?seat= tab whose seat was freed', () => {
    const store = createStore();
    store.setSeatedTableId('t-1');
    store.applyTableView('E', { ...view(3), test: true });

    expect(store.applyTableView(null, { ...view(4), test: true })).toBe(true);
    expect(store.getSnapshot().tableViews).toEqual({});
    expect(store.getSnapshot().watcherView).toEqual({ ...view(4), test: true });
    // At a test table the session may still hold other seats: the table stays remembered.
    expect(store.getSnapshot().seatedTableId).toBe('t-1');
  });

  it('stamps a view when applied: read 5 s later, its countdown is 5 s less', () => {
    vi.useFakeTimers();
    try {
      vi.setSystemTime(100_000);
      const store = createStore();
      const seatView = { ...view(3), turnRemainingMs: { S: 12_400 } };
      store.applyTableView('S', seatView);

      vi.setSystemTime(105_000); // a seat picked in « Jouer : » 5 s later
      const received = viewReceivedAt(seatView);
      expect(received).toBe(100_000);
      expect(remainingSeconds(seatView.turnRemainingMs, received!, Date.now())).toEqual({ S: 8 });
      expect(remainingSeconds(seatView.turnRemainingMs, Date.now(), Date.now())).toEqual({ S: 13 });
    } finally {
      vi.useRealTimers();
    }
  });

  it('sets the home notice once and clears it', () => {
    const store = createStore();
    const listener = vi.fn();
    store.subscribe(listener);

    store.setNotice('Cette table est complète.');
    store.setNotice('Cette table est complète.');
    expect(store.getSnapshot().notice).toBe('Cette table est complète.');
    store.setNotice(null);
    expect(store.getSnapshot().notice).toBeNull();
    expect(listener).toHaveBeenCalledTimes(2);
  });

  it('the watcher slot follows the same version rule', () => {
    const store = createStore();

    expect(store.applyTableView(null, view(3))).toBe(true);
    expect(store.applyTableView(null, view(3))).toBe(false);
    expect(store.applyTableView(null, view(2))).toBe(false);
    expect(store.applyTableView(null, view(4))).toBe(true);
    expect(store.getSnapshot().watcherView).toEqual(view(4));
  });

  it('a seat view drops the watcher view of the same table', () => {
    const store = createStore();
    store.applyTableView(null, view(3));

    expect(store.applyTableView('E', view(4))).toBe(true);
    expect(store.getSnapshot().watcherView).toBeNull();
    expect(store.getSnapshot().tableViews).toEqual({ E: view(4) });
  });

  it('a view of another table drops every view of the previous one, whatever its version', () => {
    const store = createStore();
    store.applyTableView('S', view(40, 'old'));
    store.applyTableView('N', view(41, 'old'));

    expect(store.applyTableView(null, view(1, 'new'))).toBe(true);
    expect(store.getSnapshot().tableViews).toEqual({});
    expect(store.getSnapshot().watcherView).toEqual(view(1, 'new'));

    expect(store.applyTableView('W', view(2, 'other'))).toBe(true);
    expect(store.getSnapshot().watcherView).toBeNull();
    expect(store.getSnapshot().tableViews).toEqual({ W: view(2, 'other') });
  });

  it('clearTableViews drops every table view and notifies once', () => {
    const store = createStore();
    store.applyTableView('S', view(1));
    const listener = vi.fn();
    store.subscribe(listener);

    store.clearTableViews();
    store.clearTableViews();

    expect(store.getSnapshot().tableViews).toEqual({});
    expect(store.getSnapshot().watcherView).toBeNull();
    expect(listener).toHaveBeenCalledOnce();
  });

  it('replaces an immutable snapshot on change', () => {
    const store = createStore();
    const before = store.getSnapshot();
    store.applyTableView('E', view(1));
    const after = store.getSnapshot();

    expect(after).not.toBe(before);
    expect(before.tableViews).toEqual({});
    expect(Object.isFrozen(after)).toBe(true);
    expect(Object.isFrozen(after.tableViews)).toBe(true);
  });

  it('notifies a status change once and ignores the same status', () => {
    const store = createStore();
    const listener = vi.fn();
    const unsubscribe = store.subscribe(listener);

    store.setConnectionStatus('connecting');
    expect(listener).not.toHaveBeenCalled();
    store.setConnectionStatus('connected');
    expect(store.getSnapshot().connectionStatus).toBe('connected');
    expect(listener).toHaveBeenCalledOnce();

    unsubscribe();
    store.setConnectionStatus('lost');
    expect(listener).toHaveBeenCalledOnce();
  });
});
