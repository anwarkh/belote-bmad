import { describe, expect, it, vi } from 'vitest';
import { createStore } from './store';

describe('store', () => {
  it('starts connecting with no view held', () => {
    const store = createStore();
    expect(store.getSnapshot()).toEqual({ lobbyView: null, tableViews: {}, connectionStatus: 'connecting' });
  });

  it('takes a first view and notifies subscribers', () => {
    const store = createStore();
    const listener = vi.fn();
    store.subscribe(listener);

    expect(store.applyLobbyView({ version: 1 })).toBe(true);
    expect(store.applyTableView('S', { version: 1 })).toBe(true);

    expect(store.getSnapshot().lobbyView).toEqual({ version: 1 });
    expect(store.getSnapshot().tableViews).toEqual({ S: { version: 1 } });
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
    store.applyTableView('S', { version: 7 });

    expect(store.applyTableView('N', { version: 1 })).toBe(true);
    expect(store.applyTableView('S', { version: 7 })).toBe(false);
    expect(store.applyTableView('S', { version: 8 })).toBe(true);
    expect(store.getSnapshot().tableViews).toEqual({ N: { version: 1 }, S: { version: 8 } });
  });

  it('replaces an immutable snapshot on change', () => {
    const store = createStore();
    const before = store.getSnapshot();
    store.applyTableView('E', { version: 1 });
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
