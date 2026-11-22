package belote.adapters.ws;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import belote.app.Clock;
import belote.app.Timing;

/**
 * Presence detection, connection by connection (AD-9): the only timing the actors do not own. It keeps the time of
 * the last message received on each tracked connection, read on the {@link Clock}. Each {@link #sweep()} sends a
 * {@code ping} to every live connection and hands every connection silent for {@link Timing#DISCONNECT_MS} to its
 * {@code onSilence} callback, once, after which it is no longer tracked.
 *
 * <p>{@link #start()} runs the sweep every {@link Timing#HEARTBEAT_MS} on an executor owned by this adapter.
 */
public final class PresenceMonitor implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(PresenceMonitor.class);

    private final Clock clock;
    private final Map<String, Tracked> connections = new ConcurrentHashMap<>();
    private ScheduledExecutorService executor;

    public PresenceMonitor(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Starts tracking {@code connId}, as if a message had just been received on it. */
    public void track(String connId, Runnable ping, Runnable onSilence) {
        connections.put(connId, new Tracked(ping, onSilence, clock.nowMillis()));
    }

    /** Records that a message was received on {@code connId}. Does nothing if it is not tracked. */
    public void received(String connId) {
        connections.computeIfPresent(connId, (id, tracked) -> tracked.receivedAt(clock.nowMillis()));
    }

    /** Stops tracking {@code connId} (for example once it is closed). */
    public void forget(String connId) {
        connections.remove(connId);
    }

    public boolean isTracked(String connId) {
        return connections.containsKey(connId);
    }

    /** Pings live connections and reports silent ones. A failing callback never stops the sweep. */
    public void sweep() {
        long now = clock.nowMillis();
        for (Map.Entry<String, Tracked> entry : connections.entrySet()) {
            Tracked tracked = entry.getValue();
            if (now - tracked.lastReceived() >= Timing.DISCONNECT_MS) {
                if (connections.remove(entry.getKey(), tracked)) {
                    run(entry.getKey(), tracked.onSilence());
                }
            } else {
                run(entry.getKey(), tracked.ping());
            }
        }
    }

    /** Runs {@link #sweep()} every {@link Timing#HEARTBEAT_MS} on a dedicated daemon thread. */
    public synchronized void start() {
        if (executor != null) {
            throw new IllegalStateException("presence monitor already started");
        }
        executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "belote-presence");
            thread.setDaemon(true);
            return thread;
        });
        executor.scheduleAtFixedRate(this::sweep, Timing.HEARTBEAT_MS, Timing.HEARTBEAT_MS, TimeUnit.MILLISECONDS);
    }

    @Override
    public synchronized void close() {
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    private static void run(String connId, Runnable callback) {
        try {
            callback.run();
        } catch (RuntimeException e) {
            log.atWarn().addKeyValue("connId", connId).addKeyValue("exceptionClass", e.getClass().getName())
                    .log("presence callback failed");
        }
    }

    private record Tracked(Runnable ping, Runnable onSilence, long lastReceived) {

        Tracked receivedAt(long now) {
            return new Tracked(ping, onSilence, now);
        }
    }
}
