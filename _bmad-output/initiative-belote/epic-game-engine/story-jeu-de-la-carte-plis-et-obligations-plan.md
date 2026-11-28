---
title: 'Jeu de la carte : plis et obligations'
type: 'feature'
ticket: '3'
created: '2026-11-28'
status: 'built'
baseline_revision: '8fdbcaeca0e2a9d2a53d2a306c1faf4766f78ae3'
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

**Problem:** Once bidding closes, the engine offers no legal action. There is no card play, no trick and no end of deal, so the obligations of FR-7 to FR-10 are untested and scoring (2.5) has nothing to count.

**Approach:** Add `PlayCard` to `legalActions` and `decide` for the `PLAYING` phase: lead, follow suit, trump, overtrump, under-trump (pisser), discard, climbing at trump, trick winner, the ten of der (dix de der) and the end of the deal after the eighth trick. `recent` carries the last complete trick and the last move (`auto` false until 2.7).

## Boundaries & Constraints

**Always:** Everything from 2.1 and 2.2 holds: pure `belote.domain`, `decide` accepts **iff** the action is in `legalActions`, refusals are `Rejected(code)`, a view holds its own hand and public information only. Card order and points come from `Rank` (FR-1). Card play draws nothing from the `Rng`. Codes: `PlayCard` in `BIDDING` → `WRONG_PHASE`; an illegal card, including one not in hand → `ILLEGAL_CARD`; not in `toAct` → `NOT_YOUR_TURN`. Glossary: `trick`, `lead`, `trump`.

**Never:** Belote declarations (2.4: `PlayCard` gains them then). Deal scoring, rounding, contract success (2.5). The next deal and the 1000-point end (2.6). `AutoPlay` (2.7). Showing past tricks other than the last one in a view. Code outside `belote.domain` main and test.

## I/O & Edge-Case Matrix

Trump ♥, dealer N, so the order is W, S, E, N; teams NS and EW.

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| Lead | W leads the first trick | every card in W's hand is legal | — |
| Follow suit | ♠ led, S holds ♠ | only S's ♠ legal | other card `ILLEGAL_CARD` |
| Partner master | W leads A♠, S plays 7♠, E has no ♠ | any card of E legal (W is E's partner) | — |
| Must trump | W leads 7♠, S plays A♠, E has no ♠, has ♥ | only E's ♥ legal | discard `ILLEGAL_CARD` |
| Overtrump | W 7♠, S trumps 9♥, E has no ♠, holds J♥ and 8♥ | only J♥ legal | 8♥ `ILLEGAL_CARD` |
| Pisser | same, E holds only 8♥ and Q♥ under 9♥, plus clubs | both ♥ legal | club `ILLEGAL_CARD` |
| Discard | E has neither ♠ nor ♥ | any card legal | — |
| Climb at trump, partner master | W leads 9♥, S plays 7♥, E holds J♥ and 8♥ | only J♥ legal | 8♥ `ILLEGAL_CARD` |
| Weaker trump | trump led, cannot climb | any trump legal | non-trump `ILLEGAL_CARD` |
| No trump on trump lead | trump led, no ♥ in hand | any card legal | — |
| Trick winner | 4 cards played | highest trump, else highest of the led suit, wins; winner leads next (FR-7) | — |
| Out of turn / not in hand | card from a seat not to act; card not held | rejected | `NOT_YOUR_TURN` / `ILLEGAL_CARD` |
| Wrong phase | `PlayCard` while bidding | rejected | `WRONG_PHASE` |
| End of deal | 8th trick complete | `cardPoints(team)` adds the dix de der to the last trick winner's team only; the two teams total 162; phase `DEAL_OVER`, `toAct` empty, no legal action | any action `NOT_YOUR_TURN` |
| Recent | a card played; a 4th card played | `lastMove` = seat, action, `auto` false; after the 4th card, `lastTrick` = the complete trick with its winner, `currentTrick` empty, winner to act | — |

</frozen-after-approval>

## Code Map

- `server/src/main/java/belote/domain/Engine.java` -- `legalActions` returns `List.of()` for `PLAYING`. Add card legality there, next to `biddingActions`, and nowhere else. `closed(...)` already sets `toAct` = {seat after the dealer} for the lead. Extend `rejectCode` by action type: a bidding action outside `BIDDING`, or `PlayCard` outside `PLAYING`, gets `WRONG_PHASE`; otherwise `ILLEGAL_BID` for bidding actions and `ILLEGAL_CARD` for `PlayCard`, after the `NOT_YOUR_TURN` check. Keep the Rng guard: card play stores `rng.counter()` unchanged.
- `Action.java` -- add `PlayCard(seat, card)`. 2.4 adds a declaration component together with a 2-argument constructor, so existing call sites keep compiling.
- `GameEvent.java` -- add `CardPlayed(seat, card)`, `TrickWon(trick)` and `DealPlayed()`. `DealPlayed` is emitted with the 8th `TrickWon`.
- `Phase.java` -- add `DEAL_OVER`; 2.6 decides what follows it.
- `GameState.java` -- add `Optional<Trick> currentTrick` (empty between tricks and in `DEAL_OVER`), `List<Trick> tricks` (finished, in order) and `recent`. Add `cardPoints(Team)`: card points of the tricks that team won, plus 10 to the last trick's winner once there are 8 tricks; 2.5 reuses it. Invariant: `toAct` is empty iff no seat can act (only `DEAL_OVER` for now; 2.6 widens it). Normalising `toAct` with `EnumSet.copyOf` throws on an empty non-EnumSet, so use `EnumSet.noneOf(Seat.class)` + `addAll` here and in `PlayerView`.
- `Rank.java` -- `trumpStrength()`, `plainStrength()`, `points(boolean)`; reuse them.
- `PlayerView.java` + `Engine.viewFor` -- add `currentTrick` and `recent`, never `tricks`.
- `server/src/test/java/belote/domain/GameStates.java` -- add `trick(Seat leader, String... codes)`. Each call with 4 cards appends a finished trick; a call with 1 to 3 cards sets the current trick and must be the last one. With a contract and no `toAct`, the seat to act is the one after the last card of the current trick, else the last finished trick's winner, else the leader. Cards in tricks count as held, so there are no duplicates. A seat without a chosen hand gets 8 minus the cards it has played. A chosen hand of the wrong size is rejected.
- `BiddingTest.java` -- breaks: `threePassesAfterABidCloseBiddingOnTheLastBid` asserts no legal action once `PLAYING`, and the sweep walks into card play while `candidates` has no `PlayCard`. Assert instead that only `PlayCard`s are legal once `PLAYING`, and add the 32 `PlayCard`s to `candidates`. The sweep pattern is the one to reuse for card play.

## Tasks & Acceptance

**Execution:**
- [x] `server/src/main/java/belote/domain/{Trick,Recent}.java` (new) and `{Action,GameEvent,Phase,GameState,PlayerView}.java` -- the types above.
- [x] `server/src/main/java/belote/domain/Engine.java` -- card legality (FR-8, FR-9), play, trick completion, end of deal, `recent`, reject codes -- FR-7 to FR-10.
- [x] `server/src/test/java/belote/domain/GameStates.java` -- trick builder additions.
- [x] `server/src/test/java/belote/domain/BiddingTest.java` -- the two adjustments in the Code Map.
- [x] `server/src/test/java/belote/domain/CardPlayTest.java` -- one test per matrix row, each with the accepted card and a refused one with its code (the end-of-deal row refuses with `NOT_YOUR_TURN`).
- [x] `server/src/test/java/belote/domain/PlaySweepTest.java` -- whole deals played from many seeds by random choice among `legalActions` (bidding included): every candidate (`PlayCard` of each of the 32 cards for every seat, plus bidding actions) is accepted iff legal. Every deal that reaches `DEAL_OVER` totals 162 card points with 8 tricks.

**Acceptance Criteria:**
- Given a finished deal, when `cardPoints(NS) + cardPoints(EW)` is computed, then it is exactly 162, and the 10 points of the dix de der belong to the team of `tricks.getLast().winner(trump)`.
- Given any view during play, when it is built, then it holds the current trick and `recent` but no other hand and no finished trick except `recent.lastTrick`.
- Given the server build and the Docker image build, when they run the tests, then all pass.

## Implementation Notes

- `decide` sets `recent.lastMove` in one place, after the per-action handler, so every accepted action (bids, passes and redeal included) records it. A redeal starts from `Recent.NONE`, then gets the pass as `lastMove`.
- `GameState` also rejects a `currentTrick` with 0 or 4 cards; `Trick` rejects plays out of turn order from its leader. `GameStates` builds `DEAL_OVER` (empty `toAct`) when given 8 finished tricks, and its `recent.lastTrick` is the last finished trick.
- Outside the Code Map: `DealTest.chosenHandsNeverShareACardWithTheOthers` used a 3-card chosen hand, now refused by the hand-size rule; it uses 8-card hands and also asserts the refusal. `BiddingTest.candidates` became package-private so `PlaySweepTest` reuses it. `ViewTest` also asserts no `tricks` component on `PlayerView`.

## Plan Change Log

## Review Triage Log

Pass 1 (quick): 2 low patched, 2 low rejected. No unmet AC and no rule bug: the reviewer re-checked FR-8/FR-9, trick winner, dix de der, reject precedence and `recent`, and ran the Maven and Docker builds.

| # | Finding | Verdict | Route | Evidence |
|---|---------|---------|-------|----------|
| 1 | Three lines over 120 characters (`PlayerView` l.12, `GameStates` l.181, `CardPlayTest` l.222) | low | patch | Every other line in `belote.domain` main and test is at most 120. Rewrapped, no behaviour change. |
| 2 | `DealTest.chosenHandsNeverShareACardWithTheOthers` weakened from `containsExactly` to `startsWith` | low | patch | `GameStates.build` keeps a chosen hand as given, so the exact 8-card check holds. Restored. |
| 3 | `GameState` does not check that `currentTrick` is empty and `tricks` empty outside `PLAYING`/`DEAL_OVER` | low | rejected | No engine path builds such a state: `bidding`, `closed`, `deal` and `playCard` pass `Optional.empty()`/`List.of()`. The fix adds guards for an unreachable state. |
| 4 | `GameStates.trick(...)` accepts more than 8 tricks (index error) and does not check FR-7 leaders | low | rejected | Test-only builder, and no test builds such states. The fix adds guards, and the plan does not ask for them. |

## Design Notes

Types: `Trick(Seat leader, List<Play> plays)` with the nested record `Play(seat, card)`, and `winner(trump)` (defined for any non-empty trick, so the partner-winning rule can use it), `points(trump)` and `isComplete()`. `Recent(Optional<Trick> lastTrick, Optional<Move> lastMove)` with the nested record `Move(seat, Action action, boolean auto)`. Every accepted player action sets `lastMove`, bids included, so 2.7 can mark an automatic pass. Entries 2.4 and 2.5 add the belote and the deal result to `Recent`.

Card legality, for the seat to act with led suit L and trump T:
1. Leading: any card.
2. Holds L: must play L. If L = T, play a trump above the highest trump on the table when one is held, otherwise any trump.
3. Cannot follow, partner winning the trick: any card.
4. Cannot follow, holds T: play a trump above the highest trump on the table when one is held, otherwise any trump (pisser). With no trump on the table, any trump is above.
5. Otherwise: any card.

Winner: the highest trump on the table, else the highest card of L. It leads the next trick.

## Verification

**Commands:**
- `cd server && mvn -q -Dmaven.repo.local=D:/cache/m2 package` -- expected: BUILD SUCCESS, all tests green
- `docker compose -f deploy/compose.yaml build app` -- expected: image builds with tests green (skip and report if Docker Desktop does not answer)

**Result (2026-11-28, after the review patches):** `mvn package` BUILD SUCCESS, 143 tests and 0 failures (`CardPlayTest` 15, `PlaySweepTest` green). No line over 120 characters in `belote.domain`. `docker compose build app` builds the image, and its `mvn -B -q package` stage runs the tests.
