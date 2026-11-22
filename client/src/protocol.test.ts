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
  'ping.json': 'ping',
  'rejected.json': 'rejected',
  'rejected-pseudo-taken.json': 'rejected',
};

const SERVER_TYPES: readonly Message['type'][] = ['welcome', 'ping', 'rejected'];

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

describe('parseServerMessage', () => {
  it.each(['not json', '[]', '{"type":"dance"}', '{"type":"welcome"}', '{"type":"rejected","code":"NOPE"}'])(
    'rejects %s',
    (raw) => {
      expect(parseServerMessage(raw)).toBeNull();
    },
  );
});
