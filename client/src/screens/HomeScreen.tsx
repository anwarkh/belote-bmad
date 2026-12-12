import { useEffect, useRef, useState } from 'react';
import { connection } from '../connection';
import { REJECTION_TEXT } from '../labels';
import { navigate } from '../router';
import { store, useStore } from '../store';

/** Home: create a table, then go to its link. Shows the notice of a table that sent the player here. */
export function HomeScreen() {
  const connected = useStore((state) => state.connectionStatus === 'connected');
  const notice = useStore((state) => state.notice);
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
        else setError(REJECTION_TEXT[event.code]); // ALREADY_SEATED: this session sits at a table already
      }),
    [],
  );

  function create() {
    setError(null);
    setShown(null);
    pending.current = connection.send({ type: 'createTable' });
  }

  return (
    <section className="panel">
      <h2>Bienvenue</h2>
      {shown && (
        <p className="notice" role="status">
          {shown}
        </p>
      )}
      <p>Créez une table, puis envoyez son lien aux trois autres joueurs.</p>
      <button type="button" className="primary" onClick={create} disabled={!connected}>
        Créer une table
      </button>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
    </section>
  );
}
