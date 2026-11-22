package belote;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import belote.app.Actor;

/**
 * Clean shutdown, in an explicit order that bean destruction does not express: once the web server has stopped
 * taking connections (graceful shutdown, an earlier phase), every actor is stopped and drained, then the store is
 * closed. The drain shares one {@code deadline}; an actor still draining at the deadline is logged and abandoned,
 * so the store closes in time anyway (Docker gives 10 s).
 *
 * <p>It runs in the lowest phase, so it is the last {@link SmartLifecycle} to stop.
 */
public final class ShutdownSequence implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ShutdownSequence.class);

    private final Supplier<? extends Collection<? extends Actor<?>>> actors;
    private final AutoCloseable store;
    private final Duration deadline;
    private volatile boolean running;

    public ShutdownSequence(Supplier<? extends Collection<? extends Actor<?>>> actors, AutoCloseable store,
            Duration deadline) {
        this.actors = Objects.requireNonNull(actors, "actors");
        this.store = Objects.requireNonNull(store, "store");
        this.deadline = Objects.requireNonNull(deadline, "deadline");
    }

    @Override
    public void start() {
        running = true;
    }

    @Override
    public void stop() {
        if (!running) {
            return;
        }
        running = false;
        log.atInfo().log("shutdown: draining actors");
        List<? extends Actor<?>> toStop = List.copyOf(actors.get());
        toStop.forEach(Actor::stop);
        long end = System.nanoTime() + deadline.toNanos();
        boolean interrupted = false;
        for (Actor<?> actor : toStop) {
            boolean stopped = false;
            if (!interrupted) {
                try {
                    stopped = actor.awaitStopped(Duration.ofNanos(Math.max(0, end - System.nanoTime())));
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
            if (!stopped) {
                log.atWarn().addKeyValue("actor", actor.name()).log("shutdown: actor still draining, abandoned");
            }
        }
        try {
            store.close();
        } catch (Exception e) {
            log.atError().addKeyValue("exceptionClass", e.getClass().getName()).log("shutdown: store close failed");
        }
        log.atInfo().log("shutdown: complete");
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** The lowest phase: started first, stopped last, after the web server. */
    @Override
    public int getPhase() {
        return Integer.MIN_VALUE;
    }
}
