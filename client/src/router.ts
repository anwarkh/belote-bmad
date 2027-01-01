// A hand-made router (no library): the path is read from `location`, changed with `history.pushState`.
import { useSyncExternalStore } from 'react';
import { SEATS, type Seat } from './protocol';

function subscribe(listener: () => void): () => void {
  window.addEventListener('popstate', listener);
  return () => window.removeEventListener('popstate', listener);
}

export function usePath(): string {
  return useSyncExternalStore(subscribe, () => window.location.pathname);
}

export function navigate(path: string): void {
  if (window.location.pathname === path) return;
  window.history.pushState(null, '', path);
  window.dispatchEvent(new PopStateEvent('popstate'));
}

/** The `tableId` of a `/t/{tableId}` path (FR-33), or `null`. */
export function tableIdOf(path: string): string | null {
  const match = /^\/t\/([A-Za-z0-9_-]+)\/?$/.exec(path);
  return match ? match[1] : null;
}

/**
 * Whether the hidden test mode is asked for (entry 9, FR-42): the home at `/?test` creates a test table. Read from
 * `location.search`; nothing in the interface links to it.
 */
export function isTestMode(search: string): boolean {
  return new URLSearchParams(search).has('test');
}

/** The seat a tab follows, from `?seat=E` on a table link (entry 9), or `null`. */
export function watchSeatOf(search: string): Seat | null {
  const seat = new URLSearchParams(search).get('seat');
  return SEATS.find((s) => s === seat) ?? null;
}
