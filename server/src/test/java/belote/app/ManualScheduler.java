package belote.app;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Test scheduler driven by a {@link ManualClock}: nothing fires until {@link #advance(long)}, which tells every
 * due message in due-time order (ties in scheduling order), on the calling thread.
 */
public final class ManualScheduler implements Scheduler {

    private final ManualClock clock;
    private final List<Pending> pending = new ArrayList<>();
    private long sequence;

    public ManualScheduler(ManualClock clock) {
        this.clock = clock;
    }

    @Override
    public synchronized <M> ScheduledTimer schedule(Actor<M> target, M message, long delayMs) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(message, "message");
        if (delayMs < 0) {
            throw new IllegalArgumentException("negative delay: " + delayMs);
        }
        Pending timer = new Pending(clock.nowMillis() + delayMs, sequence++, () -> target.tell(message));
        pending.add(timer);
        return () -> cancel(timer);
    }

    /** Moves the clock forward and tells every message that is now due. */
    public void advance(long millis) {
        clock.advance(millis);
        List<Pending> due;
        synchronized (this) {
            long now = clock.nowMillis();
            due = pending.stream().filter(p -> p.dueAt <= now)
                    .sorted(Comparator.comparingLong(Pending::dueAt).thenComparingLong(Pending::sequence))
                    .toList();
            pending.removeAll(due);
        }
        due.forEach(p -> p.tell.run());
    }

    public synchronized int pendingCount() {
        return pending.size();
    }

    private synchronized void cancel(Pending timer) {
        pending.remove(timer);
    }

    private record Pending(long dueAt, long sequence, Runnable tell) {
    }
}
