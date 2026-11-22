package belote.app;

import java.util.Objects;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** {@link Scheduler} backed by a single {@link java.util.concurrent.ScheduledExecutorService} that only tells. */
public final class ExecutorScheduler implements Scheduler, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(ExecutorScheduler.class);

    private final ScheduledThreadPoolExecutor executor;

    public ExecutorScheduler() {
        executor = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "belote-scheduler");
            thread.setDaemon(true);
            return thread;
        });
        executor.setRemoveOnCancelPolicy(true);
    }

    @Override
    public <M> ScheduledTimer schedule(Actor<M> target, M message, long delayMs) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(message, "message");
        if (delayMs < 0) {
            throw new IllegalArgumentException("negative delay: " + delayMs);
        }
        ScheduledFuture<?> future;
        try {
            future = executor.schedule(() -> target.tell(message), delayMs, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException closed) {
            log.atWarn().addKeyValue("actor", target.name()).log("scheduler closed: timer dropped");
            return () -> { };
        }
        return () -> future.cancel(false);
    }

    /** Drops every pending timer and stops the scheduler thread. */
    @Override
    public void close() {
        executor.shutdownNow();
    }
}
