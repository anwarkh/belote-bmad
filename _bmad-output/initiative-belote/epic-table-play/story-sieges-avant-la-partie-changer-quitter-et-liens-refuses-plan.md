---
title: "Sièges avant la partie : changer, quitter et liens refusés"
type: 'feature'
ticket: '6'
created: '2026-12-12'
status: 'built'
baseline_revision: '17f4570955bd0dd341f6cd885d84dac75abf32b7'
route: 'full'
route_source: 'auto'
risk: 'medium'
review: 'quick'
review_source: 'pinned'
lenses_ran: ['quick']
review_loop_iteration: 0
context:
  - '{project-root}/protocol/README.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** Once seated, a player can neither change seat nor leave, so a wrong click blocks the table. A table never disappears. A link to a full or vanished table leaves the player on an error with a button.

**Approach:** Before the game starts, two new seat commands: `changeSeat` moves the seat binding to a free seat and clears Prêt, and `leaveTable` frees the seat and releases the session in the lobby. When the last seated player leaves, the table closes: every watcher gets a `tableExit` message, the lobby drops it from the registry and stops its actor. Opening a full table is refused with `TABLE_FULL`. The client goes home with a message on `tableExit`, `TABLE_FULL` and `UNKNOWN_TABLE`. Entry 5 will reuse the closing path with its own reason.

**Decision (human, 2026-12-12):** the creator sits at once. `createTable` also seats the creating session at N, so every table has someone seated from its birth and only closes when its last seated player leaves. A session already seated at a table cannot create another (`ALREADY_SEATED`). This changes the tracer bullet's flow: the creator no longer clicks a seat.

## Boundaries & Constraints

**Always:**
- AD-1: the table alone decides it is empty; the lobby alone edits the registry and the session → table relation (AD-8). They talk by messages and ports, never by a blocking call.
- AD-13: `changeSeat` and `leaveTable` carry `cmdId`, `tableId` and `seat`, checked against the sender's token (`NOT_YOUR_SEAT`). A refusal changes nothing.
- One session, one table, one seat (AD-8): the existing `ALREADY_SEATED` checks stay, and gain tests for the second table and the second seat.
- A closed table refuses every later message it still receives with `UNKNOWN_TABLE` (a `TakeSeat` also runs its `onRefused`), so no reservation stays stuck.
- Every new message and code has a fixture read by `FixturesRoundTripTest` and `protocol.test.ts`, and a line in `protocol/README.md`.
- UI text in French; usable at 360 px wide.

**Never:**
- Leaving or changing seat once the game has started (`GAME_STARTED`): that is FR-27 and entry 5.
- Entry 5's absence counting and cancellation, entry 7's reload, the lobby list (epic 6).

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|---|---|---|---|
| Create | `createTable` from a session seated nowhere | `tableCreated`; the creator is bound to N, not ready; opening the link shows N as theirs | session already seated → `ALREADY_SEATED`, no table created |
| Change seat | `changeSeat {seat: N, to: E}`, E free, before start | N empty, E bound to the session with `ready: false`; new version to all | `to` taken → `SEAT_TAKEN`; game started → `GAME_STARTED`; not bound → `NOT_YOUR_SEAT` |
| Leave | `leaveTable {seat}` with others still seated | seat empty, others' Prêt kept; the leaver's connections get `tableExit {reason: LEFT}` and stop watching; the lobby releases the session, which may then sit at another table | game started → `GAME_STARTED` |
| Last one leaves | `leaveTable` from the only seated player | leaver gets `tableExit LEFT`, every other watcher `tableExit CLOSED`; the lobby removes the table and stops its actor; a later `openTable` → `UNKNOWN_TABLE` | — |
| Second table | seated session sends `takeSeat` at another table | nothing changes | `ALREADY_SEATED` |
| Second seat | seated session sends `takeSeat` at its own table | nothing changes | `ALREADY_SEATED` |
| Full link | `openTable` on a table with 4 seats held by other sessions | not a watcher | `TABLE_FULL`; the client goes home with « Cette table est complète. » |
| Own full table | `openTable` from a session seated there | watcher view as today | — |
| Vanished link | `openTable` on an unknown id | — | `UNKNOWN_TABLE`; the client goes home with « Cette table n'existe plus. » |

</frozen-after-approval>

## Code Map

- `server/.../app/table/TableActor.java` -- `handle`, `onTakeSeat` (l.127), `change` (l.268), `onWatch` (l.121), `Watcher`. Add `onChangeSeat`, `onLeave`, the full check in `onWatch`, and a `closed` flag set on close (then every message is refused as above).
- `server/.../app/table/TableMessage.java` -- add `ChangeSeat(cmdId, token, seat, to, sink)`, `Leave(cmdId, token, seat, sink)`; `Watch` gains `cmdId` for its refusal.
- `server/.../app/table/TableState.java`, `SeatState.java` -- `withSeat` is reused; a seat that changes is re-bound with `ready: false`.
- `server/.../app/table/TableViewSink.java` -- add `exit(String tableId, String reason)`.
- New `server/.../app/table/TableEvents.java` -- the port a table uses to tell the lobby: `seatLeft(token)` and `closed()`. `LobbyActor.onCreateTable` (l.115) builds it with `tell(new SeatReleased(token, tableId))` and `tell(new TableClosed(tableId))`.
- `LobbyActor.onCreateTable` (l.115) -- refuse `ALREADY_SEATED` when `tableByToken` holds the session; else record `token → tableId` and build the `TableActor` with its creator (token, pseudo) already bound to N in its initial `TableState`.
- `server/.../app/lobby/LobbyMessage.java`, `LobbyActor.java` -- `TableClosed(tableId)`: publish the directory without the table, drop every `tableByToken` entry for it, then `stop()` the actor. `TableDirectory` gains `without(tableId)`. `SeatReleased` is reused for a leave.
- `server/.../adapters/ws/protocol/Messages.java` -- `ChangeSeat`, `LeaveTable` seat commands, the server message `TableExit(tableId, reason)` with reason `LEFT | CLOSED` (entry 5 adds its own).
- `server/.../adapters/ws/GameWebSocketHandler.java` -- `isWellFormed` (`changeSeat.to` required), `onCommand` (l.168), the `Sink` (l.300): on `exit`, the `Connection` forgets its watched table if it is that one, then sends `tableExit`. `Connection.watch` (l.370).
- `server/src/test/.../app/table/TableActorTest.java`, `app/lobby/LobbyActorTest.java` (test sinks l.245, l.275 must implement `exit`), `adapters/ws/GameWebSocketTest.java`, `FixturesRoundTripTest.java`.
- `client/src/protocol.ts`, `protocol.test.ts`, `connection.ts` (`ConnectionEvent` l.58: carry `tableExit`), `store.ts` (a home notice), `labels.ts`, `screens/TableScreen.tsx` (seat list, the `UNKNOWN_TABLE` panel l.45), `screens/HomeScreen.tsx`.

## Tasks & Acceptance

**Execution:**
- [x] `server/.../app/table/*` -- messages, `TableEvents`, `TableViewSink.exit`, and the `TableActor` handlers for change, leave, close and the full check.
- [x] `server/.../app/lobby/*`, `TableDirectory.java` -- the creator seated at N on `createTable` (with its `ALREADY_SEATED` refusal), `TableClosed`, `without`, the port built at creation. Adapt the existing lobby, table and WS tests that seat the creator by hand.
- [x] `server/.../adapters/ws/protocol/Messages.java`, `GameWebSocketHandler.java` -- commands, `tableExit`, `TABLE_FULL`, routing, and forgetting the watch on exit.
- [x] `protocol/fixtures/*.json`, `protocol/README.md` -- `change-seat.json`, `leave-table.json`, `table-exit-left.json`, `table-exit-closed.json`, `rejected-table-full.json`; a README section « Sièges avant la partie (epic 3, entrée 6) ».
- [x] `server/src/test/...` -- one test per matrix row in `TableActorTest` / `LobbyActorTest`, including a leave followed by a seat at another table, and the reservation released when a `TakeSeat` reaches a closed table; one WS test where the last player leaves and a second connection gets `tableExit CLOSED` then `UNKNOWN_TABLE` on reopening.
- [x] `client/src/protocol.ts`, `protocol.test.ts`, `connection.ts`, `store.ts` + tests -- parse and dispatch the new messages; a home notice set on exit or refused link, cleared when read.
- [x] `client/src/screens/TableScreen.tsx`, `HomeScreen.tsx` (show the `ALREADY_SEATED` refusal of `createTable`), `labels.ts`, `styles.css` -- before the game: « Quitter la table » on my seat, « S'asseoir ici » on free seats while seated (→ `changeSeat`); on `tableExit`, `TABLE_FULL` or `UNKNOWN_TABLE`, go home and show the notice.

**Acceptance Criteria:**
- Given four isolated browser contexts at one table, when a player changes seat, then the four see the move and that player is no longer ready; when every player leaves, then each is back home, and the last link opened again shows « Cette table n'existe plus. ».
- Given a full table, when a fifth browser opens its link, then it lands on the home screen with « Cette table est complète. ».
- Given a 360 px wide viewport, when the seat list shows Prêt, Quitter and S'asseoir ici, then nothing overflows and every button can be tapped.

## Implementation Notes

- `TableActor` has a public constructor seating the creator at N and a package-private one with four free seats, kept for `TableActorTest`. `TableActor.UNKNOWN_TABLE` now owns the code; `LobbyActor.UNKNOWN_TABLE` points to it (the table cannot depend on the lobby).
- On a leave the table tells `seatLeft` to the lobby before sending `exit LEFT`, so the session is released before the client can send its next `createTable` / `takeSeat`; on close, the exits go out before `closed()` (Design Notes).
- `Watch` carries the `cmdId` of the command that caused it (`openTable`, or the `takeSeat` that watches implicitly).
- Client store: a seat view drops the held seat views of an older version (the seat left by a `changeSeat`). The home notice is moved from the store into `HomeScreen` state on first render and cleared from the store (StrictMode-safe). `UNKNOWN_TABLE` text became « Cette table n'existe plus. ».
- Two existing `TableActorTest` tests added a watcher after the four seats were taken; the watcher now joins first (a full table refuses it `TABLE_FULL`).

## Plan Change Log

## Review Triage Log

### Pass 1 (quick) — high 0, medium 0, low 5, false 0, maybe-false 0

| # | Finding | Verdict | Route | Evidence / action |
|---|---|---|---|---|
| 1 | `Connection.watch` counts a Watch refused `TABLE_FULL` as watched: a later `watchIfNotWatching` on that table skips its Watch, and a close sends `Unwatch` to a table that never registered it | low | patch | Confirmed: `watch()` sets `watched` before the table decides, and a refusal sends no `exit`. Met by every fifth visitor of a full link. Fix: forget the watched table on a `TABLE_FULL` refusal in `Sink.rejected`. |
| 2 | One `takeSeat` can get two refusals (implicit Watch refused, then the seat), so `goHome` runs twice | low | reject | Needs a `takeSeat` from a connection that never opened the table, on a full or closing table; the client always opens first. The second `navigate('/')` is a no-op. Fix would change the implicit watch's refusal rules. |
| 3 | `forget` matches by `tableId`: an `openTable` re-sent while a `leaveTable` is queued leaves an untracked watcher | low | reject | Real but needs a re-open racing a leave on the same connection; sends to a closed session are skipped (`isOpen`). Guarding it needs a watch generation token. |
| 4 | A command told after the lobby stopped a table gets no reply (`Actor.tell` drops it) | low | reject | Window between reading the directory and `tell`, while the table closes; the client stays on the screen it is leaving anyway (it gets `tableExit`). Fix needs `tell` to report a drop. |
| 5 | `TableScreen` sends home on any `UNKNOWN_TABLE` / `TABLE_FULL` without checking the `cmdId` | low | reject | A connection follows one table and the table screen sends only commands for it, so no other source of these codes reaches it. |

## Design Notes

`tableExit` is « you are no longer at this table », whatever the cause, so the client has one path home and entry 5 only adds a reason. The table sends it before it tells the lobby `closed()`, so every watcher hears it before the table vanishes from the registry.

A closed table is not stopped by itself: the lobby stops it after removing it, and `Actor.stop` still handles what was queued before. That is why a closed table must answer every late message rather than ignore it.

## Verification

**Commands:**
- `cd server && mvn -q verify` -- expected: all tests pass, LayeringTest included
- `cd client && npm test && npm run typecheck && npm run build` -- expected: success

**Manual checks:**
- Four isolated browser contexts on https://localhost: change seat, leave, last one leaves, reopen the link; a fifth context on a full table; one context at 360 px.


## Code Review

### 2026-12-13

**Code review complete.** 0 `decision-needed` (1 résolu en defer), 5 `patch`, 2 `defer`, 10 rejected. Lenses: blind-hunter, edge-case-hunter, verification-gap, intent-alignment (none failed).

- [x] [Review][Patch] Les écrans client qui renvoient à l'accueil ne sont pas testés : extraire la décision de `TableScreen` (tableExit de cette table, `SENDS_HOME`) dans une fonction pure et la tester avec vitest [client/src/screens/TableScreen.tsx:28]
- [x] [Review][Patch] `forget(tableId)` sur `exit` n'est pas couvert : ajouter à `GameWebSocketTest` un joueur qui quitte puis reprend un siège de la même table par `take-seat`, sur la même connexion [server/src/main/java/belote/adapters/ws/GameWebSocketHandler.java:337]
- [x] [Review][Patch] Un `Watch` refusé `UNKNOWN_TABLE` par une table fermée laisse `watched` sur un acteur arrêté : oublier aussi sur ce code [server/src/main/java/belote/adapters/ws/GameWebSocketHandler.java:329]
- [x] [Review][Patch] Un watcher déjà inscrit qui renvoie `openTable` sur une table devenue complète reste dans `watchers` alors que l'adaptateur l'oublie : sans `Unwatch` à la fermeture, un sink mort reste inscrit. Retirer le watcher dans la branche `TABLE_FULL` d'`onWatch` [server/src/main/java/belote/app/table/TableActor.java:186]
- [x] [Review][Patch] « Cette table n'existe plus » s'affiche aussi pour un lien qui n'a jamais existé : écrire « Cette table n'existe pas ou plus. » [client/src/labels.ts:35]
- [x] [Review][Defer] Le créateur peut se retrouver bloqué sur l'accueil par `ALREADY_SEATED` [client/src/screens/HomeScreen.tsx:29] — deferred: décision humaine (2026-12-13), traité par l'entrée 7 (retour au siège) avant la mise en production : si la session est déjà assise, l'accueil propose « Retourner à votre table ». L'epic 6 (liste des tables) ne couvre pas une table complète ou une partie commencée.
- [x] [Review][Defer] Une table avant la partie dont les joueurs disparaissent sans « Quitter » ne se ferme jamais [server/src/main/java/belote/app/lobby/LobbyActor.java:229] — deferred: pré-existant (avant ce changement une table ne disparaissait jamais) ; l'expiration de session ne libère ni le siège ni `tableByToken`. Relève des absences (entrée 5, epic 4). Le créateur assis dès la création rend le cas plus fréquent.

**Patches appliqués (2026-12-13) :** un `Watch` refusé passe désormais par `TableViewSink.watchRefused(tableId, …)`, et l'adaptateur oublie la table par son id (`forget`). Ce chemin unique couvre `TABLE_FULL` comme `UNKNOWN_TABLE` et remplace `forgetWatched()`, ce qui corrige aussi la course A/B rejetée plus bas. `onWatch` retire le watcher refusé `TABLE_FULL`. La décision de `TableScreen` est dans `client/src/tableReaction.ts`, avec `tableReaction.test.ts`. Nouveaux tests : `TableActorTest.aWatcherFromBeforeTheTableFilledIsDroppedWhenItsWatchIsRefused`, des assertions sur la table qui refuse, et une fin de `GameWebSocketTest.aFifthSessionOpeningAFullTableIsRefused` où un joueur quitte puis reprend son siège (le test échoue sans `forget`). `mvn -q verify`, `npm test`, `typecheck` et `build` passent.

**Rejected**
- false — Rafraîchir en spectateur une table complète renvoie à l'accueil : c'est la règle voulue (« Opening a full table is refused with `TABLE_FULL` »), et un joueur assis passe (`fullWithout`).
- false — Élagage du store au même numéro de version ou à une version inférieure : la table envoie les vues d'une connexion dans l'ordre des versions, et deux sièges de même version n'existent qu'en mode test (entrée 9).
- low — `changeSeat` vers son propre siège répond `SEAT_TAKEN` : le client ne propose « S'asseoir ici » que sur un siège libre, donc ce cas n'arrive jamais.
- low — Un `TABLE_FULL` de la table A, arrivé après le `watch` de la table B, efface `watched` : il faut une course entre deux ouvertures sur la même connexion, et la correction ajoute un `tableId` à `rejected`.
- low — Deux refus pour un même `cmdId` (`takeSeat` sur une table complète) : déjà rejeté à la passe 1, le client ouvre toujours la table avant.
- low — Commande dite à une table déjà arrêtée, sans réponse : déjà rejeté à la passe 1, il faudrait que `Actor.tell` signale qu'il a jeté le message.
- low — `SENDS_HOME` ne compare pas le `cmdId` : déjà rejeté à la passe 1, un refus tardif d'une table fermée arrive avec son `tableExit` de toute façon.
- low — `leaveTable` envoyé par une connexion qui ne suit pas la table ne reçoit pas de réponse : le client ouvre toujours la table avant d'agir, et le retour au siège après un rechargement relève de l'entrée 7.
- low — « Quitter la table » sans confirmation : c'est un choix d'interface, et le siège se reprend par le lien tant que la table vit.
- low — `ExitReason` est fermé et le parseur client strict, ce qui oblige l'entrée 5 à les étendre : c'est voulu, l'entrée 5 ajoutera sa raison.
