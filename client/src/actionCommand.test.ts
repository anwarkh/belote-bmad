import { describe, expect, it } from 'vitest';
import { commandFor } from './actionCommand';

describe('commandFor', () => {
  it('sends double and redouble as their own commands', () => {
    expect(commandFor({ kind: 'double' }, 't-1', 'E')).toEqual({ type: 'double', tableId: 't-1', seat: 'E' });
    expect(commandFor({ kind: 'redouble' }, 't-1', 'S')).toEqual({ type: 'redouble', tableId: 't-1', seat: 'S' });
  });

  it('keeps the declaration of a declared card, and adds none to a plain one', () => {
    expect(commandFor({ kind: 'playCard', card: 'KH', declaration: 'BELOTE' }, 't-1', 'N')).toEqual({
      type: 'playCard',
      tableId: 't-1',
      seat: 'N',
      card: 'KH',
      declaration: 'BELOTE',
    });
    expect(commandFor({ kind: 'playCard', card: 'KH' }, 't-1', 'N')).toEqual({
      type: 'playCard',
      tableId: 't-1',
      seat: 'N',
      card: 'KH',
    });
  });

  it('sends a bid and a pass', () => {
    expect(commandFor({ kind: 'bid', value: 80, trump: 'H' }, 't-1', 'W')).toEqual({
      type: 'placeBid',
      tableId: 't-1',
      seat: 'W',
      value: 80,
      trump: 'H',
    });
    expect(commandFor({ kind: 'pass' }, 't-1', 'W')).toEqual({ type: 'pass', tableId: 't-1', seat: 'W' });
  });
});
