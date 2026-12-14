---
title: 'Retour au siège après un rechargement'
type: 'feature'
ticket: '7'
created: '2026-12-13'
status: 'built'
baseline_revision: 'ccf20550fc55425eb4b5c1bb6e8bbd44cba7fda7'
route: 'full'
route_source: 'auto'
risk: 'medium'
review: 'quick'
review_source: 'pinned'
lenses_ran: ['quick']
review_loop_iteration: 0
context:
  - '{project-root}/protocol/README.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** Because a seat is bound to the session token (AD-7), a seated session that reloads `/t/{id}` already gets its seat view back. A seated session that lands on `/` (tab closed, link lost, site address typed) has no way back to its table, and `createTable` is refused `ALREADY_SEATED` with no `tableId`.

**Approach:** The lobby tells a seated session where it sits, in `welcome` and in the `ALREADY_SEATED` refusal. The client keeps that table id, and the home screen offers « Retourner à votre table ». Tests prove that a reload, or a reconnection mid-deal, brings back the same seat, the same hand and the same state as the other seats.

## Boundaries & Constraints

**Always:**
- Every new or changed message shape has a fixture, read by `FixturesRoundTripTest` and `protocol.test.ts`, and is listed in `protocol/README.md`. New fields are optional and omitted when null (`NON_NULL`).
- UI text is in French and usable at 360 px wide. `app` stays free of frameworks (`LayeringTest`).

**Never:**
- **Decision (human, 2026-12-13):** `cmdId` deduplication (AD-14) is split off to a later entry (`deferred-work.md`).
- **Decision (human, 2026-12-13):** `hello.watchSeats` stays `[]` and is ignored by the server. Entry 9 gives it a meaning.
- No reconnection pause, per-seat presence, or restore after a restart (epic 4). No snapshots (entry 8). No lobby list (epic 6).

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|---|---|---|---|
| Reconnect mid-deal | seated session: new connection, `hello` with its token, then `openTable` | seat view at the current `version`, with its hand, same as the other seats' state; the others get nothing new | — |
| Welcome, seated | `hello` from a session seated at (or reserved for) table T | `welcome {sessionToken, tableId: T}` | — |
| Welcome, free | session seated nowhere, or a new session | `welcome {sessionToken}`, no `tableId` | — |
| Create while seated | `createTable` | `rejected {cmdId, code: ALREADY_SEATED, tableId: T}` | no table created |
| Sit while seated | `takeSeat` at any table | `rejected {cmdId, code: ALREADY_SEATED, tableId: T}` | — |
| Home, seated | `/` with a known table T | « Retourner à votre table » → `/t/{T}`; « Créer une table » hidden | — |
| Exit | `tableExit` for T | T is forgotten; the home shows « Créer une table » | — |
| Stale table | button clicked, table gone | existing `UNKNOWN_TABLE` path: back home with the notice | — |

</frozen-after-approval>

## Code Map

- `server/.../app/lobby/LobbyActor.java` -- `onHello` (l.185): both `welcome` calls pass `tableByToken.get(token)`, which is null when the session holds no table. In `onCreateTable` (l.124) and `onTakeSeat` (l.173), the `ALREADY_SEATED` refusal carries `tableByToken.get(token)`.
- `server/.../app/lobby/HelloReply.java` -- becomes `welcome(String sessionToken, String tableId)`, with `tableId` nullable.
- `server/.../app/lobby/CreateTableReply.java`, `server/.../app/table/TableViewSink.java` -- add `alreadySeated(cmdId, tableId)`. `rejected(cmdId, code)` stays for the other codes. `TableActor.onTakeSeat`'s own `ALREADY_SEATED` (l.205) can't be reached past the lobby, so leave it.
- `server/.../adapters/ws/protocol/Messages.java` -- `Welcome(sessionToken, tableId)`, `Rejected(cmdId, code, tableId)`. Update every `new Rejected(...)` and `new Welcome(...)` in `GameWebSocketHandler` (`Reply`, `CreateReply`, `Sink`, `reject`, `withTable`).
- `server/src/test/.../app/lobby/LobbyActorTest.java`, `adapters/ws/GameWebSocketTest.java`, `protocol/FixturesRoundTripTest.java` -- existing harnesses and fixture maps.
- `protocol/fixtures/welcome-seated.json` (new), `rejected-already-seated.json` (add `tableId`), `protocol/README.md` (rows plus a section « Retour au siège (epic 3, entrée 7) »).
- `client/src/protocol.ts` (+ test) -- optional `tableId` on `Welcome` and `Rejected`.
- `client/src/connection.ts` -- on `welcome` (l.167), set the store's seated table from `message.tableId ?? null`. The `ALREADY_SEATED` rejection with `tableId` sets it too. `tableExit` of that table clears it. Add `setSeatedTableId` to the `ConnectionDeps.store` pick.
- `client/src/store.ts` (+ test) -- `seatedTableId: string | null` and `setSeatedTableId`. A seat view (`seat !== null`) also sets it to `view.tableId`.
- `client/src/screens/HomeScreen.tsx`, `labels.ts` -- the return button. `App.tsx` and `TableScreen.tsx` stay as they are: reload already works.

## Tasks & Acceptance

**Execution:**
- [x] `server/.../app/lobby/*`, `TableViewSink.java` -- `welcome` and `ALREADY_SEATED` carry the session's table.
- [x] `server/.../adapters/ws/**` -- the DTO fields and call sites.
- [x] `protocol/fixtures/*`, `protocol/README.md` -- the new and changed shapes.
- [x] `server/src/test/**` -- lobby tests for each `welcome` and `ALREADY_SEATED` row. Add one WS test with four seats mid-deal: one seat's connection closes, a new connection sends `hello` with the same token, gets `welcome` with `tableId`, then sends `openTable`. Its `tableView` must match the other seats' latest views on `version`, seats, trick and `toAct`, and hold the same hand as before the close.
- [x] `client/src/{protocol,connection,store}.ts` + tests -- parse, store and clear `seatedTableId`.
- [x] `client/src/screens/HomeScreen.tsx`, `labels.ts` -- « Retourner à votre table » when `seatedTableId` is set; « Créer une table » otherwise.

**Acceptance Criteria:**
- Given four isolated browser contexts mid-deal, when one reloads `/t/{id}`, then it shows the same seat, hand and trick as before, and the other three see no change.
- Given a seated session, when it opens a new tab on `/`, before the game or during it, then the home screen offers « Retourner à votre table », and the button opens its table.

## Design Notes

`tableByToken` also holds a reservation while a `takeSeat` is in flight. A `welcome` in that window names the reserved table, which is harmless: if the seat is refused, clicking the button ends on the watcher view. In the same way, `seatedTableId` can go stale across tabs, for example after leaving the table in another tab. Clicking the button then reaches the watcher view, or `UNKNOWN_TABLE`, which already sends the player home with a notice (entry 6).

A session expires after `SESSION_TTL_MS` (60 s) offline, but today its seat and its `tableByToken` entry stay. A `hello` with that token then makes a new session, under any pseudo, and its `welcome` names the table. **Decision (human, 2026-12-13):** this entry leaves it as it is. A separate entry, delivered after this one, frees the seat of an expired session before the game; during a game the seat stays bound to the token until the game ends (`deferred-work.md`).

## Verification

**Commands:**
- `cd server && mvn -q verify` -- expected: all tests pass, `LayeringTest` included
- `cd client && npm test && npm run typecheck && npm run build` -- expected: success

**Manual checks:**
- Two isolated contexts, one at 360 px: reload mid-deal, then open `/` in a new tab of the same profile and click « Retourner à votre table ».

## Review Triage Log

| # | Lens | Finding | Verdict | Evidence | Route |
|---|---|---|---|---|---|
| 1 | quick | A stale `seatedTableId` traps the home screen: `TABLE_FULL` on its `openTable`, or a watcher view of it, sends the player home without clearing it, so « Créer une table » stays hidden until a new `welcome` | medium | `connection.ts` clears only on `UNKNOWN_TABLE`; `tableReaction.ts` sends home on `TABLE_FULL` too; `store.ts` watcher branch never touches `seatedTableId`. A `tableExit LEFT` reaches only the connection that left, so another tab keeps the old table | patch |
