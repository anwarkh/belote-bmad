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

    /** Snapshot schema versions this build can decode. Epic 3 defines what version 1 holds. */
    static final Set<Integer> SUPPORTED_SNAPSHOT_SCHEMAS = Set.of(1);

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
     * table actors it creates. It hands the clock and the scheduler on to each table, for its turn timers (AD-5).
     */
    @Bean
    public LobbyActor lobbyActor(Clock clock, Scheduler scheduler, LongSupplier gameSeeds) {
        LobbyActor lobby = new LobbyActor(clock, scheduler, TableIds::newId, gameSeeds);
        lobby.start();
        return lobby;
    }

    /**
     * Opened on {@code belote.db-path}. Snapshots are read back once, so unreadable ones are purged; they are only
     * counted until epic 3 recreates the tables from them. Closed by the {@link ShutdownSequence}; the inferred
     * {@code close} on destruction is then a no-op.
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
