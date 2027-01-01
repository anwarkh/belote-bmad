package belote.app.store;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * An in-memory {@link SnapshotStore} and {@link CounterStore} for tests. Each call is logged into {@code journal}, a
 * list a test may share with its view recorders so that it sees the order of saves and views:
 * {@code save:<tableId>:<version>[:<event>/<kind>...]}, {@code delete:<tableId>[...]} and
 * {@code increment:<event>/<kind>}. {@link #failNextSave} makes the next save throw, writing nothing.
 */
public final class RecordingStore implements SnapshotStore, CounterStore {

    private final List<String> journal;
    private final Map<String, Snapshot> snapshots = new ConcurrentHashMap<>();
    private final Map<CounterIncrement, Long> counters = new ConcurrentHashMap<>();
    private volatile boolean failNextSave;
    private volatile boolean failNextIncrement;

    public RecordingStore() {
        this(new CopyOnWriteArrayList<>());
    }

    public RecordingStore(List<String> journal) {
        this.journal = journal;
    }

    public List<String> journal() {
        return journal;
    }

    /** The next {@link #save} throws a {@link StoreException} and writes nothing. */
    public void failNextSave() {
        failNextSave = true;
    }

    /** The next {@link #increment} throws a {@link StoreException} and writes nothing. */
    public void failNextIncrement() {
        failNextIncrement = true;
    }

    public Optional<Snapshot> snapshot(String tableId) {
        return Optional.ofNullable(snapshots.get(tableId));
    }

    public long count(CounterIncrement.Event event, CounterIncrement.Kind kind) {
        return counters.getOrDefault(CounterIncrement.of(event, kind), 0L);
    }

    @Override
    public synchronized void save(Snapshot snapshot, List<CounterIncrement> increments) {
        if (failNextSave) {
            failNextSave = false;
            journal.add("saveFailed:" + snapshot.tableId() + ":" + snapshot.version());
            throw new StoreException("planted save failure");
        }
        snapshots.put(snapshot.tableId(), snapshot);
        increments.forEach(this::add);
        journal.add("save:" + snapshot.tableId() + ":" + snapshot.version() + suffix(increments));
    }

    @Override
    public synchronized void delete(String tableId, List<CounterIncrement> increments) {
        snapshots.remove(tableId);
        increments.forEach(this::add);
        journal.add("delete:" + tableId + suffix(increments));
    }

    @Override
    public LoadedSnapshots loadAll(Set<Integer> supportedSchemaVersions) {
        return new LoadedSnapshots(snapshots.values().stream()
                .filter(s -> supportedSchemaVersions.contains(s.schemaVersion())).toList(), 0);
    }

    @Override
    public synchronized void increment(CounterIncrement increment) {
        if (failNextIncrement) {
            failNextIncrement = false;
            journal.add("incrementFailed:" + code(increment));
            throw new StoreException("planted increment failure");
        }
        add(increment);
        journal.add("increment:" + code(increment));
    }

    @Override
    public Map<CounterIncrement, Long> totals() {
        return Map.copyOf(new HashMap<>(counters));
    }

    private void add(CounterIncrement increment) {
        counters.merge(increment, 1L, Long::sum);
    }

    private static String suffix(List<CounterIncrement> increments) {
        return increments.stream().map(i -> ":" + code(i)).collect(Collectors.joining());
    }

    private static String code(CounterIncrement increment) {
        return increment.event().code() + "/" + increment.kind().code();
    }
}
