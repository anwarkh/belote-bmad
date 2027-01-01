import { readdirSync, readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
import { parseMessage, parseServerMessage, type Message } from './protocol';

// The fixtures are the source of truth (AD-6): they are read from disk, never copied.
const FIXTURES_DIR = resolve(process.env.FIXTURES_DIR ?? join(import.meta.dirname, '../../protocol/fixtures'));

const EXPECTED_TYPE: Record<string, Message['type']> = {
  'hello.json': 'hello',
  'hello-with-token.json': 'hello',
  'welcome.json': 'welcome',
  'welcome-seated.json': 'welcome',
  'ping.json': 'ping',
  'rejected.json': 'rejected',
  'rejected-pseudo-taken.json': 'rejected',
  'create-table.json': 'createTable',
  'create-table-test.json': 'createTable',
  'table-created.json': 'tableCreated',
  'open-table.json': 'openTable',
  'take-seat.json': 'takeSeat',
  'set-ready.json': 'setReady',
  'place-bid.json': 'placeBid',
  'pass.json': 'pass',
  'play-card.json': 'playCard',
  'play-card-belote.json': 'playCard',
  'double.json': 'double',
  'redouble.json': 'redouble',
  'table-view-watcher.json': 'tableView',
  'table-view-bidding.json': 'tableView',
  'table-view-playing.json': 'tableView',
  'table-view-pause-trick.json': 'tableView',
  'table-view-pause-deal-score.json': 'tableView',
  'table-view-game-over.json': 'tableView',
  'table-view-auto-played.json': 'tableView',
  'table-view-double-offered.json': 'tableView',
  'table-view-doubled.json': 'tableView',
  'table-view-belote.json': 'tableView',
  'table-view-rebelote.json': 'tableView',
  'table-view-test.json': 'tableView',
  'rejected-unknown-table.json': 'rejected',
  'rejected-seat-taken.json': 'rejected',
  'rejected-already-seated.json': 'rejected',
  'rejected-not-your-seat.json': 'rejected',
  'rejected-game-started.json': 'rejected',
  'rejected-no-game.json': 'rejected',
  'rejected-not-your-turn.json': 'rejected',
  'rejected-illegal-bid.json': 'rejected',
  'rejected-illegal-card.json': 'rejected',
  'rejected-illegal-declaration.json': 'rejected',
  'rejected-wrong-phase.json': 'rejected',
  'rejected-paused.json': 'rejected',
  'rejected-game-over.json': 'rejected',
  'change-seat.json': 'changeSeat',
  'leave-table.json': 'leaveTable',
  'table-exit-left.json': 'tableExit',
  'table-exit-closed.json': 'tableExit',
  'table-exit-cancelled.json': 'tableExit',
  'rejected-table-full.json': 'rejected',
};

const SERVER_TYPES: readonly Message['type'][] = ['welcome', 'ping', 'rejected', 'tableCreated', 'tableView', 'tableExit'];

const fixtures = readdirSync(FIXTURES_DIR)
  .filter((name) => name.endsWith('.json'))
  .sort()
  .map((name) => ({ name, raw: readFileSync(join(FIXTURES_DIR, name), 'utf8') }));

describe('protocol fixtures', () => {
  it('every fixture is known', () => {
    expect(fixtures.map((f) => f.name).sort()).toEqual(Object.keys(EXPECTED_TYPE).sort());
  });

  describe.each(fixtures)('$name', ({ name, raw }) => {
    it('parses into its message type', () => {
      expect(parseMessage(raw)?.type).toBe(EXPECTED_TYPE[name]);
    });

    it('round-trips to equal JSON', () => {
      const parsed = parseMessage(raw);
      expect(parsed).not.toBeNull();
      expect(JSON.parse(JSON.stringify(parsed))).toEqual(JSON.parse(raw));
    });

    it('is accepted by parseServerMessage only if the server sends it', () => {
      const isServerMessage = SERVER_TYPES.includes(EXPECTED_TYPE[name]);
      expect(parseServerMessage(raw) !== null).toBe(isServerMessage);
    });
  });
});

describe('rejection codes', () => {
  it.each([
    ['rejected.json', 'BAD_MESSAGE'],
    ['rejected-pseudo-taken.json', 'PSEUDO_TAKEN'],
  ])('%s carries %s', (name, code) => {
    const raw = readFileSync(join(FIXTURES_DIR, name), 'utf8');
    expect(parseServerMessage(raw)).toEqual({ type: 'rejected', code });
  });
});

describe('table rejection codes', () => {
  it.each([
    ['rejected-unknown-table.json', 'UNKNOWN_TABLE'],
    ['rejected-seat-taken.json', 'SEAT_TAKEN'],
    ['rejected-not-your-seat.json', 'NOT_YOUR_SEAT'],
    ['rejected-game-started.json', 'GAME_STARTED'],
    ['rejected-no-game.json', 'NO_GAME'],
    ['rejected-not-your-turn.json', 'NOT_YOUR_TURN'],
    ['rejected-illegal-bid.json', 'ILLEGAL_BID'],
    ['rejected-illegal-card.json', 'ILLEGAL_CARD'],
    ['rejected-illegal-declaration.json', 'ILLEGAL_DECLARATION'],
    ['rejected-wrong-phase.json', 'WRONG_PHASE'],
    ['rejected-paused.json', 'PAUSED'],
    ['rejected-game-over.json', 'GAME_OVER'],
    ['rejected-table-full.json', 'TABLE_FULL'],
  ])('%s carries %s with its cmdId', (name, code) => {
    const raw = readFileSync(join(FIXTURES_DIR, name), 'utf8');
    expect(parseServerMessage(raw)).toEqual({ type: 'rejected', cmdId: JSON.parse(raw).cmdId, code });
  });
});

describe('return to the seat (entry 7)', () => {
  function fixture(name: string): string {
    return readFileSync(join(FIXTURES_DIR, name), 'utf8');
  }

  it('a welcome names the table of a seated session only', () => {
    const free = JSON.parse(fixture('welcome.json'));
    const seated = JSON.parse(fixture('welcome-seated.json'));
    expect(parseServerMessage(fixture('welcome.json'))).toEqual({ type: 'welcome', sessionToken: free.sessionToken });
    expect(parseServerMessage(fixture('welcome-seated.json'))).toEqual({
      type: 'welcome',
      sessionToken: seated.sessionToken,
      tableId: seated.tableId,
    });
  });

  it('ALREADY_SEATED carries its cmdId and the table the session holds', () => {
    const raw = fixture('rejected-already-seated.json');
    const { cmdId, tableId } = JSON.parse(raw);
    expect(parseServerMessage(raw)).toEqual({ type: 'rejected', cmdId, code: 'ALREADY_SEATED', tableId });
  });

  it.each([
    '{"type":"welcome","sessionToken":"t","tableId":7}',
    '{"type":"rejected","code":"ALREADY_SEATED","tableId":[]}',
  ])('refuses a tableId that is not a string: %s', (raw) => {
    expect(parseServerMessage(raw)).toBeNull();
  });
});

describe('test mode (entry 9)', () => {
  const read = (name: string) => readFileSync(join(FIXTURES_DIR, name), 'utf8');

  it('createTable carries test only on a test table', () => {
    expect(parseMessage(read('create-table-test.json'))).toEqual({ type: 'createTable', cmdId: 'c-1', test: true });
    expect(parseMessage(read('create-table.json'))).toEqual({ type: 'createTable', cmdId: 'c-1' });
  });

  it('a test table view carries test: true, a real one nothing', () => {
    const test = parseServerMessage(read('table-view-test.json'));
    const real = parseServerMessage(read('table-view-bidding.json'));
    expect(test?.type === 'tableView' && test.test).toBe(true);
    expect(real !== null && 'test' in real).toBe(false);
  });

  it('a test field set to false is left out, one that is not a boolean refuses the message', () => {
    const view = JSON.parse(read('table-view-watcher.json'));
    expect(parseServerMessage(JSON.stringify({ ...view, test: false }))).toEqual(parseServerMessage(read('table-view-watcher.json')));
    expect(parseServerMessage(JSON.stringify({ ...view, test: 'yes' }))).toBeNull();
  });
});

describe('table views (AD-6)', () => {
  const views = fixtures.filter(({ name }) => EXPECTED_TYPE[name] === 'tableView');

  it.each(views)('$name holds only its seat hand, and a game only with a seat', ({ raw }) => {
    const view = parseServerMessage(raw);
    if (view?.type !== 'tableView') throw new Error('not a table view');
    expect(view.game === undefined).toBe(view.seat === undefined);
    expect(raw).not.toMatch(/"(seed|dealSeed|rngCounter|hands)"/);
    expect(view.game?.hand.length ?? 0).toBeLessThanOrEqual(8);
  });

  it('rejects a watcher view carrying a game, and a malformed card', () => {
    const playing = JSON.parse(views.find(({ name }) => name === 'table-view-playing.json')!.raw);
    expect(parseServerMessage(JSON.stringify({ ...playing, seat: undefined }))).toBeNull();
    expect(parseServerMessage(JSON.stringify({ ...playing, game: { ...playing.game, hand: ['ZZ'] } }))).toBeNull();
  });
});

describe('turn times (AD-5)', () => {
  const read = (name: string) => readFileSync(join(FIXTURES_DIR, name), 'utf8');
  const gameOf = (name: string) => {
    const view = parseServerMessage(read(name));
    if (view?.type !== 'tableView' || view.game === undefined) throw new Error('not a seat view');
    return view.game;
  };

  it('carries the remaining time of each seat to act, and none after the deal', () => {
    expect(gameOf('table-view-bidding.json').turnRemainingMs).toEqual({ S: 12400 });
    expect(gameOf('table-view-playing.json').turnRemainingMs).toEqual({ S: 15000 });
    expect(gameOf('table-view-pause-trick.json').turnRemainingMs).toBeUndefined();
  });

  it('marks an auto-played last move', () => {
    expect(gameOf('table-view-auto-played.json').recent.lastMove?.auto).toBe(true);
  });

  it('rejects an unknown seat or a negative or fractional time', () => {
    const bidding = JSON.parse(read('table-view-bidding.json'));
    for (const turnRemainingMs of [{ X: 1000 }, { S: -1 }, { S: 1.5 }, [1000]]) {
      expect(parseServerMessage(JSON.stringify({ ...bidding, game: { ...bidding.game, turnRemainingMs } }))).toBeNull();
    }
  });
});

describe('display pauses (AD-5, entry 3)', () => {
  const read = (name: string) => readFileSync(join(FIXTURES_DIR, name), 'utf8');
  const gameOf = (name: string) => {
    const view = parseServerMessage(read(name));
    if (view?.type !== 'tableView' || view.game === undefined) throw new Error('not a seat view');
    return view.game;
  };

  it('names the trick pause, then the deal-score pause, and none once the game is over', () => {
    expect(gameOf('table-view-pause-trick.json')).toMatchObject({ phase: 'DEAL_OVER', pause: 'trick' });
    expect(gameOf('table-view-pause-deal-score.json')).toMatchObject({ phase: 'DEAL_OVER', pause: 'dealScore' });
    expect(gameOf('table-view-game-over.json').phase).toBe('GAME_OVER');
    expect(gameOf('table-view-game-over.json').pause).toBeUndefined();
    expect(gameOf('table-view-playing.json').pause).toBeUndefined();
  });

  it('rejects an unknown pause', () => {
    const trick = JSON.parse(read('table-view-pause-trick.json'));
    for (const pause of ['TRICK', 'score', 1, null]) {
      expect(parseServerMessage(JSON.stringify({ ...trick, game: { ...trick.game, pause } }))).toBeNull();
    }
  });
});

describe('double, redouble and declarations (entry 4)', () => {
  const read = (name: string) => readFileSync(join(FIXTURES_DIR, name), 'utf8');
  const gameOf = (name: string) => {
    const view = parseServerMessage(read(name));
    if (view?.type !== 'tableView' || view.game === undefined) throw new Error('not a seat view');
    return view.game;
  };

  it('offers the double, then pass and redouble to the doubled seats', () => {
    expect(gameOf('table-view-double-offered.json').legalActions).toContainEqual({ kind: 'double' });
    const doubled = gameOf('table-view-doubled.json');
    expect(doubled.doubler).toBe('W');
    expect(doubled.legalActions).toEqual([{ kind: 'pass' }, { kind: 'redouble' }]);
    expect(doubled.recent.lastMove?.action).toEqual({ kind: 'double' });
  });

  it('offers a declaring card beside the plain one, and keeps every declaration of the deal', () => {
    const belote = gameOf('table-view-belote.json');
    expect(belote.legalActions).toContainEqual({ kind: 'playCard', card: 'QH' });
    expect(belote.legalActions).toContainEqual({ kind: 'playCard', card: 'QH', declaration: 'REBELOTE' });
    expect(belote.recent.lastMove?.action).toEqual({ kind: 'playCard', card: 'KH', declaration: 'BELOTE' });
    expect(gameOf('table-view-rebelote.json').declarations).toEqual([
      { seat: 'S', declaration: 'BELOTE' },
      { seat: 'S', declaration: 'REBELOTE' },
    ]);
    expect(gameOf('table-view-playing.json').declarations).toEqual([]);
  });

  it('parses a play-card command with and without its declaration', () => {
    expect(parseMessage(read('play-card.json'))).not.toHaveProperty('declaration');
    expect(parseMessage(read('play-card-belote.json'))).toMatchObject({ card: 'KH', declaration: 'BELOTE' });
    const belote = JSON.parse(read('play-card-belote.json'));
    expect(parseMessage(JSON.stringify({ ...belote, declaration: 'FOO' }))).toBeNull();
  });

  it('rejects a view without declarations or with an unknown one', () => {
    const playing = JSON.parse(read('table-view-playing.json'));
    const withDeclarations = (declarations: unknown) =>
      JSON.stringify({ ...playing, game: { ...playing.game, declarations } });
    expect(parseServerMessage(withDeclarations(undefined))).toBeNull();
    expect(parseServerMessage(withDeclarations([{ seat: 'S', declaration: 'NONE' }]))).toBeNull();
  });
});

describe('seats before the game (entry 6)', () => {
  const read = (name: string) => readFileSync(join(FIXTURES_DIR, name), 'utf8');

  it('parses a seat change and a leave', () => {
    expect(parseMessage(read('change-seat.json'))).toMatchObject({ type: 'changeSeat', seat: 'N', to: 'E' });
    expect(parseMessage(read('leave-table.json'))).toMatchObject({ type: 'leaveTable', seat: 'E' });
    const change = JSON.parse(read('change-seat.json'));
    expect(parseMessage(JSON.stringify({ ...change, to: undefined }))).toBeNull();
    expect(parseMessage(JSON.stringify({ ...change, to: 'X' }))).toBeNull();
  });

  it('names the reason of a table exit, and rejects an unknown one', () => {
    expect(parseServerMessage(read('table-exit-left.json'))).toMatchObject({ type: 'tableExit', reason: 'LEFT' });
    expect(parseServerMessage(read('table-exit-closed.json'))).toMatchObject({ type: 'tableExit', reason: 'CLOSED' });
    expect(parseServerMessage(read('table-exit-cancelled.json'))).toMatchObject({
      type: 'tableExit',
      reason: 'CANCELLED',
    });
    const exit = JSON.parse(read('table-exit-left.json'));
    expect(parseServerMessage(JSON.stringify({ ...exit, reason: 'KICKED' }))).toBeNull();
    expect(parseServerMessage(JSON.stringify({ ...exit, tableId: undefined }))).toBeNull();
  });
});

describe('parseServerMessage', () => {
  it.each(['not json', '[]', '{"type":"dance"}', '{"type":"welcome"}', '{"type":"rejected","code":"NOPE"}'])(
    'rejects %s',
    (raw) => {
      expect(parseServerMessage(raw)).toBeNull();
    },
  );
});
