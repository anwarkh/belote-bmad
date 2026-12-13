import type { CommandInput, LegalAction, Seat } from './protocol';

/**
 * The command that plays one entry of `legalActions` for `seat` at `tableId` (AD-2): a declared card keeps its
 * declaration, so the Belote and Rebelote buttons play the card declared, never plain.
 */
export function commandFor(action: LegalAction, tableId: string, seat: Seat): CommandInput {
  const base = { tableId, seat };
  switch (action.kind) {
    case 'pass':
      return { type: 'pass', ...base };
    case 'bid':
      return { type: 'placeBid', ...base, value: action.value, trump: action.trump };
    case 'double':
      return { type: 'double', ...base };
    case 'redouble':
      return { type: 'redouble', ...base };
    case 'playCard':
      return action.declaration === undefined
        ? { type: 'playCard', ...base, card: action.card }
        : { type: 'playCard', ...base, card: action.card, declaration: action.declaration };
  }
}
