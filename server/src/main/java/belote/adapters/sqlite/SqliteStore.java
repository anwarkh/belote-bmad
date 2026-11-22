package belote.adapters.sqlite;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import belote.app.store.CounterIncrement;
import belote.app.store.CounterStore;
import belote.app.store.Snapshot;
import belote.app.store.SnapshotStore;
import belote.app.store.StoreException;

/**
 * The SQLite adapter behind {@link SnapshotStore} and {@link CounterStore} (AD-3): one JDBC connection, opened once
 * on the database file, in {@code journal_mode=WAL}, {@code synchronous=FULL}, {@code busy_timeout=5000}. Every
 * call holds one lock, so writes are serialized whichever thread makes them. Each write is one transaction.
 *
 * <p>Logs carry a {@code tableId} at most, never a payload, a pseudo or a token (AD-7).
 */
public final class SqliteStore implements SnapshotStore, CounterStore, AutoCloseable {

    /** {@code PRAGMA user_version} of the schema this class creates. */
    static final int SCHEMA_VERSION = 1;

    private static final Logger log = LoggerFactory.getLogger(SqliteStore.class);

    private static final String CREATE_SNAPSHOT = """
            CREATE TABLE IF NOT EXISTS snapshot (
                table_id       TEXT PRIMARY KEY,
                version        INTEGER,
                schema_version INTEGER,
                payload        TEXT
            )""";

    private static final String CREATE_COUNTER = """
            CREATE TABLE IF NOT EXISTS counter (
                event TEXT    NOT NULL CHECK (event IN ('created', 'started', 'finished')),
                kind  TEXT    NOT NULL CHECK (kind IN ('real', 'test')),
                count INTEGER NOT NULL,
                PRIMARY KEY (event, kind)
            )""";

    private static final String UPSERT_SNAPSHOT = """
            INSERT INTO snapshot (table_id, version, schema_version, payload) VALUES (?, ?, ?, ?)
            ON CONFLICT (table_id) DO UPDATE SET
                version = excluded.version, schema_version = excluded.schema_version, payload = excluded.payload""";

    private static final String INCREMENT_COUNTER = """
            INSERT INTO counter (event, kind, count) VALUES (?, ?, 1)
            ON CONFLICT (event, kind) DO UPDATE SET count = count + 1""";

    private final ReentrantLock lock = new ReentrantLock();
    private final Path path;
    private Connection connection;

    /** Opens (or creates) the database at {@code path}, sets the pragmas and creates the schema. */
    public SqliteStore(Path path) {
        this.path = Objects.requireNonNull(path, "path");
        try {
            Path parent = path.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            connection = DriverManager.getConnection("jdbc:sqlite:" + path);
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA busy_timeout = 5000");
                st.execute("PRAGMA journal_mode = WAL");
                st.execute("PRAGMA synchronous = FULL");
            }
            createSchema();
        } catch (SQLException | IOException | RuntimeException e) {
            closeQuietly();
            throw new StoreException("cannot open the store", e);
        }
        log.atInfo().addKeyValue("dbPath", path.toString()).log("store opened");
    }

    private void createSchema() throws SQLException {
        connection.setAutoCommit(false);
        try (Statement st = connection.createStatement()) {
            int userVersion = userVersion(st);
            if (userVersion > SCHEMA_VERSION) {
                throw new StoreException("database schema " + userVersion + " is newer than " + SCHEMA_VERSION);
            }
            st.execute(CREATE_SNAPSHOT);
            st.execute(CREATE_COUNTER);
            st.execute("PRAGMA user_version = " + SCHEMA_VERSION);
            connection.commit();
        } catch (SQLException | RuntimeException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    private static int userVersion(Statement st) throws SQLException {
        try (ResultSet rs = st.executeQuery("PRAGMA user_version")) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    // --- SnapshotStore --------------------------------------------------------------------------------

    @Override
    public void save(Snapshot snapshot, List<CounterIncrement> increments) {
        Objects.requireNonNull(snapshot, "snapshot");
        List<CounterIncrement> incs = List.copyOf(increments);
        inTransaction("save", snapshot.tableId(), conn -> {
            try (PreparedStatement ps = conn.prepareStatement(UPSERT_SNAPSHOT)) {
                ps.setString(1, snapshot.tableId());
                ps.setLong(2, snapshot.version());
                ps.setInt(3, snapshot.schemaVersion());
                ps.setString(4, snapshot.payload());
                ps.executeUpdate();
            }
            applyIncrements(conn, incs);
        });
        logIncrements(incs);
    }

    @Override
    public void delete(String tableId, List<CounterIncrement> increments) {
        Objects.requireNonNull(tableId, "tableId");
        List<CounterIncrement> incs = List.copyOf(increments);
        inTransaction("delete", tableId, conn -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM snapshot WHERE table_id = ?")) {
                ps.setString(1, tableId);
                ps.executeUpdate();
            }
            applyIncrements(conn, incs);
        });
        logIncrements(incs);
    }

    @Override
    public LoadedSnapshots loadAll(Set<Integer> supportedSchemaVersions) {
        Set<Integer> supported = Set.copyOf(supportedSchemaVersions);
        List<Snapshot> kept = new ArrayList<>();
        List<Long> purgedRowIds = new ArrayList<>();
        inTransaction("loadAll", null, conn -> {
            try (Statement st = conn.createStatement();
                    ResultSet rs = st.executeQuery("""
                            SELECT rowid, table_id, version, schema_version, payload,
                                   typeof(table_id), typeof(version), typeof(schema_version), typeof(payload)
                            FROM snapshot ORDER BY table_id""")) {
                while (rs.next()) {
                    long rowId = rs.getLong(1);
                    String tableId = rs.getString(2);
                    boolean readable = "text".equals(rs.getString(6)) && "integer".equals(rs.getString(7))
                            && "integer".equals(rs.getString(8)) && "text".equals(rs.getString(9));
                    if (!readable) {
                        log.atWarn().addKeyValue("tableId", tableId).log("unreadable snapshot: purged");
                        purgedRowIds.add(rowId);
                        continue;
                    }
                    long schemaVersion = rs.getLong(4); // a 64-bit value must not truncate into a supported one
                    if (schemaVersion != (int) schemaVersion || !supported.contains((int) schemaVersion)) {
                        log.atWarn().addKeyValue("tableId", tableId).addKeyValue("schemaVersion", schemaVersion)
                                .log("snapshot of an unsupported schema version: purged");
                        purgedRowIds.add(rowId);
                        continue;
                    }
                    kept.add(new Snapshot(tableId, rs.getLong(3), (int) schemaVersion, rs.getString(5)));
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM snapshot WHERE rowid = ?")) {
                for (long rowId : purgedRowIds) {
                    ps.setLong(1, rowId);
                    ps.executeUpdate();
                }
            }
        });
        return new LoadedSnapshots(kept, purgedRowIds.size());
    }

    // --- CounterStore ---------------------------------------------------------------------------------

    @Override
    public void increment(CounterIncrement increment) {
        Objects.requireNonNull(increment, "increment");
        List<CounterIncrement> incs = List.of(increment);
        inTransaction("increment", null, conn -> applyIncrements(conn, incs));
        logIncrements(incs);
    }

    @Override
    public Map<CounterIncrement, Long> totals() {
        Map<CounterIncrement, Long> totals = new LinkedHashMap<>();
        locked("totals", () -> {
            try (Statement st = connection.createStatement();
                    ResultSet rs = st.executeQuery("SELECT event, kind, count FROM counter ORDER BY event, kind")) {
                while (rs.next()) {
                    totals.put(new CounterIncrement(
                            CounterIncrement.Event.valueOf(rs.getString(1).toUpperCase(Locale.ROOT)),
                            CounterIncrement.Kind.valueOf(rs.getString(2).toUpperCase(Locale.ROOT))),
                            rs.getLong(3));
                }
            }
        });
        return totals;
    }

    // --- Lifecycle ------------------------------------------------------------------------------------

    /** Closes the connection; later calls throw {@link StoreException}. Idempotent. */
    @Override
    public void close() {
        lock.lock();
        try {
            if (connection == null) {
                return;
            }
            closeQuietly();
        } finally {
            lock.unlock();
        }
        log.atInfo().log("store closed");
    }

    public boolean isOpen() {
        lock.lock();
        try {
            return connection != null;
        } finally {
            lock.unlock();
        }
    }

    /** Reads a pragma back on the store's own connection (some are per connection). For tests. */
    String pragma(String name) {
        if (!name.matches("[a-z_]+")) {
            throw new IllegalArgumentException("pragma name");
        }
        String[] value = new String[1];
        locked("pragma", () -> {
            try (Statement st = connection.createStatement(); ResultSet rs = st.executeQuery("PRAGMA " + name)) {
                value[0] = rs.next() ? rs.getString(1) : null;
            }
        });
        return value[0];
    }

    // --- Internals ------------------------------------------------------------------------------------

    @FunctionalInterface
    private interface SqlWork {
        void run(Connection conn) throws SQLException;
    }

    @FunctionalInterface
    private interface SqlAction {
        void run() throws SQLException;
    }

    private void locked(String operation, SqlAction action) {
        lock.lock();
        try {
            if (connection == null) {
                throw new StoreException("store closed: " + operation);
            }
            action.run();
        } catch (SQLException e) {
            throw new StoreException(operation + " failed", e);
        } finally {
            lock.unlock();
        }
    }

    /** Runs {@code work} in one transaction: committed if it returns, rolled back if it throws. */
    private void inTransaction(String operation, String tableId, SqlWork work) {
        locked(operation, () -> {
            connection.setAutoCommit(false);
            try {
                work.run(connection);
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly();
                log.atError().addKeyValue("operation", operation).addKeyValue("tableId", tableId)
                        .addKeyValue("exceptionClass", e.getClass().getName()).log("store write rolled back");
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        });
    }

    private static void applyIncrements(Connection conn, List<CounterIncrement> increments) throws SQLException {
        if (increments.isEmpty()) {
            return;
        }
        try (PreparedStatement ps = conn.prepareStatement(INCREMENT_COUNTER)) {
            for (CounterIncrement increment : increments) {
                ps.setString(1, increment.event().code());
                ps.setString(2, increment.kind().code());
                ps.executeUpdate();
            }
        }
    }

    /** AD-10: each increment is logged as a {@code counter} event, once it is committed. */
    private static void logIncrements(List<CounterIncrement> increments) {
        for (CounterIncrement increment : increments) {
            log.atInfo().addKeyValue("counterEvent", increment.event().code())
                    .addKeyValue("counterKind", increment.kind().code()).log("counter");
        }
    }

    private void rollbackQuietly() {
        try {
            connection.rollback();
        } catch (SQLException e) {
            log.atError().addKeyValue("exceptionClass", e.getClass().getName()).log("store rollback failed");
        }
    }

    private void closeQuietly() {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
        } catch (SQLException e) {
            log.atError().addKeyValue("dbPath", path.toString()).addKeyValue("exceptionClass", e.getClass().getName())
                    .log("store close failed");
        } finally {
            connection = null;
        }
    }
}
