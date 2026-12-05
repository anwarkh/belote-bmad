---
title: 'Tracer bullet : quatre onglets, une table, une donne'
type: 'feature'
ticket: '1'
created: '2026-12-04'
status: 'built'
baseline_revision: 'ba22f0e2e55bd8f35e7a4966871999b675222a3f'
route: 'full'
route_source: 'auto'
risk: 'high'
review: 'quick'
review_source: 'pinned'
lenses_ran: ['quick']
review_loop_iteration: 0
context:
  - '{project-root}/_bmad-output/initiative-belote/architecture-belote-contree/architecture-belote-contree.md'
  - '{project-root}/protocol/README.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** The engine (epic 2) and the connection layer (epic 1) exist, but nothing connects them. There are no tables, no table protocol and no game screen. The client also still invents a provisional pseudo `invité-xxxx`.

**Approach:** Build the thinnest real path. A pseudo screen comes first. The lobby creates a `TableActor` and publishes an immutable registry, and the adapter uses it to route table commands. Each client sees one `tableView` per seat, built from `Engine.viewFor`. Four players, each in an isolated browser context, then play one deal, from seating and Prêt through bidding and the 8 tricks to the deal score.

## Boundaries & Constraints

**Always:**
- AD-1: all table state lives inside the `TableActor` and is changed one message at a time. Replies go out through callback ports carried by the messages, never through a blocking call. Every change to `TableState` increments `version`, and each change sends one full view to every watcher.
- AD-13: every table command carries `cmdId`, `tableId` and `seat`. The table checks that `seat` is bound to the sender's `sessionToken`. A refusal is `rejected {cmdId, code}` and changes nothing.
- AD-6: a seat's view holds only that seat's hand. An unseated watcher gets a view with no `seat` and no `game`. The fixtures check both shapes.
- Legality comes only from `legalActions`. The client renders those actions and implements no rule.
- `app` stays free of frameworks (enforced by `LayeringTest`). JSON DTOs and the mapping from domain to protocol live in `adapters.ws.protocol`.
- Every new message has a fixture, read by both `FixturesRoundTripTest` and `protocol.test.ts`, and the `protocol/README.md` table lists it.
- UI text is in French. The UI must be usable at 360 px wide (NFR-4 to NFR-6).
- Decision: a game starts with `Engine.newGame(seed)`. The seed comes from an injected `LongSupplier`, using `SecureRandom` in production.
- Decision: a stored pseudo connects straight away. With no stored pseudo the pseudo screen is shown, and `PSEUDO_TAKEN` brings the screen back with « pseudo déjà pris ». The provisional pseudo is removed.

**Never:**
- Chrono, `AutoPlay`, or `nextDeal`. The table stays in `DEAL_OVER` showing the deal score. Those belong to entries 2 and 3.
- Double, redouble, or declaring belote/rebelote. Entry 4 adds them. The adapter leaves `Double`, `Redouble` and declaring `PlayCard` out of the protocol's legal actions. Capot bids (value 250) do pass through.
- Changing seat or leaving, table disappearance, refused links, or a second table (entry 6). `watchSeats` on reload and `cmdId` dedup (entry 7). Snapshots and counters (entry 8). Test mode (entry 9). The lobby list.

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|---|---|---|---|
| Create | `createTable {cmdId}` | `tableCreated {cmdId, tableId}`; client goes to `/t/{tableId}` | — |
| Open link | `openTable {cmdId, tableId}` | watcher view: 4 seats with pseudo or empty, ready flags, no `game` | unknown id → `rejected UNKNOWN_TABLE` |
| Sit | `takeSeat` on a free seat | every watcher gets a view at `version+1`; the sitter's connection now gets the seat's view | seat held → `SEAT_TAKEN`; session already seated at this table → `ALREADY_SEATED` |
| Ready | `setReady` from the 4th seated seat | game starts in `BIDDING`; each seat sees its 8 cards and its `legalActions` | not bound → `NOT_YOUR_SEAT`; game started → `GAME_STARTED` |
| Bid / pass / play | `placeBid`, `pass`, `playCard` | `decide` accepted → new views for everyone | engine code → `rejected` with the `RejectCode` name; no game → `NO_GAME` |
| Deal end | 8th trick played | phase `DEAL_OVER`; view shows `dealResult` and the score | further commands → `WRONG_PHASE` |
| Pseudo | no stored pseudo | pseudo screen; submit → `hello` | `PSEUDO_TAKEN` → screen again with the message |

</frozen-after-approval>

## Code Map

- `server/.../app/Actor.java` -- `Actor<M>`: `tell`, `handle`, `start/stop`. Reuse it as is.
- `server/.../app/lobby/LobbyActor.java` -- the sessions (`sessionsByToken`, `onHello`). Add the table registry, the `session → table` relation, and `CreateTable`/`OpenTable` handling. Keep the Hello and expiry logic unchanged.
- `server/.../app/lobby/LobbyMessage.java`, `HelloReply.java` -- add messages and reply ports in the same pattern, with compact-constructor null checks.
- `server/.../domain/Engine.java` -- `newGame(seed)`, `decide(state, action, Rng.of(dealSeed, rngCounter))`, `viewFor`, `legalActions`. Do not modify the domain.
- `server/.../adapters/ws/GameWebSocketHandler.java` -- the `switch (message)` in `handleTextMessage`, the inner `Connection` (hello state, synchronized), `send`, `Reply`, `connectionLost`. Route table commands here, and send an `Unwatch` to the table when a connection is lost.
- `server/.../ShutdownSequence.java`, `AppConfig.shutdownSequence` -- the drain takes a `Supplier` of actors, today only the `Actor` beans. Table actors are not beans: the supplier must also list the tables of the current `TableDirectory`, after the lobby.
- `server/.../adapters/ws/protocol/Messages.java` -- the sealed `Message`, the `@JsonSubTypes` list, and the protocol `Seat` enum. Each new record goes in `permits`, in `@JsonSubTypes`, and gets a fixture.
- `server/.../adapters/ws/WebSocketConfig.java`, `server/.../AppConfig.java` -- wiring: handler constructor, `LobbyActor` bean, id and seed suppliers.
- `server/src/test/.../app/ManualClock.java`, `ManualScheduler.java`, `app/lobby/LobbyActorTest.java` -- the test style: a real actor, reply ports feeding a `LinkedBlockingQueue`, AssertJ.
- `server/src/test/.../domain/GameStates.java` -- state builders that table tests can reuse.
- `server/src/test/.../adapters/ws/GameWebSocketTest.java` -- the end-to-end WS test harness.
- `server/src/test/.../adapters/ws/protocol/FixturesRoundTripTest.java`, `client/src/protocol.test.ts` -- the fixture maps (`EXPECTED`, `EXPECTED_TYPE`, `SERVER_TYPES`) must list every fixture.
- `client/src/connection.ts` -- `createConnection(deps)`: `provisionalPseudo` (l.53), `pseudo()` (l.95), welcome (l.153), the PSEUDO_TAKEN stop (l.167). It needs `start(pseudo?)`, `send(command)`, and dispatch of `tableView` into the store.
- `client/src/store.ts` -- `applyTableView(seat, view)` with the version rule. The unseated watcher view needs a slot.
- `client/src/App.tsx`, `main.tsx` -- currently a status line only. There is no router: route by hand on `location.pathname` with `history.pushState`.
- `server/.../adapters/http/SpaConfig.java` -- already serves `index.html` for `/t/{id}`. No change.

## Tasks & Acceptance

**Execution:**
- [x] `server/.../app/table/` -- `TableState` (record: `GameState` or none, `SeatState[4]`, `version`), `SeatState` (session token, pseudo, ready), `TableMessage` (sealed: `Watch(connId, token, sink)`, `Unwatch(connId)`, `TakeSeat`, `SetReady`, `Play(cmdId, token, seat, Action)`), `TableViewSink` port (`view(TableView)`, `rejected(cmdId, code)`), `TableView` (app record: tableId, version, optional seat, seat summaries, optional `PlayerView`), `TableActor` -- the table's single writer. It checks `(token, seat)`, calls the engine, bumps `version`, and pushes views. A session with seats gets one view per bound seat; a session without gets the watcher view.
- [x] `server/.../app/lobby/` -- `CreateTable(cmdId, token, reply)` creates and starts a `TableActor` (id from an injected `Supplier<String>`), records it, and publishes a new immutable `TableDirectory` (`Map<tableId, TableActor>`) through a reference the adapter reads. `TakeSeat` goes through the lobby, which reserves `session → tableId` and forwards. The table confirms or refuses, and on refusal the lobby releases the reservation (AD-8).
- [x] `server/.../adapters/ws/protocol/Messages.java` + `TableViews.java` -- records for `createTable`, `tableCreated`, `openTable`, `takeSeat`, `setReady`, `placeBid`, `pass`, `playCard`, `tableView`, plus the domain → DTO mapping (cards as codes such as `JH`, no `Optional` in JSON).
- [x] `server/.../adapters/ws/GameWebSocketHandler.java` -- dispatch table commands (only after welcome), resolve the table through `TableDirectory` (`UNKNOWN_TABLE` otherwise), implement the sink per connection, and `Unwatch` on loss.
- [x] `server/.../AppConfig.java`, `WebSocketConfig.java` -- wiring and production suppliers; the shutdown drain also stops every table actor.
- [x] `protocol/fixtures/*.json`, `protocol/README.md` -- one fixture per new message: `tableView` as watcher, during bidding, during play, and at deal over, plus each new rejection code. Add a README section « Tables (epic 3, entrée 1) ».
- [x] `server/src/test/.../app/table/TableActorTest.java`, `LobbyActorTest.java`, `FixturesRoundTripTest.java`, `GameWebSocketTest.java` -- cover the I/O matrix, a whole deal played through the actor with a fixed seed until `DEAL_OVER`, a check that no view leaks another hand, and one WS test where 4 connections create, open, sit, get ready and play.
- [x] `client/src/protocol.ts` + `protocol.test.ts` -- new types and parsers; every fixture parses and round-trips.
- [x] `client/src/connection.ts` + `connection.test.ts` -- remove the provisional pseudo, add `start(pseudo?)`, `send(cmd)` with a generated `cmdId`, and dispatch `tableView`, `tableCreated` and table `rejected` messages. Add a status for a missing pseudo.
- [x] `client/src/store.ts` + `store.test.ts` -- a watcher slot that follows the same version rule; table views are cleared when the `tableId` changes.
- [x] `client/src/App.tsx` + `client/src/screens/*` -- screens for pseudo, home (« Créer une table »), table (link to copy, 4 seats, Prêt), and game (hand, buttons from `legalActions`, bids, current trick, contract, deal score). Mobile-first CSS.

**Acceptance Criteria:**
- Given `docker compose -f deploy/compose.yaml up --build`, when four isolated browser contexts (private windows, profiles or distinct browsers; tabs of one profile share a session, AD-7) enter four pseudos, join through the link, sit, get ready and play, then all four reach the same deal score.
- Given a 360 px wide viewport, when the game screen shows 8 cards and the bid buttons, then nothing overflows horizontally and every button can be tapped.
- Given a seat's view in any fixture or test, when it is inspected, then it holds only that seat's hand and no seed.

## Implementation Notes

- `openTable` does not go through the lobby: the adapter resolves the table in `lobby.tables()` (the published
  `TableDirectory`) and tells it `Watch`; `UNKNOWN_TABLE` otherwise. `createTable` and `takeSeat` go through the lobby
  (AD-8). The lobby publishes the new directory before replying `tableCreated`, so the creator can open it at once.
- Every table command carries the sender's `TableViewSink` (not only `Watch`), so a refusal answers that connection
  only. `TakeSeat` also carries `onRefused`, a callback that tells `SeatReleased` to the lobby; the table runs it before
  answering, so the release is handled before any later command of that session.
- The lobby's `session → tableId` relation lives in its own map, apart from `Session`, so the unchanged expiry logic
  cannot drop it.
- A connection that sends `takeSeat` without watching the table becomes a watcher only once seated. `setReady` from a seat already ready
  is a silent no-op (no change, no version).
- `DEAL_OVER` is checked by the table before the engine, which would otherwise answer `NOT_YOUR_TURN`.
- `Messages.Message` permits `Command` (→ `CreateTable`, `OpenTable`, `SeatCommand` → the five seat commands),
  `TableCreated` and `TableView`; every record is in `@JsonSubTypes`. The `tableView` DTOs and the mapping live in
  `TableViews.java`. `placeBid.value` is an `Integer` so a missing value is `BAD_MESSAGE`, as are a missing field and
  an invalid card code (without `cmdId`).
- Rejection fixtures: one per code reachable in this entry. `GAME_OVER` (one deal cannot end the game) and
  `NOT_FORCED` (never from a client) have none.
- Client: `store` drops the watcher view when a seat view of the same table arrives; `connection.subscribe` carries
  `tableCreated` and refusals with a `cmdId`; `router.ts` routes by hand; `labels.ts` holds the French texts;
  `vite-env.d.ts` types the CSS import.
- **Four tabs:** tabs of one browser profile share `localStorage`, hence one session (AD-7, AD-13 multi-tab). Four
  pseudos need four isolated contexts (private windows, profiles or browsers). Verified with four isolated headless
  Chrome contexts against the real server, one at 360 px: the same deal score on all four, no horizontal overflow.
- **After review (decided by the human):** the acceptance criterion now says four isolated browser contexts instead
  of four tabs. `TableActor.onTakeSeat` no longer registers a watcher (`putIfAbsent` removed): the adapter's own
  `Watch` is the only registration, so `connId` left `TakeSeat` (lobby and table messages).

## Plan Change Log

## Review Triage Log

### Pass 1 (quick) — high 0, medium 2, low 1, false 1, maybe-false 0

| # | Finding | Verdict | Route | Evidence / action |
|---|---|---|---|---|
| 1 | `takeSeat` registers a table watcher (`TableActor.onTakeSeat` `putIfAbsent`) unknown to `Connection.watched`: no `Unwatch` on close, and a connection can follow two tables | medium | patch | Confirmed in the diff: the adapter's `TakeSeat` case only tells the lobby; only `openTable` goes through `Connection.watch`. The shipped UI opens first, but the protocol allows it. Fix: register through `Connection.watch` on `takeSeat`. |
| 2 | Shutdown reads `lobby.tables()` once, before the lobby drains, so a table created by a queued `CreateTable` is not stopped | low | reject | Real but needs a `CreateTable` already queued after the web server's graceful phase; the fix reorders `ShutdownSequence` (more than a direct correction). |
| 3 | A long pseudo with no spaces in `.game-info` / `.deal-score` overflows 360 px, hidden by `main { overflow-x: hidden }` (AC 2) | medium | patch | Confirmed: neither rule has `min-width: 0` / `overflow-wrap`, the input allows 40 chars. Fix: wrap like `.spot-name`. |
| 4 | « Retour à l'accueil » via `navigate('/')` leaves the connection watching the old table | false | reject | The button only renders when `view === undefined` and the refusal is `UNKNOWN_TABLE` (`TableScreen.tsx`): no table was ever watched. |

## Design Notes

Each connection is a watcher of at most one table, so the adapter sees one table per connection. Seat views are pushed to every connection of the session bound to that seat (AD-13 multi-tab), and the watcher view goes to the others. The client opens `/t/{id}`, sends `openTable`, and then `takeSeat`.

The lobby's `session → tableId` relation holds one value per session. A `takeSeat` from a session that already holds a seat, at this table or another, is refused with `ALREADY_SEATED`. Entry 6 adds the messages and screens for it.

The engine offers a trump king or queen twice, with and without a declaration. The adapter keeps only the `Declaration.NONE` one, and `playCard` maps back to it.

`legalActions` on the wire is an array of `{kind:"bid",value,trump} | {kind:"pass"} | {kind:"playCard",card}`. The command messages mirror it, which makes a button a direct translation of one legal action.

## Verification

**Commands:**
- `cd server && mvn -q verify` -- expected: all tests pass, LayeringTest included
- `cd client && npm test && npm run typecheck && npm run build` -- expected: success
- `docker compose -f deploy/compose.yaml up --build` -- expected: image builds (tests run inside it)

**Manual checks:**
- Four isolated browser contexts on https://localhost play one deal to its score, one of them in a 360 px responsive view.
