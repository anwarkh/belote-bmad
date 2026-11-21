import { useEffect, useState } from 'react';
import { parseServerMessage, type ClientMessage } from './protocol';

type Status = 'connecting' | 'connected' | 'disconnected';

const LABELS: Record<Status, string> = {
  connecting: 'connexion…',
  connected: 'connecté',
  disconnected: 'déconnecté',
};

/**
 * Provisional page for the tracer bullet: one socket, sends `hello`, shows « connecté » on `welcome`.
 * Story 6 replaces this with `connection.ts` and the single store (AD-15).
 */
export function App() {
  const [status, setStatus] = useState<Status>('connecting');

  useEffect(() => {
    const scheme = window.location.protocol === 'https:' ? 'wss' : 'ws';
    const socket = new WebSocket(`${scheme}://${window.location.host}/ws`);

    socket.onopen = () => {
      const hello: ClientMessage = { type: 'hello', pseudo: 'invité', watchSeats: [] };
      socket.send(JSON.stringify(hello));
    };
    socket.onmessage = (event) => {
      const message = parseServerMessage(String(event.data));
      if (message?.type === 'welcome') {
        setStatus('connected');
      }
    };
    socket.onclose = () => setStatus('disconnected');

    return () => socket.close();
  }, []);

  return (
    <main>
      <h1>Belote contrée</h1>
      <p role="status">{LABELS[status]}</p>
    </main>
  );
}
