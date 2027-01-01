package belote;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import belote.adapters.snapshot.JsonTableStateCodec;
import belote.adapters.sqlite.SqliteStore;
import belote.app.Actor;
import belote.app.Clock;
import belote.app.ExecutorScheduler;
import belote.app.Scheduler;
import belote.app.lobby.LobbyActor;
import belote.app.table.TableIds;
import belote.app.store.SnapshotStore.LoadedSnapshots;
import belote.app.store.StoreException;

/**
 * Composition root for the application layer: the clock, the shared scheduler (AD-5), the lobby (AD-8), the SQLite
 * store (AD-3) and the shutdown sequence that drains the actors before closing it.
 */
@Configuration
public class AppConfig {

    /**
     * Snapshot schema versions read back at startup: none, until epic 4 reads the snapshots back and recreates the
     * tables. Every stored snapshot is then purged at startup, each logged by its {@code tableId}.
     */
    static final Set<Integer> SUPPORTED_SNAPSHOT_SCHEMAS = Set.of();

    /**
     * Shared by every actor's drain at shutdown. With the web server's 3 s graceful phase
     * ({@code spring.lifecycle.timeout-per-shutdown-phase}), shutdown takes at most 3 + 5 = 8 s, within Docker's 10 s.
     */
    static final Duration ACTOR_DRAIN_DEADLINE = Duration.ofSeconds(5);

    private static final Logger log = LoggerFactory.getLogger(AppConfig.class);

    @Bean
    public Clock clock() {
        return Clock.system();
    }

    @Bean(destroyMethod = "close")
    public Scheduler scheduler() {
        return new ExecutorScheduler();
    }

    /** Draws the seed of each new game (AD-12): {@code SecureRandom} in production. */
    @Bean
    public LongSupplier gameSeeds() {
        SecureRandom random = new SecureRandom();
        return random::nextLong;
    }

    /**
     * Started on creation. Stopped and drained by the {@link ShutdownSequence}, not by bean destruction, as are the
     * table actors it creates. It hands the clock and the scheduler on to each table, for its turn timers (AD-5), and
     * the store with the JSON codec, for its snapshots (AD-3). The store also counts the tables created (AD-10).
     */
    @Bean
    public LobbyActor lobbyActor(Clock clock, Scheduler scheduler, LongSupplier gameSeeds, SqliteStore sqliteStore) {
        LobbyActor lobby = new LobbyActor(clock, scheduler, TableIds::newId, gameSeeds,
                new LobbyActor.Stores(sqliteStore, sqliteStore, new JsonTableStateCodec()));
        lobby.start();
        return lobby;
    }

    /**
     * Opened on {@code belote.db-path}. Snapshots are read back once against {@link #SUPPORTED_SNAPSHOT_SCHEMAS}, empty
     * until epic 4: every one is purged, and {@code snapshots loaded} logs the purged count. Closed by the
     * {@link ShutdownSequence}; the inferred {@code close} on destruction is then a no-op.
     */
    @Bean
    public SqliteStore sqliteStore(@Value("${belote.db-path}") String dbPath) {
        SqliteStore store = new SqliteStore(Path.of(dbPath));
        try {
            LoadedSnapshots loaded = store.loadAll(SUPPORTED_SNAPSHOT_SCHEMAS);
            log.atInfo().addKeyValue("kept", loaded.snapshots().size()).addKeyValue("purged", loaded.purged())
                    .log("snapshots loaded");
        } catch (StoreException e) {
            // Startup never fails because of a snapshot (AD-3). Class only: the text may quote stored data.
            log.atError().addKeyValue("exceptionClass", e.getClass().getName()).log("snapshot read failed: skipped");
        }
        return store;
    }

    /**
     * The drain stops the actor beans (the lobby), then the tables of the lobby's current directory: table actors are
     * not beans.
     */
    @Bean
    public ShutdownSequence shutdownSequence(ObjectProvider<Actor<?>> actors, LobbyActor lobby, SqliteStore store) {
        return new ShutdownSequence(() -> {
            List<Actor<?>> all = new ArrayList<>(actors.orderedStream().toList());
            all.addAll(lobby.tables().actors());
            return all;
        }, store, ACTOR_DRAIN_DEADLINE);
    }
}
