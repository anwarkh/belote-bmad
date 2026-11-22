package belote.app.store;

import java.util.Objects;

/**
 * A table snapshot as the store sees it (AD-3): opaque. Only the table's actor knows how {@code payload} encodes its
 * state; the store never reads it, and logs never contain it.
 */
public record Snapshot(String tableId, long version, int schemaVersion, String payload) {

    public Snapshot {
        Objects.requireNonNull(tableId, "tableId");
        Objects.requireNonNull(payload, "payload");
    }

    /** Never prints the payload, which holds hidden information, pseudos and tokens (AD-7). */
    @Override
    public String toString() {
        return "Snapshot[tableId=" + tableId + ", version=" + version + ", schemaVersion=" + schemaVersion + "]";
    }
}
