package belote.app.lobby;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import belote.app.ManualClock;
import belote.app.ManualScheduler;
import belote.app.Timing;
import belote.app.lobby.LobbyMessage.ConnectionLost;
import belote.app.lobby.LobbyMessage.Hello;

class LobbyActorTest {

    private final ManualClock clock = new ManualClock(1_000_000);
    private final ManualScheduler scheduler = new ManualScheduler(clock);
    private final AtomicInteger tokenCounter = new AtomicInteger();
    private LobbyActor lobby;

    @BeforeEach
    void start() {
        lobby = new LobbyActor(clock, scheduler, () -> "token-" + tokenCounter.incrementAndGet());
        lobby.start();
    }

    @AfterEach
    void stop() throws InterruptedException {
        lobby.stop();
        assertThat(lobby.awaitStopped(Duration.ofSeconds(5))).isTrue();
    }

    @Test
    void firstVisitCreatesASessionWithAFreshToken() throws Exception {
        assertThat(hello("conn-1", "Camille", null)).isEqualTo("welcome:token-1");
    }

    @Test
    void realTokensAreBase64Url() {
        assertThat(SessionTokens.newToken()).matches("^[A-Za-z0-9_-]{43}$");
        assertThat(SessionTokens.newToken()).isNotEqualTo(SessionTokens.newToken());
    }

    @Test
    void knownTokenGetsTheSameSessionAndKeepsItsPseudo() throws Exception {
        hello("conn-1", "Camille", null);
        lost("token-1", "conn-1");

        // A known token wins over the pseudo of the hello.
        assertThat(hello("conn-2", "Dominique", "token-1")).isEqualTo("welcome:token-1");
        assertThat(hello("conn-3", "camille", null)).isEqualTo("rejected:PSEUDO_TAKEN");
        assertThat(hello("conn-4", "Dominique", null)).isEqualTo("welcome:token-2");
    }

    @Test
    void unknownTokenWithAFreePseudoRecreatesTheSessionWithThatToken() throws Exception {
        assertThat(hello("conn-1", "Camille", "restart-token")).isEqualTo("welcome:restart-token");
        assertThat(hello("conn-2", "Other", "restart-token")).isEqualTo("welcome:restart-token");
        assertThat(tokenCounter).hasValue(0);
    }

    @Test
    void pseudoHeldByAnotherSessionIsRejected() throws Exception {
        hello("conn-1", "Camille", null);

        assertThat(hello("conn-2", "Camille", null)).isEqualTo("rejected:PSEUDO_TAKEN");
        assertThat(hello("conn-3", "  cAMILLE ", null)).isEqualTo("rejected:PSEUDO_TAKEN");
        assertThat(hello("conn-4", "Camille", "unknown-token")).isEqualTo("rejected:PSEUDO_TAKEN");
        assertThat(hello("conn-5", "Camille2", null)).isEqualTo("welcome:token-2");
    }

    @Test
    void composedAndDecomposedFormsOfAPseudoCollide() throws Exception {
        hello("conn-1", "André", null);

        assertThat(hello("conn-2", "André", null)).isEqualTo("rejected:PSEUDO_TAKEN");
        assertThat(hello("conn-3", "ANDRÉ", null)).isEqualTo("rejected:PSEUDO_TAKEN");
    }

    @Test
    void freeOfflineSessionExpiresAfterTheTtlAndFreesItsPseudo() throws Exception {
        hello("conn-1", "Camille", null);
        hello("conn-2", "Dominique", null);
        lost("token-1", "conn-1");
        awaitPendingTimers(1);

        scheduler.advance(Timing.SESSION_TTL_MS - 1);
        assertThat(hello("conn-3", "Camille", null)).isEqualTo("rejected:PSEUDO_TAKEN");

        scheduler.advance(1);
        assertThat(hello("conn-4", "Camille", null)).isEqualTo("welcome:token-3");
        // The expired token is now unknown: it is recreated only while its old pseudo is free.
        assertThat(hello("conn-5", "Anyone", "token-1")).isEqualTo("welcome:token-1");
        // The other session was never touched.
        assertThat(hello("conn-6", "Dominique", null)).isEqualTo("rejected:PSEUDO_TAKEN");
    }

    @Test
    void reconnectionBeforeTheTtlMakesTheExpiryStale() throws Exception {
        hello("conn-1", "Camille", null);
        lost("token-1", "conn-1");
        awaitPendingTimers(1);

        clock.advance(Timing.SESSION_TTL_MS / 2);
        assertThat(hello("conn-2", "Camille", "token-1")).isEqualTo("welcome:token-1");

        scheduler.advance(Timing.SESSION_TTL_MS);
        assertThat(hello("conn-3", "Camille", null)).isEqualTo("rejected:PSEUDO_TAKEN");
        assertThat(scheduler.pendingCount()).isZero();
    }

    @Test
    void sessionLostAgainAfterAReconnectionExpiresOnItsNewTimer() throws Exception {
        hello("conn-1", "Camille", null);
        lost("token-1", "conn-1");
        awaitPendingTimers(1);
        clock.advance(Timing.SESSION_TTL_MS / 2);
        hello("conn-2", "Camille", "token-1");
        lost("token-1", "conn-2");
        awaitPendingTimers(2);

        scheduler.advance(Timing.SESSION_TTL_MS / 2); // first, stale timer fires
        assertThat(hello("conn-3", "Camille", null)).isEqualTo("rejected:PSEUDO_TAKEN");

        scheduler.advance(Timing.SESSION_TTL_MS / 2); // second timer fires
        assertThat(hello("conn-4", "Camille", null)).isEqualTo("welcome:token-2");
    }

    @Test
    void sessionWithTwoConnectionsStaysOnlineWhenOneCloses() throws Exception {
        hello("conn-1", "Camille", null);
        assertThat(hello("conn-2", "Camille", "token-1")).isEqualTo("welcome:token-1");
        lost("token-1", "conn-1");

        assertThat(hello("conn-3", "Camille", null)).isEqualTo("rejected:PSEUDO_TAKEN");
        assertThat(scheduler.pendingCount()).isZero();
        scheduler.advance(Timing.SESSION_TTL_MS);
        assertThat(hello("conn-4", "Camille", null)).isEqualTo("rejected:PSEUDO_TAKEN");

        lost("token-1", "conn-2");
        awaitPendingTimers(1);
        scheduler.advance(Timing.SESSION_TTL_MS);
        assertThat(hello("conn-5", "Camille", null)).isEqualTo("welcome:token-2");
    }

    @Test
    void lostConnectionOfAnUnknownSessionOrConnectionIsIgnored() throws Exception {
        hello("conn-1", "Camille", null);
        lost("nobody", "conn-1");
        lost("token-1", "conn-9");

        assertThat(hello("conn-2", "Other", null)).isEqualTo("welcome:token-2");
        assertThat(scheduler.pendingCount()).isZero();
    }

    /** Tells a hello and waits for its reply, rendered as {@code welcome:<token>} or {@code rejected:<code>}. */
    private String hello(String connId, String pseudo, String token) throws InterruptedException {
        BlockingQueue<String> replies = new LinkedBlockingQueue<>();
        lobby.tell(new Hello(connId, pseudo, token, List.of(), new HelloReply() {
            @Override
            public void welcome(String sessionToken) {
                replies.add("welcome:" + sessionToken);
            }

            @Override
            public void rejected(String code) {
                replies.add("rejected:" + code);
            }
        }));
        String reply = replies.poll(5, TimeUnit.SECONDS);
        assertThat(reply).as("lobby reply to %s", connId).isNotNull();
        return reply;
    }

    private void lost(String token, String connId) {
        lobby.tell(new ConnectionLost(token, connId));
    }

    /** The lobby arms its timers on its own thread: wait until they are registered before moving time. */
    private void awaitPendingTimers(int count) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (scheduler.pendingCount() < count && System.nanoTime() < deadline) {
            Thread.sleep(5);
        }
        assertThat(scheduler.pendingCount()).isEqualTo(count);
    }
}
