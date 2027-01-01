package belote.app.lobby;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import belote.adapters.snapshot.JsonTableStateCodec;
import belote.app.ManualClock;
import belote.app.ManualScheduler;
import belote.app.Timing;
import belote.app.store.CounterIncrement;
import belote.app.store.RecordingStore;
import belote.app.lobby.LobbyMessage.ConnectionLost;
import belote.app.lobby.LobbyMessage.CreateTable;
import belote.app.lobby.LobbyMessage.Hello;
import belote.app.lobby.LobbyMessage.TakeSeat;
import belote.app.table.TableActor;
import belote.app.table.TableMessage;
import belote.app.table.TableView;
import belote.app.table.TableViewSink;
import belote.domain.Action;
import belote.domain.Phase;
import belote.domain.PlayerView;
import belote.domain.Seat;

class LobbyActorTest {

    private final ManualClock clock = new ManualClock(1_000_000);
    private final ManualScheduler scheduler = new ManualScheduler(clock);
    private final AtomicInteger tokenCounter = new AtomicInteger();
    private final AtomicInteger tableCounter = new AtomicInteger();
    private final RecordingStore store = new RecordingStore();
    private LobbyActor lobby;

    @BeforeEach
    void start() {
        lobby = new LobbyActor(clock, scheduler, () -> "token-" + tokenCounter.incrementAndGet(),
                () -> "table-" + tableCounter.incrementAndGet(), () -> 7L,
                new LobbyActor.Stores(store, store, new JsonTableStateCodec()));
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
    void createTableSeatsTheCreatorAtNorthAndPublishesTheTableBeforeReplying() throws Exception {
        hello("conn-1", "Camille", null);
        hello("conn-2", "Dominique", null);
        assertThat(lobby.tables().size()).isZero();

        assertThat(createTable("c-1", "token-1")).isEqualTo("created:c-1:table-1");
        assertThat(lobby.tables().find("table-1")).isPresent();
        TableView view = watch(new Recorder(), "conn-1", "token-1", "table-1");
        assertThat(view.seat()).contains(Seat.N);
        assertThat(view.seats().get(Seat.N.ordinal()).pseudo()).contains("Camille");
        assertThat(view.seats().get(Seat.N.ordinal()).ready()).isFalse();

        // One table per session (AD-8): a seated creator cannot create another one.
        assertThat(createTable("c-2", "token-1")).isEqualTo("rejected:c-2:ALREADY_SEATED:table-1");
        assertThat(lobby.tables().size()).isEqualTo(1);
        assertThat(createTable("c-3", "token-2")).isEqualTo("created:c-3:table-2");
        assertThat(lobby.tables().size()).isEqualTo(2);
        assertThat(createTable("c-4", "unknown")).isEqualTo("rejected:c-4:BAD_MESSAGE");
    }

    @Test
    void eachTableCreatedCountsCreatedOnceBeforeTheReply() throws Exception {
        hello("conn-1", "Camille", null);
        hello("conn-2", "Dominique", null);

        assertThat(createTable("c-1", "token-1")).isEqualTo("created:c-1:table-1");
        assertThat(store.count(CounterIncrement.Event.CREATED, CounterIncrement.Kind.REAL)).isEqualTo(1);
        assertThat(createTable("c-2", "token-1")).isEqualTo("rejected:c-2:ALREADY_SEATED:table-1");
        assertThat(createTable("c-3", "token-2")).isEqualTo("created:c-3:table-2");
        assertThat(store.journal()).containsExactly("increment:created/real", "increment:created/real");
    }

    @Test
    void aFailedCreatedIncrementCreatesNoTable() throws Exception {
        hello("conn-1", "Camille", null);
        store.failNextIncrement();

        BlockingQueue<String> replies = new LinkedBlockingQueue<>();
        lobby.tell(new CreateTable("c-1", "token-1", false, new CreateTableReply() {
            @Override
            public void created(String id, String tableId) {
                replies.add("created:" + tableId);
            }

            @Override
            public void rejected(String id, String code) {
                replies.add("rejected:" + code);
            }

            @Override
            public void alreadySeated(String id, String tableId) {
                replies.add("alreadySeated:" + tableId);
            }
        }));
        assertThat(replies.poll(200, TimeUnit.MILLISECONDS)).isNull();
        assertThat(lobby.tables().size()).isZero();
        assertThat(store.count(CounterIncrement.Event.CREATED, CounterIncrement.Kind.REAL)).isZero();

        // The session holds no table: the next creation goes through.
        assertThat(createTable("c-2", "token-1")).isEqualTo("created:c-2:table-2");
        assertThat(store.count(CounterIncrement.Event.CREATED, CounterIncrement.Kind.REAL)).isEqualTo(1);
    }

    @Test
    void aGamePlayedToGameOverCountsCreatedStartedAndFinishedOnceEach() throws Exception {
        Map<Seat, Recorder> seats = new EnumMap<>(Seat.class);
        Map<Seat, String> tokens = new EnumMap<>(Seat.class);
        for (Seat seat : Seat.values()) {
            String token = hello("conn-" + seat, "P" + seat, null).substring("welcome:".length());
            tokens.put(seat, token);
            seats.put(seat, new Recorder());
        }
        assertThat(createTable("c-0", tokens.get(Seat.N))).isEqualTo("created:c-0:table-1");
        TableActor table = lobby.tables().find("table-1").orElseThrow();
        for (Seat seat : Seat.values()) {
            watch(seats.get(seat), "conn-" + seat, tokens.get(seat), "table-1");
        }
        long version = 0;
        for (Seat seat : List.of(Seat.E, Seat.S, Seat.W)) {
            lobby.tell(new TakeSeat("seat-" + seat, tokens.get(seat), "table-1", seat, seats.get(seat)));
            awaitViews(seats, ++version);
        }
        Map<Seat, TableView> views = Map.of();
        for (Seat seat : Seat.values()) {
            table.tell(new TableMessage.SetReady("ready-" + seat, tokens.get(seat), seat, seats.get(seat)));
            views = awaitViews(seats, ++version);
        }

        for (int steps = 0; ; steps++) {
            assertThat(steps).as("steps").isLessThan(5_000);
            Map<Seat, TableView> current = views;
            TableView north = current.get(Seat.N);
            PlayerView game = north.game().orElseThrow();
            if (north.pause().isPresent()) {
                scheduler.advance(north.pause().get().durationMs());
            } else if (game.phase() == Phase.GAME_OVER) {
                break;
            } else if (game.toAct().stream()
                    .noneMatch(seat -> current.get(seat).game().orElseThrow().legalActions().size() == 1)) {
                Seat seat = game.toAct().iterator().next();
                PlayerView own = current.get(seat).game().orElseThrow();
                Action action = own.phase() != Phase.BIDDING ? own.legalActions().getFirst()
                        : own.bids().isEmpty()
                                ? own.legalActions().stream().filter(Action.PlaceBid.class::isInstance).findFirst()
                                        .orElseThrow()
                                : new Action.Pass(seat);
                table.tell(new TableMessage.Play("m-" + steps, tokens.get(seat), seat, action, seats.get(seat)));
            } // else a forced seat: the table plays it on its own
            views = awaitViews(seats, ++version);
        }

        assertThat(store.count(CounterIncrement.Event.CREATED, CounterIncrement.Kind.REAL)).isEqualTo(1);
        assertThat(store.count(CounterIncrement.Event.STARTED, CounterIncrement.Kind.REAL)).isEqualTo(1);
        assertThat(store.count(CounterIncrement.Event.FINISHED, CounterIncrement.Kind.REAL)).isEqualTo(1);
        assertThat(store.totals()).hasSize(3);
        assertThat(store.snapshot("table-1").orElseThrow().version()).isEqualTo(version);
    }

    /** The view of {@code version} from each seat's recorder. */
    private static Map<Seat, TableView> awaitViews(Map<Seat, Recorder> seats, long version)
            throws InterruptedException {
        Map<Seat, TableView> views = new EnumMap<>(Seat.class);
        for (Map.Entry<Seat, Recorder> entry : seats.entrySet()) {
            Object next = entry.getValue().next();
            assertThat(next).as("view %d of %s", version, entry.getKey()).isInstanceOf(TableView.class);
            TableView view = (TableView) next;
            assertThat(view.version()).as("view of %s", entry.getKey()).isEqualTo(version);
            views.put(entry.getKey(), view);
        }
        return views;
    }

    // --- test tables (entry 9) ---------------------------------------------------------------------------

    @Test
    void aTestTableCountsCreatedAsTestAndIsPublishedAsSuch() throws Exception {
        hello("conn-1", "Camille", null);
        hello("conn-2", "Dominique", null);

        assertThat(createTable("c-1", "token-1", true)).isEqualTo("created:c-1:table-1");
        assertThat(createTable("c-2", "token-2")).isEqualTo("created:c-2:table-2");

        assertThat(store.count(CounterIncrement.Event.CREATED, CounterIncrement.Kind.TEST)).isEqualTo(1);
        assertThat(store.count(CounterIncrement.Event.CREATED, CounterIncrement.Kind.REAL)).isEqualTo(1);
        assertThat(lobby.tables().isTest("table-1")).isTrue();
        assertThat(lobby.tables().isTest("table-2")).isFalse();
        TableView view = watch(new Recorder(), "conn-1", "token-1", "table-1");
        assertThat(view.test()).isTrue();
        assertThat(view.seat()).contains(Seat.N);
        assertThat(watch(new Recorder(), "conn-2", "token-2", "table-2").test()).isFalse();
    }

    @Test
    void aSessionSeatedAtItsTestTableTakesMoreSeatsThereButStillHoldsOneTable() throws Exception {
        hello("conn-1", "Camille", null);
        hello("conn-2", "Dominique", null);
        hello("conn-3", "Eve", null);
        createTable("c-1", "token-1", true);
        createTable("c-2", "token-3");
        Recorder camille = new Recorder();
        watch(camille, "conn-1", "token-1", "table-1");

        lobby.tell(new TakeSeat("c-3", "token-1", "table-1", Seat.E, camille));
        assertThat(((TableView) camille.next()).seat()).contains(Seat.N);
        assertThat(((TableView) camille.next()).seat()).contains(Seat.E);

        // Anyone with the link sits at a free seat of a test table, as at a real one, then may take another.
        Recorder dominique = new Recorder();
        watch(dominique, "conn-2", "token-2", "table-1");
        lobby.tell(new TakeSeat("c-4", "token-2", "table-1", Seat.S, dominique));
        assertThat(((TableView) dominique.next()).seat()).contains(Seat.S);
        lobby.tell(new TakeSeat("c-5", "token-2", "table-1", Seat.W, dominique));
        assertThat(((TableView) dominique.next()).seat()).contains(Seat.S);
        assertThat(((TableView) dominique.next()).seat()).contains(Seat.W);

        // A taken seat is refused by the table, and the session stays seated there.
        lobby.tell(new TakeSeat("c-6", "token-1", "table-1", Seat.S, camille));
        assertThat(drainViews(camille)).isEqualTo("c-6:SEAT_TAKEN");
        // Still one table per session (AD-8): elsewhere, ALREADY_SEATED with the test table's id.
        assertThat(createTable("c-7", "token-1")).isEqualTo("rejected:c-7:ALREADY_SEATED:table-1");
        lobby.tell(new TakeSeat("c-8", "token-1", "table-2", Seat.E, camille));
        assertThat(camille.next()).isEqualTo("c-8:ALREADY_SEATED:table-1");
    }

    @Test
    void leavingOneOfSeveralSeatsKeepsTheSessionAtItsTestTableUntilItsLastSeat() throws Exception {
        hello("conn-1", "Camille", null);
        createTable("c-1", "token-1", true);
        TableActor table = lobby.tables().find("table-1").orElseThrow();
        Recorder camille = new Recorder();
        watch(camille, "conn-1", "token-1", "table-1");
        lobby.tell(new TakeSeat("c-2", "token-1", "table-1", Seat.E, camille));
        camille.next();
        camille.next();

        table.tell(new TableMessage.Leave("c-3", "token-1", Seat.E, camille));
        assertThat(((TableView) camille.next()).seat()).contains(Seat.N);
        assertThat(createTable("c-4", "token-1")).isEqualTo("rejected:c-4:ALREADY_SEATED:table-1");

        table.tell(new TableMessage.Leave("c-5", "token-1", Seat.N, camille));
        assertThat(camille.next()).isEqualTo("exit:table-1:LEFT");
        assertThat(createTable("c-6", "token-1")).isEqualTo("created:c-6:table-2");
    }

    /**
     * Leave then sit again at a test table: the release of the left seat may reach the lobby after the new seat is
     * bound. The table tells that bind back ({@code SeatTaken}), so the lobby still knows the session is seated (AD-8).
     */
    @Test
    void aReleaseHandledAfterALaterBindAtTheSameTableKeepsTheSessionSeated() throws Exception {
        hello("conn-1", "Camille", null);
        hello("conn-2", "Dominique", null);
        createTable("c-1", "token-1", true);
        TableActor table = lobby.tables().find("table-1").orElseThrow();
        Recorder dominique = new Recorder();
        watch(dominique, "conn-2", "token-2", "table-1");
        lobby.tell(new TakeSeat("c-2", "token-2", "table-1", Seat.W, dominique));
        assertThat(((TableView) dominique.next()).seat()).contains(Seat.W);

        for (int round = 0; round < 20; round++) {
            Seat from = round % 2 == 0 ? Seat.N : Seat.E;
            Seat to = round % 2 == 0 ? Seat.E : Seat.N;
            Recorder camille = new Recorder();
            table.tell(new TableMessage.Leave("l-" + round, "token-1", from, camille));
            lobby.tell(new TakeSeat("t-" + round, "token-1", "table-1", to, camille));
            Recorder check = new Recorder();
            TableView seen = watch(check, "conn-check-" + round, "token-1", "table-1");
            while (seen.seat().isEmpty()) {
                seen = (TableView) check.next();
            }
            assertThat(seen.seat()).contains(to);
            table.tell(new TableMessage.Unwatch("conn-check-" + round));
            assertThat(createTable("c-x" + round, "token-1"))
                    .as("round %d", round).isEqualTo("rejected:c-x" + round + ":ALREADY_SEATED:table-1");
        }
    }

    /** Skips the views queued on {@code recorder} and returns its next other event. */
    private static Object drainViews(Recorder recorder) throws InterruptedException {
        Object next = recorder.next();
        while (next instanceof TableView) {
            next = recorder.next();
        }
        return next;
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
        hello("conn-2", "Dominique", null);
        hello("conn-3", "Eve", null);
        createTable("c-1", "token-1");
        createTable("c-2", "token-2");
        Recorder sink = new Recorder();
        watch(sink, "conn-3", "token-3", "table-1");

        lobby.tell(new TakeSeat("c-3", "token-3", "table-1", Seat.S, sink));
        TableView view = (TableView) sink.next();
        assertThat(view.seat()).contains(Seat.S);
        assertThat(view.seats().get(Seat.S.ordinal()).pseudo()).contains("Eve");

        // One table per session (AD-8): a second seat here, or a seat at another table, is refused by the lobby.
        lobby.tell(new TakeSeat("c-4", "token-3", "table-1", Seat.E, sink));
        assertThat(sink.next()).isEqualTo("c-4:ALREADY_SEATED:table-1");
        lobby.tell(new TakeSeat("c-5", "token-3", "table-2", Seat.E, sink));
        assertThat(sink.next()).isEqualTo("c-5:ALREADY_SEATED:table-1");
        // The same for a creator, seated from birth.
        Recorder creator = new Recorder();
        lobby.tell(new TakeSeat("c-6", "token-1", "table-1", Seat.W, creator));
        assertThat(creator.next()).isEqualTo("c-6:ALREADY_SEATED:table-1");
        lobby.tell(new TakeSeat("c-7", "token-1", "table-2", Seat.W, creator));
        assertThat(creator.next()).isEqualTo("c-7:ALREADY_SEATED:table-1");
    }

    @Test
    void aSeatRefusedByTheTableReleasesTheReservation() throws Exception {
        hello("conn-1", "Camille", null);
        hello("conn-2", "Dominique", null);
        createTable("c-1", "token-1");
        Recorder second = new Recorder();

        lobby.tell(new TakeSeat("c-2", "token-2", "table-1", Seat.N, second));
        assertThat(second.next()).isEqualTo("c-2:SEAT_TAKEN");

        // The table tells the release to the lobby before it answers, so it is handled before the next command.
        assertThat(createTable("c-3", "token-2")).isEqualTo("created:c-3:table-2");
    }

    @Test
    void leavingReleasesTheSessionWhichMaySitAtAnotherTable() throws Exception {
        hello("conn-1", "Camille", null);
        hello("conn-2", "Dominique", null);
        hello("conn-3", "Eve", null);
        createTable("c-1", "token-1");
        createTable("c-2", "token-2");
        Recorder eve = new Recorder();
        watch(eve, "conn-3", "token-3", "table-1");
        lobby.tell(new TakeSeat("c-3", "token-3", "table-1", Seat.S, eve));
        eve.next();

        lobby.tables().find("table-1").orElseThrow()
                .tell(new TableMessage.Leave("c-4", "token-3", Seat.S, eve));
        assertThat(eve.next()).isEqualTo("exit:table-1:LEFT");
        assertThat(lobby.tables().find("table-1")).as("Camille is still seated").isPresent();

        watch(eve, "conn-3", "token-3", "table-2");
        lobby.tell(new TakeSeat("c-5", "token-3", "table-2", Seat.E, eve));
        assertThat(((TableView) eve.next()).seat()).contains(Seat.E);
    }

    @Test
    void theLastOneLeavingClosesTheTableWhichTheLobbyRemovesAndStops() throws Exception {
        hello("conn-1", "Camille", null);
        hello("conn-2", "Dominique", null);
        createTable("c-1", "token-1");
        TableActor table = lobby.tables().find("table-1").orElseThrow();
        Recorder camille = new Recorder();
        Recorder dominique = new Recorder();
        watch(camille, "conn-1", "token-1", "table-1");
        watch(dominique, "conn-2", "token-2", "table-1");

        table.tell(new TableMessage.Leave("c-2", "token-1", Seat.N, camille));

        assertThat(camille.next()).isEqualTo("exit:table-1:LEFT");
        assertThat(dominique.next()).isEqualTo("exit:table-1:CLOSED");
        assertThat(table.awaitStopped(Duration.ofSeconds(5))).as("the lobby stops the closed table").isTrue();
        assertThat(lobby.tables().find("table-1")).isEmpty();
        assertThat(lobby.tables().size()).isZero();

        lobby.tell(new TakeSeat("c-3", "token-2", "table-1", Seat.S, dominique));
        assertThat(dominique.next()).isEqualTo("c-3:UNKNOWN_TABLE");
        assertThat(createTable("c-4", "token-1")).as("the leaver is free again").isEqualTo("created:c-4:table-2");
    }

    @Test
    void aTableNobodyPlaysIsCancelledRemovedAndReleasesItsFourSessions() throws Exception {
        List<String> pseudos = List.of("Camille", "Dominique", "Eve", "Frank");
        for (int i = 0; i < 4; i++) {
            hello("conn-" + (i + 1), pseudos.get(i), null);
        }
        createTable("c-1", "token-1");
        TableActor table = lobby.tables().find("table-1").orElseThrow();
        List<Recorder> recorders = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Recorder recorder = new Recorder();
            watch(recorder, "conn-" + (i + 1), "token-" + (i + 1), "table-1");
            recorders.add(recorder);
            if (i > 0) {
                lobby.tell(new TakeSeat("s-" + i, "token-" + (i + 1), "table-1", Seat.values()[i], recorder));
                for (Recorder each : recorders) {
                    assertThat(each.next()).isInstanceOf(TableView.class);
                }
            }
        }
        for (int i = 0; i < 4; i++) {
            table.tell(new TableMessage.SetReady("r-" + i, "token-" + (i + 1), Seat.values()[i], recorders.get(i)));
            for (Recorder each : recorders) {
                assertThat(each.next()).isInstanceOf(TableView.class);
            }
        }

        // Nobody acts: each timeout is a view, until the twelfth cancels the game.
        for (int timeouts = 1; timeouts <= 11; timeouts++) {
            scheduler.advance(Timing.TURN_MS);
            for (Recorder each : recorders) {
                assertThat(each.next()).isInstanceOf(TableView.class);
            }
        }
        scheduler.advance(Timing.TURN_MS);

        for (Recorder each : recorders) {
            assertThat(each.next()).isEqualTo("exit:table-1:CANCELLED");
        }
        assertThat(table.awaitStopped(Duration.ofSeconds(5))).as("the lobby stops the cancelled table").isTrue();
        assertThat(lobby.tables().find("table-1")).isEmpty();
        for (int i = 0; i < 4; i++) {
            assertThat(createTable("n-" + i, "token-" + (i + 1))).as("session %d is free again", i + 1)
                    .isEqualTo("created:n-" + i + ":table-" + (i + 2));
        }
    }

    @Test
    void welcomeNamesTheTableOfASeatedSessionOnly() throws Exception {
        hello("conn-1", "Camille", null);
        hello("conn-2", "Dominique", null);
        createTable("c-1", "token-1");

        // A new connection of the seated creator, as after a reload or on a new tab.
        assertThat(hello("conn-3", "Camille", "token-1")).isEqualTo("welcome:token-1@table-1");
        // A session seated nowhere, and a new one, get no table.
        assertThat(hello("conn-4", "Dominique", "token-2")).isEqualTo("welcome:token-2");
        assertThat(hello("conn-5", "Eve", null)).isEqualTo("welcome:token-3");

        // A session that took a seat is named its table too.
        Recorder eve = new Recorder();
        watch(eve, "conn-5", "token-3", "table-1");
        lobby.tell(new TakeSeat("c-2", "token-3", "table-1", Seat.S, eve));
        assertThat(((TableView) eve.next()).seat()).contains(Seat.S);
        assertThat(hello("conn-6", "Eve", "token-3")).isEqualTo("welcome:token-3@table-1");
    }

    @Test
    void welcomeNoLongerNamesATableTheSessionLeft() throws Exception {
        hello("conn-1", "Camille", null);
        hello("conn-2", "Dominique", null);
        createTable("c-1", "token-1");
        Recorder dominique = new Recorder();
        watch(dominique, "conn-2", "token-2", "table-1");
        lobby.tell(new TakeSeat("c-2", "token-2", "table-1", Seat.S, dominique));
        dominique.next();

        lobby.tables().find("table-1").orElseThrow()
                .tell(new TableMessage.Leave("c-3", "token-2", Seat.S, dominique));
        assertThat(dominique.next()).isEqualTo("exit:table-1:LEFT");

        assertThat(hello("conn-3", "Dominique", "token-2")).isEqualTo("welcome:token-2");
    }

    @Test
    void anExpiredSessionBeforeTheGameFreesItsSeatAndItsNextWelcomeNamesNoTable() throws Exception {
        hello("conn-1", "Camille", null);
        hello("conn-2", "Dominique", null);
        createTable("c-1", "token-1");
        TableActor table = lobby.tables().find("table-1").orElseThrow();
        Recorder camille = new Recorder();
        Recorder dominique = new Recorder();
        watch(camille, "conn-1", "token-1", "table-1");
        watch(dominique, "conn-2", "token-2", "table-1");
        lobby.tell(new TakeSeat("c-2", "token-2", "table-1", Seat.S, dominique));
        camille.next();
        dominique.next();
        table.tell(new TableMessage.SetReady("c-3", "token-2", Seat.S, dominique));
        camille.next();
        dominique.next();

        expire("token-1", "conn-1");

        assertThat(camille.next()).isEqualTo("exit:table-1:LEFT");
        TableView seen = (TableView) dominique.next();
        assertThat(seen.seats().get(Seat.N.ordinal()).pseudo()).isEmpty();
        assertThat(seen.seats().get(Seat.S.ordinal()).ready()).as("Dominique keeps her Prêt").isTrue();
        assertThat(lobby.tables().find("table-1")).as("Dominique is still seated").isPresent();
        // The release is queued before the view goes out, so this hello comes after it.
        assertThat(hello("conn-3", "Anyone", "token-1")).isEqualTo("welcome:token-1");
        assertThat(createTable("c-4", "token-1")).isEqualTo("created:c-4:table-2");
    }

    @Test
    void thePseudoOfAnExpiredSessionIsFreedWithItsSeatBeforeTheGame() throws Exception {
        hello("conn-1", "Camille", null);
        hello("conn-2", "Dominique", null);
        createTable("c-1", "token-1");
        Recorder dominique = new Recorder();
        watch(dominique, "conn-2", "token-2", "table-1");
        lobby.tell(new TakeSeat("c-2", "token-2", "table-1", Seat.S, dominique));
        dominique.next();

        expire("token-1", "conn-1");
        assertThat(((TableView) dominique.next()).seats().get(Seat.N.ordinal()).pseudo()).isEmpty();

        assertThat(hello("conn-3", "Camille", null)).isEqualTo("welcome:token-3");
    }

    @Test
    void anExpiryThatEmptiesTheTableClosesItAndTheLobbyRemovesAndStopsIt() throws Exception {
        hello("conn-1", "Camille", null);
        hello("conn-2", "Dominique", null);
        createTable("c-1", "token-1");
        TableActor table = lobby.tables().find("table-1").orElseThrow();
        Recorder camille = new Recorder();
        Recorder dominique = new Recorder();
        watch(camille, "conn-1", "token-1", "table-1");
        watch(dominique, "conn-2", "token-2", "table-1");

        expire("token-1", "conn-1");

        assertThat(camille.next()).isEqualTo("exit:table-1:LEFT");
        assertThat(dominique.next()).isEqualTo("exit:table-1:CLOSED");
        assertThat(table.awaitStopped(Duration.ofSeconds(5))).as("the lobby stops the closed table").isTrue();
        assertThat(lobby.tables().find("table-1")).isEmpty();
        assertThat(hello("conn-3", "Camille", null)).isEqualTo("welcome:token-3");
    }

    @Test
    void anExpiredSessionSeatedNowhereTellsNoTableAndFreesItsPseudoAtOnce() throws Exception {
        hello("conn-1", "Camille", null);
        hello("conn-2", "Dominique", null);
        createTable("c-1", "token-2");
        Recorder camille = new Recorder();
        Recorder dominique = new Recorder();
        watch(camille, "conn-1", "token-1", "table-1");
        watch(dominique, "conn-2", "token-2", "table-1");

        expire("token-1", "conn-1");

        assertThat(hello("conn-3", "Camille", null)).isEqualTo("welcome:token-3");
        // Barrier: anything the lobby told the table during the expiry is queued ahead of this watch.
        watch(new Recorder(), "conn-3", "token-3", "table-1");
        assertThat(camille.events).isEmpty();
        assertThat(dominique.events).isEmpty();
        assertThat(lobby.tables().find("table-1")).isPresent();
    }

    @Test
    void anExpiredSessionDuringTheGameKeepsItsSeatAndItsPseudoUntilItsTokenComesBack() throws Exception {
        List<Recorder> recorders = startAGameOfFour();
        int armed = scheduler.pendingCount();

        // E (Dominique) closes her tab; the game runs on.
        expire("token-2", "conn-2", armed + 1);
        for (Recorder each : recorders) {
            assertThat(each.next()).as("the first chrono ran out within the TTL").isInstanceOf(TableView.class);
        }
        for (int timeouts = 1; timeouts <= 4; timeouts++) {
            scheduler.advance(Timing.TURN_MS);
            for (Recorder each : recorders) {
                assertThat(each.next()).as("auto-play goes on").isInstanceOf(TableView.class);
            }
        }
        assertThat(lobby.tables().find("table-1")).isPresent();

        // Her pseudo stays reserved for her token.
        assertThat(hello("conn-5", "Dominique", null)).isEqualTo("rejected:PSEUDO_TAKEN");
        assertThat(hello("conn-6", " dominique ", "other-token")).isEqualTo("rejected:PSEUDO_TAKEN");

        // She comes back with her token, under another pseudo: her seat is still hers, under her first pseudo.
        assertThat(hello("conn-7", "Zoé", "token-2")).isEqualTo("welcome:token-2@table-1");
        TableView back = watch(new Recorder(), "conn-7", "token-2", "table-1");
        assertThat(back.seat()).contains(Seat.E);
        assertThat(back.game()).isPresent();
        assertThat(back.seats().get(Seat.E.ordinal()).pseudo()).contains("Dominique");

        // The recreated session holds its own pseudo, and the reserved one is free again.
        assertThat(hello("conn-8", "zoé", null)).isEqualTo("rejected:PSEUDO_TAKEN");
        assertThat(hello("conn-9", "Dominique", null)).isEqualTo("welcome:token-5");
    }

    @Test
    void aRefusedReturnDuringTheGameKeepsTheReservationOfItsToken() throws Exception {
        startAGameOfFour();
        int armed = scheduler.pendingCount();
        expire("token-2", "conn-2", armed + 1);

        // Back under a pseudo a live session holds: refused, and her own pseudo stays reserved for her token.
        assertThat(hello("conn-5", "Camille", "token-2")).isEqualTo("rejected:PSEUDO_TAKEN");
        assertThat(hello("conn-6", "Dominique", null)).isEqualTo("rejected:PSEUDO_TAKEN");

        // Back under her own pseudo: the reservation is hers, so she gets her table.
        assertThat(hello("conn-7", "Dominique", "token-2")).isEqualTo("welcome:token-2@table-1");
    }

    /** Four sessions seated N, E, S, W at table-1 and Prêt, every view consumed: the game has started. */
    private List<Recorder> startAGameOfFour() throws InterruptedException {
        List<String> pseudos = List.of("Camille", "Dominique", "Eve", "Frank");
        for (int i = 0; i < 4; i++) {
            hello("conn-" + (i + 1), pseudos.get(i), null);
        }
        createTable("c-1", "token-1");
        TableActor table = lobby.tables().find("table-1").orElseThrow();
        List<Recorder> recorders = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Recorder recorder = new Recorder();
            watch(recorder, "conn-" + (i + 1), "token-" + (i + 1), "table-1");
            recorders.add(recorder);
            if (i > 0) {
                lobby.tell(new TakeSeat("s-" + i, "token-" + (i + 1), "table-1", Seat.values()[i], recorder));
                for (Recorder each : recorders) {
                    assertThat(each.next()).isInstanceOf(TableView.class);
                }
            }
        }
        for (int i = 0; i < 4; i++) {
            table.tell(new TableMessage.SetReady("r-" + i, "token-" + (i + 1), Seat.values()[i], recorders.get(i)));
            for (Recorder each : recorders) {
                assertThat(each.next()).isInstanceOf(TableView.class);
            }
        }
        return recorders;
    }

    /** The only connection of the session closes, and the TTL runs out with no timer armed but its own. */
    private void expire(String token, String connId) throws InterruptedException {
        expire(token, connId, 1);
    }

    /** As {@link #expire(String, String)}, with {@code pending} timers armed once the expiry timer is. */
    private void expire(String token, String connId, int pending) throws InterruptedException {
        lost(token, connId);
        awaitPendingTimers(pending);
        scheduler.advance(Timing.SESSION_TTL_MS);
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

    /**
     * Tells a createTable and waits for its reply: {@code created:<cmdId>:<tableId>}, {@code rejected:<cmdId>:<code>}
     * or {@code rejected:<cmdId>:ALREADY_SEATED:<tableId>}.
     */
    private String createTable(String cmdId, String token) throws InterruptedException {
        return createTable(cmdId, token, false);
    }

    /** {@link #createTable(String, String)} of a test table when {@code test}. */
    private String createTable(String cmdId, String token, boolean test) throws InterruptedException {
        BlockingQueue<String> replies = new LinkedBlockingQueue<>();
        lobby.tell(new CreateTable(cmdId, token, test, new CreateTableReply() {
            @Override
            public void created(String id, String tableId) {
                replies.add("created:" + id + ":" + tableId);
            }

            @Override
            public void rejected(String id, String code) {
                replies.add("rejected:" + id + ":" + code);
            }

            @Override
            public void alreadySeated(String id, String tableId) {
                replies.add("rejected:" + id + ":ALREADY_SEATED:" + tableId);
            }
        }));
        String reply = replies.poll(5, TimeUnit.SECONDS);
        assertThat(reply).as("lobby reply to %s", cmdId).isNotNull();
        return reply;
    }

    /** Makes {@code recorder} a watcher of {@code tableId}, as the adapter does, and returns the view it gets. */
    private TableView watch(Recorder recorder, String connId, String token, String tableId)
            throws InterruptedException {
        lobby.tables().find(tableId).orElseThrow()
                .tell(new TableMessage.Watch(connId, "w-" + connId, token, recorder));
        return (TableView) recorder.next();
    }

    /**
     * A table sink: views as {@link TableView}, refusals as {@code "cmdId:code"} (or
     * {@code "cmdId:ALREADY_SEATED:tableId"}), exits as {@code "exit:id:reason"}.
     */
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

        @Override
        public void alreadySeated(String cmdId, String tableId) {
            events.add(cmdId + ":ALREADY_SEATED:" + tableId);
        }

        @Override
        public void exit(String tableId, String reason) {
            events.add("exit:" + tableId + ":" + reason);
        }

        Object next() throws InterruptedException {
            Object next = events.poll(5, TimeUnit.SECONDS);
            assertThat(next).as("next table event").isNotNull();
            return next;
        }
    }

    /**
     * Tells a hello and waits for its reply, rendered as {@code welcome:<token>}, {@code welcome:<token>@<tableId>}
     * for a session holding a table, or {@code rejected:<code>}.
     */
    private String hello(String connId, String pseudo, String token) throws InterruptedException {
        BlockingQueue<String> replies = new LinkedBlockingQueue<>();
        lobby.tell(new Hello(connId, pseudo, token, List.of(), new HelloReply() {
            @Override
            public void welcome(String sessionToken, String tableId) {
                replies.add("welcome:" + sessionToken + (tableId == null ? "" : "@" + tableId));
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
