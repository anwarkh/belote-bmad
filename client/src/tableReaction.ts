import type { ConnectionEvent } from './connection';
import { EXIT_TEXT, REJECTION_TEXT, SENDS_HOME } from './labels';
import type { RejectionCode } from './protocol';

/** What the table screen does with an event: go home with a notice, show a refusal, or nothing. */
export type TableReaction = { home: string } | { refusal: RejectionCode } | null;

/**
 * The table screen of `tableId` reacting to `event` (entry 6): a `tableExit` of this table, or a link refused as full
 * or unknown, sends the player home with its text. PAUSED is no player error (the table is showing the end of a
 * deal), so it shows nothing. Any other refusal stays on the table screen.
 */
export function tableReaction(event: ConnectionEvent, tableId: string): TableReaction {
  if (event.type === 'tableExit') return event.tableId === tableId ? { home: EXIT_TEXT[event.reason] } : null;
  if (event.type !== 'rejected') return null;
  if (SENDS_HOME.includes(event.code)) return { home: REJECTION_TEXT[event.code] };
  return event.code === 'PAUSED' ? null : { refusal: event.code };
}
