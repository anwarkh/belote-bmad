import { useEffect, useRef, useState } from 'react';
import { connection } from '../connection';
import { REJECTION_TEXT, RETURN_TO_TABLE, SEATED_HOME_TEXT } from '../labels';
import { isTestMode, navigate } from '../router';
import { store, useStore } from '../store';

/**
 * Home: create a table, then go to its link. A session seated at a table is offered to go back to it instead
 * (entry 7). Shows the notice of a table that sent the player here. At the hidden address `/?test`, the same button
 * creates a test table (entry 9, FR-42): nothing on screen says so or links there.
 */
export function HomeScreen() {
  const connected = useStore((state) => state.connectionStatus === 'connected');
  const notice = useStore((state) => state.notice);
  const seatedTableId = useStore((state) => state.seatedTableId);
  const pending = useRef<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [shown, setShown] = useState<string | null>(null);

  // The notice is read once: kept here, cleared from the store.
  useEffect(() => {
    if (notice !== null) {
      setShown(notice);
      store.setNotice(null);
    }
  }, [notice]);

  useEffect(
    () =>
      connection.subscribe((event) => {
        if (event.type === 'tableExit' || event.cmdId !== pending.current) return;
        pending.current = null;
        if (event.type === 'tableCreated') navigate(`/t/${event.tableId}`);
        else if (event.code !== 'ALREADY_SEATED') setError(REJECTION_TEXT[event.code]);
        // ALREADY_SEATED names the session's table: the return button replaces the create button.
      }),
    [],
  );

  function create() {
    setError(null);
    setShown(null);
    pending.current = connection.send(
      isTestMode(window.location.search) ? { type: 'createTable', test: true } : { type: 'createTable' },
    );
  }

  return (
    <section className="panel">
      <h2>Bienvenue</h2>
      {shown && (
        <p className="notice" role="status">
          {shown}
        </p>
      )}
      {seatedTableId !== null ? (
        <>
          <p>{SEATED_HOME_TEXT}</p>
          <button type="button" className="primary" onClick={() => navigate(`/t/${seatedTableId}`)}>
            {RETURN_TO_TABLE}
          </button>
        </>
      ) : (
        <>
          <p>Créez une table, puis envoyez son lien aux trois autres joueurs.</p>
          <button type="button" className="primary" onClick={create} disabled={!connected}>
            Créer une table
          </button>
        </>
      )}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
    </section>
  );
}
