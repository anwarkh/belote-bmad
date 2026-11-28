---
title: 'Belote-rebelote'
type: 'feature'
ticket: '4'
created: '2026-11-28'
status: 'ready-for-dev'
baseline_revision: ''
route: 'full'
route_source: 'auto'
risk: 'medium'
review: ''
review_source: ''
lenses_ran: []
review_loop_iteration: 0
context:
  - '{project-root}/_bmad-output/initiative-belote/prd-belote-contree/prd-belote-contree.md'
  - '{project-root}/_bmad-output/initiative-belote/spec-belote-contree/precisions-regles.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** The engine has no belote-rebelote. A player holding the king and queen of trump cannot declare, so FR-11 is untested and scoring (2.5) cannot know which team earns the 20 points.

**Approach:** Offer « belote » and « rebelote » in `legalActions` as variants of `PlayCard`. The engine never declares for a player. The deal records the team that declared both, and `recent` carries the last declaration.

## Boundaries & Constraints

**Always:** Everything from 2.1 to 2.3 holds: `decide` accepts **iff** the action is in `legalActions`, and refusals are `Rejected(code)`. Card legality (FR-8, FR-9) is unchanged: a declaration is only ever a variant of a card that is already legal. Offering a declaration never removes the plain card: `PlayCard` with no declaration stays legal for the king and the queen. « Belote » is offered when the card played is the first of the trump king-queen pair, with the other one still in the same hand. « Rebelote » is offered on the second card of the pair when the same seat played the first one, even without a belote declared (precisions-regles). The 20 points are earned only when both declarations were made. A wrong declaration → `ILLEGAL_CARD`. Glossary: `belote`/`rebelote`.

**Never:** Scoring the 20 points into a deal result, or FR-15's rules on losing them (2.5). `AutoPlay`, and blocking forced play on the pair (2.7). Code outside `belote.domain` main and test.

## I/O & Edge-Case Matrix

Trump ♥. "Holder" means a seat dealt both K♥ and Q♥.

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| Belote offered | holder plays K♥ (or Q♥) first, the other still in hand, card legal | `PlayCard(K♥)` and `PlayCard(K♥, BELOTE)` both legal | `PlayCard(K♥, REBELOTE)` `ILLEGAL_CARD` |
| Rebelote after belote | holder declared belote on K♥, now plays Q♥ | `PlayCard(Q♥)` and `PlayCard(Q♥, REBELOTE)` legal | `PlayCard(Q♥, BELOTE)` `ILLEGAL_CARD` |
| Rebelote without belote | holder played K♥ without declaring, now plays Q♥ | `REBELOTE` still offered | — |
| Pair split | K♥ and Q♥ in different hands | no declaration offered to anyone | any declaration `ILLEGAL_CARD` |
| Not the pair | K♠ (not trump), or J♥ | no declaration offered | declaration `ILLEGAL_CARD` |
| Illegal card stays illegal | K♥ held, but FR-8 forces another suit | neither `PlayCard(K♥)` nor its declaration legal | `ILLEGAL_CARD` |
| Both declared | belote then rebelote by the holder | `belotePoints(holder's team)` = 20, other team 0 | — |
| Only one declared | belote only, or rebelote only, or none | `belotePoints` = 0 for both teams | — |
| Recent | a declaration accepted | `recent.belote` = seat and declaration; `lastMove` holds the full `PlayCard` | — |

</frozen-after-approval>

## Code Map

- `server/src/main/java/belote/domain/Action.java` -- `PlayCard(seat, card)` gains `Declaration declaration`: a top-level enum `Declaration { NONE, BELOTE, REBELOTE }` in its own file. Add a 2-argument constructor that gives `NONE`, so the 2.3 call sites keep compiling.
- `Engine.java` -- `playActions` builds `PlayCard` from `legalCards`; add the declaration variants there, and nowhere else. `playCard` records the declaration. `rejectCode` already returns `ILLEGAL_CARD` for any refused `PlayCard`, so leave it.
- `GameState.java` -- add `List<Declared> declarations` for the current deal (`Declared(seat, declaration)`, a nested record in `Recent` or its own file), reset on a new deal like `tricks`. Add `belotePoints(Team)`: 20 when one seat of that team declared both BELOTE and REBELOTE, else 0, plus `BELOTE_POINTS = 20`. Who played which card is read from `tricks` and `currentTrick`, so no extra field is needed for that.
- `Recent.java` -- add `Optional<Declared> belote` (the last declaration of the deal) and a `withBelote(...)` helper. `Recent.NONE` stays empty. Update its Javadoc ("2.5 adds the deal result").
- `GameEvent.java` -- add `Declared(seat, declaration)`, emitted just before `CardPlayed`.
- `PlayerView.java` -- no new field: the declaration reaches the view through `recent`.
- `server/src/test/java/belote/domain/GameStates.java` -- add `declared(Seat, Declaration)`. Today `trick(...)` takes card codes only. Keep it, and let declarations be set separately.
- `PlaySweepTest.java` / `BiddingTest.candidates` -- extend the candidates with the three declarations of each of the 32 cards, so the iff sweep covers declarations.

## Tasks & Acceptance

**Execution:**
- [ ] `server/src/main/java/belote/domain/{Declaration,Action,GameEvent,Recent,GameState}.java` -- the types above -- FR-11.
- [ ] `server/src/main/java/belote/domain/Engine.java` -- declaration variants in `playActions`; record in `playCard` -- FR-11, precisions-regles.
- [ ] `server/src/test/java/belote/domain/GameStates.java` -- `declared(...)`.
- [ ] `server/src/test/java/belote/domain/BeloteTest.java` -- one test per matrix row, each with the accepted action and a refused one with its code.
- [ ] `server/src/test/java/belote/domain/{PlaySweepTest,BiddingTest}.java` -- candidates with declarations. The sweep picks declarations at random among the legal ones, and asserts that at least one deal reaches `belotePoints` = 20.

**Acceptance Criteria:**
- Given random play with declarations from many seeds, when the sweep runs, then every candidate is accepted iff it is in `legalActions`, and in every deal `belotePoints(NS) + belotePoints(EW)` is 0 or 20.
- Given the server build and the Docker image build, when they run the tests, then all pass.

## Implementation Notes

## Plan Change Log

## Review Triage Log

## Design Notes

For a legal card `c` played by `seat`, with trump T and `other` the other card of the pair {K-T, Q-T}:
- `BELOTE` is offered iff `c` is K-T or Q-T and `other` is in `seat`'s hand.
- `REBELOTE` is offered iff `c` is K-T or Q-T and `seat` already played `other` in this deal (in `tricks` or `currentTrick`).
- `NONE` is always offered.

Only one seat can hold both cards, so at most one team can reach 20. FR-15 (2.5) decides what happens to those 20 points when the contract fails.

## Verification

**Commands:**
- `cd server && mvn -q -Dmaven.repo.local=D:/cache/m2 package` -- expected: BUILD SUCCESS, all tests green
- `docker compose -f deploy/compose.yaml build app` -- expected: image builds with tests green (skip and report if Docker Desktop does not answer)
