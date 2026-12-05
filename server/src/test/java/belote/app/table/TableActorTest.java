package belote.app.table;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import belote.app.table.TableMessage.Play;
import belote.app.table.TableMessage.SetReady;
import belote.app.table.TableMessage.TakeSeat;
import belote.app.table.TableMessage.Unwatch;
import belote.app.table.TableMessage.Watch;
import belote.domain.Action;
import belote.domain.Card;
import belote.domain.Phase;
import belote.domain.PlayerView;
import belote.domain.Seat;

class TableActorTest {

    private static final long SEED = 42L;

    private final AtomicInteger refusals = new AtomicInteger();
    private final AtomicInteger seedDraws = new AtomicInteger();
    private TableActor table;

    @BeforeEach
    void start() {
        table = new TableActor("t-1", () -> {
            seedDraws.incrementAndGet();
            return SEED;
        });
        table.start();
    }

    @AfterEach
    void stop() throws InterruptedException {
        table.stop();
        assertThat(table.awaitStopped(Duration.ofSeconds(5))).isTrue();
    }

    @Test
    void anUnseatedWatcherGetsTheFourSeatsWithoutSeatNorGame() throws Exception {
        Recorder watcher = watch("conn-0", "token-0");

        TableView view = watcher.nextView();
        assertThat(view.tableId()).isEqualTo("t-1");
        assertThat(view.version()).isZero();
        assertThat(view.seat()).isEmpty();
        assertThat(view.game()).isEmpty();
        assertThat(view.seats()).extracting(TableView.SeatSummary::seat).containsExactly(Seat.values());
        assertThat(view.seats()).allSatisfy(seat -> {
            assertThat(seat.pseudo()).isEmpty();
            assertThat(seat.ready()).isFalse();
        });
    }

    @Test
    void takingAFreeSeatSendsANewVersionToEveryWatcherAndTheSeatViewToTheSitter() throws Exception {
        Recorder other = watch("conn-0", "token-0");
        Recorder sitter = watch("conn-1", "token-1");
        other.nextView();
        sitter.nextView();

        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.S, "conn-1", sitter));

        TableView seen = other.nextView();
        assertThat(seen.version()).isEqualTo(1);
        assertThat(seen.seat()).isEmpty();
        assertThat(seen.seats().get(Seat.S.ordinal()).pseudo()).contains("Camille");
        TableView own = sitter.nextView();
        assertThat(own.version()).isEqualTo(1);
        assertThat(own.seat()).contains(Seat.S);
        assertThat(own.game()).isEmpty();
    }

    @Test
    void aHeldSeatOrASecondSeatIsRefusedAndReleasesTheLobbyReservation() throws Exception {
        Recorder first = watch("conn-1", "token-1");
        Recorder second = watch("conn-2", "token-2");
        first.nextView();
        second.nextView();
        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.S, "conn-1", first));
        first.nextView();
        second.nextView();

        table.tell(takeSeat("c-2", "token-2", "Dominique", Seat.S, "conn-2", second));
        assertThat(second.nextRejected()).isEqualTo("c-2:SEAT_TAKEN");
        table.tell(takeSeat("c-3", "token-1", "Camille", Seat.N, "conn-1", first));
        assertThat(first.nextRejected()).isEqualTo("c-3:ALREADY_SEATED");

        assertThat(refusals).hasValue(2);
        assertNothingMore(first, second);
    }

    @Test
    void readyAndPlayFromAnUnboundSeatAreRefused() throws Exception {
        Recorder sitter = watch("conn-1", "token-1");
        sitter.nextView();
        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.S, "conn-1", sitter));
        sitter.nextView();

        table.tell(new SetReady("c-2", "token-1", Seat.N, sitter));
        assertThat(sitter.nextRejected()).isEqualTo("c-2:NOT_YOUR_SEAT");
        table.tell(new Play("c-3", "token-1", Seat.N, new Action.Pass(Seat.N), sitter));
        assertThat(sitter.nextRejected()).isEqualTo("c-3:NOT_YOUR_SEAT");
        table.tell(new Play("c-4", "token-1", Seat.S, new Action.Pass(Seat.S), sitter));
        assertThat(sitter.nextRejected()).isEqualTo("c-4:NO_GAME");
        assertNothingMore(sitter);
    }

    @Test
    void theFourthReadySeatStartsTheGameAndEachSeatSeesOnlyItsOwnHand() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Recorder watcher = watch("conn-w", "token-w");
        watcher.nextView();

        Map<Seat, TableView> views = readyAll(seats);
        TableView watcherView = watcher.nextViews(4);

        assertThat(seedDraws).hasValue(1);
        assertThat(watcherView.game()).isEmpty();
        Set<Card> dealt = new HashSet<>();
        for (Seat seat : Seat.values()) {
            PlayerView game = views.get(seat).game().orElseThrow();
            assertThat(game.seat()).isEqualTo(seat);
            assertThat(game.phase()).isEqualTo(Phase.BIDDING);
            assertThat(game.hand()).hasSize(8);
            dealt.addAll(game.hand());
            assertThat(game.legalActions().isEmpty()).isEqualTo(!game.toAct().contains(seat));
        }
        assertThat(dealt).as("four disjoint hands").hasSize(32);

        table.tell(new SetReady("c-9", token(Seat.N), Seat.N, seats.get(Seat.N)));
        assertThat(seats.get(Seat.N).nextRejected()).isEqualTo("c-9:GAME_STARTED");
    }

    @Test
    void anEngineRefusalCarriesTheRejectCodeName() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);
        Seat toAct = views.get(Seat.N).game().orElseThrow().toAct().iterator().next();
        Seat waiting = toAct.next();

        table.tell(new Play("c-1", token(waiting), waiting, new Action.Pass(waiting), seats.get(waiting)));
        assertThat(seats.get(waiting).nextRejected()).isEqualTo("c-1:NOT_YOUR_TURN");
        table.tell(new Play("c-2", token(toAct), toAct, new Action.PlaceBid(toAct, 85, belote.domain.Suit.HEARTS),
                seats.get(toAct)));
        assertThat(seats.get(toAct).nextRejected()).isEqualTo("c-2:ILLEGAL_BID");
        assertNothingMore(seats.values().toArray(Recorder[]::new));
    }

    @Test
    void aWholeDealIsPlayedThroughTheActorUntilDealOver() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Recorder watcher = watch("conn-w", "token-w");
        watcher.nextView();
        Map<Seat, TableView> views = readyAll(seats);
        watcher.nextViews(4);
        Map<Seat, List<Card>> dealt = new EnumMap<>(Seat.class);
        views.forEach((seat, view) -> dealt.put(seat, view.game().orElseThrow().hand()));

        int moves = 0;
        boolean bidPlaced = false;
        while (views.get(Seat.N).game().orElseThrow().phase() != Phase.DEAL_OVER) {
            assertThat(moves++).as("moves").isLessThan(200);
            PlayerView any = views.get(Seat.N).game().orElseThrow();
            Seat seat = any.toAct().iterator().next();
            List<Action> legal = views.get(seat).game().orElseThrow().legalActions();
            Action action = any.phase() == Phase.BIDDING
                    ? (bidPlaced ? new Action.Pass(seat) : legal.stream()
                            .filter(Action.PlaceBid.class::isInstance).findFirst().orElseThrow())
                    : legal.getFirst();
            bidPlaced |= action instanceof Action.PlaceBid;
            long before = views.get(seat).version();
            table.tell(new Play("c-" + moves, token(seat), seat, action, seats.get(seat)));
            views = nextViews(seats);
            assertThat(views.get(seat).version()).isEqualTo(before + 1);
            assertThat(watcher.nextView().game()).isEmpty();
            for (Seat s : Seat.values()) {
                // AD-6: a seat only ever sees cards of its own dealt hand.
                assertThat(dealt.get(s)).containsAll(views.get(s).game().orElseThrow().hand());
            }
        }

        for (Seat seat : Seat.values()) {
            PlayerView game = views.get(seat).game().orElseThrow();
            assertThat(game.hand()).isEmpty();
            assertThat(game.recent().dealResult()).isPresent();
            assertThat(game.score()).isEqualTo(views.get(Seat.N).game().orElseThrow().score());
        }
        var result = views.get(Seat.N).game().orElseThrow().recent().dealResult().orElseThrow();
        assertThat(result.ns().cardPoints() + result.ew().cardPoints()).isEqualTo(162);

        table.tell(new Play("c-end", token(Seat.N), Seat.N, new Action.Pass(Seat.N), seats.get(Seat.N)));
        assertThat(seats.get(Seat.N).nextRejected()).isEqualTo("c-end:WRONG_PHASE");
    }

    @Test
    void anUnwatchedConnectionGetsNoMoreViews() throws Exception {
        Recorder gone = watch("conn-0", "token-0");
        Recorder sitter = watch("conn-1", "token-1");
        gone.nextView();
        sitter.nextView();

        table.tell(new Unwatch("conn-0"));
        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.S, "conn-1", sitter));

        assertThat(sitter.nextView().version()).isEqualTo(1);
        assertNothingMore(gone);
    }

    @Test
    void aReloadOfASeatedSessionGetsItsSeatView() throws Exception {
        Recorder first = watch("conn-1", "token-1");
        first.nextView();
        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.E, "conn-1", first));
        first.nextView();

        Recorder second = watch("conn-2", "token-1");
        assertThat(second.nextView().seat()).contains(Seat.E);
    }

    // --- helpers ---------------------------------------------------------------------------------------------

    private static String token(Seat seat) {
        return "token-" + seat;
    }

    private Recorder watch(String connId, String token) {
        Recorder recorder = new Recorder();
        table.tell(new Watch(connId, token, recorder));
        return recorder;
    }

    private TakeSeat takeSeat(String cmdId, String token, String pseudo, Seat seat, String connId, Recorder sink) {
        return new TakeSeat(cmdId, token, pseudo, seat, connId, sink, refusals::incrementAndGet);
    }

    /** Four sessions watching and seated at their seat, every view consumed. */
    private Map<Seat, Recorder> seatFour() throws InterruptedException {
        Map<Seat, Recorder> seats = new EnumMap<>(Seat.class);
        for (Seat seat : Seat.values()) {
            Recorder recorder = watch("conn-" + seat, token(seat));
            recorder.nextView();
            seats.put(seat, recorder);
            table.tell(takeSeat("seat-" + seat, token(seat), "P" + seat, seat, "conn-" + seat, recorder));
            nextViews(seats);
        }
        return seats;
    }

    /** All four say Prêt; returns the views after the last one. */
    private Map<Seat, TableView> readyAll(Map<Seat, Recorder> seats) throws InterruptedException {
        Map<Seat, TableView> views = Map.of();
        for (Seat seat : Seat.values()) {
            table.tell(new SetReady("ready-" + seat, token(seat), seat, seats.get(seat)));
            views = nextViews(seats);
        }
        return views;
    }

    private static Map<Seat, TableView> nextViews(Map<Seat, Recorder> seats) throws InterruptedException {
        Map<Seat, TableView> views = new EnumMap<>(Seat.class);
        for (Map.Entry<Seat, Recorder> entry : seats.entrySet()) {
            TableView view = entry.getValue().nextView();
            assertThat(view.seat()).contains(entry.getKey());
            views.put(entry.getKey(), view);
        }
        return views;
    }

    private static void assertNothingMore(Recorder... recorders) throws InterruptedException {
        Thread.sleep(50);
        for (Recorder recorder : recorders) {
            assertThat(recorder.events).isEmpty();
        }
    }

    /** A sink feeding a queue: views as {@link TableView}, refusals as {@code "cmdId:code"}. */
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

        TableView nextView() throws InterruptedException {
            Object next = events.poll(5, TimeUnit.SECONDS);
            assertThat(next).as("next view").isInstanceOf(TableView.class);
            return (TableView) next;
        }

        /** The last of the next {@code count} views. */
        TableView nextViews(int count) throws InterruptedException {
            TableView view = null;
            for (int i = 0; i < count; i++) {
                view = nextView();
            }
            return view;
        }

        String nextRejected() throws InterruptedException {
            Object next = events.poll(5, TimeUnit.SECONDS);
            assertThat(next).as("next refusal").isInstanceOf(String.class);
            return (String) next;
        }
    }
}
