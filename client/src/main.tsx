import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { App } from './App';
import { connection } from './connection';
import './styles.css';

// Started once, outside React: StrictMode's double effects cannot open a second socket. Without a stored pseudo it
// only sets `needsPseudo`, and the pseudo screen starts it.
connection.start();

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
);
