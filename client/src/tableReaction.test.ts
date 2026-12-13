import { describe, expect, it } from 'vitest';
import { tableReaction } from './tableReaction';

describe('tableReaction', () => {
  it('sends home with its text on a tableExit of this table', () => {
    expect(tableReaction({ type: 'tableExit', tableId: 't-1', reason: 'LEFT' }, 't-1')).toEqual({
      home: 'Vous avez quitté la table.',
    });
    expect(tableReaction({ type: 'tableExit', tableId: 't-1', reason: 'CLOSED' }, 't-1')).toEqual({
      home: 'La table a été fermée : tous ses joueurs sont partis.',
    });
  });

  it('sends home with the cancellation text when nobody played the table any more', () => {
    expect(tableReaction({ type: 'tableExit', tableId: 't-1', reason: 'CANCELLED' }, 't-1')).toEqual({
      home: 'La partie a été annulée : plus personne ne jouait.',
    });
  });

  it('ignores a tableExit of another table', () => {
    expect(tableReaction({ type: 'tableExit', tableId: 't-2', reason: 'CLOSED' }, 't-1')).toBeNull();
  });

  it('sends home on a full or unknown table', () => {
    expect(tableReaction({ type: 'rejected', cmdId: 'c-1', code: 'TABLE_FULL' }, 't-1')).toEqual({
      home: 'Cette table est complète.',
    });
    expect(tableReaction({ type: 'rejected', cmdId: 'c-1', code: 'UNKNOWN_TABLE' }, 't-1')).toEqual({
      home: "Cette table n'existe pas ou plus.",
    });
  });

  it('shows nothing on PAUSED and keeps any other refusal on the table screen', () => {
    expect(tableReaction({ type: 'rejected', cmdId: 'c-1', code: 'PAUSED' }, 't-1')).toBeNull();
    expect(tableReaction({ type: 'rejected', cmdId: 'c-1', code: 'SEAT_TAKEN' }, 't-1')).toEqual({
      refusal: 'SEAT_TAKEN',
    });
  });

  it('ignores a tableCreated', () => {
    expect(tableReaction({ type: 'tableCreated', cmdId: 'c-1', tableId: 't-2' }, 't-1')).toBeNull();
  });
});
