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
import belote.app.lobby.LobbyMessage.CreateTable;
import belote.app.lobby.LobbyMessage.Hello;
import belote.app.lobby.LobbyMessage.TakeSeat;
import belote.app.table.TableActor;
import belote.app.table.TableMessage;
import belote.app.table.TableView;
import belote.app.table.TableViewSink;
import belote.domain.Seat;

class LobbyActorTest {

    private final ManualClock clock = new ManualClock(1_000_000);
    private final ManualScheduler scheduler = new ManualScheduler(clock);
    private final AtomicInteger tokenCounter = new AtomicInteger();
    private final AtomicInteger tableCounter = new AtomicInteger();
    private LobbyActor lobby;

    @BeforeEach
    void start() {
        lobby = new LobbyActor(clock, scheduler, () -> "token-" + tokenCounter.incrementAndGet(),
                () -> "table-" + tableCounter.incrementAndGet(), () -> 7L);
        lobby.start();
    }

    @AfterEach
    void stop() throws InterruptedException {
        lobby.stop();
        assertThat(lobby.awaitStopped(Duration.ofSeconds(5))).isTrue();
        for (TableActor table : lobby.tables().actors()) {
            table.stop();
            assertThat(table.awaitStopped(Duration.ofSeconds(5))).isTrue();
        }
    }

    @Test
    void createTableStartsATableAndPublishesItBeforeReplying() throws Exception {
        hello("conn-1", "Camille", null);
        assertThat(lobby.tables().size()).isZero();

        assertThat(createTable("c-1", "token-1")).isEqualTo("created:c-1:table-1");
        assertThat(lobby.tables().find("table-1")).isPresent();
        assertThat(createTable("c-2", "token-1")).isEqualTo("created:c-2:table-2");
        assertThat(lobby.tables().size()).isEqualTo(2);
        assertThat(createTable("c-3", "unknown")).isEqualTo("rejected:c-3:BAD_MESSAGE");
    }

    @Test
    void takeSeatOnAnUnknownTableIsRefused() throws Exception {
        hello("conn-1", "Camille", null);
        Recorder sink = new Recorder();

        lobby.tell(new TakeSeat("c-1", "token-1", "nope", Seat.S, sink));

        assertThat(sink.next()).isEqualTo("c-1:UNKNOWN_TABLE");
    }

    @Test
    void takeSeatReservesTheSessionAndTheTableSeatsItWithItsPseudo() throws Exception {
        hello("conn-1", "Camille", null);
        createTable("c-1", "token-1");
        createTable("c-2", "token-1");
        Recorder sink = watch(new Recorder(), "conn-1", "token-1", "table-1");

        lobby.tell(new TakeSeat("c-3", "token-1", "table-1", Seat.S, sink));
        TableView view = (TableView) sink.next();
        assertThat(view.seat()).contains(Seat.S);
        assertThat(view.seats().get(Seat.S.ordinal()).pseudo()).contains("Camille");

        // One table per session (AD-8): another seat, here or at another table, is refused by the lobby.
        lobby.tell(new TakeSeat("c-4", "token-1", "table-1", Seat.N, sink));
        assertThat(sink.next()).isEqualTo("c-4:ALREADY_SEATED");
        lobby.tell(new TakeSeat("c-5", "token-1", "table-2", Seat.N, sink));
        assertThat(sink.next()).isEqualTo("c-5:ALREADY_SEATED");
    }

    @Test
    void aSeatRefusedByTheTableReleasesTheReservation() throws Exception {
        hello("conn-1", "Camille", null);
        hello("conn-2", "Dominique", null);
        createTable("c-1", "token-1");
        createTable("c-2", "token-1");
        Recorder first = watch(new Recorder(), "conn-1", "token-1", "table-1");
        Recorder second = new Recorder();
        lobby.tell(new TakeSeat("c-3", "token-1", "table-1", Seat.S, first));
        first.next();

        lobby.tell(new TakeSeat("c-4", "token-2", "table-1", Seat.S, second));
        assertThat(second.next()).isEqualTo("c-4:SEAT_TAKEN");

        // The table tells the release to the lobby before it answers, so it is handled before the next command.
        watch(second, "conn-2", "token-2", "table-2");
        lobby.tell(new TakeSeat("c-5", "token-2", "table-2", Seat.N, second));
        Object outcome = second.next();
        assertThat(outcome).isInstanceOf(TableView.class);
        assertThat(((TableView) outcome).seat()).contains(Seat.N);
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

    /** Tells a createTable and waits for its reply: {@code created:<cmdId>:<tableId>} or {@code rejected:...}. */
    private String createTable(String cmdId, String token) throws InterruptedException {
        BlockingQueue<String> replies = new LinkedBlockingQueue<>();
        lobby.tell(new CreateTable(cmdId, token, new CreateTableReply() {
            @Override
            public void created(String id, String tableId) {
                replies.add("created:" + id + ":" + tableId);
            }

            @Override
            public void rejected(String id, String code) {
                replies.add("rejected:" + id + ":" + code);
            }
        }));
        String reply = replies.poll(5, TimeUnit.SECONDS);
        assertThat(reply).as("lobby reply to %s", cmdId).isNotNull();
        return reply;
    }

    /**
     * Makes {@code recorder} a watcher of {@code tableId}, as the adapter does before a seat (the table only seats),
     * and consumes the watcher view it gets.
     */
    private Recorder watch(Recorder recorder, String connId, String token, String tableId) throws InterruptedException {
        lobby.tables().find(tableId).orElseThrow().tell(new TableMessage.Watch(connId, token, recorder));
        assertThat(((TableView) recorder.next()).seat()).isEmpty();
        return recorder;
    }

    /** A table sink: views as {@link TableView}, refusals as {@code "cmdId:code"}. */
    private static final class Recorder implements TableViewSink {

        final BlockingQueue<Object> events = new LinkedBlockingQueue<>();

        @Override
        public void view(TableView view) {
            events.add(view);
        }

        @Override
        public void rejected(String cmdId, String code) {
            events.add(cmdId + ":" + code);
        }

        Object next() throws InterruptedException {
            Object next = events.poll(5, TimeUnit.SECONDS);
            assertThat(next).as("next table event").isNotNull();
            return next;
        }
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
