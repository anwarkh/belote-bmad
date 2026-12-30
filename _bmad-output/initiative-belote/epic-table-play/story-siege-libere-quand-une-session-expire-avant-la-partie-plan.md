---
title: 'Siège libéré quand une session expire avant la partie'
type: 'feature'
ticket: '11'
created: '2026-12-30'
status: 'built'
baseline_revision: '7b1b375e704653d1df1a61842cebd47e1485d742'
route: 'full'
route_source: 'auto'
risk: 'medium'
review: 'quick'
review_source: 'pinned'
lenses_ran: ['quick']
review_loop_iteration: 0
context: []
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** When a session stays offline for `SESSION_TTL_MS` (60 s), `LobbyActor.onSessionExpired` forgets the session but keeps its seat and its `tableByToken` entry. A table before the game whose players vanish without « Quitter » therefore never frees their seats and never closes, and a later `hello` with that token is still told the table.

**Approach:** On expiry, the lobby tells the session's table. Before the game, the table frees the seat as `Leave` does: the lobby releases the session, the others see the seat free, and the last seat freed closes the table. During the game, the table changes nothing: the seat stays bound to the token, auto-play plays for it, and a return with that token gets its seat back.

## Boundaries & Constraints

**Always:**
- The table alone decides (AD-1, AD-8): the lobby never edits seats. It forgets `tableByToken` only through `SeatReleased` or `TableClosed`, as today.
- A freed seat goes through the same path as `onLeave`: the lobby is told first, then one view goes to the remaining watchers, or `close(CLOSED)` when nobody is seated.
- Tests use `ManualClock` and `ManualScheduler`. No protocol message changes, so there is no fixture work and no client change: `connection.ts` already clears `seatedTableId` on a `welcome` that has no `tableId` (entry 7).

**Never:**
- No reconnection pause, per-seat presence or absence handling (epic 4, human decision 2026-12-13). No change to the 60 s TTL or to FR-47's absence counter.
- No freeing of a seat once the game has started, including at `GAME_OVER` (revanche: epic 7).

**Decision (human, 2026-12-30):** the pseudo of an expired session that still holds a table stays reserved for its token. A `hello` with another token and that pseudo is refused `PSEUDO_TAKEN`. The reservation ends when the lobby forgets the token's table (`SeatReleased`, `TableClosed`), or when that token comes back, whatever pseudo it brings: the recreated session then holds its own pseudo.

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|---|---|---|---|
| Expiry before the game, others seated | T has N (expires) and S; no game | S gets a view where N is empty, and S's Prêt is kept | — |
| Welcome after the freed seat | `hello` with the expired token, once the seat is freed | `welcome {sessionToken}`, without `tableId`; `createTable` succeeds | — |
| Expiry empties the table | the only seated session expires | the watchers get `exit CLOSED`, and T leaves the registry and stops | — |
| Expiry while not seated | `tableByToken` has no entry | nothing is told to any table | — |
| Expiry during the game | T plays; E's session expires | no change at T; auto-play keeps playing E's turns | — |
| Return during the game | `hello` with E's token after expiry | `welcome {sessionToken, tableId: T}`; `openTable` gives E's seat view | — |
| Pseudo of an expired player | during the game, `hello` from another token with E's pseudo | `rejected PSEUDO_TAKEN` | — |
| Pseudo freed with the seat | before the game, once E's seat is freed: `hello` from another token with E's pseudo | `welcome` | — |
| Expiry at a closed table | T closed before the message arrives | ignored, as every message after close | — |

</frozen-after-approval>

## Code Map

- `server/src/main/java/belote/app/lobby/LobbyActor.java` -- `onSessionExpired` (l.231): after removing the session, look up `tableByToken.get(token)`. When it is set and `tables.find(id)` holds the actor, tell it the new `TableMessage.SessionExpired(token)`. Leave `tableByToken` alone: `SeatReleased` clears it (`remove(token, tableId)`, l.113). Pseudo reservation: when the expired token holds a table, move its `pseudoKey` from `sessionsByPseudoKey` to a new `Map<String, String> reservedPseudos` (pseudoKey → token). In `onHello`, for an unknown token, a key in `reservedPseudos` under another token means `PSEUDO_TAKEN`. A `hello` with the reserving token drops every reservation of that token before the session is recreated. After `SeatReleased` and `TableClosed`, drop the reservations whose token is no longer in `tableByToken`. Update the class javadoc (l.34-48).
- `server/src/main/java/belote/app/table/TableMessage.java` -- new record `SessionExpired(String sessionToken)`: "sent by the lobby when the session expired; before the game its seat is freed". No sink, because nobody is waiting for a reply.
- `server/src/main/java/belote/app/table/TableActor.java` -- add the case to `handle` (l.151) and to `refuseClosed` (l.177, ignored). New `onSessionExpired`: when a game is present, or `state.seatsOf(token)` is empty, do nothing. Otherwise reuse `onLeave`'s body (l.257-273): `events.seatLeft`, drop and `exit LEFT` the token's watchers, then set the seat to `EMPTY` and `change` or `close(next, CLOSED)`. Pull that body into one private `freeSeat(Seat, String token)` that both use. Add a paragraph to the class javadoc next to « Seats before the game ».
- `server/src/test/java/belote/app/lobby/LobbyActorTest.java` -- reuse `hello`, `lost`, `createTable`, `watch`, `Recorder`, `TakeSeat`, and the four-seat and `SetReady` setup of `aTableNobodyPlaysIsCancelled...` (l.174). Expiry comes from `lost(token, connId)` and then `scheduler.advance(Timing.SESSION_TTL_MS)`.
- `server/src/test/java/belote/app/table/TableActorTest.java` -- table-only tests through its existing harness.
- Do not touch: `GameWebSocketHandler`, `protocol/`, `client/`.

## Tasks & Acceptance

**Execution:**
- [x] `server/.../app/table/TableMessage.java` -- add `SessionExpired`.
- [x] `server/.../app/table/TableActor.java` -- `freeSeat` extracted from `onLeave`; `onSessionExpired`; the `refuseClosed` case; the javadoc.
- [x] `server/.../app/lobby/LobbyActor.java` -- tell the table on expiry; `reservedPseudos`; the javadoc.
- [x] `server/src/test/.../table/TableActorTest.java` -- before the game: the seat is freed, the others keep Prêt, the last freed seat closes the table. During the game: `SessionExpired` changes nothing (no view, same version). A closed table ignores it.
- [x] `server/src/test/.../lobby/LobbyActorTest.java` -- one test per lobby row of the matrix: freed seat seen by S and the next `welcome` with no table; emptied table removed and stopped; expiry with no table; expiry mid-game, then a `hello` with that token gets `welcome …@table-1` and a `Watch` gets the seat view; both pseudo rows, plus a returning token whose pseudo differs, which frees the reserved one.

**Acceptance Criteria:**
- Given a table before the game with two seated sessions, when one closes its tab and 60 s pass, then the other sees that seat free in its view, and the expired token's next `welcome` names no table.
- Given a game in progress, when a player's session expires, then the game goes on with auto-play for that seat, and the player who comes back with the same token returns to that seat.

## Design Notes

The lobby keeps `tableByToken` until the table answers, so it never guesses the game phase. While `SessionExpired` travels to the table and `SeatReleased` comes back, a `hello` with that token may still be told the table. That window is harmless, as entry 7 already established: the button leads to the watcher view, or to `UNKNOWN_TABLE` and back home.

Ordering keeps the tests deterministic. `freeSeat` calls `events.seatLeft` before it broadcasts, so `SeatReleased` is already in the lobby's queue when a test sees the view. A `hello` sent afterwards is then answered after the release.

During the game the seat keeps its original pseudo in `SeatState`, whatever pseudo the returning `hello` carries (`deferred-work.md`, 2026-12-13). The reservation lives outside `Session` because the session object is gone after expiry. Only the lobby's thread touches it.

## Review Triage Log

Pass 1 (quick): high 0, medium 1, low 1, false 0, maybe-false 0.

| # | Lens | Finding | Verdict | Evidence | Route |
|---|---|---|---|---|---|
| 1 | quick | A refused `hello` from the reserving token still ended its pseudo reservation, so another token could take the pseudo the seat still shows | medium | `onHello` ran `reservedPseudos.values().removeIf(...)` before the `PSEUDO_TAKEN` check, which contradicts the frozen decision ("the recreated session then holds its own pseudo") | patch: a reservation held by the hello's own token counts as free, and is dropped only once the session is created. Test `aRefusedReturnDuringTheGameKeepsTheReservationOfItsToken` |
| 2 | quick | The "expiry while not seated" lobby test used `Thread.sleep(50)` for its negative check | low | A timing-based negative check against the plan's manual clock and scheduler; a direct correction | patch: barrier through a `Watch` round trip on the table, then check both recorders are empty |

## Verification

**Commands:**
- `cd server && mvn -q verify` -- expected: every test passes, `LayeringTest` included.

**Manual checks:**
- Two contexts at one table before the game: close one tab, wait 60 s, and the other context shows the seat free.
