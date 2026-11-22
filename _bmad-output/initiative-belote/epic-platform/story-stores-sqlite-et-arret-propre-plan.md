---
title: 'Stores SQLite et arrêt propre'
type: 'feature'
ticket: '7'
created: '2026-11-22'
status: 'built'
baseline_revision: '4b1a19ba87ee686f2806b5ab26e54f6cd0e810e9'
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

**Problem:** Nothing persists yet. Epic 3's `TableActor` must write a snapshot, with its counter increments, before broadcasting (AD-3). The server must also stop cleanly within Docker's 10 s without losing `belote.db`.

**Approach:**
- Add the `SnapshotStore` and `CounterStore` ports in `belote.app`, and one SQLite adapter in `belote.adapters.sqlite` that serves both through a single serialized write connection.
- At startup, read every snapshot back and purge the unreadable ones.
- At shutdown, drain the actors' mailboxes, then close the database, all within 10 s.

## Boundaries & Constraints

**Always:**
- AD-3 applies: `journal_mode=WAL`, `synchronous=FULL` and `busy_timeout=5000`.
- One JDBC connection, opened once on `DB_PATH` (`belote.db-path`), with every call serialized.
- A snapshot is opaque to the store. It is `(tableId, version, schemaVersion, payload)`, where `payload` is text that epic 3 will encode.
- `save(snapshot, increments)` and `delete(tableId, increments)` each run in one transaction: everything is written, or nothing.
- Counter increments are `(event ∈ {created, started, finished}, kind ∈ {real, test})`, and each is logged as a `counter` event.
- Startup never fails because of a snapshot. An unreadable row, or a `schemaVersion` the caller doesn't support, is logged (by `tableId` only) and deleted.
- `belote.app` stays free of JDBC. `LayeringTest` stays green.
- Shutdown order: stop accepting connections, stop and drain every actor, close the database, all in at most 10 s.
- Logs never contain a payload, a pseudo or a token.

**Never:**
- `TableActor`, the encoding of `TableState`, or recreating actors from snapshots (epic 3). The startup read only counts and purges.
- `/admin` or reading the counter over HTTP (epic 7).
- A database backup (deferred in the architecture).
- Spring JDBC, JPA or a connection pool. Only raw `java.sql` with `org.xerial:sqlite-jdbc`.
- Production compose settings such as `stop_grace_period` or restart policy (story 3).

## I/O & Edge-Case Matrix

| Scenario | Input / State | Expected Output / Behavior | Error Handling |
|----------|--------------|---------------------------|----------------|
| Save | `save(snapshot v1, [started/real])` | row upserted, counter `started/real` +1, one transaction | — |
| Overwrite | `save(snapshot v2)` for the same `tableId` | one row for that table, now v2 | — |
| Atomicity | `save` whose second increment fails (e.g. a constraint violation) | neither the snapshot nor the first increment is written | `StoreException` thrown to the caller |
| Delete | `delete(tableId, [finished/real])` | row gone, counter +1, one transaction | — |
| Load | rows with supported schema versions | all returned, in `tableId` order | — |
| Corrupt row | a row whose columns can't be read (e.g. `version` not an integer, `payload` NULL) | logged and deleted, the other rows returned | startup continues |
| Unknown schema | `schemaVersion` not in the supported set | logged and deleted | startup continues |
| Reopen | the store closed then reopened on the same file | snapshots and counters are still there | — |
| Shutdown | SIGTERM with messages queued in an actor | queued messages handled, then the database closed, in less than 10 s | an actor still draining at the deadline is logged and abandoned |

</frozen-after-approval>

## Code Map

- `server/src/main/java/belote/app/{Actor,Timing}.java` -- reuse them. `Actor.stop()` + `awaitStopped(Duration)` are the drain built in story 4. Do not change them.
- `server/src/main/java/belote/AppConfig.java` -- the `LobbyActor` bean currently has `destroyMethod = "stop"`. Shutdown moves to the new sequence below, so remove that destroy method.
- `server/src/main/java/belote/adapters/ws/{WebSocketConfig,PresenceMonitor}.java` -- the presence executor closes through its bean `destroyMethod`. Keep it.
- `server/src/main/resources/application.properties` -- `belote.db-path=${DB_PATH:./belote.db}` already exists. Add `server.shutdown=graceful` and `spring.lifecycle.timeout-per-shutdown-phase=3s`.
- `server/src/test/java/belote/LayeringTest.java` + `Layers.java` -- `adapters.sqlite` is covered by the existing rules, and `java.sql` is already banned in `app`.
- `deploy/compose.yaml` -- `app` already mounts the `data:/data` volume and sets `DB_PATH=/data/belote.db`. Do not change it.
- `Dockerfile` -- the runtime is `java -jar` in exec form, so SIGTERM reaches the JVM. Do not change it.
- `server/pom.xml` -- add `org.xerial:sqlite-jdbc`, the latest 3.54.1.x on Maven Central (architecture Stack).

## Tasks & Acceptance

**Execution:**
- [x] `server/src/main/java/belote/app/store/{Snapshot,CounterIncrement,SnapshotStore,CounterStore,StoreException}.java` -- records, ports and an unchecked exception.
  - `SnapshotStore`: `save(Snapshot, List<CounterIncrement>)`, `delete(String tableId, List<CounterIncrement>)` and `loadAll(Set<Integer> supportedSchemaVersions)`.
  - `CounterStore`: `increment(CounterIncrement)` and `totals()`.
- [x] `server/src/main/java/belote/adapters/sqlite/SqliteStore.java` -- implements both ports and is `AutoCloseable`.
  - Opens the connection, sets the pragmas and creates the schema (`CREATE TABLE IF NOT EXISTS`, plus `PRAGMA user_version`).
  - Tables: `snapshot(table_id PK, version, schema_version, payload)` and `counter(event, kind, count, PK(event, kind))`, with `CHECK` constraints on `event` and `kind`.
  - Every call goes through one lock.
- [x] `server/src/main/java/belote/AppConfig.java` + `belote/ShutdownSequence.java` (`SmartLifecycle`, last phase to stop) -- `SqliteStore` bean on `belote.db-path`. At startup, `loadAll(Set.of(1))` logs how many snapshots were kept and how many purged. On stop, every `Actor` bean is stopped and awaited (deadline 8 s in total), then the store is closed.
- [x] `server/src/test/java/belote/adapters/sqlite/SqliteStoreTest.java` -- covers every store row of the matrix on a `@TempDir` file. Corrupt rows are inserted through a raw JDBC connection, and the pragmas are checked as they are read back.
- [x] `server/src/test/java/belote/ShutdownSequenceTest.java` -- an actor with queued messages is drained before the store closes, and a stuck actor doesn't block past the deadline.

**Acceptance Criteria:**
- Given the image build, when the server tests run, then all of them pass, including `LayeringTest`.
- Given `docker compose -f deploy/compose.yaml up -d`, when `docker compose -f deploy/compose.yaml restart app` runs, then it finishes in less than 10 s, the logs show a clean shutdown (store closed), and `/data/belote.db` is still in the volume.

## Implementation Notes

- Environment: drive C: has little free space. Run Maven with `-Dmaven.repo.local=D:/cache/m2`. Do not change global config. If Docker Desktop does not answer, report it and leave the Docker check undone.

## Plan Change Log

## Review Triage Log

### Pass 1 (quick) — high 0 · medium 2 · low 1 · false 0 · maybe-false 0

| # | Finding | Verdict | Route | Evidence / action |
|---|---------|---------|-------|-------------------|
| 1 | Shutdown budget: a 3 s graceful phase plus an 8 s actor drain is 11 s, past Docker's 10 s SIGKILL | medium | patch | Verified: `ShutdownSequence.stop()` is synchronous in the last phase and runs after the web server's phase, which waits up to its 3 s timeout. The plan's 8 s figure contradicted the frozen 10 s rule. Fix: drain deadline of 5 s (3 + 5 = 8 s, which leaves room for the JVM), and correct the Javadoc. |
| 2 | `loadAll` reads `schema_version` with `getInt`, so a 64-bit value such as 2^32 + 1 truncates to 1 and is kept | low | patch | Verified: only `typeof` is checked before `getInt`. Direct fix: `getLong`, then treat any value outside the `int` range as unknown and purge it. |
| 3 | A SQL error during `loadAll` (a corrupt page, `SQLITE_BUSY`) fails bean creation, so the server doesn't start | medium | patch | Verified: the `sqliteStore` bean calls `loadAll` without catching `StoreException`. The frozen rule says startup never fails because of a snapshot. Fix: catch `StoreException` around the startup read, log it by class only, and start anyway. |

## Design Notes

The store owns the transaction. AD-3 then holds by construction: a caller cannot write a snapshot without its increments, because there is only one call. `Set<Integer> supportedSchemaVersions` keeps the knowledge of what epic 3 can decode in `app`, while the store stays opaque. The shutdown sequence is explicit rather than left to bean destruction order, because "drain the actors, then close the database" is an ordering rule that Spring's dependency graph doesn't express. The lobby doesn't depend on the store.

## Verification

**Commands:**
- `cd server && mvn -q -Dmaven.repo.local=D:/cache/m2 clean package` -- expected: BUILD SUCCESS, all tests green
- `docker compose -f deploy/compose.yaml up -d --build`, then `time docker compose -f deploy/compose.yaml restart app` -- expected: under 10 s. `docker compose -f deploy/compose.yaml exec app ls -l /data` shows `belote.db`, and `logs app` show the store closed.
