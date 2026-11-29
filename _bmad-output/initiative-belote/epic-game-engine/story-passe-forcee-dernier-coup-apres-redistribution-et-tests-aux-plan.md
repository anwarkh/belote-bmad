---
title: "Passe forcée, dernier coup après redistribution et tests aux frontières"
type: 'feature'
ticket: '9'
created: '2026-11-29'
status: 'built'
baseline_revision: '3865a2748dc699467888017f9fbd63185d8822b1'
route: 'full'
route_source: 'auto'
risk: 'medium'
review: 'quick'
review_source: 'pinned'
lenses_ran: ['quick']
review_loop_iteration: 0
context:
  - '{project-root}/_bmad-output/initiative-belote/spec-belote-contree/precisions-regles.md'
  - '{project-root}/_bmad-output/initiative-belote/epic-game-engine/epic-game-engine-retrospective.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** Two rule decisions of 2026-11-29 are not in the engine: after a capot each seat that can only pass waits a full chrono (`forcedSeat` is empty in bidding), and a redeal keeps the discarded deal's fourth pass as `recent.lastMove`. The epic 2 retrospective also found three behaviours no test pins: the score across a mid-game redeal, FR-8 with a partner master by a trump, and belote/rebelote mixed with `AutoPlay`.

**Approach:** Widen `forcedSeat` to bidding and clear `lastMove` on every redeal; then add the boundary tests, including a whole-game sweep where cards come from players and from `AutoPlay` alike.

## Boundaries & Constraints

**Always:** `forcedSeat(state)` names the seat iff the phase is `BIDDING` or `PLAYING` and that seat, being to act, has exactly one legal action (precisions-regles FR-20/FR-19). In bidding that is only ever `Pass` (after a capot); after a double each doubled seat has `Pass` and `Redouble`, so neither is forced. `AutoPlay(FORCED)` in bidding plays that `Pass`. A redeal after four passes, by players or by `AutoPlay`, leaves the new deal's `recent.lastMove` empty, as `nextDeal` does; `recent.dealResult` is still kept (precisions-regles FR-6/FR-17). Every other `decide` keeps setting `lastMove`. Events are unchanged. Everything from 2.1 to 2.7 still holds.

**Never:** A new action, event, reject code or view field. A chrono or table rule. The refactors of entry 8. Code outside `belote.domain` main and test.

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| Pass forced after a capot | W bid a capot, N to speak | `forcedSeat` = N; `AutoPlay(N, FORCED)` = `Pass(N)`, `auto` | — |
| Not forced while bidding | opening, or a doubled seat (`Pass`, `Redouble`) | `forcedSeat` empty | `AutoPlay(FORCED)` → `NOT_FORCED` |
| Redeal by players | four `Pass` mid-game, score 400/260 | new deal, score 400/260, `lastMove` empty, `dealResult` kept | — |
| Redeal by AutoPlay | four `AutoPlay` passes | `lastMove` empty | — |
| Partner master by trump | spade led, partner trumped and is master, seat has no spade and a higher trump | every card of the hand legal | — |
| Rebelote after an auto first card | trump K by `AutoPlay`, later trump Q with `REBELOTE` | accepted, team gets 0 belote points | — |
| Belote then auto second card | trump K with `BELOTE`, trump Q by `AutoPlay` | no rebelote, team gets 0 belote points | — |

</frozen-after-approval>

## Code Map

- `server/src/main/java/belote/domain/Engine.java` -- `forcedSeat`: drop the `PLAYING`-only guard for "not `DEAL_OVER`/`GAME_OVER`", keep `legalActions(state, seat).size() == 1`; update its Javadoc. `autoPlay` needs no change (bidding already yields `Pass`). `apply`: do not set `lastMove` when the accepted events hold `DealStarted` (only the 4-pass redeal emits it through `decide`).
- `.../Recent.java` -- `lastMove` Javadoc: empty at the start of a game and of every new deal, redeals included.
- `server/src/test/java/belote/domain/AutoPlayTest.java` -- `fourAutoPassesRedealWithTheNextDealer` (asserts the kept pass, line ~71) and `severalLegalCardsOrBiddingAreNotForced` (capot case, ~201) flip; add the capot-forced row.
- `.../PlaySweepTest.java` -- three places assume a `lastMove` after every action: the player-game loop (~102), `assertAutoPlay` (~232) and `assertGame` (~307); after a redeal expect it empty. `assertAutoPlay` asserts a forced seat is in `PLAYING` (~216); widen to bidding (`Pass`). Add a mixed sweep: `playGame`-like, each card either `choose(...)` (declarations favoured) or `AutoPlay`, at random; check `assertCandidates`, `assertViews`, `assertAutoPlay`, `assertGame`, and that both belote paths of the matrix occur.
- `.../GameEndTest.java` -- `theLastResultSurvivesARedealOfTheNextDeal` starts at a non-zero score: assert the score and the empty `lastMove` too.
- `.../CardPlayTest.java` -- next to `aSeatThatCannotFollowMayPlayAnyCardWhenItsPartnerIsMaster` (~56, plain master), add the trump-master case.
- `.../BeloteTest.java` -- the two mixed scenarios through real `decide` calls, checking `belotePoints` and the scored `DealResult` belote.
- `.../DealTest.java`, `CardPlayTest.java:220` -- assert the 4-pass event order and a plain pass's `lastMove`; they still hold.

## Tasks & Acceptance

**Execution:**
- [x] `server/src/main/java/belote/domain/{Engine,Recent}.java` -- `forcedSeat` in bidding, no `lastMove` after a redeal, Javadoc -- FR-20/FR-19, FR-6/FR-17.
- [x] `server/src/test/java/belote/domain/{AutoPlayTest,GameEndTest,CardPlayTest,BeloteTest}.java` -- one test per matrix row, flipped tests.
- [x] `server/src/test/java/belote/domain/PlaySweepTest.java` -- redeal-aware `lastMove` checks, forced bidding in `assertAutoPlay`, the mixed player/AutoPlay sweep.

**Acceptance Criteria:**
- Given random games where each card is played by a player or by `AutoPlay`, when each ends, then it is `GAME_OVER` with a valid winner, replays identically from its seed, and both mixed belote paths occurred at least once across the sweep.
- Given the server build and the Docker image build, when they run the tests, then all pass.

## Implementation Notes

- `Engine.apply` returns the accepted decision untouched when its events hold `DealStarted`, so both the player and the `AutoPlay` fourth pass leave the redealt deal's `recent` as `deal` builds it (`Recent.NONE`, or `NONE.withDealResult(last)`).
- The capot matrix row uses the builder's seats: after W's capot, S speaks first and N last (`passes(2)`); both are forced.
- The mixed sweep (`mixedPlayerAndAutoPlayedGamesEndWithAWinnerAndReplay`, 30 seeds) auto-plays every forced action (bidding passes after a capot included), and on a trump K/Q with a declaration offered peeks at the card `AutoPlay` would draw: when it is a card of the pair with belote offered on it, or after the seat's belote, it takes the auto play 3 times in 4. Paths (a) and (b) are counted from the recorded game and asserted positive; `assertDealOver` runs on every scored deal.

## Plan Change Log

## Review Triage Log

Pass 1 (quick): 0 high, 0 medium, 1 low patched, 1 false. No unmet AC, no engine bug.

| # | Finding | Verdict | Route | Evidence |
|---|---------|---------|-------|----------|
| 1 | `BeloteTest.aRebeloteAfterAnAutoPlayedKingIsAcceptedAndEarnsNothing` asserts `forcedSeat` empty while S leads with every card legal, so it proves nothing about the rebelote offer | low | patch | Confirmed: S leads after winning with KH. Replaced by an assertion that `legalActions` offers `QH` with `REBELOTE`. The lone-queen-not-forced case is in `AutoPlayTest.theTrumpQueenWithRebeloteOfferedIsNotForced`, and `hasPlayed` reads the finished tricks whether the king was auto-played or not. |
| 2 | The Docker half of the second AC has no recorded result | false | rejected | The orchestrator ran `docker compose -f deploy/compose.yaml build app` after implementation (exit 0); the result is recorded under Verification. |

## Design Notes

Clearing `lastMove` in `apply` keyed on `DealStarted` keeps `pass` unchanged and covers player and auto redeals at once. The mixed sweep must reach both belote paths by construction: favour declarations when offered, and auto-play the other card of the pair often enough; assert the counts are positive rather than hoping.

## Verification

**Commands:**
- `cd server && mvn -q -Dmaven.repo.local=D:/cache/m2 package` -- expected: BUILD SUCCESS, all tests green
- `docker compose -f deploy/compose.yaml build app` -- expected: image builds with tests green (skip and report if Docker Desktop does not answer)

**Result (2026-11-29, after the review patch):** `mvn package` BUILD SUCCESS, 211 tests and 0 failures (`AutoPlayTest` 13, `BeloteTest` 13, `CardPlayTest` 16, `PlaySweepTest` 5 with the mixed player/AutoPlay sweep over 30 seeds). `docker compose build --no-cache app` builds the image, and its uncached `mvn -B -q package` stage runs the tests. One earlier cached image build exited 1 and could not be reproduced: the next cached build and the uncached one both passed.
