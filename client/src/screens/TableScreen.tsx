import { useEffect, useState } from 'react';
import { connection } from '../connection';
import { REJECTION_TEXT, SEAT_NAMES } from '../labels';
import { navigate } from '../router';
import { store, useStore } from '../store';
import type { CommandInput, RejectionCode, TableView } from '../protocol';
import { GameScreen } from './GameScreen';

/**
 * A table, opened by its link (`/t/{tableId}`): `openTable` on each (re)connection, then the seats and Prêt until the
 * game starts, then the game screen of this session's seat.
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
        // PAUSED is no player error: the table is showing the end of a deal, so no text.
        if (event.type === 'rejected' && event.code !== 'PAUSED') setRefusal(event.code);
      }),
    [],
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
        {refusal === 'UNKNOWN_TABLE' ? (
          <>
            {error}
            <button type="button" onClick={() => navigate('/')}>
              Retour à l'accueil
            </button>
          </>
        ) : (
          <p>Ouverture de la table…</p>
        )}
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
            {seat === mySeat && !ready && (
              <button type="button" className="primary" onClick={() => act({ type: 'setReady', tableId, seat })}>
                Prêt
              </button>
            )}
          </li>
        ))}
      </ul>
      <p className="hint">
        {mySeat === undefined
          ? 'Choisissez un siège libre.'
          : 'La partie commence quand les quatre joueurs sont assis et prêts.'}
      </p>
      {error}
    </section>
  );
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
