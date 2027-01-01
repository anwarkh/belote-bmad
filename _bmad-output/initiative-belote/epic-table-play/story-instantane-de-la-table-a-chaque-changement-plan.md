---
title: 'Instantané de la table à chaque changement'
type: 'feature'
ticket: '8'
created: '2026-12-30'
status: 'built'
baseline_revision: '280a1cb55722eaa5dc849adfc09ab33750127c4d'
route: 'full'
route_source: 'auto'
risk: 'medium'
review: 'quick'
review_source: 'pinned'
lenses_ran: ['quick']
review_loop_iteration: 0
context:
  - '{project-root}/_bmad-output/initiative-belote/epic-platform/story-stores-sqlite-et-arret-propre-plan.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** No table state is persisted. AD-3 requires a full snapshot of every `TableState` change, written before the change is broadcast and deleted with the table. AD-10 requires the `created`, `started` and `finished` counters. Epic 4 will read the snapshots back, so their encoding has to exist now and round-trip exactly.

**Approach:** An app port encodes `TableState` with a `schemaVersion`. The `TableActor` saves each new state through `SnapshotStore.save`, with that change's counter increments, and adopts and broadcasts the state only after the save succeeds. Every close deletes the snapshot through `SnapshotStore.delete`. The lobby counts `created`. At startup every snapshot is purged and the purge is logged, until epic 4 reads them back.

## Boundaries & Constraints

**Always:**
- The order of each change is: encode, `save`, adopt the state, arm the timers, broadcast. When `save` throws, nothing changes: no new state, no timer, no view. The exception goes to the actor's existing `onFailure`, which drops the message.
- `started` is counted in the save of the change that creates the game, and `finished` in the save of the change that reaches `GAME_OVER`. A game cancelled by FR-47 is not `finished`. Each counter is `kind = real`: test mode is entry 9.
- Every close (`CLOSED` or `CANCELLED`) calls `delete(tableId, [])` before any `exit` is sent and before the lobby is told.
- `app` and `domain` stay free of Jackson and of frameworks (`LayeringTest`). The codec lives in an adapter, and `AppConfig` wires it.

**Never:**
- Reading snapshots back, recreating actors, validating restored states, `rejected INTERNAL_ERROR`, or restarting an actor after a failure (AD-4, AD-11): epic 4.
- No change to the `SqliteStore` schema or API (entry 1.7). No change to the protocol or to the client.

**Decision (human, 2026-12-30):** a failed save on a message nobody sends again (`DisplayOver`, `TurnTimeout`, `ForcedPlay`, the lobby's `SessionExpired`) leaves the table stuck for good, even after a single transient failure. This is accepted until epic 4: restarting the actor from its last snapshot (AD-11) unblocks it. No retry is added here.

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|---|---|---|---|
| Any change | an accepted command, a timer, or a seat taken | `save(v+1)` happens before any watcher gets the view of `v+1` | — |
| Game starts | the fourth Prêt | that change's save carries `[started/real]` | — |
| Game ends | the move that reaches `GAME_OVER` | its save carries `[finished/real]`; the later changes carry none | — |
| Table created | `createTable` | `increment(created/real)` once, before the reply | if it throws, no table is created |
| Last seat leaves or expires | `close CLOSED` | `delete(tableId, [])`, then the `exit`s | — |
| Game cancelled (FR-47) | four seats absent | `delete(tableId, [])`; no `finished` | — |
| Save fails | the store throws | state, version, timers and views unchanged; the next command works against the old state | logged by `onFailure` |
| Round trip | any `TableState`: before the game, mid-bidding, mid-trick, during a pause, at `GAME_OVER` | `decode(encode(s))` equals `s` | — |
| Startup | the database holds snapshots | none is left; the purge count is logged | startup never fails |

</frozen-after-approval>

## Code Map

- `server/src/main/java/belote/app/store/` -- ports from 1.7: `SnapshotStore.save(Snapshot, List<CounterIncrement>)`, `delete(tableId, increments)`, `loadAll(Set<Integer>)`; `CounterStore.increment`; `Snapshot(tableId, version, schemaVersion, payload)`; `CounterIncrement.of(Event, Kind)`; `StoreException`. Do not change them.
- `server/src/main/java/belote/app/table/TableStateCodec.java` (new) -- the port: `int schemaVersion()`, `String encode(TableState)`, `TableState decode(String)`. `decode` is used only by the round-trip test for now.
- `server/src/main/java/belote/adapters/snapshot/JsonTableStateCodec.java` (new) -- the Jackson implementation (`tools.jackson`, as `GameWebSocketHandler` does). Schema version 1. It covers `TableState`, `SeatState`, `Pause` and every `belote.domain` type that `GameState` holds, `Recent` and its `Action` included. Use Jackson mix-ins or private DTOs in the adapter, never annotations in `domain` or `app`. Encode cards as their codes (`JH`), as `adapters/ws/protocol/TableViews` does; reuse its helpers if they are reachable. The encoding must survive the record-constructor invariants of `GameState` and `TableState` on decode.
- `server/src/main/java/belote/app/table/TableActor.java`:
  - Add a `SnapshotStore` and a `TableStateCodec` to the three constructors. Note that `TableState` holds tokens and pseudos (NFR-11): never log the payload.
  - `change(TableState next)` (l.441) becomes `change(next, List<CounterIncrement>)`. It takes `next.nextVersion()`, then saves, then sets `state`, then runs the timer and broadcast code as today.
  - `onSetReady` (l.224) passes `[started/real]` when it calls `Engine.newGame`.
  - `accept` (l.420) passes `[finished/real]` when `after.phase() == GAME_OVER`. A `CANCELLED` close (l.425) passes nothing.
  - `close` (l.307) calls `delete` first, before `closed = true`. Every other caller passes `List.of()`.
- `server/src/main/java/belote/app/lobby/LobbyActor.java` -- add a `CounterStore` and a `TableStateCodec`/`SnapshotStore` pair to the constructors, handed to each new `TableActor`. `onCreateTable` (l.130) calls `increment(created/real)` before it builds the table.
- `server/src/main/java/belote/AppConfig.java`:
  - The `lobbyActor` bean (l.529) gets the `SqliteStore` bean and a `JsonTableStateCodec`.
  - `SUPPORTED_SNAPSHOT_SCHEMAS` (l.498) becomes `Set.of()`: `loadAll` then purges every row and logs each by `tableId`. The existing `snapshots loaded` log carries the purged count. Comment: until epic 4 reads them back.
- Tests:
  - `server/src/test/java/belote/app/store/RecordingStore.java` (new) -- an in-memory `SnapshotStore` and `CounterStore` that logs each call into a shared event list, and can be told to throw on the next save.
  - `TableActorTest` (l.88, l.1131) and `LobbyActorTest` (l.40) -- construct with it. In `TableActorTest`, the `Recorder` and the store write to one ordered list, so a test can check that `save(v)` comes before `view(v)`.
  - `server/src/test/java/belote/adapters/snapshot/JsonTableStateCodecTest.java` (new) -- the round-trip cases of the matrix, with states driven through `Engine` with a fixed seed.
  - `AppConfig` startup -- a test on a temp `DB_PATH` holding one snapshot row shows that it is gone after the context starts, or a direct test of the bean method, whichever the existing tests make easier.

## Tasks & Acceptance

**Execution:**
- [x] `server/.../app/table/TableStateCodec.java`, `server/.../adapters/snapshot/JsonTableStateCodec.java` + test -- the codec, version 1, with the round-trip cases.
- [x] `server/.../app/table/TableActor.java` -- the stores, save before adopt, increments, delete on close.
- [x] `server/.../app/lobby/LobbyActor.java` -- the stores passed to the tables; `created`.
- [x] `server/.../AppConfig.java` -- the wiring and the startup purge.
- [x] `server/src/test/**` -- `RecordingStore`, the constructor updates, and a test per matrix row.

**Acceptance Criteria:**
- Given a game played to `GAME_OVER` in a test, when the store's counters are read, then `created`, `started` and `finished` are each 1 for `real`.
- Given a table quit by its last player, or cancelled, when it is gone, then the store holds no snapshot for it.

## Design Notes

The increments are passed into `change` by the code that knows why the state changed. They are not inferred from a diff of two states, so the rematch (epic 7) can count `started` again without re-reading this code.

When a save fails, the table keeps its old state and ignores the message, which is AD-11's "applied whole or not at all". Telling the sender `INTERNAL_ERROR` and restarting the actor from its snapshot remain for epic 4. Until then, a store that keeps failing leaves the table stuck, but the logs show it.

`close` deletes the snapshot first. If the delete throws, the table neither closes nor tells anybody, so a later message can try again.

## Review Triage Log

Pass 1 (quick): high 0, medium 1 (findings 1-3, one root cause), low 3, false 0, maybe-false 0; finding 4 already deferred.

| # | Lens | Finding | Verdict | Evidence | Route |
|---|---|---|---|---|---|
| 1 | quick | A failed save on `DisplayOver` leaves the pause on for good: every move is refused `PAUSED`, and no timer fires again | medium | The display timer is one-shot and already fired; `onFailure` drops the message and nothing re-arms it | intent_gap, resolved by the human (2026-12-30): accepted until epic 4 (AD-11), decision written in the frozen block; deferred |
| 2 | quick | A failed save after `TurnTimeout` or `ForcedPlay` loses that timer: the seat is never auto-played, or is later played as `TIMEOUT` and counted absent | medium | Same root cause as 1: the fired timer is not re-armed after the dropped message | same as 1 |
| 3 | quick | A failed save or delete on the lobby's one-shot `SessionExpired`, or on the FR-47 cancel, is never retried | medium | Same root cause as 1; the Design Notes' "a later message can try again" only holds if a player acts | same as 1 |
| 4 | quick | A new table writes no snapshot before its first change | low | The creator's state is set in the constructor and never goes through `persist` | already deferred to epic 4 by the human (2026-12-30) |
| 5 | quick | The `next deal` and `auto play` logs were written before the save, with a version a failed save never adopts | low | Both logged `state.version() + 1` before `change`/`accept` | patch: logged after the change, with `state.version()` |
| 6 | quick | `decode` let `IllegalArgumentException` messages quoting payload parts, and other runtime exceptions, escape the "class only" contract | low | Only `JacksonException`, `NullPointerException` and `IllegalStateException` were wrapped | patch: wraps every `RuntimeException` by class; the bad-payload test now covers bad card codes |
| 7 | quick | An `AppConfig` javadoc line ran past 120 columns | low | About 150 characters, against the 120-column wrap of the file | patch: rewrapped |

## Verification

**Commands:**
- `cd server && mvn -q verify` -- expected: every test passes, `LayeringTest` included.

**Manual checks:**
- Start the server on a database that holds a snapshot: the startup log shows it purged, and the `snapshot` table is empty.
