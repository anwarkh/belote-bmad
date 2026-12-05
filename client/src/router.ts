// A hand-made router (no library): the path is read from `location`, changed with `history.pushState`.
import { useSyncExternalStore } from 'react';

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
