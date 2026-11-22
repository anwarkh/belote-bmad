package belote.app;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Single-writer actor (AD-1): one mailbox, one virtual thread, messages handled one at a time in arrival order.
 * Other components only {@link #tell} it; there is no request-response call, an answer is another message.
 *
 * <p>A message whose {@link #handle} throws is dropped and reported to {@link #onFailure}; the next message is
 * then handled (AD-11 minimum). An {@link Error} is logged by class only and ends the thread. {@link #stop()} lets
 * every message queued before it be handled, then ends the thread. Once the thread has ended, for any reason,
 * later {@code tell}s are dropped.
 */
public abstract class Actor<M> {

    private static final Logger log = LoggerFactory.getLogger(Actor.class);

    /** Internal end-of-mailbox marker posted by {@link #stop()}. */
    private static final Object STOP = new Object();

    private final String name;
    private final BlockingQueue<Object> mailbox = new LinkedBlockingQueue<>();
    private final CountDownLatch stopped = new CountDownLatch(1);
    private final Object lock = new Object();
    private boolean accepting = true;
    private Thread thread;

    protected Actor(String name) {
        this.name = Objects.requireNonNull(name, "name");
    }

    public final String name() {
        return name;
    }

    /**
     * Starts the actor's virtual thread. Messages told before {@code start()} are handled once it runs.
     *
     * @throws IllegalStateException if the actor was already started
     */
    public final void start() {
        synchronized (lock) {
            if (thread != null) {
                throw new IllegalStateException("actor already started: " + name);
            }
            thread = Thread.ofVirtual().name("actor-" + name).start(this::run);
        }
    }

    /** Queues {@code message}; never blocks. After {@link #stop()}, the message is dropped and logged at warn. */
    public final void tell(M message) {
        Objects.requireNonNull(message, "message");
        synchronized (lock) {
            if (accepting) {
                mailbox.add(message);
                return;
            }
        }
        log.atWarn().addKeyValue("actor", name).addKeyValue("messageClass", message.getClass().getName())
                .log("actor stopped: message dropped");
    }

    /** Stops accepting messages. Everything queued before is still handled, then the thread ends. Idempotent. */
    public final void stop() {
        synchronized (lock) {
            if (accepting) {
                accepting = false;
                mailbox.add(STOP);
            }
        }
    }

    /** Waits until the thread has ended after {@link #stop()}. Returns {@code false} on timeout. */
    public final boolean awaitStopped(Duration timeout) throws InterruptedException {
        return stopped.await(timeout.toNanos(), TimeUnit.NANOSECONDS);
    }

    /** Handles one message. Only ever called from the actor's own thread, one message at a time. */
    protected abstract void handle(M message);

    /**
     * Called when {@link #handle} throws. The default logs the actor name and the exception class, never the
     * message nor the exception text, which may quote hidden information (AD-7).
     */
    protected void onFailure(M message, Exception failure) {
        log.atError().addKeyValue("actor", name).addKeyValue("exceptionClass", failure.getClass().getName())
                .log("actor message failed: dropped");
    }

    @SuppressWarnings("unchecked")
    private void run() {
        try {
            while (true) {
                Object next = mailbox.take();
                if (next == STOP) {
                    return;
                }
                M message = (M) next;
                try {
                    handle(message);
                } catch (Exception failure) {
                    try {
                        onFailure(message, failure);
                    } catch (Exception secondary) {
                        log.atError().addKeyValue("actor", name)
                                .addKeyValue("exceptionClass", secondary.getClass().getName())
                                .log("actor onFailure failed");
                    }
                }
            }
        } catch (InterruptedException e) {
            log.atWarn().addKeyValue("actor", name).log("actor interrupted: thread ends");
            Thread.currentThread().interrupt();
        } catch (Error error) {
            // Class only: the error text may quote the message. Not rethrown, so no stack trace reaches stderr.
            log.atError().addKeyValue("actor", name).addKeyValue("exceptionClass", error.getClass().getName())
                    .log("actor message failed with an error: thread ends");
        } finally {
            synchronized (lock) {
                accepting = false;
            }
            stopped.countDown();
        }
    }
}
