package belote.adapters.ws;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import belote.app.ManualClock;
import belote.app.Timing;

class PresenceMonitorTest {

    private final ManualClock clock = new ManualClock(5_000);
    private final PresenceMonitor monitor = new PresenceMonitor(clock);
    private final List<String> events = new ArrayList<>();

    private void track(String connId) {
        monitor.track(connId, () -> events.add("ping " + connId), () -> events.add("silent " + connId));
    }

    @Test
    void sweepPingsLiveConnections() {
        track("a");
        track("b");

        monitor.sweep();

        assertThat(events).containsExactlyInAnyOrder("ping a", "ping b");
    }

    @Test
    void connectionSilentForDisconnectMsIsReportedOnceAndForgotten() {
        track("a");

        clock.advance(Timing.DISCONNECT_MS - 1);
        monitor.sweep();
        assertThat(events).containsExactly("ping a");

        clock.advance(1);
        monitor.sweep();
        assertThat(events).containsExactly("ping a", "silent a");
        assertThat(monitor.isTracked("a")).isFalse();

        clock.advance(Timing.DISCONNECT_MS);
        monitor.sweep();
        assertThat(events).containsExactly("ping a", "silent a");
    }

    @Test
    void anyReceivedMessageKeepsTheConnectionAlive() {
        track("a");
        track("b");

        for (int i = 0; i < 6; i++) {
            clock.advance(Timing.HEARTBEAT_MS);
            monitor.received("a");
            monitor.sweep();
        }

        assertThat(events).contains("silent b").doesNotContain("silent a");
        assertThat(events.stream().filter("ping a"::equals)).hasSize(6);
    }

    @Test
    void forgottenConnectionIsNeitherPingedNorReported() {
        track("a");
        monitor.forget("a");

        clock.advance(Timing.DISCONNECT_MS);
        monitor.sweep();
        monitor.received("a");

        assertThat(events).isEmpty();
        assertThat(monitor.isTracked("a")).isFalse();
    }

    @Test
    void failingCallbackDoesNotStopTheSweep() {
        monitor.track("bad", () -> {
            throw new IllegalStateException("boom");
        }, () -> { });
        track("good");

        monitor.sweep();

        assertThat(events).containsExactly("ping good");
    }
}
