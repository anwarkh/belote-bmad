import { useEffect, useRef, useState } from 'react';
import { connection } from '../connection';
import { REJECTION_TEXT } from '../labels';
import { navigate } from '../router';
import { useStore } from '../store';

/** Home: create a table, then go to its link. */
export function HomeScreen() {
  const connected = useStore((state) => state.connectionStatus === 'connected');
  const pending = useRef<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(
    () =>
      connection.subscribe((event) => {
        if (event.cmdId !== pending.current) return;
        pending.current = null;
        if (event.type === 'tableCreated') navigate(`/t/${event.tableId}`);
        else setError(REJECTION_TEXT[event.code]);
      }),
    [],
  );

  function create() {
    setError(null);
    pending.current = connection.send({ type: 'createTable' });
  }

  return (
    <section className="panel">
      <h2>Bienvenue</h2>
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
