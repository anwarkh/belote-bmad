---
title: 'Contre, surcontre et capot'
type: 'feature'
ticket: '2'
created: '2026-11-28'
status: 'built'
baseline_revision: '49a692aaefa0baede1eda1896d03a4b33b4f284c'
route: 'full'
route_source: 'auto'
risk: 'high'
review: 'quick'
review_source: 'pinned'
lenses_ran: ['quick']
review_loop_iteration: 0
context:
  - '{project-root}/_bmad-output/initiative-belote/prd-belote-contree/prd-belote-contree.md'
  - '{project-root}/_bmad-output/initiative-belote/spec-belote-contree/precisions-regles.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** Entry 2.1's bidding has no capot, double or redouble, so FR-4, FR-5 and the two closing rules of FR-6 that involve a double are missing. The contract leaving the auction has no level, which scoring (2.5) needs.

**Approach:** Extend `legalActions` and `decide` from entry 2.1 with the capot bid, `Double` and `Redouble`, and the turn rule after a double. The contract carries taker, value, trump, capot and level (simple, doubled, redoubled).

## Boundaries & Constraints

**Always:** Everything from entry 2.1 still holds: pure `belote.domain`, `decide` accepts an action **iff** it is in `legalActions`, refusals are `Rejected(code)` and never exceptions, the view holds only public information and its own hand. Rotation N→W→S→E. The capot is the ceiling (precisions-regles): once a capot is bid, only `Pass` stays legal for everyone, and there is no capot in another suit. Code glossary: `double`/`redouble`, `capot`. A refused `Double` or `Redouble` uses `ILLEGAL_BID`, and in `PLAYING` it uses `WRONG_PHASE` (same precedence as 2.1).

**Decision (author, 2026-11-28):** after a double, the two doubled-team players may both speak, in no fixed order. Each of them may `Redouble` or `Pass` at once, without waiting for the other. A redouble closes the bidding straight away. Bidding closes doubled once both have passed. A player who has passed has nothing left to do. This replaces "chacun à son tour" in FR-5 for this engine.

**Never:** Card play (2.3), belote (2.4), scoring (2.5), chaining deals (2.6), `AutoPlay` (2.7). A second legality path. Code outside `belote.domain` main and test.

## I/O & Edge-Case Matrix

Dealer N, so the turn order is W, S, E, N.

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| Capot offered | no bid, or last bid 180♠, no double | `PlaceBid(capot, any suit)` legal | — |
| Capot is the ceiling | W bids capot♥ | S, E, N: only `Pass` legal; `PlaceBid(capot, ♠)` and `Double` rejected | `ILLEGAL_BID` |
| Capot closes | capot then 3 passes | contract: capot, simple, taker W | — |
| Double by either opponent | W bids 100♣; S doubles, or S passes and E passes and N doubles | accepted | — |
| No double by partner | W bids 100♣, S passes, E doubles | rejected | `ILLEGAL_BID` |
| No double without bid / twice | no bid yet; or bid already doubled | `Double` rejected | `ILLEGAL_BID` |
| After a double | W bids 100♣, S doubles | `toAct` = {W, E}; W's and E's only legal actions: `Redouble`, `Pass`; any bid (capot included) rejected | `ILLEGAL_BID` |
| Either doubled player first | W bids, S doubles; E passes first, or W passes first | `toAct` = the other one only; the one who passed is rejected | `NOT_YOUR_TURN` |
| Doubler's team acts after double | S or N sends anything | rejected | `NOT_YOUR_TURN` |
| Close after double | W bids, S doubles, W and E both pass (either order) | closed: contract 100♣ doubled, taker W, leader W | — |
| Redouble closes | W bids, S doubles; E redoubles at once, or W passes then E redoubles | closed at once: contract redoubled, taker W | — |
| Redouble without double | no double | `Redouble` rejected | `ILLEGAL_BID` |
| Double in play | phase `PLAYING` | `Double`, `Redouble` rejected | `WRONG_PHASE` |

</frozen-after-approval>

## Code Map

- `server/src/main/java/belote/domain/Engine.java` -- `biddingActions`, `placeBid`, `pass`, `rejectCode`. Bidding legality and transitions live here, so extend these and add no other legality check. Keep the Rng guard and the redeal path unchanged.
- `Action.java` -- sealed, nested records with null checks. Add `Double(seat)` and `Redouble(seat)`.
- `Bid.java` -- add the capot here (see Design Notes).
- `Contract.java` -- add level; `Contract.of(Bid)` becomes `of(Bid, Level)`.
- `GameEvent.java` -- add `Doubled(seat)` and `Redoubled(seat)`. `BiddingClosed(contract)` keeps its shape.
- `GameState.java` -- `Seat toAct` becomes `Set<Seat> toAct` (see Design Notes). Add the public field `Optional<Seat> doubler` (empty until a double). `passesSinceLastBid` now counts passes since the last bid or double: update its Javadoc, keep its name.
- `PlayerView.java` + `Engine.viewFor` -- `toAct` becomes a `Set<Seat>` here too; expose `doubler`, since it is public information.
- `server/src/test/java/belote/domain/GameStates.java` -- add `doubled(Seat)` and a `contract(taker, value, trump, level)` overload. `defaultToAct` returns a set, and after a double it holds the doubled-team seats that have not passed. Keep `toAct(Seat...)`. Keep the no-duplicate-card dealing.
- `BiddingTest.java` -- extend `candidates()` with `Double`, `Redouble` and capot bids, and make `sampleStates()` reach doubled, redoubled and capot states. The sweep `decideAcceptsExactlyTheLegalActions` must then cover them. Fix the class Javadoc.
- `DealTest`, `ViewTest`, `CardTest` -- style reference (JUnit 5 + AssertJ, package-private). Update only what the record changes break.

## Tasks & Acceptance

**Execution:**
- [x] `server/src/main/java/belote/domain/{Action,Bid,Contract,GameEvent,GameState,PlayerView}.java` -- the new actions, capot, level, `doubler` and events -- FR-4, FR-5.
- [x] `server/src/main/java/belote/domain/Engine.java` -- legal actions and transitions for capot, double, redouble and the closing after a double or redouble; redeal unchanged -- FR-4 to FR-6.
- [x] `server/src/test/java/belote/domain/GameStates.java` -- the builder additions above.
- [x] `server/src/test/java/belote/domain/DoubleAndCapotTest.java` -- one test per matrix row, each showing the accepted action and the refused one with its code.
- [x] `server/src/test/java/belote/domain/BiddingTest.java` -- extend the legality sweep.

**Acceptance Criteria:**
- Given random legal bidding from many seeds, including doubles, redoubles and capots, when the sweep runs, then every candidate action is accepted iff it is in `legalActions`.
- Given each of the four FR-6 closing rules, when it is reached, then a test shows the resulting contract (taker, value or capot, trump, level) and the `BiddingClosed` event.
- Given the server build and the Docker image build, when they run the tests, then all pass.

## Implementation Notes

- **Turn after a double: the matrix seats contradict the rotation.** With rotation N→W→S→E, `S.next()` is E, not W. The Design Notes mechanism (`doubler.next()`, then partner), FR-5 ("chacun à son tour") and the Always rotation give: W bids, S doubles → E; E passes → W (N skipped); W passes → closed DOUBLED; or W redoubles → closed REDOUBLED. The matrix rows "After a double", "Only the doubled team speaks", "Close after double" and "Redouble closes" (and the Design Notes example) name W first and E second, which no rotation-respecting rule produces. The engine follows the rotation; `DoubleAndCapotTest` checks the same rows with E and W swapped, and also checks N doubling (→ W, then E). To be confirmed by the author; if "the bidder speaks first after a double" was meant, only `Engine.doubleBid` and `GameStates.defaultToAct` change.
- `Contract.Level` is a nested enum (`SIMPLE`, `DOUBLED`, `REDOUBLED`). A closed contract keeps `doubler` in the state.
- `BiddingTest.offLadderValuesAreIllegalBids` no longer lists 250 (now the capot); 240 and 260 replace it.

- **Rework after the author's Decision (2026-11-28); supersedes the first note above.** `GameState.toAct` and `PlayerView.toAct` are `Set<Seat>`, never empty and stored as unmodifiable `EnumSet` copies, so they always iterate in the order N, E, S, W. After a double, `toAct` is the last bidder and its partner; a pass removes the passing seat, and bidding closes doubled once the set is empty. `legalActions` and `rejectCode` test `toAct().contains(seat)`. Everything on the KEEP list is unchanged.
- The 2.1 tests change as little as possible: `toAct()).isEqualTo(X)` becomes `toAct()).containsExactly(X)`, and `new Pass(state.toAct())` becomes `new Pass(onlyToAct(state))`. `onlyToAct` is a new `GameStates` helper that fails if `toAct` holds more than one seat. The `BiddingTest` sweep picks a random seat in `toAct` and also checks that it reaches a doubled state with 2 seats to act and one with 1 seat.
- `GameStates`: `toAct(Seat...)` takes several seats. After `doubled(..)` with 0 passes, the default is both doubled-team seats. With 1 pass the builder cannot tell which seat passed, so it throws unless `toAct` is set.
- **Open, the Design Notes on a race:** "the other command gets `WRONG_PHASE`" holds only when the losing seat is the leader (W, dealer N). With the 2.1 precedence (`NOT_YOUR_TURN` before `WRONG_PHASE`), E's late command after W's redouble gets `NOT_YOUR_TURN`, because E is not in `toAct = {W}`. No test asserts the race. To get `WRONG_PHASE` for every seat, the rejection precedence would have to change, which the frozen block forbids.

## Plan Change Log

- 2026-11-28, implementation halt (not a review loopback). **Trigger:** the matrix named W before E after a double, which contradicts the rotation (see Implementation Notes). The author decided the doubled team speaks in no fixed order (frozen Decision). **Amended:** the four matrix rows about the doubled phase, Design Notes "Turn after a double", the Code Map lines for `GameState`, `PlayerView` and `GameStates`, and the tasks, unticked for rework. **Known-bad state avoided:** a single `toAct` with a fixed order after a double. **KEEP:** capot as `Bid.CAPOT = 250` with `isCapot()`; `Contract.Level`; `Double`/`Redouble` actions and `Doubled`/`Redoubled` events; `doubler` in state and view; double legality; the capot ceiling; the extended legality sweep and its reach assertions; every test not about turn order after a double.

## Review Triage Log

Pass 1 (quick): 1 low, 4 false/rejected.

| # | Finding | Verdict | Route | Evidence |
|---|---------|---------|-------|----------|
| 1 | `DoubleAndCapotTest.bothDoubledSeatsPassingClosesDoubled` asserts no refused action, against the task "accepted and refused with its code" | low | patch | Confirmed: the test only makes accepted calls. It now refuses the seat that passed (`NOT_YOUR_TURN`) and a bid from the remaining seat (`ILLEGAL_BID`). `doubleAndRedoubleAreRefusedInPlay` has no accepted action because nothing is legal in `PLAYING`. |
| 2 | `Engine.redouble`, `pass` and `doubleBid` call `lastBid().orElseThrow()`, and `GameState` accepts a `doubler` with no bid | false | rejected | `Engine` never builds such a state: `doubler` is set only by `doubleBid`, which is legal only with an opponent's last bid. On a hand-built state the code fails loudly, and no reachable path leads there. |
| 3 | `PlayerView` does not reject an empty `toAct` | low | rejected | `PlayerView` is built only by `viewFor` from a `GameState`, whose constructor rejects an empty `toAct`. The fix would add a guard for an unreachable state. |
| 4 | Docker half of AC 3 unconfirmed | false | rejected | The implementer ran the image build (exit 0, tests in the build log), and step 5's verification runs it again. |
| 5 | Implementation Notes' first bullet describes the old rotation behaviour | false | rejected | Implementation Notes are append-only, and a later bullet marks that one as superseded. The fix would be a plan edit. |

## Design Notes

Capot: `Bid.CAPOT = 250`, the usual contrée bid value for capot, above 180 (FR-3). It is offered as `PlaceBid(seat, Bid.CAPOT, trump)`, with `Bid.isCapot()` and `Contract.isCapot()`. This keeps one bid action and one ordering. 250 is a bid value, not the score: scoring (2.5) uses `isCapot()` and the FR-14 scale.

Turn after a double: `GameState.toAct` is a `Set<Seat>`. It holds one seat in every other case, and after a double it holds the doubled-team seats that have not passed yet. `legalActions(state, seat)` is empty unless `seat` is in `toAct` (otherwise `NOT_YOUR_TURN`). In the doubled phase the legal actions are `Redouble` and `Pass` only, and a defender is never in `toAct`. Epic 3 runs one timer per seat in `toAct`. `AutoPlay` (2.7) passes for each of them, which closes the bidding doubled. When two commands race, the table serializes them: the first redouble closes the bidding, and the other command is rejected by the 2.1 precedence (`NOT_YOUR_TURN` unless that seat is the leader, which gets `WRONG_PHASE`).

```java
// W bids 100♣, S doubles → toAct {W, E}; E passes → toAct {W}; W passes → closed, level DOUBLED
// W bids 100♣, S doubles → toAct {W, E}; W redoubles → closed, level REDOUBLED
```

Double legality: a bid exists, it is not a capot, there is no double yet, and the seat to act is an opponent of the last bidder (`seat.team() != lastBid.seat().team()`).

## Verification

**Commands:**
- `cd server && mvn -q -Dmaven.repo.local=D:/cache/m2 package` -- expected: BUILD SUCCESS, all tests green
- `docker compose -f deploy/compose.yaml build app` -- expected: image builds with tests green (skip and report if Docker Desktop does not answer)

**Result (2026-11-28, after the review patch):** `mvn package` BUILD SUCCESS, 127 tests and 0 failures (`DoubleAndCapotTest` 13, `BiddingTest` 9). `docker compose build app` builds the image, and its `mvn -B -q package` stage runs the tests.
