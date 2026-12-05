import { tableIdOf, usePath } from './router';
import { HomeScreen } from './screens/HomeScreen';
import { PseudoScreen } from './screens/PseudoScreen';
import { TableScreen } from './screens/TableScreen';
import { useStore, type ConnectionStatus } from './store';

const LABELS: Record<ConnectionStatus, string> = {
  needsPseudo: '',
  connecting: 'connexion…',
  connected: 'connecté',
  lost: 'connexion perdue, reconnexion…',
  rejected: 'pseudo déjà pris',
};

/**
 * Routes by hand on `location.pathname`: the pseudo screen first when no pseudo is known or it is taken, then the
 * home screen on `/` and a table on `/t/{tableId}`. Screens read the single store and send through `connection.ts`
 * (AD-15).
 */
export function App() {
  const status = useStore((state) => state.connectionStatus);
  const path = usePath();
  const tableId = tableIdOf(path);

  return (
    <main>
      <header className="app-header">
        <h1>
          <a href="/">Belote contrée</a>
        </h1>
        {status !== 'needsPseudo' && status !== 'rejected' && (
          <p role="status" className={`status status-${status}`}>
            {LABELS[status]}
          </p>
        )}
      </header>
      {status === 'needsPseudo' || status === 'rejected' ? (
        <PseudoScreen taken={status === 'rejected'} />
      ) : tableId !== null ? (
        <TableScreen key={tableId} tableId={tableId} />
      ) : (
        <HomeScreen />
      )}
    </main>
  );
}
