// Protocol messages (AD-6). Every type here has a fixture in protocol/fixtures/. Literal unions, no `enum`.

export type Seat = 'N' | 'E' | 'S' | 'W';
export type Suit = 'S' | 'H' | 'D' | 'C';
export type Phase = 'BIDDING' | 'PLAYING' | 'DEAL_OVER' | 'GAME_OVER';
export type Level = 'SIMPLE' | 'DOUBLED' | 'REDOUBLED';
export type Line =
  | 'SIMPLE_MADE'
  | 'SIMPLE_FAILED'
  | 'DOUBLED_MADE'
  | 'DOUBLED_FAILED'
  | 'REDOUBLED_MADE'
  | 'REDOUBLED_FAILED'
  | 'CAPOT_MADE'
  | 'CAPOT_FAILED'
  | 'UNANNOUNCED_CAPOT';
export type DeclarationKind = 'BELOTE' | 'REBELOTE';
/**
 * Why a connection is no longer at a table: its session left, or the table closed (entry 6), or the table cancelled
 * the game, nobody playing it any more (entry 5, FR-47).
 */
export type ExitReason = 'LEFT' | 'CLOSED' | 'CANCELLED';
/** The display pause after the eighth trick (AD-5): the trick, then the deal score. */
export type Pause = 'trick' | 'dealScore';

export type Hello = {
  type: 'hello';
  pseudo: string;
  sessionToken?: string;
  watchSeats: Seat[];
};

export type Welcome = {
  type: 'welcome';
  sessionToken: string;
  /** The table this session is seated at (or reserved for); absent when it holds none (entry 7). */
  tableId?: string;
};

export type Ping = {
  type: 'ping';
};

export type RejectionCode =
  | 'BAD_MESSAGE'
  | 'PSEUDO_TAKEN'
  | 'UNKNOWN_TABLE'
  | 'SEAT_TAKEN'
  | 'ALREADY_SEATED'
  | 'NOT_YOUR_SEAT'
  | 'GAME_STARTED'
  | 'NO_GAME'
  | 'NOT_YOUR_TURN'
  | 'ILLEGAL_BID'
  | 'ILLEGAL_CARD'
  | 'ILLEGAL_DECLARATION'
  | 'WRONG_PHASE'
  | 'GAME_OVER'
  | 'PAUSED'
  | 'TABLE_FULL';

export type Rejected = {
  type: 'rejected';
  cmdId?: string;
  code: RejectionCode;
  /** On `ALREADY_SEATED` only: the table this session already holds (entry 7). */
  tableId?: string;
};

// --- tables (epic 3, entry 1) ---------------------------------------------------------------------------

/** `test: true` creates a test table (entry 9, FR-42); absent, a real one. */
export type CreateTable = { type: 'createTable'; cmdId: string; test?: true };
export type TableCreated = { type: 'tableCreated'; cmdId: string; tableId: string };
export type OpenTable = { type: 'openTable'; cmdId: string; tableId: string };
export type TakeSeat = { type: 'takeSeat'; cmdId: string; tableId: string; seat: Seat };
export type SetReady = { type: 'setReady'; cmdId: string; tableId: string; seat: Seat };
export type PlaceBid = { type: 'placeBid'; cmdId: string; tableId: string; seat: Seat; value: number; trump: Suit };
export type Pass = { type: 'pass'; cmdId: string; tableId: string; seat: Seat };
/** Plays `card`, declaring `declaration` with it (FR-11); absent plays it without declaration. */
export type PlayCard = {
  type: 'playCard';
  cmdId: string;
  tableId: string;
  seat: Seat;
  card: string;
  declaration?: DeclarationKind;
};
/** Before the game: move from `seat` to the free seat `to`, not ready (entry 6). */
export type ChangeSeat = { type: 'changeSeat'; cmdId: string; tableId: string; seat: Seat; to: Seat };
/** Before the game: leave the table, freeing `seat` (entry 6). */
export type LeaveTable = { type: 'leaveTable'; cmdId: string; tableId: string; seat: Seat };
/** This connection is no longer at `tableId` and no longer follows it (entry 6). */
export type TableExit = { type: 'tableExit'; tableId: string; reason: ExitReason };
export type Double = { type: 'double'; cmdId: string; tableId: string; seat: Seat };
export type Redouble = { type: 'redouble'; cmdId: string; tableId: string; seat: Seat };

/** A player action on the wire: an entry of `legalActions`, or `recent.lastMove.action`. */
export type LegalAction =
  | { kind: 'bid'; value: number; trump: Suit }
  | { kind: 'pass' }
  | { kind: 'double' }
  | { kind: 'redouble' }
  | { kind: 'playCard'; card: string; declaration?: DeclarationKind };

export type SeatInfo = { seat: Seat; pseudo?: string; ready: boolean };
export type BidInfo = { seat: Seat; value: number; trump: Suit };
export type ContractInfo = { taker: Seat; value: number; trump: Suit; level: Level };
export type TrickInfo = { leader: Seat; plays: { seat: Seat; card: string }[] };
export type Move = { seat: Seat; action: LegalAction; auto: boolean };
export type TeamResult = { cardPoints: number; rounded: number; belote: number; points: number };
export type DealResult = { contract: ContractInfo; made: boolean; line: Line; ns: TeamResult; ew: TeamResult };
export type Declared = { seat: Seat; declaration: DeclarationKind };
export type Recent = {
  lastTrick?: TrickInfo;
  lastMove?: Move;
  /** The last declaration of the deal only; `Game.declarations` holds them all. */
  belote?: Declared;
  dealResult?: DealResult;
};
export type Score = { ns: number; ew: number };

/** One seat's game: its own hand only, the public state, and its legal actions (AD-2, AD-6). */
export type Game = {
  hand: string[];
  phase: Phase;
  dealer: Seat;
  toAct: Seat[];
  /** Remaining turn time of each seat in `toAct`, in ms, when the view was sent (AD-5). Absent if `toAct` is empty. */
  turnRemainingMs?: Partial<Record<Seat, number>>;
  /** The display pause on after the eighth trick (AD-5). Absent otherwise, and never with `turnRemainingMs`. */
  pause?: Pause;
  bids: BidInfo[];
  doubler?: Seat;
  contract?: ContractInfo;
  currentTrick?: TrickInfo;
  recent: Recent;
  /** Every belote and rebelote of the deal, in order; public to every seat (FR-11). */
  declarations: Declared[];
  score: Score;
  legalActions: LegalAction[];
};

/** A full table view. A watcher's view has neither `seat` nor `game`. */
export type TableView = {
  type: 'tableView';
  tableId: string;
  version: number;
  seat?: Seat;
  seats: SeatInfo[];
  game?: Game;
  /** `true` on every view of a test table (entry 9); absent for a real table. */
  test?: true;
};

/** Table commands; each carries a client-chosen `cmdId`. */
export type TableCommand =
  | CreateTable
  | OpenTable
  | TakeSeat
  | SetReady
  | PlaceBid
  | Pass
  | Double
  | Redouble
  | PlayCard
  | ChangeSeat
  | LeaveTable;

/** A table command before `connection.send` gives it its `cmdId`. */
export type CommandInput = TableCommand extends infer C ? (C extends TableCommand ? Omit<C, 'cmdId'> : never) : never;

export type ClientMessage = Hello | Ping | TableCommand;
export type ServerMessage = Welcome | Ping | Rejected | TableCreated | TableView | TableExit;
export type Message = ClientMessage | ServerMessage;

export const SEATS: readonly Seat[] = ['N', 'E', 'S', 'W'];
export const SUITS: readonly Suit[] = ['S', 'H', 'D', 'C'];
const PHASES: readonly Phase[] = ['BIDDING', 'PLAYING', 'DEAL_OVER', 'GAME_OVER'];
const LEVELS: readonly Level[] = ['SIMPLE', 'DOUBLED', 'REDOUBLED'];
const LINES: readonly Line[] = [
  'SIMPLE_MADE',
  'SIMPLE_FAILED',
  'DOUBLED_MADE',
  'DOUBLED_FAILED',
  'REDOUBLED_MADE',
  'REDOUBLED_FAILED',
  'CAPOT_MADE',
  'CAPOT_FAILED',
  'UNANNOUNCED_CAPOT',
];
const DECLARATIONS: readonly DeclarationKind[] = ['BELOTE', 'REBELOTE'];
const PAUSES: readonly Pause[] = ['trick', 'dealScore'];
const EXIT_REASONS: readonly ExitReason[] = ['LEFT', 'CLOSED', 'CANCELLED'];
const REJECTION_CODES: readonly RejectionCode[] = [
  'BAD_MESSAGE',
  'PSEUDO_TAKEN',
  'UNKNOWN_TABLE',
  'SEAT_TAKEN',
  'ALREADY_SEATED',
  'NOT_YOUR_SEAT',
  'GAME_STARTED',
  'NO_GAME',
  'NOT_YOUR_TURN',
  'ILLEGAL_BID',
  'ILLEGAL_CARD',
  'ILLEGAL_DECLARATION',
  'WRONG_PHASE',
  'GAME_OVER',
  'PAUSED',
  'TABLE_FULL',
];
const CARD_CODE = /^[789TJQKA][SHDC]$/;

/** Thrown inside the parsers on a malformed shape, caught by `parseMessage`. */
class Malformed extends Error {}

function fail(): never {
  throw new Malformed();
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function isOptionalString(value: unknown): value is string | undefined {
  return value === undefined || typeof value === 'string';
}

function isSeat(value: unknown): value is Seat {
  return SEATS.includes(value as Seat);
}

function isRejectionCode(value: unknown): value is RejectionCode {
  return REJECTION_CODES.includes(value as RejectionCode);
}

function oneOf<T>(values: readonly T[], value: unknown): T {
  return values.includes(value as T) ? (value as T) : fail();
}

function record(value: unknown): Record<string, unknown> {
  return isRecord(value) ? value : fail();
}

function str(value: unknown): string {
  return typeof value === 'string' ? value : fail();
}

function int(value: unknown): number {
  return Number.isInteger(value) ? (value as number) : fail();
}

function bool(value: unknown): boolean {
  return typeof value === 'boolean' ? value : fail();
}

function card(value: unknown): string {
  return typeof value === 'string' && CARD_CODE.test(value) ? value : fail();
}

function seat(value: unknown): Seat {
  return oneOf(SEATS, value);
}

function suit(value: unknown): Suit {
  return oneOf(SUITS, value);
}

function list<T>(value: unknown, item: (v: unknown) => T): T[] {
  return Array.isArray(value) ? value.map(item) : fail();
}

function optional<T>(value: unknown, parse: (v: unknown) => T): T | undefined {
  return value === undefined ? undefined : parse(value);
}

/** Copies `source` without its `undefined` values, so a parsed message has exactly the keys of its JSON. */
function compact<T extends Record<string, unknown>>(source: T): T {
  return Object.fromEntries(Object.entries(source).filter(([, v]) => v !== undefined)) as T;
}

function legalAction(value: unknown): LegalAction {
  const data = record(value);
  switch (data.kind) {
    case 'bid':
      return { kind: 'bid', value: int(data.value), trump: suit(data.trump) };
    case 'pass':
      return { kind: 'pass' };
    case 'double':
      return { kind: 'double' };
    case 'redouble':
      return { kind: 'redouble' };
    case 'playCard':
      return compact({ kind: 'playCard' as const, card: card(data.card), declaration: optional(data.declaration, declaration) });
    default:
      return fail();
  }
}

function declaration(value: unknown): DeclarationKind {
  return oneOf(DECLARATIONS, value);
}

function declared(value: unknown): Declared {
  const data = record(value);
  return { seat: seat(data.seat), declaration: declaration(data.declaration) };
}

function contract(value: unknown): ContractInfo {
  const data = record(value);
  return { taker: seat(data.taker), value: int(data.value), trump: suit(data.trump), level: oneOf(LEVELS, data.level) };
}

function trick(value: unknown): TrickInfo {
  const data = record(value);
  return {
    leader: seat(data.leader),
    plays: list(data.plays, (p) => {
      const play = record(p);
      return { seat: seat(play.seat), card: card(play.card) };
    }),
  };
}

function teamResult(value: unknown): TeamResult {
  const data = record(value);
  return { cardPoints: int(data.cardPoints), rounded: int(data.rounded), belote: int(data.belote), points: int(data.points) };
}

function recent(value: unknown): Recent {
  const data = record(value);
  return compact({
    lastTrick: optional(data.lastTrick, trick),
    lastMove: optional(data.lastMove, (v) => {
      const move = record(v);
      return { seat: seat(move.seat), action: legalAction(move.action), auto: bool(move.auto) };
    }),
    belote: optional(data.belote, declared),
    dealResult: optional(data.dealResult, (v) => {
      const result = record(v);
      return {
        contract: contract(result.contract),
        made: bool(result.made),
        line: oneOf(LINES, result.line),
        ns: teamResult(result.ns),
        ew: teamResult(result.ew),
      };
    }),
  });
}

function turnRemaining(value: unknown): Partial<Record<Seat, number>> {
  const data = record(value);
  const remaining: Partial<Record<Seat, number>> = {};
  for (const [key, ms] of Object.entries(data)) {
    const time = int(ms);
    if (time < 0) fail();
    remaining[seat(key)] = time;
  }
  return remaining;
}

function game(value: unknown): Game {
  const data = record(value);
  return compact({
    hand: list(data.hand, card),
    phase: oneOf(PHASES, data.phase),
    dealer: seat(data.dealer),
    toAct: list(data.toAct, seat),
    turnRemainingMs: optional(data.turnRemainingMs, turnRemaining),
    pause: optional(data.pause, (v) => oneOf(PAUSES, v)),
    bids: list(data.bids, (v) => {
      const bid = record(v);
      return { seat: seat(bid.seat), value: int(bid.value), trump: suit(bid.trump) };
    }),
    doubler: optional(data.doubler, seat),
    contract: optional(data.contract, contract),
    currentTrick: optional(data.currentTrick, trick),
    recent: recent(data.recent),
    declarations: list(data.declarations, declared),
    score: (() => {
      const score = record(data.score);
      return { ns: int(score.ns), ew: int(score.ew) };
    })(),
    legalActions: list(data.legalActions, legalAction),
  });
}

function tableView(data: Record<string, unknown>): TableView {
  const view: TableView = compact({
    type: 'tableView' as const,
    tableId: str(data.tableId),
    version: int(data.version),
    seat: optional(data.seat, seat),
    seats: list(data.seats, (v) => {
      const info = record(v);
      return compact({ seat: seat(info.seat), pseudo: optional(info.pseudo, str), ready: bool(info.ready) });
    }),
    game: optional(data.game, game),
    test: optional(data.test, bool) ? (true as const) : undefined,
  });
  if (view.game !== undefined && view.seat === undefined) fail(); // a watcher never sees a game (AD-6)
  return view;
}

function seatCommand(data: Record<string, unknown>) {
  return { cmdId: str(data.cmdId), tableId: str(data.tableId), seat: seat(data.seat) };
}

function parseData(data: Record<string, unknown>): Message | null {
  switch (data.type) {
    case 'hello': {
      const { pseudo, sessionToken, watchSeats } = data;
      if (typeof pseudo !== 'string' || !isOptionalString(sessionToken)) return null;
      if (!Array.isArray(watchSeats) || !watchSeats.every(isSeat)) return null;
      return sessionToken === undefined
        ? { type: 'hello', pseudo, watchSeats }
        : { type: 'hello', pseudo, sessionToken, watchSeats };
    }
    case 'welcome': {
      const { sessionToken, tableId } = data;
      if (typeof sessionToken !== 'string' || !isOptionalString(tableId)) return null;
      return compact({ type: 'welcome' as const, sessionToken, tableId });
    }
    case 'ping':
      return { type: 'ping' };
    case 'rejected': {
      const { cmdId, code, tableId } = data;
      if (!isRejectionCode(code) || !isOptionalString(cmdId) || !isOptionalString(tableId)) return null;
      return compact({ type: 'rejected' as const, cmdId, code, tableId });
    }
    case 'createTable':
      return compact({
        type: 'createTable' as const,
        cmdId: str(data.cmdId),
        test: optional(data.test, bool) ? (true as const) : undefined,
      });
    case 'tableCreated':
      return { type: 'tableCreated', cmdId: str(data.cmdId), tableId: str(data.tableId) };
    case 'openTable':
      return { type: 'openTable', cmdId: str(data.cmdId), tableId: str(data.tableId) };
    case 'takeSeat':
      return { type: 'takeSeat', ...seatCommand(data) };
    case 'setReady':
      return { type: 'setReady', ...seatCommand(data) };
    case 'placeBid':
      return { type: 'placeBid', ...seatCommand(data), value: int(data.value), trump: suit(data.trump) };
    case 'pass':
      return { type: 'pass', ...seatCommand(data) };
    case 'double':
      return { type: 'double', ...seatCommand(data) };
    case 'redouble':
      return { type: 'redouble', ...seatCommand(data) };
    case 'playCard':
      return compact({
        type: 'playCard' as const,
        ...seatCommand(data),
        card: card(data.card),
        declaration: optional(data.declaration, declaration),
      });
    case 'changeSeat':
      return { type: 'changeSeat', ...seatCommand(data), to: seat(data.to) };
    case 'leaveTable':
      return { type: 'leaveTable', ...seatCommand(data) };
    case 'tableView':
      return tableView(data);
    case 'tableExit':
      return { type: 'tableExit', tableId: str(data.tableId), reason: oneOf(EXIT_REASONS, data.reason) };
    default:
      return null;
  }
}

/** Parses any protocol message. Returns `null` for non-JSON, an unknown `type` or a malformed shape. */
export function parseMessage(raw: string): Message | null {
  let data: unknown;
  try {
    data = JSON.parse(raw);
  } catch {
    return null;
  }
  if (!isRecord(data)) {
    return null;
  }
  try {
    return parseData(data);
  } catch (e) {
    if (e instanceof Malformed) return null;
    throw e;
  }
}

const SERVER_TYPES: readonly ServerMessage['type'][] = [
  'welcome',
  'ping',
  'rejected',
  'tableCreated',
  'tableView',
  'tableExit',
];

/** Parses a frame received from the server. Returns `null` for anything that is not a server message. */
export function parseServerMessage(raw: string): ServerMessage | null {
  const message = parseMessage(raw);
  return message !== null && (SERVER_TYPES as readonly string[]).includes(message.type)
    ? (message as ServerMessage)
    : null;
}
