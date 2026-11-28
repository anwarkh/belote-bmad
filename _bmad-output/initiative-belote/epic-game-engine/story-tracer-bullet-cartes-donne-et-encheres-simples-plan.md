---
title: 'Tracer bullet : cartes, donne et enchères simples'
type: 'feature'
ticket: '1'
created: '2026-11-22'
status: 'built'
baseline_revision: 'a54b830fa1e6c18b937e3ee56b152adb473a25f2'
route: 'full'
route_source: 'auto'
risk: 'medium'
review: 'quick'
review_source: 'pinned'
lenses_ran: ['quick']
review_loop_iteration: 0
context:
  - '{project-root}/_bmad-output/initiative-belote/architecture-belote-contree/architecture-belote-contree.md'
  - '{project-root}/_bmad-output/initiative-belote/prd-belote-contree/prd-belote-contree.md'
  - '{project-root}/_bmad-output/initiative-belote/spec-belote-contree/precisions-regles.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** `belote.domain` is empty. Every later engine entry (2.2–2.7) and epic 3 need one pure engine core to extend: cards, seats, a reproducible deal, `decide`/`viewFor`, and `legalActions` as the only source of legality.

**Approach:** Add the pure engine core and make simple bidding (FR-1, FR-2, FR-3 without double/capot, FR-6 without double) playable end to end through `Engine.newGame(seed)`, `Engine.decide`, `Engine.legalActions` and `Engine.viewFor`. Fix the entry point, card/seat codes, rejection codes and a test-state builder for the entries that follow.

## Boundaries & Constraints

**Always:** pure domain (AD-2): immutable records, no IO, clock, threads or logging. The `LayeringTest` rules still pass. Card codes are rank + suit with ranks `7 8 9 T J Q K A` and suits `S H D C` (`JH`). Seats `N E S W`, teams `NS`/`EW`, rotation N→W→S→E (FR-2). Randomness only through `Rng`, a pure function of `(seed, counter)` (AD-12): the same seed always gives the same game. `decide` accepts an action **iff** it is in `legalActions(state, action.seat())`. Otherwise it returns `Rejected(code)` and the state is unchanged. An invalid command is never an exception (AD-11). A view holds only its own seat's hand, and never a seed, the `Rng` counter or another hand (AD-6). Code identifiers in English, glossary of the conventions (`deal`, `trick`, `taker`, `contract`…).

**Never:** double, redouble, capot (2.2). Card play, tricks, `PlayCard` legality (2.3). Belote (2.4). Scoring (2.5). Chaining deals to 1000 (2.6). `AutoPlay` (2.7). JSON, fixtures, `TableActor`, timers, anything outside `belote.domain` main and test code. A second legality path (e.g. a separate `isLegal` that does not go through `legalActions`).

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| Same seed | `newGame(42)` twice | equal states: same dealer, same 4 hands of 8, 32 distinct cards | — |
| First speaker | new deal, dealer N | `toAct` is W (after the dealer, FR-3) | — |
| Bid ladder | no bid yet | legal: `Pass` and `PlaceBid` 90..180 step 10 in each of the 4 suits | — |
| Must outbid | last bid 120♥ | legal bids are 130..180, any suit; `PlaceBid(120, S)` rejected | `ILLEGAL_BID` |
| Out of turn | E acts while W is to act | rejected | `NOT_YOUR_TURN` |
| Close | bid then 3 consecutive passes | bidding closed, contract = last bid (taker, value, trump); leader = seat after dealer; no legal action left in 2.1 | — |
| Speak again | W bids, N passes, S bids, E passes, W bids again | accepted (FR-3) | — |
| Redeal | 4 passes, no bid | new deal: dealer moves to next seat, new deal seed drawn, new hands | — |
| Wrong phase | `PlaceBid` after bidding closed | rejected | `WRONG_PHASE` |
| View | `viewFor(state, S)` | S's hand only, public bids, dealer, `toAct`, contract; `legalActions` empty unless S is to act | — |

</frozen-after-approval>

## Code Map

- `server/src/main/java/belote/domain/package-info.java` -- keep; the package rule stays as written.
- `server/src/test/java/belote/Layers.java` + `LayeringTest.java` -- domain may use `java.lang` (no `Thread`, `Runtime`, `Process*`, reflection), `java.util` (+ `function`, `stream`, `random`) and `java.math`. Do not change the rules; the new classes must pass them.
- `server/src/test/java/belote/app/ActorTest.java` -- style reference for tests: JUnit 5 + AssertJ, package-private test classes.
- `server/pom.xml` -- Java 25, Spring Boot 4.2 test starter (JUnit, AssertJ) already present. No new dependency.
- `server/src/main/java/belote/app/**`, `adapters/**` -- do not touch. Epic 3 wires the engine.

## Tasks & Acceptance

**Execution:**
- [x] `server/src/main/java/belote/domain/{Suit,Rank,Card}.java` -- suits, ranks with trump order J 9 A T K Q 8 7 and plain order A T K Q J 9 8 7, points (trump J20 9:14 A11 T10 K4 Q3; plain A11 T10 K4 Q3 J2; others 0), `Card.code()`/`Card.parse(String)`, `Card.DECK` (32, fixed order) -- FR-1, card convention.
- [x] `server/src/main/java/belote/domain/{Seat,Team}.java` -- `next()` N→W→S→E, `partner()`, `team()` -- FR-2, seat convention.
- [x] `server/src/main/java/belote/domain/Rng.java` -- `Rng.of(seed, counter)`, `nextLong()`, `nextInt(bound)`, `counter()`; each draw is SplitMix64 of `(seed, counter)` then `counter++` -- AD-12.
- [x] `server/src/main/java/belote/domain/{Action,Decision,RejectCode,GameEvent}.java` -- sealed `Action` (`PlaceBid(seat, value, trump)`, `Pass(seat)`), sealed `Decision` (`Accepted(state, events)`, `Rejected(code)`), enum `RejectCode` (`NOT_YOUR_TURN`, `ILLEGAL_BID`, `ILLEGAL_CARD`, `WRONG_PHASE`, `GAME_OVER`), sealed `GameEvent` (`DealStarted(dealer)`, `BidPlaced`, `Passed`, `BiddingClosed(contract)`, `Redealt(newDealer)`) -- no event carries a hand or a seed.
- [x] `server/src/main/java/belote/domain/{GameState,Phase,Bid,Contract}.java` -- immutable state: phase (`BIDDING`, `PLAYING`), dealer, hands, `toAct`, bid history, passes since last bid, contract (taker, value, trump), deal seed, `Rng` counter, cumulated score (0/0) -- the shape later entries extend.
- [x] `server/src/main/java/belote/domain/{Engine,PlayerView}.java` -- `newGame(long seed)`, `decide(GameState, Action, Rng)`, `legalActions(GameState, Seat)`, `viewFor(GameState, Seat)` -- AD-2.
- [x] `server/src/test/java/belote/domain/GameStates.java` -- test-state builder: chosen hands, dealer, `toAct`, bids, contract -- shared by 2.2–2.7.
- [x] `server/src/test/java/belote/domain/{CardTest,SeatTest,RngTest,DealTest,BiddingTest,ViewTest}.java` -- every matrix row, FR-1 order and points, and a legality sweep: for a sample of states, every candidate `PlaceBid`/`Pass` of every seat is accepted iff it is in `legalActions`.

**Acceptance Criteria:**
- Given the new classes, when `LayeringTest` runs, then it passes with `belote.domain` no longer empty.
- Given any accepted action, when `decide` returns, then the new state's `Rng` counter equals the counter of the `Rng` it used, so `Rng.of(seed, counter)` resumes the same sequence after a snapshot.
- Given the Docker image build, when it runs the server tests, then they all pass.

## Implementation Notes

- Matrix row "Speak again" lists W, N, S, E, W, which does not follow the N→W→S→E rotation. `BiddingTest.aSeatThatPassedMaySpeakAgainAfterANewBid` tests the intent with a valid order (dealer N: W bids, S passes, E bids, N passes, W bids, then S bids again).
- Redeal and the Rng counter: on a redeal the state moves to a new deal seed, so its `rngCounter` is the new deal's counter after the shuffle (31), not the counter of the `Rng` passed to `decide`. `Rng.of(dealSeed, rngCounter)` still resumes the right sequence. Every other accepted action stores `rng.counter()`.
- `GAME_OVER` exists in `RejectCode` but nothing produces it yet: there is no game-over phase until 2.6.
- A redeal emits `Passed`, `Redealt(newDealer)`, `DealStarted(newDealer)`.
- `GameState.score` is a nested `GameState.Score(ns, ew)` record. `contract` is an `Optional<Contract>`. `Action`, `Decision` and `GameEvent` variants are nested records of their sealed interfaces.

## Plan Change Log

## Review Triage Log

| # | Finding | Verdict | Route | Evidence |
|---|---------|---------|-------|----------|
| 1 | Redeal stores the new deal's counter (31), not the passed `Rng`'s counter, against the second AC | false | rejected | `Rng.of(dealSeed, rngCounter)` resumes the right sequence after a redeal (`DealTest.redealStateResumesTheNewDealSequence`), as the Design and Implementation Notes intend. The only fix is rewording the AC, which is a plan edit. |
| 2 | `decide` accepts an `Rng` whose counter differs from `state.rngCounter()` and stores it, so a stale `Rng` moves the counter back and repeats draws (AD-12) | medium | patch | The guard checked only the seed. It now also requires `rng.counter() == state.rngCounter()` (same `IllegalArgumentException`), with test `DealTest.rngAtAnotherCounterIsAProgrammingError`. |
| 3 | `Engine.rejectCode` comment says "in the order of `RejectCode`", but the enum's declared order is not the precedence | low | patch | The `RejectCode` Javadoc gives the precedence explicitly, and the behaviour is correct. The comment now points to "the precedence documented on `RejectCode`". |
| 4 | `GameState` hands go through `Map.copyOf`, whose iteration order changes from one JVM run to the next (affects `toString` and later snapshot/log serialization) | low | patch | Now `Collections.unmodifiableMap` over the `EnumMap`, so the order is always N, E, S, W. Test `DealTest.handsIterateInSeatOrder`. |
| 5 | `GameStates.hand(...)` leaves the default slices on the other seats, so cards are duplicated across hands; the Javadoc said "W first" | medium | patch | `build()` now deals the other seats only cards no chosen hand holds, and rejects a card chosen in two hands. Javadoc fixed. Test `DealTest.chosenHandsNeverShareACardWithTheOthers`. |

## Design Notes

Seeds: `newGame(seed)` uses `Rng.of(seed, 0)` to draw the first dealer and the first deal seed. A deal shuffles with `Rng.of(dealSeed, 0)` (Fisher–Yates on `Card.DECK`) and deals 8 per seat. The next deal seed is drawn from the current deal's `Rng`, so the whole game follows from the game seed. The caller builds the `Rng` from the state; `decide` throws `IllegalArgumentException` (a programming error, not a command) when the `Rng` seed differs from the state's deal seed:

```java
var rng = Rng.of(state.dealSeed(), state.rngCounter());
switch (Engine.decide(state, action, rng)) {
    case Accepted(var next, var events) -> ...
    case Rejected(var code) -> ...
}
```

Rejection codes are picked in this order: game over → `GAME_OVER`; seat not to act → `NOT_YOUR_TURN`; action type not offered in this phase → `WRONG_PHASE`; otherwise `ILLEGAL_BID` (bids) or `ILLEGAL_CARD` (cards, from 2.3). `PLAYING` has no legal action until 2.3 adds card play.

## Verification

**Commands:**
- `cd server && mvn -q -Dmaven.repo.local=D:/cache/m2 package` -- expected: BUILD SUCCESS, all tests green
- `docker compose -f deploy/compose.yaml build app` -- expected: image builds with tests green (skip and report if Docker Desktop does not answer)

**Result (2026-11-28, after the review patches):** `mvn package` BUILD SUCCESS, 114 tests and 0 failures (`belote.domain`: 42 tests, `LayeringTest` green). `docker compose build app` builds the image, and its `mvn -B -q package` stage runs the tests.
