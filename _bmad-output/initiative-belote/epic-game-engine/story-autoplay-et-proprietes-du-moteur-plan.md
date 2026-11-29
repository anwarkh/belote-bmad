---
title: "AutoPlay et propriétés du moteur"
type: 'feature'
ticket: '7'
created: '2026-11-29'
status: 'built'
baseline_revision: 'b61e79d17ead17bdefb35daf38f6257ac72ed43f'
route: 'full'
route_source: 'auto'
risk: 'medium'
review: 'quick'
review_source: 'pinned'
lenses_ran: ['quick']
review_loop_iteration: 0
context:
  - '{project-root}/_bmad-output/initiative-belote/prd-belote-contree/prd-belote-contree.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** The table (epic 3) has no way to play for a seat whose chrono ran out, who is absent, or who holds a single legal card (FR-19, FR-20, AD-14), and `recent.lastMove.auto` is always false. The engine's properties over whole games are only checked with players choosing every action.

**Approach:** Add the engine action `AutoPlay(seat, reason ∈ {TIMEOUT, FORCED, ABSENT})`. `decide` turns it into the player action the engine picks: a pass while bidding, a legal card drawn with the deal's `Rng` while playing, never a declaration. `Engine.forcedSeat(state)` tells the table when an `AutoPlay(FORCED)` is due. Property tests then play whole games with AutoPlay.

## Boundaries & Constraints

**Always:** `AutoPlay` is an `Action` but never in `legalActions`; `legalActions` stays exactly the set of player actions `decide` accepts. `AutoPlay` is accepted iff the game is not over and its seat is in `toAct` (after a double, either doubled-team seat), and for `FORCED` iff `forcedSeat(state)` is that seat. Rejections follow `RejectCode`'s precedence: `GAME_OVER`, `NOT_YOUR_TURN`, then the new `NOT_FORCED`. While bidding it is exactly `Pass(seat)` (redeal after four passes included, FR-6, FR-19). While playing it is `PlayCard(seat, card)` with `Declaration.NONE`, the card drawn by `rng.nextInt(n)` among the seat's legal cards in hand order (AD-12); the accepted state's counter includes that draw. Events are those of the chosen action. `recent.lastMove` is `Move(seat, chosenAction, true)`. `forcedSeat(state)` is present iff the phase is `PLAYING` and the seat to play has exactly one legal action: one legal card and no declaration offered with it, so a lone trump king or queen with belote or rebelote offered is not forced (FR-20, precisions-regles). Everything from 2.1 to 2.6 still holds.

**Never:** A chrono, a counter of auto moves in a row, absence or cancel rules, or any call of `decide` by the engine itself (epic 3, AD-14). A reason in the view or a new event for the auto move. Code outside `belote.domain` main and test.

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| Timeout while bidding | E to speak, `AutoPlay(E, TIMEOUT)` | same state and events as `Pass(E)`, `lastMove` auto | — |
| Four auto passes | four `AutoPlay(_, ABSENT)` from the deal's start | `Redealt`, `DealStarted(next dealer)`, new deal | — |
| After a double | doubled team N and S to act, `AutoPlay(S, TIMEOUT)` | S passes, N left to act | — |
| Timeout while playing | 3 legal cards | one of them, drawn by `Rng`, no declaration, counter +1 | — |
| Same seed | same state and counter | same card | — |
| Forced due | one legal card, not a trump K/Q with a declaration | `forcedSeat` = that seat; `AutoPlay(FORCED)` plays it | — |
| Belote exception | trump K and Q both legal, belote offered (a lone legal K with the Q in hand cannot happen: the Q ranks just below the K; author, 2026-11-29) | `forcedSeat` empty; `AutoPlay(TIMEOUT)` plays K or Q without belote | `AutoPlay(FORCED)` → `NOT_FORCED` |
| Rebelote exception | only legal card is the trump Q, K played earlier by the seat | `forcedSeat` empty | `AutoPlay(FORCED)` → `NOT_FORCED` |
| Not forced | several legal cards, or bidding | `forcedSeat` empty | `AutoPlay(FORCED)` → `NOT_FORCED` |
| Wrong seat | seat not in `toAct`, or `DEAL_OVER` | state unchanged | `NOT_YOUR_TURN` |
| Game over | `GAME_OVER` | state unchanged | `GAME_OVER` |

</frozen-after-approval>

## Code Map

- `server/src/main/java/belote/domain/Action.java` -- add `record AutoPlay(Seat seat, Reason reason)` and its nested `enum Reason { TIMEOUT, FORCED, ABSENT }`; Javadoc: engine action sent by the table, never offered in `legalActions`.
- `.../RejectCode.java` -- add `NOT_FORCED`; precedence Javadoc: game over, not your turn, not forced, wrong phase, illegal bid or card.
- `.../Engine.java` -- `decide`: after `checkRng`, an `AutoPlay` goes to a new `autoPlay(state, auto, rng)` before the `legalActions` check; the sealed switch gets an unreachable `AutoPlay` case. `autoPlay` checks the codes, then reuses `pass(...)` or `playCard(...)` with the chosen action, drawing the card with `legalCards(state.hand(seat), state.currentTrick(), seat, trump)` and `rng.nextInt`, and sets `Move(..., true)` through `withRecent`. Add public `forcedSeat(GameState)` on `legalActions(state, seat).size() == 1` in `PLAYING`. Drop the "until entry 2.7" comment at line 93.
- `.../Recent.java:27` -- `auto` Javadoc: true when the action came from an `AutoPlay`.
- `server/src/test/java/belote/domain/GameStates.java` -- builder already covers bidding, doubles and mid-trick states; reuse it, add nothing unless a matrix row needs it.
- `.../BiddingTest.java` -- `candidates(seat)` is the universe of player actions; keep `AutoPlay` out of it.
- `.../PlaySweepTest.java` -- `assertCandidates`, `assertViews`, `assertDealOver`, `assertGame`, `choose` are the existing property checks; reuse them. `assertGame` replays from `lastMove.action`, which no longer replays an auto move; replay auto-play games from the recorded actions instead.

## Tasks & Acceptance

**Execution:**
- [x] `server/src/main/java/belote/domain/{Action,RejectCode,Recent}.java` -- `AutoPlay`, `Reason`, `NOT_FORCED`, Javadoc -- FR-19, FR-20, AD-14.
- [x] `server/src/main/java/belote/domain/Engine.java` -- `autoPlay`, `forcedSeat`, `decide` routing -- FR-19, FR-20, AD-12.
- [x] `server/src/test/java/belote/domain/AutoPlayTest.java` (new) -- one test per matrix row.
- [x] `server/src/test/java/belote/domain/PlaySweepTest.java` -- new sweeps: whole games with random legal bids and `AutoPlay(TIMEOUT)` cards to `GAME_OVER`, replayed identically from the seed and from the recorded actions; long runs of all-`AutoPlay` deals that redeal, the dealer turning each time; at every state of these sweeps `assertCandidates`, `assertViews`, `AutoPlay` accepted iff its seat is to act, `FORCED` iff `forcedSeat`, and no view holding the seed, the counter or another hand.

**Acceptance Criteria:**
- Given random games from `newGame(seed)` with random legal bids and auto-played cards, when each one ends, then it is `GAME_OVER` with a valid winner, and the same seed replays it identically.
- Given the server build and the Docker image build, when they run the tests, then all pass.

## Implementation Notes

- `decide` routes an `AutoPlay` to `autoPlay` right after `checkRng`; the player-action path and the `AutoPlay` path share a new private `apply(state, action, rng, auto)` that runs the sealed switch and sets `Move(seat, action, auto)`. A card auto play always draws once, even with a single legal card (`FORCED`), so its counter is +1.
- Matrix row "Belote exception" cannot be reached as written: whenever the trump king is legal, the trump queen in the same hand is legal too (no trump ranks between them). `AutoPlayTest.theTrumpKingWithBeloteOfferedIsNotForced` checks the closest state (king and queen both legal, belote offered): `forcedSeat` empty, `FORCED` rejected `NOT_FORCED`, `TIMEOUT` plays the king without belote. A lone trump king with the queen elsewhere is forced.
- Matrix row "Four auto passes": as with four player passes, the redealt state keeps the fourth pass as `recent.lastMove` (now marked auto); only `nextDeal` clears it.
- `PlaySweepTest.assertGame` now replays from a recorded action list (`Game(states, actions)`, `null` for `nextDeal`), for both the player games and the auto-played games.

## Plan Change Log

## Review Triage Log

Pass 1 (quick): 0 high, 0 medium, 3 low (2 patched, 1 rejected), 0 false. No unmet AC, no engine bug.

| # | Finding | Verdict | Route | Evidence |
|---|---------|---------|-------|----------|
| 1 | `assertAutoPlay` checks only `PlayerView`'s top-level component types for a seed or counter; one nested in `recent`, `contract` or `score` would pass | low | rejected | Real gap in the test, but no nested view type has a `long` (`Score` is two ints, `Recent` holds tricks, moves, declarations, results), so nothing leaks today; a recursive type walk adds test machinery for an unlikely regression. |
| 2 | `assertAutoPlay` repeats the hand checks of `assertViews`, run on the same states | low | patch | Confirmed: both sweeps call `assertViews(state)` right before `assertAutoPlay(state)`; deleting the copy is a direct correction. |
| 3 | Two edited Javadoc lines in `PlaySweepTest` (`playGame`, `assertGame`) exceed 120 characters | low | patch | Confirmed in the diff; the file otherwise wraps at 120. |

## Design Notes

`NOT_FORCED` is a new code: the table sends `FORCED` only when `forcedSeat` says so, so it flags a table bug rather than a player error, and reusing `ILLEGAL_CARD` would hide that. It never reaches a client, since clients never send `AutoPlay`. Drawing only among plain plays (not among all `legalActions`) keeps every card equally likely and never declares.

```java
case AutoPlay auto -> // in decide, before the legality check
    autoPlay(state, auto, rng); // → Rejected(code) | Accepted with Move(seat, chosen, true)
```

## Verification

**Commands:**
- `cd server && mvn -q -Dmaven.repo.local=D:/cache/m2 package` -- expected: BUILD SUCCESS, all tests green
- `docker compose -f deploy/compose.yaml build app` -- expected: image builds with tests green (skip and report if Docker Desktop does not answer)

**Result (2026-11-29, after the review patch):** `mvn package` BUILD SUCCESS, 206 tests and 0 failures (`AutoPlayTest` 12, `PlaySweepTest` 4 with 12 auto-played games replayed from their seed and 4 × 40 all-auto redeals). `docker compose build app` builds the image, and its `mvn -B -q package` stage runs the tests.
