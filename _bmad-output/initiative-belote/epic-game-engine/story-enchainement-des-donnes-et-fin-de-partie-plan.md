---
title: "Enchaînement des donnes et fin de partie"
type: 'feature'
ticket: '6'
created: '2026-11-29'
status: 'built'
baseline_revision: '6d10c869cf933a80687a16bcb7036f4cb5eace03'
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

**Problem:** A scored deal (`DEAL_OVER`, `recent.dealResult`) is a dead end: the score never adds up, no next deal is dealt and no game ever ends (FR-16, FR-17).

**Approach:** The deal's points are added to `GameState.score` when it is scored. The game then either ends, in a terminal `GAME_OVER` phase that refuses every action with `GAME_OVER`, or goes on with a new deal: next dealer, new seed drawn from the deal's `Rng`, view showing the cumulated score and the last deal result.

## Boundaries & Constraints

**Always:** Target fixed at 1000 (`GameState.TARGET`). A team wins when its cumulated score reaches or passes 1000 after a deal; when both do in the same deal, the higher score wins; an exact tie (both ≥ 1000, equal) plays one more deal, and again while the tie stays exact (FR-16, precisions-regles). The next dealer is `dealer.next()` (FR-2); the new deal seed is drawn from the current deal's `Rng`, so one game seed replays the whole game (AD-12). In `GAME_OVER`, `toAct` is empty, `legalActions` is empty for every seat, and `decide` rejects any action with `GAME_OVER` first (precedence on `RejectCode`). Views keep showing the cumulated score and `recent.dealResult` of the last deal (FR-17, E7). Decision (author, 2026-11-29): the engine waits between deals. The 8th card scores the deal and adds it to the score; if the game is won the state goes straight to `GAME_OVER`, else it stays in `DEAL_OVER` (nobody to act, 8th trick and result in the view). A pure `Engine.nextDeal(GameState, Rng)` deals the next deal from `DEAL_OVER` only (any other phase: `IllegalStateException`, a programming error) and emits `DealStarted`; the table calls it after `DEAL_SCORE_DISPLAY_MS`. Everything from 2.1 to 2.5 still holds.

**Never:** `AutoPlay` (2.7). A chrono, a display timer or any IO: the engine only exposes what the table (epic 3) calls. Code outside `belote.domain` main and test.

## I/O & Edge-Case Matrix

Scores are written NS/EW, cumulated before → after the deal.

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| Score adds up | 300/200, deal NS 120 / EW 70 | score 420/270, game goes on | — |
| One team wins | 900/500, deal NS 160 / EW 0 | 1060/500, `GAME_OVER`, winner NS, `GameOver(NS)` emitted | — |
| Exactly 1000 | 880/400, NS +120 | 1000/400, NS wins | — |
| Both pass 1000 | 950/980, NS 100 / EW 60 | 1050/1040, NS wins (higher) | — |
| Exact tie above 1000 | 950/970, NS 80 / EW 60 | 1030/1030, game goes on with one more deal | — |
| Tie under 1000 | 400/400 after the deal | game goes on (not a tie case) | — |
| Deal over, game goes on | 8th card played, no winner | `DEAL_OVER`, score cumulated, `recent.dealResult` set, every action `Rejected(WRONG_PHASE)` or `NOT_YOUR_TURN` as today | — |
| Next deal | `nextDeal` on a `DEAL_OVER` dealt by W | `BIDDING` dealt by S, new seed from the deal's `Rng`, score kept, `recent.dealResult` kept, `DealStarted(S)` | — |
| `nextDeal` misused | `nextDeal` outside `DEAL_OVER` | — | `IllegalStateException` |
| Action after the end | `GAME_OVER`, any seat, any action | `Rejected(GAME_OVER)`, state unchanged | — |
| Same seed | two games from `newGame(seed)`, same actions | identical states deal after deal | — |

</frozen-after-approval>

## Code Map

- `server/src/main/java/belote/domain/Engine.java` -- `playCard` 8th-trick branch (scores via `Scoring.score(over)`, emits `DealPlayed`, `DealScored`): add the result's points to the score, then end or continue. `deal(dealer, seed, score)` and the 4-pass redeal in `pass` (`rng.nextLong()`, `Redealt`, `DealStarted`) are the pattern for the next deal. `legalActions` switch gets the new phase. `rejectCode`: `GAME_OVER` before `NOT_YOUR_TURN`.
- `.../Phase.java` -- add `GAME_OVER`; Javadoc.
- `.../GameState.java` -- constructor invariant `toAct.isEmpty() == (phase == DEAL_OVER)` widens to the terminal phase(s); add `TARGET = 1000`, `Score.plus(DealResult)` (or `Score.add`), `Optional<Team> winner()` derived from phase and score. `cardPoints` / `belotePoints` unchanged.
- `.../DealResult.java` -- reuse `of(Team).points()`; unchanged.
- `.../GameEvent.java` -- add `GameOver(Team winner)`; a next-deal transition reuses `DealStarted(dealer)`.
- `.../Recent.java` -- `dealResult` Javadoc: "result of the last scored deal", kept across the next deal until the following one is scored. `Recent.NONE` stays the start of a game.
- `.../Scoring.java` -- `score(GameState)` requires `DEAL_OVER`; call it before choosing the phase, keep the guard.
- `.../PlayerView.java`, `viewFor` -- already carry `score`, `phase` and `recent`; no new field unless the winner is not derivable.
- `server/src/test/java/belote/domain/GameStates.java` -- `score(ns, ew)` exists; a `DEAL_OVER` build already fills `dealResult`. Add what a test needs to reach the 8th card with a chosen score (a state one card from the end: 7 tricks + a 3-card current trick).
- `.../PlaySweepTest.java` -- loop stops at `DEAL_OVER`; adapt it to the new transition and keep its per-deal assertions.
- `.../CardPlayTest.java:192`, `ScoringTest.java:255,282` -- assert `DEAL_OVER` after the 8th card; adapt to the chosen transition.

## Tasks & Acceptance

**Execution:**
- [x] `server/src/main/java/belote/domain/{Phase,GameState,GameEvent,Recent}.java` -- `GAME_OVER`, `TARGET`, score addition, winner, `GameOver` event -- FR-16, E6.
- [x] `server/src/main/java/belote/domain/Engine.java` -- end-of-deal transition, `nextDeal`, `GAME_OVER` refusals -- FR-2, FR-16, FR-17, AD-12.
- [x] `server/src/test/java/belote/domain/GameEndTest.java` (new) -- one test per matrix row.
- [x] `server/src/test/java/belote/domain/{PlaySweepTest,CardPlayTest,ScoringTest,GameStates}.java` -- adapt to the transition; a new sweep plays random games through `decide` to `GAME_OVER` and replays one seed identically.

**Acceptance Criteria:**
- Given random games played through `decide` from `newGame(seed)`, when each one ends, then it is `GAME_OVER` with a winner whose score is ≥ 1000 and strictly higher than the other, every deal was scored once and added once, and the dealer turned at every deal.
- Given the server build and the Docker image build, when they run the tests, then all pass.

## Review Triage Log

Pass 1 (quick): 1 low patched, 1 low rejected. No unmet AC, no engine bug.

| # | Finding | Verdict | Route | Evidence |
|---|---------|---------|-------|----------|
| 1 | `GameState` accepts a `DEAL_OVER` state whose score already has a winner, and `nextDeal` deals on it | low | patch | Confirmed: the constructor guards only `GAME_OVER`; `GameStates.playedOut().score(1000, 0).build()` reaches `nextDeal`. The engine never builds it; the symmetric one-line guard is a direct correction. |
| 2 | Three `GameEndTest` engine rows use other figures than the matrix (400/260, 900+100, 1050/1050) | low | rejected | Each row's case runs through `decide`; the exact figures are checked on `Score` in `theRowsFiguresOnTheScore`. Some matrix figures cannot come out of the fixture; new fixtures would add test code for no new behaviour. |

## Design Notes

`nextDeal(state, rng)` checks `rng` like `decide` and mirrors the 4-pass redeal: `deal(state.dealer().next(), rng.nextLong(), state.score())`, then puts `Recent.NONE.withDealResult(last)` in the new deal (the 8th trick goes, the result stays). End of game, after adding the deal: `ns ≥ 1000 || ew ≥ 1000` and `ns ≠ ew` → the higher wins; otherwise the game goes on (exact tie above 1000 included). `winner()` is empty outside `GAME_OVER`.

## Verification

**Commands:**
- `cd server && mvn -q -Dmaven.repo.local=D:/cache/m2 package` -- expected: BUILD SUCCESS, all tests green
- `docker compose -f deploy/compose.yaml build app` -- expected: image builds with tests green (skip and report if Docker Desktop does not answer)

**Result (2026-11-29, after the review patch):** `mvn package` BUILD SUCCESS, 192 tests and 0 failures (`GameEndTest` 14, `PlaySweepTest` with 30 whole games replayed from their seed). `docker compose build app` builds the image, and its `mvn -B -q package` stage runs the tests.
