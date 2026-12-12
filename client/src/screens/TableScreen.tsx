import { useEffect, useState } from 'react';
import { connection } from '../connection';
import { EXIT_TEXT, REJECTION_TEXT, SEAT_NAMES, SENDS_HOME } from '../labels';
import { navigate } from '../router';
import { store, useStore } from '../store';
import type { CommandInput, RejectionCode, TableView } from '../protocol';
import { GameScreen } from './GameScreen';

/**
 * A table, opened by its link (`/t/{tableId}`): `openTable` on each (re)connection, then the seats and Prêt until the
 * game starts, then the game screen of this session's seat. Before the game a seated player may move to a free seat or
 * leave. A `tableExit`, or a link refused as full or unknown, sends the player home with a notice (entry 6).
 */
export function TableScreen({ tableId }: { tableId: string }) {
  const connected = useStore((state) => state.connectionStatus === 'connected');
  const tableViews = useStore((state) => state.tableViews);
  const watcherView = useStore((state) => state.watcherView);
  const [refusal, setRefusal] = useState<RejectionCode | null>(null);

  useEffect(() => {
    if (connected) connection.send({ type: 'openTable', tableId });
  }, [connected, tableId]);

  useEffect(() => () => store.clearTableViews(), [tableId]);

  useEffect(
    () =>
      connection.subscribe((event) => {
        if (event.type === 'tableExit') {
          if (event.tableId === tableId) goHome(EXIT_TEXT[event.reason]);
        } else if (event.type === 'rejected') {
          if (SENDS_HOME.includes(event.code)) goHome(REJECTION_TEXT[event.code]);
          // PAUSED is no player error: the table is showing the end of a deal, so no text.
          else if (event.code !== 'PAUSED') setRefusal(event.code);
        }
      }),
    [tableId],
  );

  const seatView = Object.values(tableViews).find((view) => view?.tableId === tableId);
  const view: TableView | undefined = seatView ?? (watcherView?.tableId === tableId ? watcherView : undefined);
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
    return <GameScreen view={view} seat={view.seat} game={view.game} error={error} onAction={() => setRefusal(null)} />;
  }

  const mySeat = view.seat;
  function act(command: CommandInput) {
    setRefusal(null);
    connection.send(command);
  }

  return (
    <section className="panel">
      <h2>Table</h2>
      <ShareLink />
      <ul className="seats">
        {view.seats.map(({ seat, pseudo, ready }) => (
          <li key={seat} className={seat === mySeat ? 'seat seat-mine' : 'seat'}>
            <span className="seat-name">{SEAT_NAMES[seat]}</span>
            <span className="seat-pseudo">{pseudo ?? 'libre'}</span>
            <span className="seat-state">{pseudo === undefined ? '' : ready ? 'prêt' : 'pas prêt'}</span>
            {pseudo === undefined && mySeat === undefined && (
              <button type="button" onClick={() => act({ type: 'takeSeat', tableId, seat })}>
                S'asseoir
              </button>
            )}
            {pseudo === undefined && mySeat !== undefined && (
              <button type="button" onClick={() => act({ type: 'changeSeat', tableId, seat: mySeat, to: seat })}>
                S'asseoir ici
              </button>
            )}
            {seat === mySeat && (
              <span className="seat-actions">
                {!ready && (
                  <button type="button" className="primary" onClick={() => act({ type: 'setReady', tableId, seat })}>
                    Prêt
                  </button>
                )}
                <button type="button" onClick={() => act({ type: 'leaveTable', tableId, seat })}>
                  Quitter la table
                </button>
              </span>
            )}
          </li>
        ))}
      </ul>
      <p className="hint">
        {mySeat === undefined
          ? 'Choisissez un siège libre.'
          : 'La partie commence quand les quatre joueurs sont assis et prêts. ' +
            'Avant, vous pouvez changer de siège ou quitter la table.'}
      </p>
      {error}
    </section>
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
