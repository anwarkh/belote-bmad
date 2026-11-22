---
title: 'WebSocket serveur : sessions et présence'
type: 'feature'
ticket: '5'
created: '2026-11-22'
status: 'built'
baseline_revision: 'd86dc1dd18ff567b435f50b382c00f22875453f4'
route: 'full'
route_source: 'auto'
risk: 'medium'
review: 'quick'
review_source: 'pinned'
lenses_ran: ['quick']
review_loop_iteration: 0
context:
  - '{project-root}/_bmad-output/initiative-belote/architecture-belote-contree/architecture-belote-contree.md'
---

<frozen-after-approval reason="human-owned intent — do not modify unless human renegotiates">

## Intent

**Problem:** The `/ws` handler from story 2 is stateless. It echoes any token, does not enforce unique pseudos, and has no notion of presence. The lobby, the tables and the client's reconnection (story 6) all need real sessions and server-side detection of lost connections.

**Approach:** Add a `LobbyActor` in `belote.app` that owns sessions, pseudo uniqueness and the expiry of free offline sessions. Replace the tracer handler with the real `adapters.ws` adapter, which handles `hello`, the 1 s heartbeat, silence detection and the network boundary (concurrent send decorator, `Origin` check, 4 KB limit).

## Boundaries & Constraints

**Always:**
- The architecture's AD-6 to AD-9, AD-13 and AD-16 apply.
- The lobby is only reached by `tell`, and it answers through a reply port that the adapter implements. `belote.app` stays free of WebSocket and JSON, and `LayeringTest` must stay green.
- The `TimerToken`/`Scheduler` from story 4 drive session expiry, which is read on the `Clock`.
- Presence is the adapter's job, connection by connection (AD-9). The adapter may run its own 1 s sweep; the actors arm no presence timers.
- Every new message or `code` first gets a fixture, tested in Java and in TypeScript.
- Logs never contain a pseudo or a token, only the `connId`.
- Decision (2026-11-22): a known token wins. When its `hello` carries a different pseudo, the session keeps its own pseudo and the one in the `hello` is ignored.
- Decision (2026-11-22): pseudos are compared case-insensitively after trimming spaces. The session keeps the pseudo as typed (trimmed).

**Never:**
- Tables, seats or `TableActor` routing. `ConnectionLost` goes to the lobby only, and the tables are added in epic 3.
- `lobbyView`, the pseudo entry screen, `connection.ts` or the client store (story 6, epic 3).
- The robots' `Origin` exemption (epic 5).
- SQLite, or rebuilding sessions from snapshots (story 7, epic 3).

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| First visit | `hello` with a free pseudo and no token | `welcome` with a fresh base64url token, and a session is created | — |
| Known token | `hello` with a token the lobby knows | `welcome` with that token, the same session; restoration logged as `ConnectionRestored` when the session was offline | — |
| Unknown token, free pseudo | `hello` with an unknown token (e.g. after a restart) | the session is recreated with that token, then `welcome` | — |
| Pseudo taken | `hello`, no token or unknown token, pseudo held by another session | `rejected` with `PSEUDO_TAKEN` | connection stays open |
| Before hello / second hello | any message but `ping` before `hello`, or a second `hello` | `rejected BAD_MESSAGE` | connection stays open |
| Silence | no message for `DISCONNECT_MS` (4 s) | `ConnectionLost(token, connId)` to the lobby, and the server closes the connection | — |
| Close | the client closes | `ConnectionLost` to the lobby | — |
| Free session expiry | a session with no live connection for `SESSION_TTL_MS` | the session is removed and its pseudo freed; a reconnection in between cancels the expiry (stale timer) | — |
| Several tabs | two connections of one session, one closes | the session stays online | — |
| Foreign Origin | handshake with an `Origin` whose host is not `PUBLIC_HOST`, or with no `Origin` | handshake refused (403) | — |
| Too big | a text message over 4 096 characters | the connection is closed with 1009 | — |

</frozen-after-approval>

## Code Map

- `server/src/main/java/belote/adapters/ws/TracerWebSocketHandler.java` -- replace it with `GameWebSocketHandler` (`git mv`). Keep its Jackson parsing, the `case null` reject and `newSessionToken()` (move the token to the lobby or a small `SessionTokens` in `app`).
- `server/src/main/java/belote/adapters/ws/WebSocketConfig.java` -- register the handler with the `Origin` interceptor and the 4 096 limit (`ServletServerContainerFactoryBean.setMaxTextMessageBufferSize`). Read `PUBLIC_HOST` (default `localhost`) from `application.properties`.
- `server/src/main/java/belote/adapters/ws/protocol/Messages.java` -- unchanged shapes; `Rejected` gains the `PSEUDO_TAKEN` code.
- `server/src/main/java/belote/app/{Actor,Scheduler,TimerToken,Timing,Clock}.java` -- reuse as is. Do not change `Actor`.
- `server/src/main/java/belote/AppConfig.java` -- add the `LobbyActor` bean (started on creation, `stop` on destroy).
- `server/src/test/java/belote/app/{ManualClock,ManualScheduler}.java` -- reuse them for the lobby's expiry tests.
- `server/src/test/java/belote/adapters/ws/TracerWebSocketTest.java` -- becomes `GameWebSocketTest`. Every story 2 case stays, adapted to real sessions.
- `protocol/fixtures/`, `protocol/README.md`, `client/src/protocol.ts`, `client/src/protocol.test.ts`, `server/src/test/java/belote/adapters/ws/protocol/FixturesRoundTripTest.java` -- add `rejected-pseudo-taken.json` and the `PSEUDO_TAKEN` code on both sides. Update the "provisional behaviour" section of the README.

## Tasks & Acceptance

**Execution:**
- [x] `protocol/fixtures/rejected-pseudo-taken.json` + README + client `RejectionCode` and fixture map + Java fixture map -- the contract first.
- [x] `server/src/main/java/belote/app/lobby/{LobbyActor,LobbyMessage,HelloReply}.java` -- sealed messages `Hello(connId, pseudo, token?, watchSeats, HelloReply)`, `ConnectionLost(token, connId)`, `SessionExpired(token, TimerToken)`. Sessions keep their live `connId`s. When the last one goes, the lobby arms the `SESSION_TTL_MS` timer with a per-session version. `HelloReply` is the port with `welcome(token)` and `rejected(code)`.
- [x] `server/src/main/java/belote/adapters/ws/{GameWebSocketHandler,PresenceMonitor,OriginInterceptor}.java` -- the handler wraps each session in `ConcurrentWebSocketSessionDecorator`, enforces hello-first, and tells the lobby. `PresenceMonitor` keeps `lastReceived` per connection on the `Clock`; its `sweep()` runs every `HEARTBEAT_MS` on an adapter-owned executor, sends `ping`, and handles silent connections (ConnectionLost, then close).
- [x] `server/src/main/java/belote/AppConfig.java`, `WebSocketConfig.java`, `application.properties` -- wiring and `belote.public-host=${PUBLIC_HOST:localhost}`.
- [x] `server/src/test/java/belote/app/lobby/LobbyActorTest.java` -- matrix rows on the lobby: first visit, known token, unknown token, pseudo taken, expiry on `ManualScheduler`, expiry cancelled by a reconnection, two connections.
- [x] `server/src/test/java/belote/adapters/ws/{GameWebSocketTest,PresenceMonitorTest}.java` -- WebSocket integration over a random port for hello, `PSEUDO_TAKEN`, hello-first, Origin, the 4 KB limit and logs; `PresenceMonitor` silence on a `ManualClock`.

**Acceptance Criteria:**
- Given the image build, when the tests run, then every Java and Vitest test passes, including both sides of the new fixture.
- Given any test run, when the logs are scanned, then no pseudo or token from the tests appears.
- Given two sessions connected, when the one holding pseudo `P` disconnects and `SESSION_TTL_MS` passes, then a new `hello` with `P` and no token is welcomed.

## Implementation Notes

- Environment: drive C: has little free space. Run Maven with `-Dmaven.repo.local=D:/cache/m2` and npm with `npm_config_cache=D:/cache/npm`. Do not change global config. If Docker Desktop does not answer, report it and leave the Docker check undone.

## Plan Change Log

- 2026-11-22 (implementation): the 4 096 limit is set per session (`WebSocketSession.setTextMessageSizeLimit`, Tomcat resizes its buffer) instead of `ServletServerContainerFactoryBean`, which fails in `HttpRoutesTest`'s mock servlet context (no `ServerContainer`). Behaviour verified over a real port: 4 096 chars accepted, 4 097 closed with 1009.
- 2026-11-22 (implementation): `ManualClock` and `ManualScheduler` made `public` so `belote.app.lobby` and `belote.adapters.ws` tests can reuse them.
- 2026-11-22 (implementation): gaps the matrix leaves open, decided in code and documented in `protocol/README.md`: a blank pseudo gets `rejected BAD_MESSAGE`; after `rejected PSEUDO_TAKEN` the connection may send a new `hello`; a silent connection is closed with 1011; a connection that closes while its `hello` is in flight is still reported to the lobby as `ConnectionLost` once welcomed. The token generator moved to `belote.app.lobby.SessionTokens`.
- 2026-11-22 (review): pseudos are NFC-normalised before the case-insensitive comparison, so composed and decomposed accents collide.

## Review Triage Log

### Pass 1 (quick) — high 0 · medium 1 · low 6 · false 0 · maybe-false 0

| # | Finding | Verdict | Route | Evidence / action |
|---|---------|---------|-------|-------------------|
| 1 | `silent()` closes with `SESSION_NOT_RELIABLE`, which is 4500 with a false "send limit" reason, not 1011 | low | patch | Spring 7.1 defines `SESSION_NOT_RELIABLE` as 4500. The test compares against the same constant, which hides the mismatch. Fix: `CloseStatus.SERVER_ERROR` (1011) and assert the literal code. |
| 2 | `Reply.welcome`/`rejected` write on the lobby thread, so a client with a full TCP window can block the lobby for up to Tomcat's 20 s send timeout | low | rejected | Real mechanism (the decorator writes on the caller's thread once it gets the flush lock). Not met in everyday use: a client that stops reading also stops pinging and is closed within 4 s, long before a kernel send buffer of tens of KB fills with a 30-byte welcome or 15-byte pings. Only a deliberately non-reading client that keeps pinging reaches it, and the fix adds a send queue. Revisit when epic 3 sends full `tableView`s from actor threads. |
| 3 | Pings in `sweep()` write on the single presence thread, so one blocked connection delays every other connection's ping | low | rejected | Same root cause and reasoning as #2. |
| 4 | `awaitLog(output, "ConnectionLost")` can be satisfied by a previous test's asynchronous close in the shared context, so the restore test may see "session connection added" | medium | patch | Verified: `@AfterEach closeAll()` closes asynchronously and `OutputCapture` doesn't scope by test. A flaky test blocks the Docker build and therefore the deploy. Fix: wait for a log entry carrying this test's own `connId`, or count matches. |
| 5 | The "unknown token" integration test shares the fixed fixture token with the log test, so whichever runs second takes the known-token branch | low | patch | Verified: both send `hello-with-token.json` to the shared lobby within `SESSION_TTL_MS`. Coverage of the matrix row depends on method order. Fix: give the unknown-token test its own fresh token. |
| 6 | A client-supplied unknown `sessionToken` is accepted whatever its format | low | rejected | Real, but a weak token only exposes the client that chose it. Our client always sends server-issued tokens, and the 4 KB limit bounds its size. Not met in everyday use, and the fix adds a guard. |
| 7 | `pseudoKey` doesn't normalise Unicode, so composed and decomposed « é » give two different pseudos | low | patch | Verified: `strip().toLowerCase(Locale.ROOT)` only. This goes against the case-insensitive decision for French pseudos. Direct fix: `Normalizer.normalize(…, NFC)` before lower-casing, plus one test. |
| 8 | Code Map item "`Rejected` gains the `PSEUDO_TAKEN` code" left undone; there is no Java list of codes | low | rejected | `Rejected.code` is a free string, so `PSEUDO_TAKEN` already travels through it. The contract lives in the fixtures, which both sides test. No named harm, and the fix adds an enum surface. |

## Design Notes

The lobby never blocks on the adapter. It answers through `HelloReply`, which the adapter implements by sending on the decorated session, so a reply is still a message (AD-1). Restoration has no adapter message of its own: a `hello` with a known token on a session with no live connection *is* the restoration, and the lobby logs it as `ConnectionRestored`. Epic 4 will add the forwarding to tables. Expiry uses the story 4 pattern: `SessionExpired` carries the session token and a `TimerToken` holding the session version at arming, and any new connection bumps that version.

## Verification

**Commands:**
- `cd server && mvn -q -Dmaven.repo.local=D:/cache/m2 clean package` -- expected: BUILD SUCCESS, all tests green
- `cd client && npm_config_cache=D:/cache/npm npm test` -- expected: Vitest green, including `rejected-pseudo-taken.json`
- `docker compose -f deploy/compose.yaml build app` -- expected: image builds with tests green
