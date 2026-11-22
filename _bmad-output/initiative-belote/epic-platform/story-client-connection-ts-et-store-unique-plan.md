---
title: 'Client : connection.ts et store unique'
type: 'feature'
ticket: '6'
created: '2026-11-22'
status: 'built'
baseline_revision: '08ee3addbdcdc275f50c6d9bedbb672dd689e2c6'
route: 'full'
route_source: 'auto'
risk: 'medium'
review: 'quick'
review_source: 'pinned'
lenses_ran: ['quick']
review_loop_iteration: 0
context:
  - '{project-root}/_bmad-output/initiative-belote/architecture-belote-contree/architecture-belote-contree.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** The provisional `App.tsx` from story 2 opens its own socket. It always sends the pseudo `invité` with no token, never reconnects, and doesn't notice silence. Since story 5, a second tab gets `PSEUDO_TAKEN`. Every later screen needs one connection and one store.

**Approach:** `client/src/connection.ts` becomes the only owner of the WebSocket (AD-15, AD-9): `hello` with the stored token, a 1 s ping, an alert after 4 s without a message, and reconnection with the same token. A single `useSyncExternalStore` store holds `{ lobbyView, tableViews, connectionStatus }` and only accepts a view whose `version` is strictly greater. The page renders the connection status from the store.

## Boundaries & Constraints

**Always:**
- Only `connection.ts` creates or touches a `WebSocket`. React components read the store and never the socket.
- Messages are parsed with `parseServerMessage` from `protocol.ts`, and only fixture messages exist.
- The token and the pseudo live in `localStorage` under `belote.sessionToken` and `belote.pseudo`. The token is replaced when a `welcome` brings a different one.
- Timing values mirror the server's `Timing`: `HEARTBEAT_MS` 1 000, `DISCONNECT_MS` 4 000.
- TypeScript types are unions of literals, with no `enum`, and UI text is in French.
- WebSocket, timers and storage are injected, so tests drive them with a fake socket fed by the fixtures and Vitest fake timers.
- Decision: until the pseudo screen (epic 3), a first visit stores a provisional pseudo `invité-` plus 4 random base36 characters, so that two first-visit tabs don't collide.

**Never:**
- `lobbyView` or `tableView` messages, which have no fixture yet (epic 3). The store's view slots and their version rule exist, but nothing in the protocol fills them yet.
- A pseudo entry screen, the lobby or a table UI.
- Server changes.
- Any library beyond the current dependencies.

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| First visit | empty storage, socket opens | sends `hello` with a provisional pseudo and no token; on `welcome`, stores the token and pseudo, status `connected` | — |
| Return visit | stored token and pseudo | `hello` carries both | — |
| Heartbeat | connected | sends `ping` every 1 s | — |
| Silence | no message received for 4 s | status `lost` (alert shown), socket closed, reconnect | — |
| Socket closed | `close` event | status `lost`, reconnect | — |
| Reconnect | after a loss | new socket, `hello` with the same token; retry delays 1 s, 2 s, then 4 s at most, reset on `welcome` | — |
| Pseudo taken | `rejected PSEUDO_TAKEN` to `hello` | status `rejected`, no automatic retry | — |
| Stale view | view with `version` ≤ the held one | ignored, the store does not notify | — |
| Newer view | view with `version` > the held one (or none held) | replaced, subscribers notified | — |

</frozen-after-approval>

## Code Map

- `client/src/App.tsx` -- delete the socket code. It reads `connectionStatus` from the store and keeps the `role="status"` paragraph. Labels: `connecting` « connexion… », `connected` « connecté », `lost` « connexion perdue, reconnexion… », `rejected` « pseudo déjà pris ».
- `client/src/main.tsx` -- start the singleton connection once, outside React, so StrictMode's double effects don't open two sockets.
- `client/src/protocol.ts` -- reuse `parseServerMessage`, `ClientMessage` and `Seat`. Do not change it.
- `client/src/protocol.test.ts` -- the pattern to follow: fixtures read from `FIXTURES_DIR`, never copied.
- `client/vite.config.ts` -- the dev proxy `/ws` → 8080 stays.
- `server/` -- do not touch it. It already sends `ping` every 1 s and closes after 4 s of silence.

## Tasks & Acceptance

**Execution:**
- [x] `client/src/store.ts` -- `createStore()` returns `getSnapshot`, `subscribe`, `setConnectionStatus`, `applyLobbyView(view)` and `applyTableView(key, view)`, with a generic `Versioned = { version: number }`. The snapshot is immutable and replaced on change. Export the app-wide `store` and a `useStore(selector)` hook built on `useSyncExternalStore`.
- [x] `client/src/connection.ts` -- `createConnection({ store, openSocket, storage, timers, randomPseudo })` with `start()` and `stop()`. The state machine covers the matrix. Export the app-wide `connection` wired to `window`.
- [x] `client/src/store.test.ts` -- the version rule and the notification rows.
- [x] `client/src/connection.test.ts` -- a fake WebSocket that records the frames sent and replays fixture files (`welcome.json`, `ping.json`, `rejected-pseudo-taken.json`), plus fake timers, covering every connection row of the matrix.
- [x] `client/src/App.tsx`, `client/src/main.tsx` -- use the store and start the connection.

**Acceptance Criteria:**
- Given the image build, when the client stage runs `npm test` and `tsc`, then everything passes.
- Given a connected client, when the server sends nothing for 4 s, then the next socket's `hello` carries the same `sessionToken` as before.
- Given the running stack, when two tabs are opened in the same browser, then both show « connecté ».

## Implementation Notes

- Environment: drive C: has little free space. Run npm with `npm_config_cache=D:/cache/npm` and Maven with `-Dmaven.repo.local=D:/cache/m2`. Do not change global config. If Docker Desktop does not answer, report it and leave the Docker check undone.

## Plan Change Log

## Review Triage Log

### Pass 1 (quick) — high 0 · medium 1 · low 4 · false 0 · maybe-false 0

| # | Finding | Verdict | Route | Evidence / action |
|---|---------|---------|-------|-------------------|
| 1 | On `welcome`, the stored pseudo is re-read from storage instead of the one this socket sent, so two first-visit tabs can store token Tb with pseudo A | medium | patch | Verified: `pseudo()` returns the stored value first. After a server restart or `SESSION_TTL_MS`, the lobby recreates Tb's session from the hello's pseudo, so it comes back under A's pseudo or gets `PSEUDO_TAKEN`. Fix: remember the pseudo sent in `onopen` for each generation and store that one. |
| 2 | Each retry sets `connecting`, so « connexion perdue, reconnexion… » flips to « connexion… » for up to 4 s per attempt | low | patch | Verified in `connect()` and in the test asserting `connecting` after the retry. AD-9: the client reports the problem and then reconnects, so the alert should stay up until `welcome`. Direct fix: keep `lost` while reconnecting after a loss, and update that test. |
| 3 | After `PSEUDO_TAKEN`, `running` stays true, so a later `start()` silently does nothing | low | patch | Verified (`if (running) return`). The Design Notes say a later screen restarts the connection. Direct fix: set `running = false` in the rejected branch, and test `start()` after `rejected`. |
| 4 | `stop()` leaves the last `connectionStatus` in the store | low | rejected | No caller of `stop()` outside the tests, and the fix needs a new status, which is new public surface. |
| 5 | A `rejected BAD_MESSAGE` answer to `hello` leaves the client stuck in `connecting` | low | rejected | Our client always sends a valid hello: an empty stored pseudo falls back to the provisional one. Only a hand-edited blank `localStorage` pseudo reaches this, and the fix adds a branch. |

## Design Notes

The connection is a small state machine, `connecting → connected → lost → connecting …`, with `rejected` as a terminal state until a later screen restarts it. Every timer belongs to one socket generation: each new socket bumps a counter, and callbacks from an older socket are ignored. That's the client-side equivalent of the server's `TimerToken`, and it stops an old `close` event from undoing a fresh connection. Any received frame resets the 4 s silence timer.

## Verification

**Commands:**
- `cd client && npm_config_cache=D:/cache/npm npm test && npm run build` -- expected: Vitest green, `tsc` clean, `dist/` built
- `docker compose -f deploy/compose.yaml build app` -- expected: image builds with all tests green

**Manual checks:**
- `docker compose -f deploy/compose.yaml up -d --build`, then open `https://localhost/` in two tabs: both show « connecté ». Stop the `app` container: the page shows « connexion perdue, reconnexion… » within 4 s, and « connecté » again after `docker compose start app`.
