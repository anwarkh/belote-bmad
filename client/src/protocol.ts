// Protocol messages (AD-6). Every type here has a fixture in protocol/fixtures/. Literal unions, no `enum`.

export type Seat = 'N' | 'E' | 'S' | 'W';

export type Hello = {
  type: 'hello';
  pseudo: string;
  sessionToken?: string;
  watchSeats: Seat[];
};

export type Welcome = {
  type: 'welcome';
  sessionToken: string;
};

export type Ping = {
  type: 'ping';
};

export type RejectionCode = 'BAD_MESSAGE' | 'PSEUDO_TAKEN';

export type Rejected = {
  type: 'rejected';
  cmdId?: string;
  code: RejectionCode;
};

export type ClientMessage = Hello | Ping;
export type ServerMessage = Welcome | Ping | Rejected;
export type Message = ClientMessage | ServerMessage;

const SEATS: readonly Seat[] = ['N', 'E', 'S', 'W'];
const REJECTION_CODES: readonly RejectionCode[] = ['BAD_MESSAGE', 'PSEUDO_TAKEN'];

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
  switch (data.type) {
    case 'hello': {
      const { pseudo, sessionToken, watchSeats } = data;
      if (typeof pseudo !== 'string' || !isOptionalString(sessionToken)) return null;
      if (!Array.isArray(watchSeats) || !watchSeats.every(isSeat)) return null;
      return sessionToken === undefined
        ? { type: 'hello', pseudo, watchSeats }
        : { type: 'hello', pseudo, sessionToken, watchSeats };
    }
    case 'welcome':
      return typeof data.sessionToken === 'string' ? { type: 'welcome', sessionToken: data.sessionToken } : null;
    case 'ping':
      return { type: 'ping' };
    case 'rejected': {
      const { cmdId, code } = data;
      if (!isRejectionCode(code) || !isOptionalString(cmdId)) return null;
      return cmdId === undefined ? { type: 'rejected', code } : { type: 'rejected', cmdId, code };
    }
    default:
      return null;
  }
}

/** Parses a frame received from the server. Returns `null` for anything that is not a server message. */
export function parseServerMessage(raw: string): ServerMessage | null {
  const message = parseMessage(raw);
  return message === null || message.type === 'hello' ? null : message;
}
