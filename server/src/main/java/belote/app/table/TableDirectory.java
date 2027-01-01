package belote.app.table;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable copy of the table registry, published by the lobby after each change (AD-8). The WebSocket adapter
 * routes table commands with it; it never changes once published. Beside each actor it keeps the table's summary:
 * for now, whether it is a test table (FR-42).
 */
public final class TableDirectory {

    public static final TableDirectory EMPTY = new TableDirectory(Map.of());

    private final Map<String, Entry> tables;

    /** One table of the registry: its actor and whether it is a test table. */
    private record Entry(TableActor actor, boolean test) {
    }

    private TableDirectory(Map<String, Entry> tables) {
        this.tables = Map.copyOf(tables);
    }

    public Optional<TableActor> find(String tableId) {
        return tableId == null ? Optional.empty() : Optional.ofNullable(tables.get(tableId)).map(Entry::actor);
    }

    /** Whether {@code tableId} names a test table of this registry. */
    public boolean isTest(String tableId) {
        Entry entry = tableId == null ? null : tables.get(tableId);
        return entry != null && entry.test();
    }

    public Collection<TableActor> actors() {
        return tables.values().stream().map(Entry::actor).toList();
    }

    public int size() {
        return tables.size();
    }

    /** A new directory with the real table {@code table} added under its id. */
    public TableDirectory with(TableActor table) {
        return with(table, false);
    }

    /** A new directory with {@code table} added under its id, a test table when {@code test}. */
    public TableDirectory with(TableActor table, boolean test) {
        Objects.requireNonNull(table, "table");
        Map<String, Entry> next = new HashMap<>(tables);
        next.put(table.tableId(), new Entry(table, test));
        return new TableDirectory(next);
    }

    /** A new directory without the table {@code tableId}, if it held one. */
    public TableDirectory without(String tableId) {
        Map<String, Entry> next = new HashMap<>(tables);
        next.remove(tableId);
        return new TableDirectory(next);
    }
}
