package belote.app.store;

import java.util.List;
import java.util.Set;

/**
 * Port for table snapshots (AD-3). Each write carries the counter increments of the change it records, and both go
 * in one transaction: everything is written, or nothing, and a caller cannot write one without the other.
 * Only actors write. Every method throws {@link StoreException} on failure.
 */
public interface SnapshotStore {

    /** Inserts or replaces the snapshot of {@code snapshot.tableId()} and applies {@code increments}, atomically. */
    void save(Snapshot snapshot, List<CounterIncrement> increments);

    /** Deletes the snapshot of {@code tableId}, if any, and applies {@code increments}, atomically (FR-46). */
    void delete(String tableId, List<CounterIncrement> increments);

    /**
     * Reads every snapshot back, in {@code tableId} order. A row that cannot be read, or whose schema version is not
     * in {@code supportedSchemaVersions}, is logged by its {@code tableId} only, then deleted: it never fails the
     * caller.
     */
    LoadedSnapshots loadAll(Set<Integer> supportedSchemaVersions);

    /** The result of {@link #loadAll}: the snapshots kept, and how many rows were purged. */
    record LoadedSnapshots(List<Snapshot> snapshots, int purged) {

        public LoadedSnapshots {
            snapshots = List.copyOf(snapshots);
        }
    }
}
