---
title: 'Mode test : une personne aux quatre sièges'
type: 'feature'
ticket: '9'
created: '2026-12-30'
status: 'built'
baseline_revision: '1128d895cc47f0e920aa3ab6e2a8a728e449e16d'
route: 'full'
route_source: 'auto'
risk: 'low'
review: 'quick'
review_source: 'pinned'
lenses_ran: ['quick']
review_loop_iteration: 1
context:
  - '{project-root}/protocol/README.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** One person cannot play a whole game alone. A session holds one seat at most (AD-8), so testing a game today takes four people or four browser profiles. FR-42 asks for a hidden test mode in production, and AD-10 asks for test tables to be counted apart.

**Approach:** A hidden parameter at creation opens a test table, which stays a test table for good. On it, one session may hold several seats. From one screen it picks the seat it plays. From four tabs, each tab follows one seat through `hello.watchSeats`. The table carries `test` in its state, its snapshot, its views and its lobby entry, and its counters are `kind = test`.

## Boundaries & Constraints

**Always:**
- Rules, chrono, auto-play, absence (FR-47) and scoring are those of a real game. Every command is still checked against `(sessionToken, tableId, seat)` (AD-13).
- A session still holds one table at most (AD-8). The only relaxation is several seats at its own test table.
- Every new or changed message shape has a fixture, read by `FixturesRoundTripTest` and `protocol.test.ts`, and is listed in `protocol/README.md`. New fields are optional and left out when false or empty.
- Nothing in the players' interface shows or links to the test mode (FR-42).

**Never:**
- No lobby list or filtering (epic 6), no robots (epic 5).
- No change of the 15 s chrono or of the absence rule for a person who plays four seats.

**Decisions (human, 2026-12-30):**
- The hidden parameter is the address `/?test`. « Créer une table » there creates a test table, and nothing in the interface links to it.
- Each of four tabs is opened at `/t/{id}?seat=E` (N, E, S, W). It declares that seat in `watchSeats` and gets only its view.
- Anyone with the link may take a free seat at a test table, as at a real table (AD-10: robots will join test tables). Only a session already seated there may hold several seats.
- The plan is kept whole, at about 2 300 tokens: it is one goal across three layers.

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|---|---|---|---|
| Create a test table | `createTable {test: true}` | the creator at N; `tableView.test = true`; `created/test` +1 | — |
| Create a real table | `createTable` without `test` | as today; no `test` in the views; `created/real` | — |
| Same session, second seat | `takeSeat E` by the session seated at N of a test table | seated at E too; one view per held seat | — |
| Another session |  `takeSeat` at a free seat of a test table by a session seated nowhere | seated, as at a real table | — |
| Same session, real table | the same at a real table | `ALREADY_SEATED`, as today | — |
| Another table | that session `takeSeat` or `createTable` elsewhere | `ALREADY_SEATED` with the test table's id | — |
| Game starts | the four seats ready, all held by one session | the game starts; `started/test`; at the end `finished/test` | — |
| Leave one of several seats | `leaveTable` for E | E is free; the session stays at the table with its other seats and its connections | — |
| Leave the last seat | the session's last seat | as a leave today: exit `LEFT`, lobby release, close when empty | — |
| Expiry before the game | a session holding several seats expires | all its seats are freed (entry 11) | — |
| `watchSeats` | a connection whose `hello` has `watchSeats: [E]` | it gets only E's view and the watcher view; `[]` means every view | — |
| Snapshot | any state of a test table | `test` round-trips through the codec | — |

</frozen-after-approval>

## Code Map

- **Protocol:** `protocol/fixtures/create-table.json` stays as is. Add `create-table-test.json` (`test: true`) and `table-view-test.json`. Update `protocol/README.md`: `createTable.test`, `tableView.test`, and `watchSeats` is now honoured (l.215 says it is ignored "until entry 9").
- **`server/.../adapters/ws/protocol/Messages.java`:** add `Boolean test` (optional) to `CreateTable` (l.94) and to `TableView` (l.170), `NON_NULL`, so false is left out.
- **`server/.../adapters/ws/GameWebSocketHandler.java`:**
  - Keep the `hello` `watchSeats` (l.148) on its `Connection`, and pass them in every `TableMessage.Watch` that connection sends. The adapter filters nothing.
  - Pass `create.test()` into `LobbyMessage.CreateTable`.
- **`server/.../adapters/ws/protocol/TableViews.java` (l.141):** map `TableView.test` to the message field.
- **`server/.../app/lobby/LobbyMessage.java` (l.53), `LobbyActor.java`:**
  - `CreateTable` gains `boolean test`.
  - `onCreateTable` (l.152) counts `created` with `kind = test ? TEST : REAL`, and builds the table with the flag.
  - `TableDirectory` keeps the flag beside each actor (`isTest(tableId)`). This is the table's summary published by the lobby, which epic 6 extends.
  - `onTakeSeat` (l.201) lets a session whose `tableByToken` is this same table through when it is a test table. In every other case it refuses `ALREADY_SEATED` as today. Remove `LobbyMessage.Hello`'s javadoc line about `watchSeats`.
  - New `LobbyMessage.SeatTaken(token, tableId)`, told by the table through a new `TableEvents.seatTaken(token)` each time it binds a seat. The lobby puts `tableByToken(token → tableId)` back when the token holds no table, and logs a warning when it holds another one. This keeps AD-8 true when a release (`SeatReleased` of a refused or left seat) reaches the lobby after a later seat was bound at that table: two quick « S'asseoir », or « Quitter » then « S'asseoir ».
- **`server/.../app/table/TableState.java`:** add `boolean test`, set at birth and never changed. `INITIAL` is false, and a `forTest()` (or a constructor argument) sets it.
- **`server/.../app/table/TableMessage.java`:** `Watch` gains `Set<Seat> watchSeats` (empty: every seat).
- **`server/.../app/table/TableActor.java`:**
  - **Constructors:** take the flag.
  - **Views per watcher:** `Watcher` keeps its `watchSeats`. `viewsFor` becomes per watcher. With no `watchSeats`, it sends the views of every seat the session holds, or the watcher view when it holds none, as today. With `watchSeats`, it sends the views of the held seats among them, or **the watcher view when it holds none of them**. So a `?seat=E` tab sees the table before it holds E, and is told when E is freed.
  - **`seatTaken`:** every bind (`onTakeSeat`, and `onChangeSeat`'s new seat) calls `events.seatTaken(token)`.
  - **`onTakeSeat` (l.234):** `ALREADY_SEATED` only when the table is not a test table.
  - **Counters:** `STARTED` and `FINISHED` (l.112) take their kind from `state.test()`.
  - **`freeSeat` (l.313):** when the token still holds another seat, only save, adopt and broadcast. In that case there is no `seatLeft`, no `exit LEFT`, and its watchers stay.
  - **`onSessionExpired` (l.300):** free every seat of the token, which replaces `getFirst()`.
  - **`TableView`:** carries `test`.
- **`server/.../app/table/TableView.java`:** add `boolean test`.
- **`server/.../adapters/snapshot/JsonTableStateCodec.java` (`TableDto`, l.93):** add `boolean test`. The schema stays at 1, because no snapshot is ever read back yet: they are purged at startup.
- **`client/src/protocol.ts` (+ test):** optional `test` on `CreateTable` and `TableView`.
- **`client/src/router.ts`, `client/src/connection.ts`:**
  - `/?test` on the home screen makes « Créer une table » send `test: true`. It is read from `location.search`, and nothing links to it.
  - `/t/{id}?seat=E` makes the `hello` send `watchSeats: ['E']`. It is read once at load, as the hello is built (l.235).
- **`client/src/screens/TableScreen.tsx`, `labels.ts`:** on a `test` table, « S'asseoir ici » (`changeSeat`) is not offered: a player adds a seat with « S'asseoir », and frees one with « Quitter ». The hint before the game says so, and no longer says « changer de siège ». Also:
  - **Seat switcher:** a « Jouer : N E S W » row picks the displayed seat among the held ones, and that seat is used for every command sent. It replaces « first held view » (l.38).
  - **Before the game:** every free seat offers « S'asseoir » even when the session is seated.
  - **Game:** `GameScreen` gets the picked seat's view, unchanged.
- **`client/src/store.ts`:** each change at a test table sends one view per held seat, one after another, so an older view of a held seat must not be dropped by a newer view of another seat. Keep an older seat view when the newest view still shows that seat held by the same pseudo. A real table is unchanged: after a seat change the old seat shows free, so its view is still dropped.
- **Tests:** `TableActorTest`, `LobbyActorTest` (`store.count(..., TEST)`), `JsonTableStateCodecTest`, `GameWebSocketTest` (`watchSeats` filter), `FixturesRoundTripTest`; client `protocol.test.ts`, `router.test.ts`, `connection.test.ts`.

## Tasks & Acceptance

**Execution:**
- [x] `protocol/**` -- the fixtures and the README.
- [x] `server/.../app/table/*` -- the flag, several seats per session, the counters by kind, `freeSeat` and expiry.
- [x] `server/.../app/lobby/*` -- `CreateTable.test`, `created` by kind, the directory flag, `takeSeat` at its own test table.
- [x] `server/.../adapters/**` -- the DTOs, `watchSeats` filtering, the codec.
- [x] `server/src/test/**` -- one test per server row of the matrix.
- [x] `client/src/{protocol,router,connection}.ts` + tests -- the fields, `?test`, `?seat=`.
- [x] `client/src/screens/TableScreen.tsx`, `labels.ts` -- the seat switcher and the extra « S'asseoir ».

**Acceptance Criteria:**
- Given `/?test` in one browser tab, when the person creates a table, sits at the four seats, says Prêt four times and plays a whole game by switching seats, then the game ends at 1000 points with the chrono and the score as in a real game.
- Given that table, when the person opens `/t/{id}?seat=E`, `?seat=S` and `?seat=W` in three more tabs, then each tab shows only its seat and plays it.
- Given a test game played to the end, when the counters are read, then `created`, `started` and `finished` are `test` and `real` is unchanged.

## Design Notes

`TableActor.viewsFor` already sends one view per held seat to every connection of the session, and the client store already keeps one view per seat (`tableViews`). So a single screen needs no new server message: switching seats is purely local (AD-13).

`watchSeats` is handled by the table, per watcher, not filtered in the adapter: only the table knows which seats a session holds, so only it can fall back to the watcher view for a tab whose seat is not held (yet, or any more).

A person who leaves one seat of four is not leaving the table. Only the last seat is a real leave, which keeps the lobby's one-table-per-session relation true.

## Plan Change Log

- **Loop 1 (2026-12-30), from the quick review of attempt 1.**
  - **Triggering findings:** (a) a `?seat=E` tab whose session does not hold E got no view at all, against the matrix row « only E's view and the watcher view »; (b) such a tab was never told that E was freed; (c) a release reaching the lobby after a later bind at the same test table made the lobby forget a seated session (AD-8).
  - **Amended:** `watchSeats` moves from an adapter filter to the table (`Watch.watchSeats`, views per watcher with the watcher view as fallback). New `TableEvents.seatTaken` / `LobbyMessage.SeatTaken` re-records the seat in the lobby. At a test table `changeSeat` is not offered and the hint is fixed. The `store.ts` rule found in attempt 1 is now in the Code Map.
  - **Known-bad state avoided:** silent tabs that stay on « Ouverture de la table… », a tab still showing a freed seat, and a session seated at a table the lobby has forgotten.
  - **KEEP:** attempt 1 is saved at `D:/temp/claude/claude/s/628788641577/scratchpad/keep-3-9/attempt-1.patch`. Reuse from it, unchanged unless the amendments above require otherwise: the protocol fixtures and README section, `Messages`/`TableViews` (`asksForTest()`, so Jackson leaves `test` out when false), `TableState.test`/`forTest()`, the counters by kind (`counted(...)`), `freeSeat` for one of several seats, the expiry of every seat with one `seatLeft` per session in `shut()`, the `TableDirectory` flag, the codec field, the client `protocol.ts`, `router.ts` (`isTestMode`, `watchSeatOf`), `connection.ts` (`watchSeats` read once), `HomeScreen`, the seat switcher, `store.ts` and the tests. Drop the adapter filter in `GameWebSocketHandler`'s `Sink.view` and the `GameWebSocketTest` assertion that a `?seat=` tab gets nothing.

## Review Triage Log

Pass 1 (quick, attempt 1): high 0, medium 3, low 1, false 0, maybe-false 0.

| # | Lens | Finding | Verdict | Evidence | Route |
|---|---|---|---|---|---|
| 1 | quick | A release reaching the lobby after a later bind at the same test table makes the lobby forget a seated session, so it may sit at a second table (AD-8) | medium | `LobbyActor.onTakeSeat` let a session through on its reservation; `TableActor` ran `onRefused` (or `seatLeft`) for the first command, whose `SeatReleased` was handled after the second command bound a seat | bad_plan: `seatTaken` event (loop 1) |
| 2 | quick | A `?seat=E` tab whose session does not hold E gets no view | medium | `viewsFor` sends only seat views to a seated session, and the adapter filter dropped them all; the frozen matrix asks for the watcher view | bad_plan: views per watcher in the table (loop 1) |
| 3 | quick | A `?seat=E` tab is never told that E was freed | medium | Same root cause as 2: no view of E, and no `exit` because the session stays | bad_plan, with 2 |
| 4 | quick | At a test table, « S'asseoir ici » is hidden but the hint still says « changer de siège » | low | `TableScreen` hid `changeSeat` with `!test` and kept the hint | moot with the loopback; the amended Code Map settles it |

Pass 2 (quick, attempt 2): high 0, medium 2, low 1, false 0, maybe-false 0.

| # | Lens | Finding | Verdict | Evidence | Route |
|---|---|---|---|---|---|
| 5 | quick | At a test table, picking another seat in « Jouer : » restarts that seat's countdown from its full `turnRemainingMs` | medium | `useCountdown` took `Date.now()` at the first render of a `view`, and `GameScreen` is remounted per seat (`key={view.seat}`) | patch: the store stamps each view when it applies it (`viewReceivedAt`), and the countdown counts from that stamp |
| 6 | quick | A tab opened at `?seat=E` kept filtering at a real table later, showing only the watcher view there | medium | `viewsFor` applied `watchSeats` whatever `state.test()`; the tab sends them in every `hello` | patch: `watchSeats` applies at test tables only; test `aRealTableIgnoresWatchSeats` |
| 7 | quick | « Quitter » on the last seat then a quick « S'asseoir » at a test table sends the client home with `exit LEFT` while the session holds the new seat | low | `leaveTable` goes straight to the table and `takeSeat` through the lobby, so the leave runs first; `SeatTaken` restores the lobby, but the tabs stopped watching | rejected: two different buttons within milliseconds at a hidden test table; the next `welcome` names the table again; the fix adds a new refusal code to the protocol |

## Verification

**Commands:**
- `cd server && mvn -q verify` -- expected: all tests pass, `LayeringTest` included.
- `cd client && npm test && npm run typecheck && npm run build` -- expected: success.

**Manual checks:**
- The three acceptance criteria, in one browser at 360 px wide for the single-screen game.
