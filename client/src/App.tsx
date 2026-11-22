import { useStore, type ConnectionStatus } from './store';

const LABELS: Record<ConnectionStatus, string> = {
  connecting: 'connexion…',
  connected: 'connecté',
  lost: 'connexion perdue, reconnexion…',
  rejected: 'pseudo déjà pris',
};

/** Shows the connection status from the single store (AD-15). The socket lives in `connection.ts`. */
export function App() {
  const status = useStore((state) => state.connectionStatus);

  return (
    <main>
      <h1>Belote contrée</h1>
      <p role="status">{LABELS[status]}</p>
    </main>
  );
}
