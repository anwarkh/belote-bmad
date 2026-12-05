import { cardName, cardSuit, rankLabel, SUIT_SYMBOLS } from '../labels';

type CardProps = {
  card: string;
  /** When given, the card is a button, enabled iff `onPlay` is set. */
  playable?: boolean;
  onPlay?: () => void;
};

/** One card face: rank and suit symbol, red for hearts and diamonds. */
export function Card({ card, playable, onPlay }: CardProps) {
  const suit = cardSuit(card);
  const face = (
    <>
      <span className="card-rank">{rankLabel(card)}</span>
      <span className="card-suit">{SUIT_SYMBOLS[suit]}</span>
    </>
  );
  const className = `card ${suit === 'H' || suit === 'D' ? 'card-red' : 'card-black'}`;
  if (playable === undefined) {
    return (
      <span className={className} role="img" aria-label={cardName(card)}>
        {face}
      </span>
    );
  }
  return (
    <button
      type="button"
      className={`${className} card-button`}
      disabled={!playable}
      onClick={onPlay}
      aria-label={cardName(card)}
    >
      {face}
    </button>
  );
}
