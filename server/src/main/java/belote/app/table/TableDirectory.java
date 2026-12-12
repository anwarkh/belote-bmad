package belote.app.table;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable copy of the table registry, published by the lobby after each change (AD-8). The WebSocket adapter
 * routes table commands with it; it never changes once published.
 */
public final class TableDirectory {

    public static final TableDirectory EMPTY = new TableDirectory(Map.of());

    private final Map<String, TableActor> tables;

    private TableDirectory(Map<String, TableActor> tables) {
        this.tables = Map.copyOf(tables);
    }

    public Optional<TableActor> find(String tableId) {
        return tableId == null ? Optional.empty() : Optional.ofNullable(tables.get(tableId));
    }

    public Collection<TableActor> actors() {
        return tables.values();
    }

    public int size() {
        return tables.size();
    }

    /** A new directory with {@code table} added under its id. */
    public TableDirectory with(TableActor table) {
        Objects.requireNonNull(table, "table");
        Map<String, TableActor> next = new HashMap<>(tables);
        next.put(table.tableId(), table);
        return new TableDirectory(next);
    }

    /** A new directory without the table {@code tableId}, if it held one. */
    public TableDirectory without(String tableId) {
        Map<String, TableActor> next = new HashMap<>(tables);
        next.remove(tableId);
        return new TableDirectory(next);
    }
}
