import { useState, type FormEvent } from 'react';
import { connection } from '../connection';

/** First visit, or a pseudo held by someone else: the pseudo is typed here, then the connection starts. */
export function PseudoScreen({ taken }: { taken: boolean }) {
  const [pseudo, setPseudo] = useState('');

  function submit(event: FormEvent) {
    event.preventDefault();
    if (pseudo.trim()) connection.start(pseudo);
  }

  return (
    <form className="panel" onSubmit={submit}>
      <h2>Choisissez un pseudo</h2>
      <label htmlFor="pseudo">Pseudo</label>
      <input
        id="pseudo"
        value={pseudo}
        onChange={(event) => setPseudo(event.target.value)}
        maxLength={40}
        autoComplete="nickname"
        autoFocus
        aria-invalid={taken}
        aria-describedby={taken ? 'pseudo-error' : undefined}
      />
      {taken && (
        <p id="pseudo-error" className="error" role="alert">
          pseudo déjà pris
        </p>
      )}
      <button type="submit" className="primary" disabled={!pseudo.trim()}>
        Entrer
      </button>
    </form>
  );
}
