---
title: "Annulation d'une table que personne ne joue"
type: 'feature'
ticket: '5'
created: '2026-12-12'
status: 'built'
baseline_revision: 'babcb1f2f329019f3816a4dc8fcee15c3770ad21'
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

**Problem:** A table whose four players have all gone silent plays itself forever: every turn times out, deals are redealt or played out by the table, and the table never disappears (FR-47). The architecture (AD-14) asks for a per-seat absence counter, separate from FR-21's inactivity counter.

**Approach:** Each `SeatState` counts the automatic moves the table played for it in a row. A `TIMEOUT` move adds one, a `FORCED` move changes nothing, and a move the player made resets it to zero. In epic 3 a disconnected seat is played by `TIMEOUT`, so it counts the same way; epic 4 adds `ABSENT`. When every seat has reached 3, the `TableActor` cancels the game through the closing path of entry 6, with the new exit reason `CANCELLED`. Every connection goes home with a message.

## Boundaries & Constraints

**Always:**
- AD-14: the counter lives in `SeatState`, so it is versioned with the table; it is not FR-21's inactivity counter, and nothing is shown on the wire.
- The counter changes only in the same change as the move it counts: an accepted `AutoPlay(TIMEOUT)` adds one to the auto-played seat, an accepted player move resets the acting seat. A refused command, a `FORCED` move, a pause, a redeal or a new deal changes no counter.
- Cancellation reuses entry 6's close: every watcher, seated ones included, gets `tableExit {reason: CANCELLED}`, the lobby removes the table, releases every session seated there and stops the actor. The move that made the fourth seat absent is not broadcast as a view.
- `CANCELLED` has a fixture read by `FixturesRoundTripTest` and `protocol.test.ts`, and a README line.

**Never:**
- `AutoPlay(ABSENT)`, disconnection detection at the table or FR-27 (epic 4). FR-21's inactivity signal and replacement (epic 6).
- Showing the counter in the views.

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|---|---|---|---|
| Nobody plays | four seats never act after the game starts | the table cancels right after the 3rd timeout of the last seat (the 12th timeout from the start, in the bidding of the third deal dealt); every connection gets `tableExit CANCELLED`; `openTable` then gets `UNKNOWN_TABLE`; the four sessions may create or join another table | — |
| Forced move | a seat at 2 gets an `AutoPlay(FORCED)` | its counter stays at 2 | — |
| Player resets | a seat at 2 plays a card or bids | its counter is 0; the table is not cancelled while it is below 3 | — |
| Three absent | three seats at 3, the fourth keeps playing | no cancellation | — |
| Before the game | no game yet | no counter changes, no cancellation | — |
| Client | `tableExit {reason: CANCELLED}` | home with « La partie a été annulée : plus personne ne jouait. » | — |

</frozen-after-approval>

## Code Map

- `server/.../app/table/SeatState.java` -- add `int absences` (≥ 0), 0 in `EMPTY` and `bound`, kept by `asReady`. Add pure helpers `afterAutoPlay(AutoPlay.Reason)` (`TIMEOUT` → +1, else unchanged) and `afterOwnMove()` (→ 0), and `isAbsent()` (≥ `ABSENT_AFTER = 3`).
- `server/.../app/table/TableState.java` -- `allAbsent()` (four bound seats, all absent). `withSeat` is reused.
- `server/.../app/table/TableActor.java` -- `onPlay` (accepted branch) and `autoPlay(seat, reason)` both call `accept(seat, accepted)`: give `accept` the seat's updated `SeatState` (player move → `afterOwnMove()`, auto play → `afterAutoPlay(reason)`) and apply it with `withSeat` in the same `change`. If that state is `allAbsent()`, call `close(next, CANCELLED)` instead of `change`. Generalise entry 6's `close(TableState last)` (it bumps the version, cancels the turn and display timers, sends `exit` to the remaining watchers, then `events.closed()`) to take the reason; add the constant `CANCELLED` beside `LEFT`/`CLOSED`. `refuseClosed` already refuses every late message, nothing to add.
- `server/.../app/lobby/LobbyActor.onTableClosed` -- already drops every `tableByToken` entry of the table and stops it: no change expected; add a test that the four seated sessions are released.
- `server/.../adapters/ws/protocol/Messages.java` -- `ExitReason` gains `CANCELLED`.
- `protocol/fixtures/table-exit-cancelled.json`, `protocol/README.md` (entry-6 section on `tableExit`), `FixturesRoundTripTest.java`.
- `client/src/protocol.ts` (`ExitReason` l.19, `EXIT_REASONS` l.184), `protocol.test.ts`, `labels.ts` (`EXIT_TEXT`). `TableScreen` goes home on any `tableExit` of its table through `tableReaction.ts` (review of entry 6): no change there, one `CANCELLED` case in `tableReaction.test.ts`.
- `server/src/test/.../app/table/TableActorTest.java` -- tests drive time with `ManualClock`/`ManualScheduler` (`advance(Timing.TURN_MS)`); `SeatState` helpers get a plain unit test.

## Tasks & Acceptance

**Execution:**
- [x] `server/.../app/table/SeatState.java`, `TableState.java` -- the counter and its helpers.
- [x] `server/.../app/table/TableActor.java` -- count in the accepted paths, cancel with `CANCELLED`, generalised `close`; class javadoc paragraph on FR-47.
- [x] `server/.../adapters/ws/protocol/Messages.java`, `protocol/fixtures/table-exit-cancelled.json`, `protocol/README.md`, `FixturesRoundTripTest.java`.
- [x] `server/src/test/...` -- `SeatStateTest` for the counting rules; `TableActorTest` for each matrix row with manual time (nobody plays → cancelled exactly at the 12th timeout and not before; a human move delays it; three absent seats do not cancel); `LobbyActorTest`: after a cancellation, the four sessions can create a new table.
- [x] `client/src/protocol.ts`, `protocol.test.ts`, `labels.ts`, `tableReaction.test.ts`.

**Acceptance Criteria:**
- Given a game where no seat acts, when the 11th turn times out, then the table is still open; when the 12th times out, then every connection gets `tableExit CANCELLED` and the next `openTable` of that link is refused `UNKNOWN_TABLE`.
- Given a seat at two automatic moves in a row, when it gets a forced move, then it still counts two; when its player then bids or plays, then it counts zero.
- Given a table whose four players stop acting, when the 3rd automatic move of the last seat is played, then every open tab of that table lands on the home screen with « La partie a été annulée : plus personne ne jouait. ».

## Implementation Notes

- `SeatState` gains the record component `absences`; `afterOwnMove()` returns the same instance at 0, so an accepted move of a present player leaves the seat equal. `TableActor.accept` now takes the counted `SeatState` and applies it with `withSeat` before `withGame`; `allAbsent()` there short-circuits to `close(after, CANCELLED)` (no view, no pause, timers cancelled). `close` takes the reason and logs it.
- `TableEvents.closed`, `TableViewSink.exit` and `Messages.ExitReason` javadocs mention the new cause; `GameWebSocketHandler` maps the reason by `ExitReason.valueOf`, so no adapter change was needed.
- Two existing tests left the whole game to the table (`aWholeGameIsPlayedByTheTableUntilGameOverAfterBothPauses`, `anExactTieAtOrAbove1000IsDealtOnceMoreLikeAnyOtherDeal`) and are now cancelled by FR-47 by design. `tableStep` and `TieFinder` share a new `commandOf`: North passes and plays its first legal action by command, so the table is never all absent; `TieFinder` replays the same moves through the engine, and still finds a tie seed.
- `aMoveOfThePlayerResetsItsCountAndDelaysTheCancellation`: after 11 timeouts the last seat passes itself (it redeals), then 8 timeouts leave the table open and the 9th, the third of that seat, cancels it.

## Plan Change Log

## Review Triage Log

### Pass 1 (quick) — high 0, medium 0, low 2, false 0, maybe-false 0, rejected 2

| # | Finding | Verdict | Route | Evidence / action |
|---|---|---|---|---|
| 1 | `close(…, CANCELLED)` sends `exit` before the lobby releases the four seated sessions (`events.closed()` is last and asynchronous): a session answering the exit with `createTable` can be refused `ALREADY_SEATED` | low | patch | Confirmed: `tableByToken` is cleared only on `TableClosed`; entry 6's `onLeave` calls `seatLeft` first for this reason. Fixed: `close` calls `events.seatLeft` for every bound seat before any `exit`; `TableActorTest` expects `seatLeft:token-N/E/S/W` then `closed`. |
| 2 | The forced-move row is tested only on `SeatState`, not through `onForcedPlay → autoPlay → accept` | low | reject | The counter is not on the wire (AD-14) and no reachable game makes the cancellation time differ by a forced move; an actor-level test would need to expose the counter. `autoPlay` passes its `reason` unchanged to `afterAutoPlay`, which `SeatStateTest` covers. |
| 3 | The "Before the game" row has no test | low | reject | No path counts without a game: `onPlay` refuses `NO_GAME` before `accept`, and turn timers are armed only with a game. |
| 4 | `SeatState` javadoc dropped the FR-21 counter from "later entries add" | low | patch | Fixed: "Later entries add connection, FR-21's inactivity counter and the last `cmdId`." |

Matrix audit: every row covered by a passing test (forced row: `SeatStateTest`). After the patches: `mvn -q verify` (453 tests), `npm test` (233), `typecheck`, `build` pass.

## Design Notes

A forced move is the table's own doing, not a sign of absence, hence no count. The forced exception of belote (a trump K/Q that may be declared is never forced) needs no special case: such a seat is timed out like any other.

With manual time, after `ready` the bidding starts with the seat after the dealer; each `advance(TURN_MS)` times one seat out (a pass), four passes redeal, so seat counters go 1,1,1,1 → 2,2,2,2 → 3,3,3,3 and the cancellation comes at the 12th advance, never at the 11th.

## Verification

**Commands:**
- `cd server && mvn -q verify` -- expected: all tests pass, LayeringTest included
- `cd client && npm test && npm run typecheck && npm run build` -- expected: success

**Manual checks:**
- Four isolated browser contexts start a game and stop acting: after about 3 minutes (12 turns of 15 s), all four are home with the cancellation message.
