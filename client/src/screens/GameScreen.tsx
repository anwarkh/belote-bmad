import { useEffect, useState, type ReactNode } from 'react';
import { connection } from '../connection';
import {
  actionText,
  bidValueLabel,
  cardName,
  DECLARATION_TEXT,
  declarationButtonText,
  declarationMark,
  levelText,
  lineText,
  SEAT_NAMES,
  SUIT_NAMES,
  SUIT_SYMBOLS,
} from '../labels';
import type { Game, LegalAction, Seat, Suit, TableView, TrickInfo } from '../protocol';
import { SUITS } from '../protocol';
import { Card } from './Card';

/** Seats around the table as seen from `seat` (display only): turn order N → W → S → E is counter-clockwise. */
const NEXT: Record<Seat, Seat> = { N: 'W', W: 'S', S: 'E', E: 'N' };

/** Display order of a hand: suits alternating colours, ranks from 7 to ace. Not a rule: the server judges. */
const SUIT_ORDER: Suit[] = ['S', 'H', 'C', 'D'];
const RANK_ORDER = '789TJQKA';

function sortHand(hand: string[]): string[] {
  return [...hand].sort(
    (a, b) =>
      SUIT_ORDER.indexOf(a[1] as Suit) - SUIT_ORDER.indexOf(b[1] as Suit) ||
      RANK_ORDER.indexOf(a[0]) - RANK_ORDER.indexOf(b[0]),
  );
}

/** How often the countdowns are redrawn. Display only: the server alone owns the time (AD-5). */
const COUNTDOWN_TICK_MS = 250;

/**
 * Each acting seat's remaining turn time, in whole seconds, counted down from the moment `view` was received. The
 * view carries remaining times only (`turnRemainingMs`), never a date.
 */
function useCountdown(view: TableView, game: Game): Partial<Record<Seat, number>> {
  const [received, setReceived] = useState(() => ({ view, at: Date.now() }));
  if (received.view !== view) {
    setReceived({ view, at: Date.now() }); // a new view restarts the countdown from its own remaining times
  }
  const [now, setNow] = useState(() => Date.now());
  const counting = game.turnRemainingMs !== undefined;
  useEffect(() => {
    if (!counting) return;
    const timer = setInterval(() => setNow(Date.now()), COUNTDOWN_TICK_MS);
    return () => clearInterval(timer);
  }, [counting]);

  const elapsed = Math.max(0, now - received.at);
  const seconds: Partial<Record<Seat, number>> = {};
  for (const [seat, ms] of Object.entries(game.turnRemainingMs ?? {}) as [Seat, number][]) {
    seconds[seat] = Math.ceil(Math.max(0, ms - elapsed) / 1000);
  }
  return seconds;
}

type GameScreenProps = {
  view: TableView;
  seat: Seat;
  game: Game;
  error: ReactNode;
  onAction: () => void;
};

/**
 * One seat's game. Every button is one entry of `legalActions` (AD-2): the client computes no legality, it only
 * groups the legal bids by trump. A card that may be declared is offered twice: the card itself plays it plain, a
 * separate button above the hand plays it with its declaration.
 */
export function GameScreen({ view, seat, game, error, onAction }: GameScreenProps) {
  const pseudo = (s: Seat) => view.seats.find((info) => info.seat === s)?.pseudo ?? SEAT_NAMES[s];
  const right = NEXT[seat];
  const top = NEXT[right];
  const left = NEXT[top];
  const myTurn = game.legalActions.length > 0;
  const countdown = useCountdown(view, game);

  function send(action: LegalAction) {
    onAction();
    const base = { tableId: view.tableId, seat };
    switch (action.kind) {
      case 'pass':
        connection.send({ type: 'pass', ...base });
        return;
      case 'bid':
        connection.send({ type: 'placeBid', ...base, value: action.value, trump: action.trump });
        return;
      case 'double':
        connection.send({ type: 'double', ...base });
        return;
      case 'redouble':
        connection.send({ type: 'redouble', ...base });
        return;
      case 'playCard':
        connection.send(
          action.declaration === undefined
            ? { type: 'playCard', ...base, card: action.card }
            : { type: 'playCard', ...base, card: action.card, declaration: action.declaration },
        );
        return;
    }
  }

  const playable = new Set(
    game.legalActions.flatMap((a) => (a.kind === 'playCard' && a.declaration === undefined ? [a.card] : [])),
  );
  const declaring = game.legalActions.flatMap((a) =>
    a.kind === 'playCard' && a.declaration !== undefined ? [{ ...a, declaration: a.declaration }] : [],
  );
  // The trick in progress; with none, the last complete trick, which the eighth is during the trick pause.
  const shownTrick =
    game.currentTrick ?? (game.phase === 'PLAYING' || game.pause === 'trick' ? game.recent.lastTrick : undefined);
  const trickIsLast = game.currentTrick === undefined && shownTrick !== undefined;
  const nsMine = seat === 'N' || seat === 'S';
  const over = game.phase === 'GAME_OVER' && game.pause === undefined;

  return (
    <section className="game">
      <header className="game-info">
        <div>
          {game.contract ? (
            <>
              Contrat : <strong>{bidValueLabel(game.contract.value)}</strong>{' '}
              <Trump suit={game.contract.trump} />
              {game.contract.level !== 'SIMPLE' && <strong className="level"> {levelText(game.contract.level)}</strong>}{' '}
              par {pseudo(game.contract.taker)}
            </>
          ) : (
            'Enchères'
          )}
        </div>
        <div className="score">
          <span>
            Nord-Sud{nsMine ? ' (vous)' : ''} : <strong>{game.score.ns}</strong>
          </span>
          <span>
            Est-Ouest{nsMine ? '' : ' (vous)'} : <strong>{game.score.ew}</strong>
          </span>
        </div>
      </header>

      {over ? (
        <GameOver game={game} nsMine={nsMine} />
      ) : (
        <div className="board">
          <SeatSpot
            className="spot-top"
            name={pseudo(top)}
            seat={top}
            game={game}
            trick={shownTrick}
            seconds={countdown[top]}
          />
          <SeatSpot
            className="spot-left"
            name={pseudo(left)}
            seat={left}
            game={game}
            trick={shownTrick}
            seconds={countdown[left]}
          />
          <div className="spot-center">
            {trickIsLast ? 'dernier pli' : game.phase === 'BIDDING' ? <Bids game={game} /> : null}
          </div>
          <SeatSpot
            className="spot-right"
            name={pseudo(right)}
            seat={right}
            game={game}
            trick={shownTrick}
            seconds={countdown[right]}
          />
          <SeatSpot
            className="spot-bottom"
            name={`${pseudo(seat)} (vous)`}
            seat={seat}
            game={game}
            trick={shownTrick}
            seconds={countdown[seat]}
          />
        </div>
      )}

      {game.phase === 'PLAYING' && game.recent.lastTrick && (
        <LastTrick trick={game.recent.lastTrick} pseudo={pseudo} />
      )}

      <p className="turn" role="status">
        {statusText(game, myTurn, pseudo)}
        {game.recent.lastMove && (
          <span className="last-move">
            {' '}
            — {actionText(game.recent.lastMove.seat, game.recent.lastMove.action)}
            {game.recent.lastMove.auto && <span className="auto-move"> (auto)</span>}
          </span>
        )}
      </p>
      {error}

      {game.phase === 'BIDDING' && myTurn && <BidPanel legal={game.legalActions} onSend={send} />}
      {game.recent.dealResult && (game.pause === 'dealScore' || over) && <DealScore game={game} pseudo={pseudo} />}

      {declaring.length > 0 && (
        <div className="declare-row" role="group" aria-label="Annonces">
          {declaring.map((action) => (
            <button
              key={`${action.card}-${action.declaration}`}
              type="button"
              className="declare-button"
              aria-label={`${DECLARATION_TEXT[action.declaration]} : jouer ${cardName(action.card)}`}
              onClick={() => send(action)}
            >
              {declarationButtonText(action.card, action.declaration)}
            </button>
          ))}
        </div>
      )}

      <div className="hand" aria-label="Votre main">
        {sortHand(game.hand).map((card) => (
          <Card
            key={card}
            card={card}
            playable={playable.has(card)}
            onPlay={playable.has(card) ? () => send({ kind: 'playCard', card }) : undefined}
          />
        ))}
      </div>
    </section>
  );
}

/** The status line: whose turn it is, or which part of the end of a deal or of the game is on show. */
function statusText(game: Game, myTurn: boolean, pseudo: (seat: Seat) => string): string {
  if (game.pause === 'trick') return 'Dernier pli de la donne';
  if (game.pause === 'dealScore') {
    return game.phase === 'GAME_OVER' ? 'Donne terminée' : 'Donne terminée — la suivante commence bientôt';
  }
  if (game.phase === 'GAME_OVER') return 'Partie terminée';
  if (game.phase === 'DEAL_OVER') return 'Donne terminée';
  const verb = game.phase === 'BIDDING' ? 'parler' : 'jouer';
  return myTurn ? `À vous de ${verb}` : `À ${game.toAct.map(pseudo).join(', ')} de ${verb}`;
}

function Trump({ suit }: { suit: Suit }) {
  return (
    <span className={suit === 'H' || suit === 'D' ? 'suit-red' : 'suit-black'} aria-label={SUIT_NAMES[suit]}>
      {SUIT_SYMBOLS[suit]}
    </span>
  );
}

type SeatSpotProps = {
  className: string;
  name: string;
  seat: Seat;
  game: Game;
  trick: TrickInfo | undefined;
  /** Remaining turn time in whole seconds, for a seat to act. */
  seconds: number | undefined;
};

function SeatSpot({ className, name, seat, game, trick, seconds }: SeatSpotProps) {
  const card = trick?.plays.find((play) => play.seat === seat)?.card;
  const toAct = game.toAct.includes(seat);
  const mark = declarationMark(seat, game.declarations);
  return (
    <div className={`spot ${className}${toAct ? ' spot-active' : ''}`}>
      <span className="spot-name">
        {name}
        {game.dealer === seat && <span className="badge"> donneur</span>}
        {mark && <span className="declaration-mark"> {mark}</span>}
      </span>
      {toAct && seconds !== undefined && (
        <span className={`spot-timer${seconds <= 5 ? ' spot-timer-low' : ''}`} role="timer" aria-label={seconds <= 1 ? `${seconds} seconde restante` : `${seconds} secondes restantes`}>
          {seconds} s
        </span>
      )}
      <span className="spot-card">{card ? <Card card={card} /> : <span className="card card-empty" />}</span>
    </div>
  );
}

function Bids({ game }: { game: Game }) {
  if (game.bids.length === 0) return <span>Aucune enchère</span>;
  return (
    <ol className="bids">
      {game.bids.map((bid, i) => (
        <li key={i}>
          {SEAT_NAMES[bid.seat]} : {bidValueLabel(bid.value)} <Trump suit={bid.trump} />
        </li>
      ))}
      {game.doubler && <li className="level">contré par {SEAT_NAMES[game.doubler]}</li>}
    </ol>
  );
}

/** Pass, double and redouble, then the legal bids grouped by trump: pick a trump, then a value. */
function BidPanel({ legal, onSend }: { legal: LegalAction[]; onSend: (action: LegalAction) => void }) {
  const bids = legal.flatMap((a) => (a.kind === 'bid' ? [a] : []));
  const trumps = SUITS.filter((s) => bids.some((b) => b.trump === s));
  const [chosen, setChosen] = useState<Suit | null>(null);
  const trump = chosen !== null && trumps.includes(chosen) ? chosen : null;
  const pass = legal.find((a) => a.kind === 'pass');
  const double = legal.find((a) => a.kind === 'double');
  const redouble = legal.find((a) => a.kind === 'redouble');

  return (
    <div className="bid-panel">
      <div className="bid-row">
        {pass && (
          <button type="button" onClick={() => onSend(pass)}>
            Passer
          </button>
        )}
        {double && (
          <button type="button" onClick={() => onSend(double)}>
            Contrer
          </button>
        )}
        {redouble && (
          <button type="button" onClick={() => onSend(redouble)}>
            Surcontrer
          </button>
        )}
      </div>
      {trumps.length > 0 && (
        <div className="bid-row" role="group" aria-label="Atout">
          {trumps.map((s) => (
            <button
              key={s}
              type="button"
              className={`suit-button ${s === 'H' || s === 'D' ? 'suit-red' : 'suit-black'}`}
              aria-pressed={s === trump}
              aria-label={SUIT_NAMES[s]}
              onClick={() => setChosen(s)}
            >
              {SUIT_SYMBOLS[s]}
            </button>
          ))}
        </div>
      )}
      {trump !== null && (
        <div className="bid-row" role="group" aria-label="Valeur">
          {bids
            .filter((b) => b.trump === trump)
            .map((b) => (
              <button key={b.value} type="button" onClick={() => onSend(b)}>
                {bidValueLabel(b.value)}
              </button>
            ))}
        </div>
      )}
    </div>
  );
}

/** The last complete trick, beside the trick in progress: four cards with their seat names, in play order. */
function LastTrick({ trick, pseudo }: { trick: TrickInfo; pseudo: (seat: Seat) => string }) {
  return (
    <div className="last-trick" role="region" aria-label="Dernier pli">
      <span className="last-trick-title">Dernier pli</span>
      <ol className="last-trick-plays">
        {trick.plays.map((play) => (
          <li key={play.seat}>
            <Card card={play.card} />
            <span className="last-trick-name">{pseudo(play.seat)}</span>
          </li>
        ))}
      </ol>
    </div>
  );
}

/** The end of the game: the winning team, the higher score (FR-16), and the final score. */
function GameOver({ game, nsMine }: { game: Game; nsMine: boolean }) {
  const nsWon = game.score.ns > game.score.ew;
  const youWon = nsWon === nsMine;
  return (
    <div className="game-over" role="region" aria-label="Fin de la partie">
      <h2>Partie terminée</h2>
      <p className="game-over-winner">
        Victoire de {nsWon ? 'Nord-Sud' : 'Est-Ouest'}
        {youWon ? ' (vous)' : ''}
      </p>
      <p className="game-over-score">
        Score final : Nord-Sud <strong>{game.score.ns}</strong> — Est-Ouest <strong>{game.score.ew}</strong>
      </p>
    </div>
  );
}

function DealScore({ game, pseudo }: { game: Game; pseudo: (seat: Seat) => string }) {
  const result = game.recent.dealResult!;
  return (
    <div className="deal-score" role="region" aria-label="Décompte de la donne">
      <h3>{lineText(result)}</h3>
      <p>
        Contrat {bidValueLabel(result.contract.value)} <Trump suit={result.contract.trump} /> de{' '}
        {pseudo(result.contract.taker)}
      </p>
      <table>
        <thead>
          <tr>
            <th scope="col" />
            <th scope="col">Nord-Sud</th>
            <th scope="col">Est-Ouest</th>
          </tr>
        </thead>
        <tbody>
          <tr>
            <th scope="row">Points des plis</th>
            <td>{result.ns.cardPoints}</td>
            <td>{result.ew.cardPoints}</td>
          </tr>
          <tr>
            <th scope="row">Belote</th>
            <td>{result.ns.belote}</td>
            <td>{result.ew.belote}</td>
          </tr>
          <tr>
            <th scope="row">Points marqués</th>
            <td>{result.ns.points}</td>
            <td>{result.ew.points}</td>
          </tr>
          <tr>
            <th scope="row">Score</th>
            <td>{game.score.ns}</td>
            <td>{game.score.ew}</td>
          </tr>
        </tbody>
      </table>
    </div>
  );
}
