---
title: 'Chrono de 15 s, jeu automatique et coups forcés'
type: 'feature'
ticket: '2'
created: '2026-12-05'
status: 'built'
baseline_revision: 'ef453e0936a95780b58c2abba46a898b17956dac'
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

**Problem:** A table waits forever for a seat that does not act, and a seat with a single possible move must still click it. The game can stall, which breaks CAP-6 (« La partie ne s'arrête jamais toute seule »).

**Approach:** The `TableActor` arms a 15 s turn timer for each seat in `toAct` and sends `AutoPlay(TIMEOUT)` when it fires. When `Engine.forcedSeat` names a seat, the table sends `AutoPlay(FORCED)` at once. The view carries each acting seat's remaining time, and the client shows a countdown and marks auto-played moves.

## Boundaries & Constraints

**Always:**
- AD-5: only the `TableActor` arms timers, through the injected `Scheduler` and `Clock`. Each timer carries a `TimerToken(version, type)` and is ignored when its version is no longer current. Durations come from `Timing.TURN_MS`.
- AD-14: the engine alone chooses the auto-played action and applies the belote exception of FR-20, through `Engine.forcedSeat` and `decide(AutoPlay)`. The actor only decides when to send it. Each auto-played move is its own change: `version` + 1 and one view to every watcher. A forced move is a message the table tells itself, never a loop inside one `handle`.
- Every seat in `toAct` has its own chrono, both doubled-team seats after a double included (`precisions-regles.md`, FR-5/FR-6).
- Decision: a seat keeps its deadline while it stays in `toAct`. When its partner acts after a double, it is re-armed with its remaining time at the new `version`, never restarted at 15 s. A seat entering `toAct` gets a fresh 15 s.
- The view carries remaining times only, never a date (convention Durées). Each seat's `game` holds `turnRemainingMs`, an object keyed by seat for the seats in `toAct`, absent when `toAct` is empty. The client counts down from the moment it receives the view and only displays it.
- An auto-played move is already marked by `recent.lastMove.auto`. The client shows it to the four seats.
- Every changed or new message shape has its fixture, checked by `FixturesRoundTripTest` and `protocol.test.ts`, and is documented in `protocol/README.md`.
- UI text is in French and usable at 360 px wide.

**Never:**
- The 1.5 s trick display, the 5 s deal score display and `nextDeal` belong to entry 3. In this entry, the next chrono starts as soon as the change is made, and `DEAL_OVER` arms no timer.
- The absence counter and table cancellation (entry 5), and the inactivity marking of FR-21 (epic 6).
- Double, redouble and belote on the wire (entry 4). Table tests may drive them through domain actions.
- The engine is not modified.

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|---|---|---|---|
| Turn starts | a change leaves seat S in `toAct` | a 15 s timer is armed for S; views show `turnRemainingMs[S]` ≈ 15000 | — |
| Timeout | 15 s elapse without S acting | `AutoPlay(S, TIMEOUT)` accepted; new view with `lastMove.auto = true` | — |
| Stale timer | S acts at 10 s, then the old timer fires | ignored: no change, no view | — |
| Forced card or pass | `forcedSeat` names S after a change (single legal card, or forced pass after a capot) | `AutoPlay(S, FORCED)` sent at once, without waiting for the chrono | a human command for S that arrives first wins; the forced message is then stale |
| Belote exception | S's only card is the trump K/Q and a declaration is open | not forced: S keeps the normal chrono | — |
| Double | two doubled-team seats in `toAct` | each has its own timer and its own `turnRemainingMs` | — |
| Four timeouts | four passes by timeout | redeal (FR-6); the new first speaker's chrono starts | — |
| Deal over | 8th trick played | no timer armed; no `turnRemainingMs` | — |

</frozen-after-approval>

## Code Map

- `server/.../app/table/TableActor.java` -- the single writer: `change(next)` bumps `version` and pushes views, `onPlay` calls `Engine.decide` with `Rng.of(dealSeed, rngCounter)`. Arm timers after every `change`, and add the timer and forced-move messages to `handle`.
- `server/.../app/table/TableMessage.java` -- sealed messages with compact-constructor null checks. Add `TurnTimeout(seat, TimerToken)` and `ForcedPlay(TimerToken)` in the same style.
- `server/.../app/lobby/LobbyActor.java` `onCreateTable` -- builds `new TableActor(tableId, seeds)`. It already holds `clock` and `scheduler`: pass them on.
- `server/.../app/TimerToken.java`, `Scheduler.java` (`schedule(actor, message, delayMs)` returns a `ScheduledTimer` with `cancel()`), `Clock.java`, `Timing.TURN_MS` -- reuse them as they are. `LobbyActor.armExpiry` is the pattern to follow.
- `server/src/test/.../app/ManualClock.java`, `ManualScheduler.java` (`advance(ms)` tells due messages on the calling thread, `pendingCount()`) -- drive the table tests.
- `server/.../domain/Engine.java` -- `forcedSeat(state)` returns the first seat in `toAct` with exactly one legal action. A trump K/Q offered with and without a declaration counts as two, which is the belote exception. `decide(AutoPlay)` returns the chosen move, marked `auto` in `recent.lastMove`. Do not modify it.
- `server/.../app/table/TableView.java`, `adapters/ws/protocol/TableViews.java` (`Game` record and `game(PlayerView)`) -- add the remaining times. The app `TableView` carries them next to `PlayerView`, and the adapter maps them to `turnRemainingMs`.
- `server/src/test/.../app/table/TableActorTest.java`, `adapters/ws/GameWebSocketTest.java` -- today the whole-deal tests play every seat by hand. With forced moves, a seat whose move is forced is played by the table: these tests must play only from views where the seat still has a `legalActions` choice and is not forced, and take the forced moves' views as they come.
- `protocol/fixtures/table-view-bidding.json`, `table-view-playing.json`, `table-view-deal-over.json`; `client/src/protocol.ts` (`Game` type and parser), `client/src/screens/GameScreen.tsx` (`SeatSpot` with `spot-active`, the `last-move` line), `client/src/styles.css`.

## Tasks & Acceptance

**Execution:**
- [x] `server/.../app/table/TableMessage.java`, `TableActor.java` -- the constructor takes `Clock` and `Scheduler`. After each change, (re)arm the turn timers of the `toAct` seats (a seat staying in `toAct` keeps its deadline), cancel the obsolete ones, and tell itself `ForcedPlay` when `forcedSeat` is present. On `TurnTimeout` or `ForcedPlay` with a current token, `decide(AutoPlay(...))` goes through the same accepted path as `onPlay`. Logs carry `tableId`, `version` and the reason.
- [x] `server/.../app/lobby/LobbyActor.java`, `AppConfig.java` -- pass the clock and scheduler to each new table.
- [x] `server/.../app/table/TableView.java`, `adapters/ws/protocol/TableViews.java` -- add the per-seat remaining time, computed when the view is built (deadline minus `clock.nowMillis()`, never negative).
- [x] `server/src/test/.../app/table/TableActorTest.java` -- cover every matrix row with `ManualClock` and `ManualScheduler`: a timeout at 15 s marked `auto` in the view, a forced card and a forced pass that go out without `advance`, a stale timer, the belote exception, two doubled seats with their own timers, a redeal after four timeouts, and no timer in `DEAL_OVER`. Adapt the whole-deal test to forced moves.
- [x] `server/src/test/.../adapters/ws/GameWebSocketTest.java` -- adapt the four-connection deal to forced moves.
- [x] `protocol/fixtures/*.json`, `protocol/README.md`, `FixturesRoundTripTest.java` -- add `turnRemainingMs` to the bidding and playing views, and add one view whose `lastMove` is auto-played.
- [x] `client/src/protocol.ts`, `protocol.test.ts` -- parse `turnRemainingMs`.
- [x] `client/src/screens/GameScreen.tsx`, `styles.css` -- show each acting seat's countdown in whole seconds, started when the view is received, and mark an auto-played last move « (auto) ».

**Acceptance Criteria:**
- Given a seat that never acts, when its turn starts, then no turn lasts longer than 15 s: the table plays for it and the four seats see the move marked automatic.
- Given four isolated browser contexts at one table, when it is a seat's turn, then all four see its countdown go down, including at 360 px wide.

## Implementation Notes

- `TableActor.change` re-arms the turn timers and tells itself `ForcedPlay` **before** sending the views, so the forced message is always queued ahead of any command answering that view.
- The seat whose move is accepted (human or auto) loses its deadline before the change: if it stays in `toAct` (it won the trick), it gets a fresh 15 s. A seat that stays in `toAct` without acting (doubled partner) keeps its deadline, re-armed at the new version with the remaining time; a timer that fires early against the clock is re-armed for the rest, as in `LobbyActor`.
- `TableView` carries `turnRemainingMs` (empty without a game or seat to act); the adapter omits it when empty.
- New fixture `table-view-auto-played.json`; `table-view-deal-over.json` now shows the last card as auto-played (it always is, but for the belote exception).
- `GameWebSocketTest`: on the wire a lone trump K/Q may be the belote exception (the declaration is off the wire), so the test waits up to 1 s for a forced view in that case only; any other single action is forced.
- Manual check in four browsers not run by the implementing agent.

## Plan Change Log

## Review Triage Log

| # | Finding | Verdict | Evidence | Route |
|---|---|---|---|---|
| 1 | `GameScreen.tsx` hides `lastMove` in `DEAL_OVER`, so the forced last card is never marked « (auto) » | low | The `last-move` span is guarded by `game.phase !== 'DEAL_OVER'`; the 8th trick's last card is forced and leads straight to `DEAL_OVER`. Met every deal. | patch |
| 2 | No test shows a stale `ForcedPlay` ignored while a seat is forced | medium | `aTimerMadeStaleByAMoveIsIgnored` sends `ForcedPlay(v-1)` when no seat is forced, so removing `isCurrent` would pass. Reachable: a command already queued before the change is handled before the forced message, and without the check the next forced seat would be played twice. | patch |
| 3 | AC 2 / manual check in four browsers at 360 px not run | low | Not a code defect: the check needs a human run. | rejected (surfaced at presentation) |
| 4 | Timer `aria-label` reads « 1 secondes restantes » | low | Template ignores the singular; plan requires French UI text. Direct correction. | patch |
| 5 | `TableView` compact constructor lacks a named null check for `turnRemainingMs` | low | Every other component uses `Objects.requireNonNull(..., name)`; a null gives an unnamed NPE in `putAll`. Direct correction. | patch |
| 6 | `GameWebSocketTest.awaitForcedMove` waits only 1 s for the forced view | medium | On a loaded machine a late forced view makes the test send a played card and fail the `auto` assertion. | patch |
| 7 | Curly apostrophe in `protocol/README.md` `WRONG_PHASE` line | low | Rest of the file uses straight apostrophes. Direct correction. | patch |

## Design Notes

A forced move is sent as a message, not played inline. Each move then gets its own `version`, snapshot (entry 8) and view. A human command that arrives first makes that message stale. The token for `ForcedPlay` is the `version` at which `forcedSeat` was seen.

A seat's deadline is kept in the actor next to `TableState`, not in it: it is derived timing, re-armed from `toAct`. Epic 4 decides how a restored table re-arms it.

```java
// after change(next):
for (Seat s : toAct) arm(s, deadline(s));        // TurnTimeout(s, new TimerToken<>(version, TURN))
Engine.forcedSeat(game).ifPresent(s -> tell(new ForcedPlay(new TimerToken<>(version, FORCED))));
```

## Verification

**Commands:**
- `cd server && mvn -q verify` -- expected: all tests pass, LayeringTest included
- `cd client && npm test && npm run typecheck && npm run build` -- expected: success

**Manual checks:**
- In four isolated browser contexts, one at 360 px: the countdown goes down for the acting seat, a seat left alone is played at 15 s with « (auto) », and the last card of each hand goes out on its own.
