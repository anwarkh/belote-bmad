---
title: 'Socle applicatif : couches, Actor<M> et Timing'
type: 'feature'
ticket: '4'
created: '2026-11-22'
status: 'built'
baseline_revision: '397a959ace15107ad2bac05171ff808cf766b28b'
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

**Problem:** The server is a flat `belote` package from the tracer bullet. Stories 5 and 7 and epics 2 and 3 need the hexagonal layers, a single actor primitive and server-owned timers to build on.

**Approach:** Create `belote.domain`, `belote.app` and `belote.adapters.{ws,http}`, move the story 2 stubs into the adapters, and add an ArchUnit test that fails when a dependency points outwards. In `belote.app`, add `Actor<M>`, a shared `Scheduler` that can only `tell`, `TimerToken(version, type)`, `Timing` and the `Clock` port.

## Boundaries & Constraints

**Always:** dependencies point inwards only: adapters → app → domain. `domain` depends on nothing but `java.lang`/`java.util` (no `java.util.concurrent`), `java.math` and itself. `app` uses no Spring, Jackson, WebSocket or JDBC, and plain SLF4J is the only logging. The root package `belote` is the composition root, and no layer depends on it. One mailbox and one virtual thread per actor, and messages are handled one at a time in arrival order. The scheduler's only operation is "tell this message to this actor after this delay". Timing constants are `long` milliseconds with the names and values of the architecture's convention. Behaviour of `/health`, the SPA fallback and `/ws` is unchanged: the story 2 tests still pass after being moved.

**Never:** `LobbyActor`, sessions, presence (story 5). SQLite, `SnapshotStore`, shutdown draining wired to Spring (story 7). Actor restart from a snapshot and the 3-failures rule (AD-11, epic 3). Any game rule. Request-response calls between actors.

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| Ordered handling | 1 000 `tell`s from several threads | handled one by one, never concurrently, in each sender's order | — |
| Handler throws | `handle` throws on one message | the message is dropped and logged (class only), the next message is handled | the actor's thread survives |
| Stale timer | timer armed at version 1, actor state moves to version 2, timer fires | the timer message is ignored | — |
| Current timer | timer armed at version 2, fires at version 2 | handled | — |
| Cancelled timer | `cancel()` before the delay | nothing is told | — |
| Stop | `stop()` with messages still queued | queued messages are handled, then the thread ends; later `tell`s are dropped | dropped `tell` logged at warn |
| Forbidden dependency | a `domain` class that uses an `app` class | the layering rule fails | — |

</frozen-after-approval>

## Code Map

- `server/src/main/java/belote/{HealthController,SpaConfig}.java` -- move to `belote.adapters.http`, otherwise unchanged. Update the "story 4 moves it" comments.
- `server/src/main/java/belote/{TracerWebSocketHandler,WebSocketConfig}.java`, `belote/protocol/Messages.java` -- move to `belote.adapters.ws` and `belote.adapters.ws.protocol`. Jackson is JSON, which makes the messages an adapter concern.
- `server/src/main/java/belote/BeloteApplication.java` -- stays in the root package. Component scanning from `belote` already covers the subpackages.
- `server/src/test/java/belote/{HttpRoutesTest,TracerWebSocketTest}.java`, `belote/protocol/FixturesRoundTripTest.java` -- move beside the classes they test. `@SpringBootTest` finds `BeloteApplication` by searching up the package tree.
- `server/pom.xml` -- add `com.tngtech.archunit:archunit-junit5` (test scope, latest 1.x release on Maven Central that supports Java 25). It is not in the architecture's Stack table: mention it in Implementation Notes.
- `Dockerfile`, `client/`, `protocol/` -- they reference no Java class. Do not touch them.

## Tasks & Acceptance

**Execution:**
- [x] `server/src/main/java/belote/adapters/{http,ws}/…` + matching tests -- move the story 2 classes with `git mv` -- the layered packages.
- [x] `server/src/main/java/belote/domain/package-info.java` -- empty layer, with a Javadoc line on its rule -- makes the package exist.
- [x] `server/src/main/java/belote/app/Clock.java` -- port `long nowMillis()` with `static Clock system()` -- time is injected (AD-5).
- [x] `server/src/main/java/belote/app/Timing.java` -- final class with the ten constants from the convention -- one place for pacing.
- [x] `server/src/main/java/belote/app/Actor.java` -- abstract `Actor<M>`: `start()`, `tell(M)`, `protected abstract void handle(M)`, `protected void onFailure(M, Exception)` (logs the actor name and the exception class, never the message), `stop()` and `awaitStopped(Duration)` -- AD-1, AD-11 minimum.
- [x] `server/src/main/java/belote/app/{Scheduler,ScheduledTimer,ExecutorScheduler,TimerToken}.java` -- `Scheduler.schedule(Actor<M> target, M message, long delayMs)` returns a cancellable `ScheduledTimer`. `ExecutorScheduler` wraps a single `ScheduledExecutorService` and is `AutoCloseable`. `record TimerToken<T>(long version, T type)` has `isCurrent(long version)` -- AD-5.
- [x] `server/src/main/java/belote/AppConfig.java` -- `@Configuration` beans `Clock` and `Scheduler` (`destroyMethod = "close"`) -- the shared scheduler is ready for story 5.
- [x] `server/src/test/java/belote/app/{ActorTest,ExecutorSchedulerTest}.java` + test helpers `ManualClock`/`ManualScheduler` -- cover every row of the matrix. Timer tests run on `ManualScheduler` (time advanced by hand). One `ExecutorSchedulerTest` uses real time with a short delay.
- [x] `server/src/test/java/belote/LayeringTest.java` + `Layers.java` (rules built from a root package name) + fixture classes in test package `layering.fixture.{domain,app}` -- the rules pass on `belote` main classes, and fail on the fixture where `domain` uses `app`.

**Acceptance Criteria:**
- Given the moved sources, when `mvn package` runs, then every story 2 test passes unchanged in its new package, and so do the new tests.
- Given a main class in `belote.app` that imports `org.springframework`, `tools.jackson` or a `belote.adapters` class, when `LayeringTest` runs, then it fails and names the offending class.
- Given the Docker image build, when it runs the server tests, then they pass as in story 2.

## Implementation Notes

- Environment: drive C: has little free space. Run Maven with `-Dmaven.repo.local=D:/cache/m2` and npm with `npm_config_cache=D:/cache/npm`. Do not change global config. If Docker Desktop does not answer, report it and leave the Docker check undone instead of working around it.
- Test dependency added outside the architecture's Stack table: `com.tngtech.archunit:archunit-junit5` 1.5.1 (latest on Maven Central, test scope), used only by `LayeringTest`/`Layers`. The rules are evaluated from plain JUnit tests, so the ArchUnit JUnit engine is not relied on.
- `LayeringTest` also has fixtures for `app` using Spring, Jackson or an adapter, and for `domain` using `java.util.concurrent`, beside the required `domain` → `app` one.

## Plan Change Log

## Review Triage Log

### Pass 1 (quick) — high 0 · medium 2 · low 2 · false 0 · maybe-false 0

| # | Finding | Verdict | Route | Evidence / action |
|---|---------|---------|-------|-------------------|
| 1 | `Actor.run()` only catches `Exception`. An `Error` from `handle`/`onFailure`, or an interrupt, ends the thread while `accepting` stays true, so later `tell`s queue silently forever and the `Error` stack trace (with its text) goes to stderr | medium | patch | Verified: the `finally` only counts `stopped` down. This is the frozen table AD-11 prevents, and it breaks the matrix's "thread survives" row. Fix: the `finally` sets `accepting = false` under `lock`, and an `Error` is logged by class only instead of reaching the uncaught handler. |
| 2 | `Layers.domainIsPure()` accepts every `java.lang..` and `java.util..` subpackage, so `java.util.logging`/`zip`/`prefs`, `java.lang.reflect`, `Thread`, `Runtime`, `ProcessBuilder` all pass | medium | patch | Verified in `within(...)`. Epic 2's engine could use IO or threads undetected, against the architecture's ban (Spring, IO, horloge, threads). Fix: allow `java.util` itself plus `java.util.function`, `java.util.stream` and `java.util.random` only. Exclude `java.lang.reflect` and `Thread`, `ThreadLocal`, `Runtime`, `Process`, `ProcessBuilder`. Add one fixture. `System.currentTimeMillis` stays out of reach of a package rule. |
| 3 | `ExecutorSchedulerTest.cancelledTimerTellsNothing` races: a 50 ms pause between `schedule` and `cancel` delivers "cancelled" | low | patch | Verified: nothing orders `cancel()` before the 50 ms deadline, and a loaded Docker build can pause that long. Direct fix: widen the margin (cancelled at 500 ms, witness at 700 ms). |
| 4 | `ExecutorScheduler.schedule` after `close()` throws `RejectedExecutionException`, which the `Scheduler` contract doesn't mention | low | patch | Verified: `shutdownNow()` then `schedule` rejects. An actor still draining after the bean is destroyed (story 7) would see its message dropped as a failure. Fix: after close, log at warn and return a no-op timer, document it, and remove the redundant `setExecuteExistingDelayedTasksAfterShutdownPolicy(false)`. |

## Design Notes

A timer carries the owning actor's state version at arming time. When it fires, the actor compares that version with its current one, so a turn timer armed before a human move does nothing afterwards:

```java
case TurnTimeout(var token) when !token.isCurrent(state.version()) -> { } // stale: ignored
```

`stop()` posts an internal marker, so everything queued before it is still handled. That is the drain that story 7 wires into Spring shutdown. Import only main classes for the `belote` rules (`ImportOption.DoNotIncludeTests`), and allow an empty `should` for `domain`, which has no classes yet.

## Verification

**Commands:**
- `cd server && mvn -q -Dmaven.repo.local=D:/cache/m2 package` -- expected: BUILD SUCCESS, all tests green
- `docker compose -f deploy/compose.yaml build app` -- expected: image builds with tests green (skip and report if Docker Desktop does not answer)

**Manual checks:**
- `git log --follow` on a moved file shows its story 2 history.
