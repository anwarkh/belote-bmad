---
title: "Décompte d'une donne"
type: 'feature'
ticket: '5'
created: '2026-11-29'
status: 'built'
baseline_revision: '017057f29ec205f9dd40342a40c31505036a108a'
route: 'full'
route_source: 'auto'
risk: 'high'
review: 'quick'
review_source: 'pinned'
lenses_ran: ['quick']
review_loop_iteration: 0
context:
  - '{project-root}/_bmad-output/initiative-belote/prd-belote-contree/prd-belote-contree.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** A played-out deal (`DEAL_OVER`) has no result: nothing applies FR-12 to FR-15, so the barème is untested and 2.6 has nothing to add to the score.

**Approach:** A pure scoring function turns a played-out deal (contract, tricks, declarations) into a `DealResult`. The engine computes it when the eighth trick completes, emits it as an event and puts it in `recent`.

## Boundaries & Constraints

**Always:** Rounding per team, separately, to the nearest ten, 5 rounding up (85 → 90, 84 → 80, 162 → 160). "Taker" and "defense" are teams: the taker's team and the other one. A numbered contract succeeds when the taker team's rounded points plus its belote (`belotePoints`) reach `value` (FR-13); the value is only a threshold, never added. An announced capot succeeds when the taker team wins all 8 tricks. Decision (author, 2026-11-29): a taker team that wins all 8 tricks always makes its contract, whatever its value, even 170 or 180 without belote (simple → 250, doubled → 320, redoubled → 640). Barème FR-14 and its priorities, belote rules FR-15, exactly as in the PRD. The result shows, per team, raw card points, rounded points, belote points kept, and deal points; plus the contract, whether it succeeded and which barème line applied. Everything from 2.1 to 2.4 still holds (`decide` iff `legalActions`).

**Never:** Adding the result to `GameState.score`, choosing the next dealer or dealing again (2.6). `AutoPlay` (2.7). Code outside `belote.domain` main and test.

## I/O & Edge-Case Matrix

Rounded points are written NS/EW; "B" means the team declared belote and rebelote.

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| Simple made | NS 100 simple, NS 102 / EW 60 raw | NS 100, EW 60 | — |
| Simple made, both belote-able | NS 90 simple, NS 95 + B | NS 100+20 = 120, EW 70 | — |
| Belote reaches threshold | NS 100, NS 84 → 80 + B = 100 | made: NS 100, EW 80 | — |
| Simple failed | NS 110, NS 100 / EW 62 | NS 0, EW 160 (+20 if EW B) | — |
| Taker belote lost | NS 120 failed, NS B | NS 0, EW 160 | — |
| Doubled made / failed | NS 100 doubled | made 320 (340 B) / 0; failed 0 / 320 (+20 EW B) | — |
| Redoubled made / failed | NS 100 redoubled | made 640 (660 B) / 0; failed 0 / 640 (+20 EW B) | — |
| Capot made / failed | NS capot | all 8 tricks: 500 (520 B) / 0; else 0 / 500 (+20 EW B) | — |
| Unannounced capot | NS 80 simple, NS all 8 tricks | 250 (270 B) / 0, even if EW declared belote | — |
| Doubled with all tricks | NS 80 doubled, all 8 tricks | 320, not 250 (redoubled: 640) | — |
| All tricks, high value | NS 180 simple / doubled, all 8 tricks, no belote | made: 250 / 320, EW 0 | — |
| Rounding | raw 85 / 77, 84 / 78 | 90 / 80, 80 / 80 | — |
| Through the engine | the 8th card is played | `DealScored(result)` after `DealPlayed`; `recent.dealResult` = result | — |

</frozen-after-approval>

## Code Map

- `server/src/main/java/belote/domain/GameState.java` -- reuse `cardPoints(Team)` (raw, dix de der included) and `belotePoints(Team)`; do not change them. `score` stays untouched.
- `.../DealResult.java` (new) -- record: `contract`, `made` (boolean), `line` (enum of the 9 FR-14 lines, e.g. `SIMPLE_MADE`, `SIMPLE_FAILED`, `DOUBLED_MADE`, …, `CAPOT_MADE`, `CAPOT_FAILED`, `UNANNOUNCED_CAPOT`), and per team a nested `TeamResult(cardPoints, rounded, belote, points)`; `of(Team)` accessor like `Score.of`.
- `.../Scoring.java` (new, package-private or public final with private constructor) -- `static DealResult score(GameState)`; requires `DEAL_OVER` (else `IllegalStateException`). `static int round(int)`. All of FR-12 to FR-15 lives here and nowhere else.
- `.../Engine.java` `playCard` -- on the 8th trick, after `DealPlayed`, compute `Scoring.score(over)`, emit `DealScored`, set `recent.withDealResult(...)`. Draws nothing from `rng`.
- `.../GameEvent.java` -- add `DealScored(DealResult result)`.
- `.../Recent.java` -- add `Optional<DealResult> dealResult` and `withDealResult`; update `NONE`, the helpers, and the Javadoc ("Entry 2.5 adds the deal result" becomes a description).
- `.../Phase.java` -- Javadoc only if it mentions scoring.
- `server/src/test/java/belote/domain/GameStates.java` -- `contract(..., level)` and `trick(...)` already build a `DEAL_OVER` state from 8 tricks; add a helper only if building tricks with chosen points is too verbose (e.g. a fixed set of 8 tricks giving a known split).
- `PlaySweepTest.assertDealOver` -- also assert that `recent.dealResult` is present and consistent: made ⇒ defense not paid more than its line allows, and points of both teams match the line.

## Tasks & Acceptance

**Execution:**
- [x] `server/src/main/java/belote/domain/{DealResult,Scoring}.java` -- result type and scoring -- FR-12 to FR-15.
- [x] `server/src/main/java/belote/domain/{GameEvent,Recent,Engine}.java` -- `DealScored`, `recent.dealResult`, call on the 8th trick -- E5, E7.
- [x] `server/src/test/java/belote/domain/ScoringTest.java` -- one test per FR-14 line, per priority rule, per FR-15 rule, the rounding cases 85 → 90 and 84 → 80, and each matrix row.
- [x] `server/src/test/java/belote/domain/{CardPlayTest or ScoringTest,PlaySweepTest}.java` -- the engine row of the matrix; the sweep checks the result of every random deal.

**Acceptance Criteria:**
- Given random deals played through `decide`, when each one ends, then `recent.dealResult` is present, `DealScored` was emitted once, and the two teams' raw card points total 162.
- Given the server build and the Docker image build, when they run the tests, then all pass.

## Implementation Notes

- `Scoring` has a package-private overload `score(Contract, nsCardPoints, ewCardPoints, nsBelote, ewBelote, takerTricks)` that `score(GameState)` delegates to; `ScoringTest` uses it for the barème rows (it refuses inconsistent figures), and real played-out states for the capot / engine rows. "All 8 tricks" is counted from the tricks, not from 162 points: a defense trick worth 0 still breaks a capot.
- `DealResult.Line.made()` gives the outcome of each line; the record checks `made` against it.
- `GameStates.build()` fills `recent.dealResult` for a `DEAL_OVER` state, as the engine does.

## Plan Change Log

## Review Triage Log

Pass 1 (quick): 1 medium patched, 2 low patched, 1 low rejected. No unmet AC, no bug in `Scoring`.

| # | Finding | Verdict | Route | Evidence |
|---|---------|---------|-------|----------|
| 1 | `PlaySweepTest.assertDealResult` checks points against the reported line, never that the line is right for the deal | medium | patch | Confirmed: no assertion derives the line from contract level, tricks and threshold, so a wrong made/failed decision passes the sweep. The sweep now derives the expected line independently. |
| 2 | `GameStates.build()` drops a set `currentTrick` on the second construction for `DEAL_OVER` | low | patch | Confirmed: `Optional.empty()` vs `Optional.ofNullable(currentTrick)`; direct correction. |
| 3 | `GameState.cardPoints` / `belotePoints` Javadoc still describe 2.5 as future work | low | patch | Confirmed at both comments; reworded to point at `Scoring`. |
| 4 | `DealResult.TeamResult` accepts `rounded` ≠ `round(cardPoints)` and `belote` ∉ {0, 20} | low | rejected | Only `Scoring` builds results today; the fix adds guards for an unreached state. |

## Design Notes

Order of decision in `Scoring.score`, taker team T, defense D:
1. Announced capot: T wins 8 tricks → `CAPOT_MADE` (500 + T belote, D 0), else `CAPOT_FAILED`.
2. Otherwise, T wins 8 tricks → made, whatever the value: simple → `UNANNOUNCED_CAPOT` 250 + T belote; doubled / redoubled → their made line.
3. Otherwise, made iff `round(cardPoints(T)) + belotePoints(T) >= value`.
4. Failed: T 0, D 160 / 320 / 640 / 500 by level, + D belote. Made with D at 0 (doubled, redoubled, capots): D belote is lost. Simple made: each team rounded + its own belote.

## Verification

**Commands:**
- `cd server && mvn -q -Dmaven.repo.local=D:/cache/m2 package` -- expected: BUILD SUCCESS, all tests green
- `docker compose -f deploy/compose.yaml build app` -- expected: image builds with tests green (skip and report if Docker Desktop does not answer)

**Result (2026-11-29, after the review patches):** `mvn package` BUILD SUCCESS, 177 tests and 0 failures (`ScoringTest` 23, `PlaySweepTest` green with the independently derived barème line). No line over 120 characters in `belote.domain`. `docker compose build app` builds the image, and its `mvn -B -q package` stage runs the tests.
