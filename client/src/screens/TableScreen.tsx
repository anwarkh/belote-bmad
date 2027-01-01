import { useEffect, useState } from 'react';
import { connection } from '../connection';
import { LEAVE_TEST_SEAT, PLAY_AS, REJECTION_TEXT, SEAT_NAMES, TAKE_SEAT, TEST_SEATED_HINT } from '../labels';
import { navigate } from '../router';
import { store, useStore } from '../store';
import { tableReaction } from '../tableReaction';
import { SEATS, type CommandInput, type RejectionCode, type Seat, type TableView } from '../protocol';
import { GameScreen } from './GameScreen';

/**
 * A table, opened by its link (`/t/{tableId}`): `openTable` on each (re)connection, then the seats and Prêt until the
 * game starts, then the game screen of this session's seat. Before the game a seated player may move to a free seat or
 * leave. A `tableExit`, or a link refused as full or unknown, sends the player home with a notice (entry 6).
 *
 * A test table (entry 9) lets the session hold several seats: every free seat offers « S'asseoir » (never « S'asseoir
 * ici »: no seat change there), each held seat its Prêt and « Quitter ce siège », and a « Jouer : » row picks the seat shown and played among the held ones. Switching is
 * local: the store already holds one view per held seat (AD-13).
 */
export function TableScreen({ tableId }: { tableId: string }) {
  const connected = useStore((state) => state.connectionStatus === 'connected');
  const tableViews = useStore((state) => state.tableViews);
  const watcherView = useStore((state) => state.watcherView);
  const [refusal, setRefusal] = useState<RejectionCode | null>(null);
  const [picked, setPicked] = useState<Seat | null>(null);

  useEffect(() => {
    if (connected) connection.send({ type: 'openTable', tableId });
  }, [connected, tableId]);

  useEffect(() => () => store.clearTableViews(), [tableId]);

  useEffect(
    () =>
      connection.subscribe((event) => {
        const reaction = tableReaction(event, tableId);
        if (reaction === null) return;
        if ('home' in reaction) goHome(reaction.home);
        else setRefusal(reaction.refusal);
      }),
    [tableId],
  );

  const held = SEATS.filter((seat) => tableViews[seat]?.tableId === tableId);
  const shownSeat = picked !== null && held.includes(picked) ? picked : held[0];
  const seatView = shownSeat === undefined ? undefined : tableViews[shownSeat];
  const view: TableView | undefined = seatView ?? (watcherView?.tableId === tableId ? watcherView : undefined);
  const test = view?.test === true;
  const switcher = test && held.length > 0 && (
    <SeatSwitcher held={held} shown={shownSeat} onPick={(seat) => {
      setRefusal(null);
      setPicked(seat);
    }} />
  );
  const error = refusal && (
    <p className="error" role="alert">
      {REJECTION_TEXT[refusal]}
    </p>
  );

  if (view === undefined) {
    return (
      <section className="panel">
        <p>Ouverture de la table…</p>
      </section>
    );
  }

  if (view.seat !== undefined && view.game !== undefined) {
    return (
      <>
        {switcher}
        <GameScreen
          key={view.seat}
          view={view}
          seat={view.seat}
          game={view.game}
          error={error}
          onAction={() => setRefusal(null)}
        />
      </>
    );
  }

  const mySeat = view.seat;
  const mine = (seat: Seat) => (test ? held.includes(seat) : seat === mySeat);
  function act(command: CommandInput) {
    setRefusal(null);
    connection.send(command);
  }

  return (
    <section className="panel">
      <h2>Table</h2>
      <ShareLink />
      {switcher}
      <ul className="seats">
        {view.seats.map(({ seat, pseudo, ready }) => (
          <li key={seat} className={mine(seat) ? 'seat seat-mine' : 'seat'}>
            <span className="seat-name">{SEAT_NAMES[seat]}</span>
            <span className="seat-pseudo">{pseudo ?? 'libre'}</span>
            <span className="seat-state">{pseudo === undefined ? '' : ready ? 'prêt' : 'pas prêt'}</span>
            {pseudo === undefined && (mySeat === undefined || test) && (
              <button type="button" onClick={() => act({ type: 'takeSeat', tableId, seat })}>
                {TAKE_SEAT}
              </button>
            )}
            {pseudo === undefined && mySeat !== undefined && !test && (
              <button type="button" onClick={() => act({ type: 'changeSeat', tableId, seat: mySeat, to: seat })}>
                S'asseoir ici
              </button>
            )}
            {mine(seat) && (
              <span className="seat-actions">
                {!ready && (
                  <button type="button" className="primary" onClick={() => act({ type: 'setReady', tableId, seat })}>
                    Prêt
                  </button>
                )}
                <button type="button" onClick={() => act({ type: 'leaveTable', tableId, seat })}>
                  {test ? LEAVE_TEST_SEAT : 'Quitter la table'}
                </button>
              </span>
            )}
          </li>
        ))}
      </ul>
      <p className="hint">
        {mySeat === undefined
          ? 'Choisissez un siège libre.'
          : test
          ? TEST_SEATED_HINT
          : 'La partie commence quand les quatre joueurs sont assis et prêts. ' +
            'Avant, vous pouvez changer de siège ou quitter la table.'}
      </p>
      {error}
    </section>
  );
}

/** Test mode (entry 9): « Jouer : N E S W », the held seats enabled, the shown one pressed. */
function SeatSwitcher({ held, shown, onPick }: { held: Seat[]; shown: Seat | undefined; onPick: (seat: Seat) => void }) {
  return (
    <div className="seat-switcher" role="group" aria-label={PLAY_AS}>
      <span>{PLAY_AS}</span>
      {SEATS.map((seat) => (
        <button
          key={seat}
          type="button"
          aria-pressed={seat === shown}
          aria-label={SEAT_NAMES[seat]}
          disabled={!held.includes(seat)}
          onClick={() => onPick(seat)}
        >
          {seat}
        </button>
      ))}
    </div>
  );
}

/** Back to the home screen, which shows `notice` once. */
function goHome(notice: string) {
  store.setNotice(notice);
  navigate('/');
}

/** The table link, to send to the other players. */
function ShareLink() {
  const [copied, setCopied] = useState(false);
  const url = window.location.href;

  async function copy() {
    try {
      await navigator.clipboard.writeText(url);
      setCopied(true);
    } catch {
      setCopied(false);
    }
  }

  return (
    <div className="share">
      <label htmlFor="table-link">Lien de la table</label>
      <div className="share-row">
        <input id="table-link" readOnly value={url} onFocus={(event) => event.target.select()} />
        <button type="button" onClick={copy}>
          {copied ? 'Copié' : 'Copier'}
        </button>
      </div>
    </div>
  );
}
