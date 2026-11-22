package belote;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import belote.adapters.sqlite.SqliteStore;
import belote.app.Actor;
import belote.app.store.CounterIncrement;
import belote.app.store.CounterIncrement.Event;
import belote.app.store.CounterIncrement.Kind;

class ShutdownSequenceTest {

    private static final CounterIncrement STARTED_REAL = CounterIncrement.of(Event.STARTED, Kind.REAL);

    @TempDir
    Path dir;

    /** Writes one counter increment per message, after waiting for {@code gate}: its messages pile up. */
    static final class WritingActor extends Actor<String> {
        private final SqliteStore store;
        private final CountDownLatch gate;

        WritingActor(String name, SqliteStore store, CountDownLatch gate) {
            super(name);
            this.store = store;
            this.gate = gate;
        }

        @Override
        protected void handle(String message) {
            try {
                gate.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            store.increment(STARTED_REAL); // fails if the store is already closed
        }
    }

    @Test
    void queuedMessagesAreHandledBeforeTheStoreCloses() throws Exception {
        Path db = dir.resolve("belote.db");
        SqliteStore store = new SqliteStore(db);
        CountDownLatch gate = new CountDownLatch(1);
        WritingActor actor = new WritingActor("table", store, gate);
        actor.start();
        for (int i = 0; i < 5; i++) {
            actor.tell("move-" + i);
        }
        ShutdownSequence sequence = new ShutdownSequence(() -> List.of(actor), store, Duration.ofSeconds(5));
        sequence.start();

        Thread.ofVirtual().start(() -> {
            sleepQuietly(100);
            gate.countDown(); // the messages are still queued when stop() begins
        });
        sequence.stop();

        assertThat(sequence.isRunning()).isFalse();
        assertThat(store.isOpen()).isFalse();
        try (SqliteStore reopened = new SqliteStore(db)) {
            assertThat(reopened.totals()).isEqualTo(Map.of(STARTED_REAL, 5L));
        }
    }

    @Test
    void stuckActorDoesNotBlockPastTheDeadline() throws Exception {
        SqliteStore store = new SqliteStore(dir.resolve("belote.db"));
        CountDownLatch never = new CountDownLatch(1);
        WritingActor stuck = new WritingActor("stuck", store, never);
        CountDownLatch open = new CountDownLatch(0);
        WritingActor fine = new WritingActor("fine", store, open);
        stuck.start();
        fine.start();
        stuck.tell("blocks");
        fine.tell("passes");
        ShutdownSequence sequence = new ShutdownSequence(() -> List.of(stuck, fine), store, Duration.ofMillis(300));
        sequence.start();

        long started = System.nanoTime();
        sequence.stop();
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);

        assertThat(elapsedMs).isLessThan(2_000);
        assertThat(store.isOpen()).isFalse();
        assertThat(fine.awaitStopped(Duration.ZERO)).isTrue();
        assertThat(stuck.awaitStopped(Duration.ZERO)).isFalse();
        never.countDown(); // release the abandoned actor; its write now fails on the closed store
        assertThat(stuck.awaitStopped(Duration.ofSeconds(5))).isTrue();
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
