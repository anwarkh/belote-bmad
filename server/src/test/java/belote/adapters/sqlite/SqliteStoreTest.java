package belote.adapters.sqlite;

import static belote.app.store.CounterIncrement.Event.CREATED;
import static belote.app.store.CounterIncrement.Event.FINISHED;
import static belote.app.store.CounterIncrement.Event.STARTED;
import static belote.app.store.CounterIncrement.Kind.REAL;
import static belote.app.store.CounterIncrement.Kind.TEST;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

import belote.app.store.CounterIncrement;
import belote.app.store.Snapshot;
import belote.app.store.SnapshotStore.LoadedSnapshots;
import belote.app.store.StoreException;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

class SqliteStoreTest {

    private static final Set<Integer> V1 = Set.of(1);
    private static final String SECRET_PAYLOAD = "{\"pseudo\":\"secret-pseudo\",\"token\":\"secret-token\"}";

    @TempDir
    Path dir;

    private Path db;
    private SqliteStore store;

    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final Logger storeLogger = (Logger) LoggerFactory.getLogger(SqliteStore.class);

    @BeforeEach
    void open() {
        logs.start();
        storeLogger.addAppender(logs);
        db = dir.resolve("belote.db");
        store = new SqliteStore(db);
    }

    @AfterEach
    void close() {
        store.close();
        storeLogger.detachAppender(logs);
        assertThat(logs.list).allSatisfy(event -> assertThat(event.getFormattedMessage() + event.getKeyValuePairs())
                .doesNotContain("secret"));
    }

    private static CounterIncrement inc(CounterIncrement.Event event, CounterIncrement.Kind kind) {
        return CounterIncrement.of(event, kind);
    }

    private static Snapshot snapshot(String tableId, long version) {
        return new Snapshot(tableId, version, 1, SECRET_PAYLOAD + version);
    }

    private Connection raw() throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + db);
    }

    // --- Pragmas and schema ---------------------------------------------------------------------------

    @Test
    void pragmasAreSetOnTheStoreConnection() {
        assertThat(store.pragma("journal_mode")).isEqualToIgnoringCase("wal");
        assertThat(store.pragma("synchronous")).isEqualTo("2"); // FULL
        assertThat(store.pragma("busy_timeout")).isEqualTo("5000");
        assertThat(store.pragma("user_version")).isEqualTo(String.valueOf(SqliteStore.SCHEMA_VERSION));
    }

    // --- Save, overwrite, delete ----------------------------------------------------------------------

    @Test
    void saveUpsertsTheSnapshotAndIncrementsTheCounterInOneCall() {
        store.save(snapshot("t1", 1), List.of(inc(STARTED, REAL)));

        assertThat(store.loadAll(V1).snapshots()).containsExactly(snapshot("t1", 1));
        assertThat(store.totals()).isEqualTo(Map.of(inc(STARTED, REAL), 1L));
        assertThat(logs.list).anySatisfy(event -> {
            assertThat(event.getFormattedMessage()).isEqualTo("counter");
            assertThat(event.getKeyValuePairs().toString()).contains("started").contains("real");
        });
    }

    @Test
    void saveOverwritesTheSameTable() {
        store.save(snapshot("t1", 1), List.of());
        store.save(snapshot("t1", 2), List.of());

        assertThat(store.loadAll(V1).snapshots()).containsExactly(snapshot("t1", 2));
    }

    @Test
    void saveIsAtomicWhenAnIncrementFails() throws SQLException {
        try (Connection conn = raw(); Statement st = conn.createStatement()) {
            st.execute("""
                    CREATE TRIGGER fail_finished BEFORE INSERT ON counter WHEN NEW.event = 'finished'
                    BEGIN SELECT RAISE(ABORT, 'constraint violation'); END""");
        }

        assertThatThrownBy(() -> store.save(snapshot("t1", 1), List.of(inc(STARTED, REAL), inc(FINISHED, REAL))))
                .isInstanceOf(StoreException.class);

        assertThat(store.loadAll(V1).snapshots()).isEmpty();
        assertThat(store.totals()).isEmpty();
        // The store is still usable after the rollback.
        store.save(snapshot("t1", 1), List.of(inc(STARTED, REAL)));
        assertThat(store.totals()).isEqualTo(Map.of(inc(STARTED, REAL), 1L));
    }

    @Test
    void deleteRemovesTheRowAndIncrementsTheCounter() {
        store.save(snapshot("t1", 1), List.of(inc(STARTED, TEST)));
        store.save(snapshot("t2", 1), List.of());

        store.delete("t1", List.of(inc(FINISHED, REAL)));

        assertThat(store.loadAll(V1).snapshots()).extracting(Snapshot::tableId).containsExactly("t2");
        assertThat(store.totals()).isEqualTo(Map.of(inc(STARTED, TEST), 1L, inc(FINISHED, REAL), 1L));
    }

    @Test
    void incrementAddsOneEachTime() {
        store.increment(inc(CREATED, REAL));
        store.increment(inc(CREATED, REAL));
        store.increment(inc(CREATED, TEST));

        assertThat(store.totals()).isEqualTo(Map.of(inc(CREATED, REAL), 2L, inc(CREATED, TEST), 1L));
    }

    // --- Load and purge -------------------------------------------------------------------------------

    @Test
    void loadAllReturnsSupportedSnapshotsInTableIdOrder() {
        store.save(snapshot("c", 3), List.of());
        store.save(snapshot("a", 1), List.of());
        store.save(snapshot("b", 2), List.of());

        LoadedSnapshots loaded = store.loadAll(V1);

        assertThat(loaded.snapshots()).extracting(Snapshot::tableId).containsExactly("a", "b", "c");
        assertThat(loaded.purged()).isZero();
    }

    @Test
    void corruptRowsAreLoggedAndDeletedAndTheOthersReturned() throws SQLException {
        store.save(snapshot("good", 1), List.of());
        try (Connection conn = raw(); Statement st = conn.createStatement()) {
            st.execute("INSERT INTO snapshot VALUES ('bad-version', 'not-an-integer', 1, 'secret-payload')");
            st.execute("INSERT INTO snapshot VALUES ('null-payload', 4, 1, NULL)");
            st.execute("INSERT INTO snapshot VALUES ('blob-payload', 4, 1, X'00ff')");
            st.execute("INSERT INTO snapshot VALUES (NULL, 4, 1, 'secret-payload')");
        }

        LoadedSnapshots loaded = store.loadAll(V1);

        assertThat(loaded.snapshots()).containsExactly(snapshot("good", 1));
        assertThat(loaded.purged()).isEqualTo(4);
        assertThat(logs.list).filteredOn(e -> e.getFormattedMessage().equals("unreadable snapshot: purged"))
                .hasSize(4);
        LoadedSnapshots again = store.loadAll(V1);
        assertThat(again.snapshots()).containsExactly(snapshot("good", 1));
        assertThat(again.purged()).isZero();
    }

    @Test
    void unknownSchemaVersionIsLoggedAndDeleted() {
        store.save(snapshot("known", 1), List.of());
        store.save(new Snapshot("future", 1, 2, "secret-payload"), List.of());

        LoadedSnapshots loaded = store.loadAll(V1);

        assertThat(loaded.snapshots()).containsExactly(snapshot("known", 1));
        assertThat(loaded.purged()).isEqualTo(1);
        assertThat(logs.list).anySatisfy(event -> {
            assertThat(event.getFormattedMessage()).isEqualTo("snapshot of an unsupported schema version: purged");
            assertThat(event.getKeyValuePairs().toString()).contains("future");
        });
        assertThat(store.loadAll(Set.of(1, 2)).snapshots()).extracting(Snapshot::tableId).containsExactly("known");
    }

    @Test
    void schemaVersionOutsideTheIntRangeIsUnknownNotTruncated() throws SQLException {
        try (Connection conn = raw(); Statement st = conn.createStatement()) {
            st.execute("INSERT INTO snapshot VALUES ('huge', 1, 4294967297, 'secret-payload')"); // (int) == 1
        }

        LoadedSnapshots loaded = store.loadAll(V1);

        assertThat(loaded.snapshots()).isEmpty();
        assertThat(loaded.purged()).isEqualTo(1);
    }

    // --- Reopen and close -----------------------------------------------------------------------------

    @Test
    void snapshotsAndCountersSurviveAReopen() {
        store.save(snapshot("t1", 7), List.of(inc(STARTED, REAL)));
        store.increment(inc(CREATED, REAL));
        store.close();

        store = new SqliteStore(db);

        assertThat(store.loadAll(V1).snapshots()).containsExactly(snapshot("t1", 7));
        assertThat(store.totals()).isEqualTo(Map.of(inc(STARTED, REAL), 1L, inc(CREATED, REAL), 1L));
        assertThat(store.pragma("synchronous")).isEqualTo("2");
    }

    @Test
    void callsAfterCloseFailAndCloseIsIdempotent() {
        store.close();
        store.close();

        assertThat(store.isOpen()).isFalse();
        assertThatThrownBy(() -> store.save(snapshot("t1", 1), List.of())).isInstanceOf(StoreException.class);
        assertThatThrownBy(() -> store.totals()).isInstanceOf(StoreException.class);
        assertThat(logs.list).filteredOn(e -> e.getFormattedMessage().equals("store closed")).hasSize(1);
    }

    @Test
    void snapshotToStringHidesThePayload() {
        assertThat(snapshot("t1", 1).toString()).contains("t1").doesNotContain("secret");
    }
}
