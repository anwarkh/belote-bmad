package belote.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

class ActorTest {

    private static final Duration WAIT = Duration.ofSeconds(5);

    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final Logger actorLogger = (Logger) LoggerFactory.getLogger(Actor.class);

    @BeforeEach
    void captureLogs() {
        logs.start();
        actorLogger.addAppender(logs);
    }

    @AfterEach
    void releaseLogs() {
        actorLogger.detachAppender(logs);
    }

    // --- Ordered handling ------------------------------------------------------------------------------

    record Numbered(int sender, int seq) {
    }

    @Test
    void messagesFromSeveralThreadsAreHandledOneAtATimeInEachSendersOrder() throws Exception {
        int senders = 4;
        int perSender = 250;
        AtomicInteger inFlight = new AtomicInteger();
        AtomicInteger maxInFlight = new AtomicInteger();
        List<Numbered> handled = new ArrayList<>(); // only touched by the actor thread
        Actor<Numbered> actor = new Actor<>("ordered") {
            @Override
            protected void handle(Numbered message) {
                maxInFlight.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
                Thread.onSpinWait();
                handled.add(message);
                inFlight.decrementAndGet();
            }
        };
        actor.start();

        CountDownLatch go = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>();
        for (int s = 0; s < senders; s++) {
            int sender = s;
            threads.add(Thread.ofPlatform().start(() -> {
                awaitQuietly(go);
                for (int i = 0; i < perSender; i++) {
                    actor.tell(new Numbered(sender, i));
                }
            }));
        }
        go.countDown();
        for (Thread thread : threads) {
            thread.join();
        }
        actor.stop();
        assertThat(actor.awaitStopped(WAIT)).isTrue();

        assertThat(handled).hasSize(senders * perSender);
        assertThat(maxInFlight.get()).isEqualTo(1);
        Map<Integer, List<Integer>> bySender = handled.stream().collect(Collectors.groupingBy(Numbered::sender,
                Collectors.mapping(Numbered::seq, Collectors.toList())));
        assertThat(bySender).hasSize(senders);
        bySender.values().forEach(seqs -> assertThat(seqs).isSorted().hasSize(perSender));
    }

    // --- Handler throws --------------------------------------------------------------------------------

    @Test
    void failingMessageIsDroppedAndLoggedByClassOnlyThenTheNextIsHandled() throws Exception {
        List<String> handled = new CopyOnWriteArrayList<>();
        Actor<String> actor = new Actor<>("faulty") {
            @Override
            protected void handle(String message) {
                if (message.startsWith("boom")) {
                    throw new IllegalStateException("exception text " + message);
                }
                handled.add(message);
            }
        };
        actor.start();

        actor.tell("first");
        actor.tell("boom-secret-marker");
        actor.tell("after");
        actor.stop();
        assertThat(actor.awaitStopped(WAIT)).isTrue();

        assertThat(handled).containsExactly("first", "after");
        ILoggingEvent failure = single(Level.ERROR);
        assertThat(failure.getFormattedMessage()).isEqualTo("actor message failed: dropped");
        assertThat(keyValues(failure)).containsEntry("actor", "faulty")
                .containsEntry("exceptionClass", IllegalStateException.class.getName());
        assertThat(failure.getThrowableProxy()).isNull();
        assertThat(logs.list).allSatisfy(event -> assertThat(event.toString() + keyValues(event))
                .doesNotContain("secret-marker").doesNotContain("exception text"));
    }

    @Test
    void errorEndsTheThreadThenLaterTellsAreDroppedWithAWarning() throws Exception {
        Actor<String> actor = new Actor<>("fatal") {
            @Override
            protected void handle(String message) {
                throw new Error("error text " + message);
            }
        };
        actor.start();

        actor.tell("first-secret");
        assertThat(actor.awaitStopped(WAIT)).isTrue();
        actor.tell("later");

        ILoggingEvent failure = single(Level.ERROR);
        assertThat(keyValues(failure)).containsEntry("actor", "fatal")
                .containsEntry("exceptionClass", Error.class.getName());
        assertThat(failure.getThrowableProxy()).isNull();
        ILoggingEvent dropped = single(Level.WARN);
        assertThat(dropped.getFormattedMessage()).isEqualTo("actor stopped: message dropped");
        assertThat(logs.list).allSatisfy(event -> assertThat(event.toString() + keyValues(event))
                .doesNotContain("secret").doesNotContain("error text"));
    }

    // --- Timers: stale, current, cancelled ----------------------------------------------------------------

    sealed interface TimerMsg permits Arm, Bump, Fired, Cancel, Sync {
    }

    record Arm(String type, long delayMs) implements TimerMsg {
    }

    record Bump() implements TimerMsg {
    }

    record Fired(TimerToken<String> token) implements TimerMsg {
    }

    record Cancel() implements TimerMsg {
    }

    record Sync(CountDownLatch latch) implements TimerMsg {
    }

    /** Arms its own timers with its state version, as AD-5 requires, and ignores the stale ones. */
    static final class TimerActor extends Actor<TimerMsg> {
        private final Scheduler scheduler;
        private long version = 1;
        private ScheduledTimer armed;
        final List<TimerToken<String>> fired = new CopyOnWriteArrayList<>();
        final List<TimerToken<String>> ignored = new CopyOnWriteArrayList<>();

        TimerActor(Scheduler scheduler) {
            super("timers");
            this.scheduler = scheduler;
        }

        @Override
        protected void handle(TimerMsg message) {
            switch (message) {
                case Arm(var type, var delay) ->
                        armed = scheduler.schedule(this, new Fired(new TimerToken<>(version, type)), delay);
                case Bump() -> version++;
                case Fired(var token) when !token.isCurrent(version) -> ignored.add(token); // stale
                case Fired(var token) -> fired.add(token);
                case Cancel() -> armed.cancel();
                case Sync(var latch) -> latch.countDown();
            }
        }

        /** Waits until every message told so far has been handled. */
        void sync() throws InterruptedException {
            CountDownLatch latch = new CountDownLatch(1);
            tell(new Sync(latch));
            assertThat(latch.await(WAIT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
        }
    }

    private final ManualScheduler scheduler = new ManualScheduler(new ManualClock());

    @Test
    void timerArmedAtAnOlderVersionIsIgnored() throws Exception {
        TimerActor actor = new TimerActor(scheduler);
        actor.start();

        actor.tell(new Arm("turn", Timing.TURN_MS));
        actor.tell(new Bump()); // state moves to version 2, e.g. a human move
        actor.sync();
        scheduler.advance(Timing.TURN_MS);
        actor.sync();

        assertThat(actor.fired).isEmpty();
        assertThat(actor.ignored).containsExactly(new TimerToken<>(1, "turn"));
        stop(actor);
    }

    @Test
    void timerArmedAtTheCurrentVersionIsHandled() throws Exception {
        TimerActor actor = new TimerActor(scheduler);
        actor.start();

        actor.tell(new Bump());
        actor.tell(new Arm("turn", Timing.TURN_MS)); // armed at version 2
        actor.sync();
        scheduler.advance(Timing.TURN_MS - 1);
        actor.sync();
        assertThat(actor.fired).isEmpty();

        scheduler.advance(1);
        actor.sync();
        assertThat(actor.fired).containsExactly(new TimerToken<>(2, "turn"));
        assertThat(actor.ignored).isEmpty();
        stop(actor);
    }

    @Test
    void cancelledTimerTellsNothing() throws Exception {
        TimerActor actor = new TimerActor(scheduler);
        actor.start();

        actor.tell(new Arm("pause", Timing.RECONNECT_PAUSE_MS));
        actor.tell(new Cancel());
        actor.sync();
        assertThat(scheduler.pendingCount()).isZero();
        scheduler.advance(Timing.RECONNECT_PAUSE_MS * 2);
        actor.sync();

        assertThat(actor.fired).isEmpty();
        assertThat(actor.ignored).isEmpty();
        stop(actor);
    }

    // --- Stop ------------------------------------------------------------------------------------------

    @Test
    void stopHandlesQueuedMessagesThenEndsAndDropsLaterTells() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        List<String> handled = new CopyOnWriteArrayList<>();
        Actor<String> actor = new Actor<>("draining") {
            @Override
            protected void handle(String message) {
                awaitQuietly(release);
                handled.add(message);
            }
        };
        actor.start();

        actor.tell("a");
        actor.tell("b");
        actor.tell("c");
        actor.stop();
        actor.tell("late");
        assertThat(actor.awaitStopped(Duration.ofMillis(50))).as("still draining").isFalse();
        release.countDown();
        assertThat(actor.awaitStopped(WAIT)).isTrue();
        actor.tell("later still");

        assertThat(handled).containsExactly("a", "b", "c");
        List<ILoggingEvent> dropped = logs.list.stream().filter(e -> e.getLevel() == Level.WARN).toList();
        assertThat(dropped).hasSize(2).allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).isEqualTo("actor stopped: message dropped");
            assertThat(keyValues(event)).containsEntry("actor", "draining")
                    .containsEntry("messageClass", String.class.getName());
            assertThat(event.toString() + keyValues(event)).doesNotContain("late");
        });
    }

    @Test
    void startTwiceIsRefused() throws Exception {
        Actor<String> actor = new Actor<>("once") {
            @Override
            protected void handle(String message) {
            }
        };
        actor.start();
        try {
            org.assertj.core.api.Assertions.assertThatIllegalStateException().isThrownBy(actor::start);
        } finally {
            stop(actor);
        }
    }

    // --- helpers -----------------------------------------------------------------------------------------

    private static void stop(Actor<?> actor) throws InterruptedException {
        actor.stop();
        assertThat(actor.awaitStopped(WAIT)).isTrue();
    }

    private ILoggingEvent single(Level level) {
        List<ILoggingEvent> events = logs.list.stream().filter(e -> e.getLevel() == level).toList();
        assertThat(events).hasSize(1);
        return events.getFirst();
    }

    private static Map<String, String> keyValues(ILoggingEvent event) {
        if (event.getKeyValuePairs() == null) {
            return Map.of();
        }
        return event.getKeyValuePairs().stream()
                .collect(Collectors.toMap(kv -> kv.key, kv -> String.valueOf(kv.value)));
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            if (!latch.await(WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new IllegalStateException("latch timed out");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
