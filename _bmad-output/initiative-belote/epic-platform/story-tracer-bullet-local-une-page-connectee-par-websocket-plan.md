---
title: 'Tracer bullet local : une page connectée par WebSocket'
type: 'feature'
ticket: '2'
created: '2026-11-21'
status: 'built'
baseline_revision: 'dde7dc3844fc59adea14b27ef5a18f17e427bca6'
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

**Problem:** The repo has only planning documents. Every later story needs the monorepo, an image that builds and tests everything, and a local compose with HTTPS, plus the connection contract that stories 5 (server) and 6 (client) share.

**Approach:** Set up the Structural Seed folders (`server/`, `client/`, `protocol/fixtures/`, `deploy/`; `robots/` is left out). Use a multi-stage Dockerfile that runs all tests and serves the React build from Spring Boot, and `deploy/compose.yaml` with Caddy on `localhost`. A provisional page sends `hello`, gets `welcome` and shows « connecté ».

## Boundaries & Constraints

**Always:** the stack versions from the architecture (Java 25, Spring Boot 4.2.x on raw WebSocket without STOMP, React 19.3, Vite 8, TypeScript 6.0, Node 26 in the image, Caddy 2.11.x). Protocol identifiers in English, UI text in French. Messages are `{ "type": … }` JSON on `/ws`. Every message in this story first has a fixture in `protocol/fixtures/`, tested on both sides. Config only through `ADMIN_SECRET`, `DB_PATH`, `PUBLIC_HOST`, with no secret in the image. JSON logs on stdout that never contain a pseudo or a token. TS types are unions of literals, with no `enum`.

**Never:** sessions, pseudo uniqueness, `LobbyActor`, presence timeouts, `Origin` or size checks (story 5). `connection.ts`, the store, reconnection (story 6). The layered packages, `Actor<M>`, the layering test (story 4). The production Caddyfile, `deploy.sh`, restart policy, healthcheck, log rotation (story 3). SQLite (story 7). No client-side game rules.

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| Hello without token | `{type:"hello", pseudo, watchSeats:[]}` | `{type:"welcome", sessionToken}` with a fresh base64url token | — |
| Hello with token | `hello` with `sessionToken` | `welcome` echoing that token (provisional: no session store) | — |
| Ping | `{type:"ping"}` | ignored, no reply required | — |
| Malformed / unknown type | non-JSON or unknown `type` | `{type:"rejected", code:"BAD_MESSAGE"}` | connection stays open, warning logged without payload |
| SPA route | GET `/t/abc` | `index.html` (200) | — |
| Health | GET `/health` | 200 `{"status":"ok"}` | — |

</frozen-after-approval>

## Code Map

- Greenfield: the repo root only holds `_bmad/`, `_bmad-output/`, `.gitignore`. There is no existing code to reuse.
- `_bmad-output/initiative-belote/architecture-belote-contree/architecture-belote-contree.md` -- AD-6 (message shape, `rejected` with `cmdId`+`code`), AD-7 (`sessionToken` base64url), AD-13 (`watchSeats`), conventions (seats `N E S W`, routes, logs), Structural Seed.
- `_bmad-output/initiative-belote/epic-platform/tickets.toml` -- entries 4–6 will take over this story's stubs. Keep the stubs small and in the `belote` root package so story 4 can move them.

## Tasks & Acceptance

**Execution:**
- [x] `protocol/fixtures/{hello,hello-with-token,welcome,ping,rejected}.json` + `protocol/README.md` -- canonical examples. `hello` = `{type, pseudo, sessionToken?, watchSeats: Seat[]}`, `welcome` = `{type, sessionToken}`, `ping` = `{type}`, `rejected` = `{type, cmdId?, code}` (`cmdId` is absent when the refused message carried none, e.g. `hello`) -- the shared contract for stories 5 and 6.
- [x] `server/pom.xml` -- Spring Boot 4.2.0 parent, `spring-boot-starter-web` and `-websocket`, Java 25. Surefire passes `fixtures.dir` (default `../protocol/fixtures`) -- tests run during `mvn package`.
- [x] `server/src/main/java/belote/` -- `BeloteApplication`, `HealthController` (`/health`), `SpaConfig` (static resources and an `index.html` fallback for every other GET except `/ws`, `/admin`, `/health`), `TracerWebSocketHandler` + `WebSocketConfig` (`/ws`), `protocol/Messages.java` (records + Jackson polymorphism on `type`) -- the provisional seed.
- [x] `server/src/main/resources/application.properties` -- JSON console logging (Spring structured logging), `server.forward-headers-strategy` set so the same-origin handshake works behind Caddy, `DB_PATH` read but unused.
- [x] `server/src/test/java/belote/` -- fixture round-trip test (every fixture parses into its record and serialises back to equal JSON), a WebSocket integration test (hello → welcome, malformed → rejected), MockMvc tests for `/health` and the `/t/abc` fallback.
- [x] `client/` -- Vite + React + TS: `package.json`, `vite.config.ts` (dev proxy `/ws` → 8080), `index.html`, `src/main.tsx`, `src/App.tsx` (provisional socket: sends `hello`, shows « connecté » on `welcome`, otherwise « connexion… » / « déconnecté »), `src/protocol.ts` (literal-union types + `parseServerMessage`), `src/protocol.test.ts` (Vitest over every fixture: parse + round-trip).
- [x] `Dockerfile` (root) + `.dockerignore` -- stage node:26 builds and tests the client. Stage temurin 25 JDK copies `protocol/` and the client `dist` into static resources, then runs `mvn package` with tests. The runtime stage is a temurin 25 JRE running the jar, non-root, with `/data` created.
- [x] `deploy/compose.yaml` + `deploy/Caddyfile` -- `app` (build `..`, `DB_PATH=/data/belote.db`, volume `data:/data`) and `caddy` (`{$PUBLIC_HOST:localhost}` → `reverse_proxy app:8080`, ports 80/443, volumes for Caddy data/config).
- [x] `.gitignore` -- add `node_modules/`, `dist/`, `target/`.

**Acceptance Criteria:**
- Given `docker compose -f deploy/compose.yaml up --build`, when the image builds, then the Java and TypeScript fixture tests run inside the build and a failing one fails the build.
- Given the stack is up, when `https://localhost/` or `https://localhost/t/abc` is opened, then the page shows « connecté ».
- Given the stack is up, when GET `https://localhost/health`, then the response is 200.
- Given a connection, when the server logs it, then the log line is JSON on stdout and contains no pseudo or token.

## Implementation Notes

- Environment: drive C: has only ~4 GB free. Run npm with `npm_config_cache=D:/cache/npm` and Maven with `-Dmaven.repo.local=D:/cache/m2`. Do not change global config. Docker Desktop may be slow or unresponsive: if `docker compose` cannot run, report that and leave the Docker checks undone instead of working around them.

## Plan Change Log

## Review Triage Log

### Pass 1 (quick) — high 0 · medium 1 · low 3 · false 0 · maybe-false 0

| # | Finding | Verdict | Route | Evidence / action |
|---|---------|---------|-------|-------------------|
| 1 | `TracerWebSocketHandler`: the frame `null` throws an NPE and closes the session with 1011 | medium | patch | `readValue("null")` returns null, and the switch has no `case null`. This breaks the malformed-message row of the matrix. Fix: `case null` rejects, plus a test input. |
| 2 | A binary frame closes the session with 1003 instead of `rejected` | low | rejected | The browser client and the robots only send text frames, so users won't hit this in everyday use. The fix adds a new handler override. Frame-level checks come with story 5's boundary work. |
| 3 | The Spring banner is plain text on stdout, so not every line is JSON | low | patch | It breaks the "JSON on stdout" convention. Direct one-line fix: `spring.main.banner-mode=off`. |
| 4 | The test-classpath stub `index.html` shadows the real client build in the image tests | low | rejected | A missing `dist` makes `COPY --from` fail the build, and `vite build` fails loudly. The « connecté » check on the real page is a planned manual check. |

- Implementation: the step-03 subagent built every task. I added `logsAreJsonAndNeverContainPseudoTokenOrPayload` to `TracerWebSocketTest` for the matrix's log row. Docker Desktop never answered, so the compose and in-image checks were not run.
- Docker checks, run afterwards (2026-11-21): `docker compose up --build` passed, with Vitest 21/21 and JUnit 15/15 inside the image build. `https://localhost/`, `/t/abc` and `/health` return 200. `wss://localhost/ws` answered `hello` with `welcome` and a non-JSON frame with `rejected BAD_MESSAGE`. App logs are JSON and contain no pseudo or token. The « connecté » check in a browser is still manual.

## Design Notes

The fixtures are the source of truth. Both test suites load them from disk, so there is no copy to drift. The Java round-trip compares Jackson trees, not strings. The provisional handler is stateless on purpose: story 5 replaces it with `adapters.ws` and the `LobbyActor`.

## Verification

**Commands:**
- `cd server && mvn -q package` -- expected: BUILD SUCCESS, tests green
- `cd client && npm ci && npm test && npm run build` -- expected: all Vitest green, `dist/` produced
- `docker compose -f deploy/compose.yaml up -d --build` then `curl -sk https://localhost/health` → 200, `curl -sk https://localhost/t/abc` → contains the root div
- `docker compose -f deploy/compose.yaml logs app` -- expected: JSON lines

**Manual checks:**
- Open `https://localhost/t/abc` in a browser (accept Caddy's local CA): « connecté » is shown.
