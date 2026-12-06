---
title: "Enchaînement des donnes jusqu'à 1000 points"
type: 'feature'
ticket: '3'
created: '2026-12-05'
status: 'built'
baseline_revision: '2d222d2121dc96338e39cfc6b1317e9f2ed90775'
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

**Problem:** A played-out deal stays in `DEAL_OVER` forever, so a game never goes past its first deal, and a complete trick vanishes as soon as the next card is led. Retro A9: nothing says the table must call `nextDeal`, and a move during `DEAL_OVER` gets a player-error code.

**Approach:** Tricks 1–7 do not pause play: the client shows the last trick in a « Dernier pli » area beside the trick in progress. After the 8th trick the `TableActor` holds two display pauses (AD-5): `TRICK_DISPLAY_MS` on the 8th trick, then `DEAL_SCORE_DISPLAY_MS` on the deal score, then `Engine.nextDeal`, until `GAME_OVER`. The view says which pause is on; the client shows the deal score, the cumulated score and the end of the game.

**Decisions (human, 2026-12-06):**
- The last trick stays visible at the same time as the next trick being played. No pause and no refusal after tricks 1–7: the next leader may lead at once and their 15 s chrono starts at once, as today. This replaces the ticket's 1.5 s pause after every trick.
- A move refused during a pause gets a new table code `PAUSED`, distinct from player errors; the client shows no error text for it.

## Boundaries & Constraints

**Always:**
- AD-5: each pause is a timer armed by the `TableActor` through the injected `Scheduler`, with a `TimerToken(version, DISPLAY)`; a stale one is ignored. Durations come from `Timing`. The trick pause starts with the change that accepts the 8th trick's last card (one version, one view); moving to the deal-score pause and ending it are each their own change: `version` + 1 and one view to every watcher.
- No turn timer and no `ForcedPlay` during a pause. After `nextDeal`, the seats in `toAct` get a fresh 15 s and forced moves go out as in entry 2.
- `nextDeal` with `Rng.of(dealSeed, rngCounter)`. In `GAME_OVER` both pauses still run, then the table stays in `GAME_OVER` with no timer.
- An exact tie at or above 1000 is the engine's (`GameEndTest`): the table calls `nextDeal` for every `DEAL_OVER`, never checks the score itself.
- Every changed or new message shape has its fixture, checked by `FixturesRoundTripTest` and `protocol.test.ts`, and is documented in `protocol/README.md`. UI text in French, usable at 360 px.

**Never:**
- The engine is not modified.
- Rematch and series (epic 7), absence counting and cancellation (entry 5), snapshot (entry 8).

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|---|---|---|---|
| Trick complete (1–7) | 4th card of a trick accepted | one view, no pause; leader's chrono at 15 s; `recent.lastTrick` shown in « Dernier pli » until the next trick completes | — |
| 8th trick | last card accepted | pause `trick` 1.5 s (8th trick shown, no `turnRemainingMs`), then pause `dealScore` 5 s, then `nextDeal`: new dealer, `BIDDING`, first speaker's chrono | — |
| Move during a pause | a seat plays while a pause is on | refused `PAUSED`, no change | not a player error, no text |
| Stale display timer | a pause timer of an older version fires | ignored | — |
| Game won | 8th trick takes a team to ≥ 1000 with the higher score | `GAME_OVER` after both pauses; no timer, no next deal | moves refused `GAME_OVER` by the engine |
| Exact tie ≥ 1000 | engine leaves the deal in `DEAL_OVER` | one more deal, as any other | — |
| Forced first bid after a deal | first speaker has a single legal move | played when `nextDeal` is adopted, not during a pause | — |

</frozen-after-approval>

## Code Map

- `server/src/main/java/belote/app/table/TableActor.java` -- `accept` (l. ~213) → `change` → `armTurns` and `ForcedPlay` (entry 2). When the accepted state is `DEAL_OVER`/`GAME_OVER`, the same change sets pause `TRICK` and arms the display timer instead of turns and forced play. `onPlay` l. ~163 rejects in `DEAL_OVER` with `WRONG_PHASE`: replace by « pause on → `PAUSED` »; outside a pause, `GAME_OVER` falls through to the engine's `GAME_OVER` refusal. `autoPlay` and `onForcedPlay` must not fire during a pause (no timers armed, stale tokens).
- `server/src/main/java/belote/app/table/TableState.java` -- record `(game, seats, version)`. Add `Optional<Pause> pause` (`TRICK`, `DEAL_SCORE`) with `withPause`/`withoutPause`; keep `INITIAL` and the compact constructor's checks.
- `server/src/main/java/belote/app/table/TableMessage.java` -- add `DISPLAY` to `Timer` (l. 71) and `DisplayOver(TimerToken<Timer>)`, in the style of `TurnTimeout` (l. 82).
- `server/src/main/java/belote/domain/Engine.java` `nextDeal(state, rng)` -- throws outside `DEAL_OVER`; read only, as `GameState.winner()`.
- `server/src/main/java/belote/app/Timing.java` -- `TRICK_DISPLAY_MS`, `DEAL_SCORE_DISPLAY_MS` exist.
- `server/.../app/table/TableView.java`, `adapters/ws/protocol/TableViews.java` -- add `pause: "trick" | "dealScore"` beside `turnRemainingMs`, absent otherwise.
- `server/src/test/.../app/table/TableActorTest.java`, `adapters/ws/GameWebSocketTest.java` -- whole-deal tests stop at `DEAL_OVER` today; advance the `ManualScheduler` through the pauses (table), wait for the pause-end views (WebSocket).
- `protocol/fixtures/` -- existing `table-view-deal-over.json`, `rejected-wrong-phase.json`; add `table-view-pause-trick.json`, `table-view-pause-deal-score.json`, `table-view-game-over.json`, `rejected-paused.json`. `protocol/README.md` l. 89 says `WRONG_PHASE` covers moves after the 8th trick: rewrite.
- `client/src/protocol.ts` (`turnRemainingMs` l. 91/299: add `pause` the same way; `RejectionCode` gets `PAUSED`), `labels.ts` (`REJECTION_TEXT`), `screens/TableScreen.tsx` (l. 28 `setRefusal`: skip `PAUSED`), `screens/GameScreen.tsx` (`shownTrick`/`trickIsLast` l. 95–96 show `lastTrick` in the centre only when no trick is in progress; `DealScore` l. 178 shown in any `DEAL_OVER`/`GAME_OVER`; status line l. 161), `styles.css`.

## Tasks & Acceptance

**Execution:**
- [x] `TableState.java`, `TableMessage.java`, `TableActor.java` -- pause state, `DisplayOver` with a current token, the trick → deal-score → `nextDeal` (or stay in `GAME_OVER`) sequence after the 8th trick, no turn/forced timers during a pause, `PAUSED` refusal. Logs carry `tableId`, `version`, the pause kind.
- [x] `TableView.java`, `TableViews.java` -- carry the pause.
- [x] `TableActorTest.java` -- one test per matrix row with `ManualClock`/`ManualScheduler`, and a whole game played in `AutoPlay` (only `advance`) until `GAME_OVER`, asserting the display delays are `Timing`'s. Adapt the existing whole-deal test.
- [x] `GameWebSocketTest.java` -- adapt the four-connection deal to the pauses.
- [x] `protocol/fixtures/*.json`, `protocol/README.md`, `FixturesRoundTripTest.java` -- the four fixtures above; README documents `pause`, `PAUSED` and the sequence after the 8th trick.
- [x] `client/src/protocol.ts`, `protocol.test.ts`, `labels.ts` -- parse `pause` and `PAUSED`.
- [x] `client/src/screens/GameScreen.tsx`, `TableScreen.tsx`, `styles.css` -- a compact « Dernier pli » area (four cards with seat names) beside the trick in progress during `PLAYING`; the 8th trick in the centre during pause `trick`; the deal score during pause `dealScore`; the cumulated score always; an end-of-game screen naming the winning team with the final score; no error text for `PAUSED`.

**Acceptance Criteria:**
- Given a trick of 1–7 just completed, when the next card is led, then all four players still see the previous trick in « Dernier pli » beside the trick in progress.
- Given the 8th trick completed, when the four players watch, then each sees that trick for 1.5 s, the deal score for 5 s, and the next deal start on its own.
- Given a team reaching 1000 with the higher score, when the last deal's pauses end, then each player sees an end-of-game screen with the winning team and the final score, and nothing more is dealt.
- Given four isolated browser contexts, one 360 px wide, when a game is played, then all of the above is readable without horizontal scrolling.

## Implementation Notes

- `Pause` is its own enum in `belote.app.table` (`TRICK`, `DEAL_SCORE`), carrying its `Timing` duration. `TableState` checks that a pause only comes with a game in `DEAL_OVER`/`GAME_OVER`; `TableView` that it only comes with a game and no turn time. On the wire it is `TableViews.PauseKind`, serialised `"trick"`/`"dealScore"`.
- `TableActor.change` arms only the display timer while a pause is on (turn timers cancelled, deadlines cleared, no `ForcedPlay`); `onTurnTimeout`/`onForcedPlay` also ignore any message during a pause. The table's `WRONG_PHASE` constant is gone: the engine still produces `WRONG_PHASE` for an action out of its phase.
- `table-view-deal-over.json` was renamed `table-view-pause-trick.json` (with `pause: "trick"`): a `DEAL_OVER` view without a pause is no longer sent.
- Beyond the four fixtures listed: `rejected-game-over.json`. The engine's `GAME_OVER` refusal now reaches players after a game, and the client parser dropped unknown codes; `RejectionCode` and `REJECTION_TEXT` gain `GAME_OVER`.
- `GameWebSocketTest`: the four player connections answer the server's pings (`keepAlive`), since the deal and its 6.5 s of pauses outlast `DISCONNECT_MS`.
- The « forced first bid after a deal » row cannot happen as such (a first speaker always has several legal bids): `forcedMovesWaitForTheNextDealThenGoOutAtOnce` checks that a current `ForcedPlay`/`TurnTimeout` does nothing during a pause, and that forced passes after a capot go out at once in the next deal. The exact-tie row uses a seed found by replaying the engine as the table plays (`TieFinder`).
- Client: « Dernier pli » is shown during `PLAYING` once a trick is complete; the centre shows the last trick only when no trick is in progress (and the 8th during pause `trick`); `DealScore` during pause `dealScore` and on the end-of-game screen; `PAUSED` shows no text.

## Plan Change Log

## Review Triage Log

Loop 0, lens `quick`:

| # | Finding | Verdict | Route | Evidence |
|---|---|---|---|---|
| 1 | Whole-game test never checks that the winning deal goes through both pauses | medium | patch | The loop stops at the first pause-less `GAME_OVER` view; if `accept` set no pause on `GAME_OVER` it would still pass, and no other test covers the matrix row « Game won ». |
| 2 | Whole-game test is not advance-only and checks pause durations only for 2 deals | low | rejected | Advance-only cannot end: an auto-play in bidding is a pass, so every deal is redealt. The durations are checked against `Timing` for the first two deals and `Pause` takes them from `Timing` in one place. The fix would edit this plan. |
| 3 | AD-5 l. 90 of the architecture still says every trick stays 1.5 s | medium | patch | The 2026-12-06 decision removes the pause after tricks 1–7; agents reading AD-5 would reintroduce it. |
| 4 | `pause` / `PAUSED` / `Pause` may clash with the FR-23 reconnection pause | low | rejected | During the FR-23 pause only the paused seat could act, so no refusal code is needed for it, and its wire field is `pauseRemainingMs`, distinct from `game.pause`. A future clash is possible but not shown; a rename of the frozen code `PAUSED` is the human's call. Surfaced to the human. |
| 5 | `statusText` says « Partie terminée » for a `DEAL_OVER` view without a pause | low | patch | The server no longer sends it, but the parser accepts it and the fix is one condition. |
| 6 | No evidence of the 4-browser / 360 px check | — | rejected (not a code defect) | Manual check, left to the human at presentation. |

## Design Notes

The pause lives in `TableState`, not only in timers: it is table state the view shows and entry 8 will snapshot. The deal end is read from the engine's phase; the actor does not count cards. The « Dernier pli » area is client-only: `recent.lastTrick` is already in the view.

```java
// accept(seat, accepted): the same change carries the pause
if (phase is DEAL_OVER or GAME_OVER) changeInPause(state.withGame(next).withPause(TRICK)); // arms DISPLAY only
// onDisplayOver(current token): TRICK -> pause(DEAL_SCORE)
//   DEAL_SCORE & DEAL_OVER -> change(withoutPause().withGame(nextDeal)); DEAL_SCORE & GAME_OVER -> endPause, no timer
```

## Verification

**Commands:**
- `cd server && mvn -q verify` -- expected: all tests pass, LayeringTest included
- `cd client && npm test && npm run typecheck && npm run build` -- expected: success

**Manual checks:**
- In four isolated browser contexts, one at 360 px: « Dernier pli » beside the trick in progress, the 8th trick 1.5 s, each deal score 5 s, the next deal starts alone, the end-of-game screen appears.
