package belote.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExecutorSchedulerTest {

    private final ExecutorScheduler scheduler = new ExecutorScheduler();
    private final BlockingQueue<String> received = new LinkedBlockingQueue<>();
    private final Actor<String> target = new Actor<>("target") {
        @Override
        protected void handle(String message) {
            received.add(message);
        }
    };

    @BeforeEach
    void start() {
        target.start();
    }

    @AfterEach
    void stop() throws InterruptedException {
        scheduler.close();
        target.stop();
        assertThat(target.awaitStopped(Duration.ofSeconds(5))).isTrue();
    }

    @Test
    void tellsTheMessageAfterTheDelayInRealTime() throws Exception {
        long start = System.nanoTime();
        scheduler.schedule(target, "fired", 30);

        assertThat(received.poll(5, TimeUnit.SECONDS)).isEqualTo("fired");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(30));
    }

    @Test
    void cancelledTimerTellsNothing() throws Exception {
        ScheduledTimer timer = scheduler.schedule(target, "cancelled", 500);
        scheduler.schedule(target, "witness", 700);

        timer.cancel();

        assertThat(received.poll(5, TimeUnit.SECONDS)).isEqualTo("witness");
        assertThat(received).isEmpty();
    }

    @Test
    void scheduleAfterCloseTellsNothingAndReturnsANoOpTimer() throws Exception {
        scheduler.close();

        ScheduledTimer timer = scheduler.schedule(target, "late", 0);
        timer.cancel();

        assertThat(received.poll(200, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void negativeDelayIsRefused() {
        assertThatIllegalArgumentException().isThrownBy(() -> scheduler.schedule(target, "x", -1));
    }
}
