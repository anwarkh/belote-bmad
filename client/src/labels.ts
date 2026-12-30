// French UI text (NFR-6). Display only: no rule of the game lives here (AD-2).
import type {
  DealResult,
  DeclarationKind,
  Declared,
  ExitReason,
  LegalAction,
  Level,
  Line,
  RejectionCode,
  Seat,
  Suit,
} from './protocol';

export const SEAT_NAMES: Record<Seat, string> = { N: 'Nord', E: 'Est', S: 'Sud', W: 'Ouest' };

export const SUIT_SYMBOLS: Record<Suit, string> = { S: '♠', H: '♥', D: '♦', C: '♣' };
export const SUIT_NAMES: Record<Suit, string> = { S: 'pique', H: 'cœur', D: 'carreau', C: 'trèfle' };

const RANK_LABELS: Record<string, string> = { '7': '7', '8': '8', '9': '9', T: '10', J: 'V', Q: 'D', K: 'R', A: 'A' };
const RANK_NAMES: Record<string, string> = {
  '7': 'sept',
  '8': 'huit',
  '9': 'neuf',
  T: 'dix',
  J: 'valet',
  Q: 'dame',
  K: 'roi',
  A: 'as',
};

export const REJECTION_TEXT: Record<RejectionCode, string> = {
  BAD_MESSAGE: 'Message refusé par le serveur.',
  PSEUDO_TAKEN: 'Pseudo déjà pris.',
  UNKNOWN_TABLE: "Cette table n'existe pas ou plus.",
  SEAT_TAKEN: 'Ce siège est déjà pris.',
  ALREADY_SEATED: 'Vous êtes déjà assis à une table.',
  NOT_YOUR_SEAT: "Ce siège n'est pas le vôtre.",
  GAME_STARTED: 'La partie a déjà commencé.',
  NO_GAME: "La partie n'a pas commencé.",
  NOT_YOUR_TURN: "Ce n'est pas votre tour.",
  ILLEGAL_BID: 'Enchère impossible.',
  ILLEGAL_CARD: 'Carte impossible.',
  ILLEGAL_DECLARATION: 'Annonce impossible.',
  WRONG_PHASE: 'Action impossible maintenant.',
  GAME_OVER: 'La partie est terminée.',
  // Not a player error: the table is showing the end of a deal. Never shown (TableScreen skips it).
  PAUSED: '',
  TABLE_FULL: 'Cette table est complète.',
};

/** The home notice after a `tableExit` (entries 5 and 6). */
export const EXIT_TEXT: Record<ExitReason, string> = {
  LEFT: 'Vous avez quitté la table.',
  CLOSED: 'La table a été fermée : tous ses joueurs sont partis.',
  CANCELLED: 'La partie a été annulée : plus personne ne jouait.',
};

/** The home screen of a session seated at a table (entry 7): its text, and the button back to that table. */
export const SEATED_HOME_TEXT = 'Vous êtes assis à une table.';
export const RETURN_TO_TABLE = 'Retourner à votre table';

/** Test mode (entry 9): the seat switcher's label, and the button that takes one more free seat. */
export const PLAY_AS = 'Jouer :';
export const TAKE_SEAT = "S'asseoir";
/** Test mode (entry 9): a held seat is freed with this button; the hint before the game says how seats are held. */
export const LEAVE_TEST_SEAT = 'Quitter ce siège';
export const TEST_SEATED_HINT =
  'La partie commence quand les quatre sièges sont pris et prêts. ' +
  "Avant, « S'asseoir » ajoute un siège libre et « Quitter ce siège » en libère un.";

/** Refusals that send the player home with their text: the table is full, or gone (entry 6). */
export const SENDS_HOME: readonly RejectionCode[] = ['TABLE_FULL', 'UNKNOWN_TABLE'];

const LINE_TEXT: Record<Line, string> = {
  SIMPLE_MADE: 'Contrat réussi',
  SIMPLE_FAILED: 'Contrat chuté',
  DOUBLED_MADE: 'Contrat contré réussi',
  DOUBLED_FAILED: 'Contrat contré chuté',
  REDOUBLED_MADE: 'Contrat surcontré réussi',
  REDOUBLED_FAILED: 'Contrat surcontré chuté',
  CAPOT_MADE: 'Capot réussi',
  CAPOT_FAILED: 'Capot chuté',
  UNANNOUNCED_CAPOT: 'Capot non annoncé',
};

export function lineText(result: DealResult): string {
  return LINE_TEXT[result.line];
}

export function rankLabel(card: string): string {
  return RANK_LABELS[card[0]] ?? card[0];
}

export function cardSuit(card: string): Suit {
  return card[1] as Suit;
}

/** Accessible name of a card, e.g. « valet de cœur ». */
export function cardName(card: string): string {
  return `${RANK_NAMES[card[0]] ?? card[0]} de ${SUIT_NAMES[cardSuit(card)]}`;
}

export function bidValueLabel(value: number): string {
  return value === 250 ? 'Capot' : String(value);
}

/** The contract level after the value: nothing for a simple contract. */
export function levelText(level: Level): string {
  switch (level) {
    case 'SIMPLE':
      return '';
    case 'DOUBLED':
      return 'contré';
    case 'REDOUBLED':
      return 'surcontré';
  }
}

export const DECLARATION_TEXT: Record<DeclarationKind, string> = { BELOTE: 'Belote', REBELOTE: 'Rebelote' };

/** A declaring card's button, e.g. « Belote — R♥ ». Names what the server offers, never computes it (AD-2). */
export function declarationButtonText(card: string, declaration: DeclarationKind): string {
  return `${DECLARATION_TEXT[declaration]} — ${rankLabel(card)}${SUIT_SYMBOLS[cardSuit(card)]}`;
}

/**
 * The mark beside a seat's name from the deal's declarations: « Belote-rebelote » once both are declared, else the
 * one declared; `undefined` when the seat declared nothing.
 */
export function declarationMark(seat: Seat, declarations: Declared[]): string | undefined {
  const kinds = declarations.filter((d) => d.seat === seat).map((d) => d.declaration);
  if (kinds.includes('BELOTE') && kinds.includes('REBELOTE')) return 'Belote-rebelote';
  return kinds.length > 0 ? DECLARATION_TEXT[kinds[0]] : undefined;
}

export function actionText(seat: Seat, action: LegalAction): string {
  switch (action.kind) {
    case 'pass':
      return `${SEAT_NAMES[seat]} passe`;
    case 'bid':
      return `${SEAT_NAMES[seat]} annonce ${bidValueLabel(action.value)} ${SUIT_SYMBOLS[action.trump]}`;
    case 'double':
      return `${SEAT_NAMES[seat]} contre`;
    case 'redouble':
      return `${SEAT_NAMES[seat]} surcontre`;
    case 'playCard':
      return action.declaration === undefined
        ? `${SEAT_NAMES[seat]} joue ${cardName(action.card)}`
        : `${SEAT_NAMES[seat]} joue ${cardName(action.card)} — ${DECLARATION_TEXT[action.declaration].toLowerCase()}`;
  }
}
