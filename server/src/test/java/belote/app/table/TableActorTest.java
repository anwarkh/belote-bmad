package belote.app.table;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import belote.app.ManualClock;
import belote.app.ManualScheduler;
import belote.app.TimerToken;
import belote.app.Timing;
import belote.adapters.snapshot.JsonTableStateCodec;
import belote.app.store.CounterIncrement;
import belote.app.store.RecordingStore;
import belote.app.table.TableMessage.ChangeSeat;
import belote.app.table.TableMessage.DisplayOver;
import belote.app.table.TableMessage.ForcedPlay;
import belote.app.table.TableMessage.Leave;
import belote.app.table.TableMessage.Play;
import belote.app.table.TableMessage.SessionExpired;
import belote.app.table.TableMessage.SetReady;
import belote.app.table.TableMessage.TakeSeat;
import belote.app.table.TableMessage.Timer;
import belote.app.table.TableMessage.TurnTimeout;
import belote.app.table.TableMessage.Unwatch;
import belote.app.table.TableMessage.Watch;
import belote.domain.Action;
import belote.domain.Bid;
import belote.domain.Card;
import belote.domain.Contract;
import belote.domain.Declaration;
import belote.domain.Decision;
import belote.domain.Engine;
import belote.domain.GameState;
import belote.domain.Phase;
import belote.domain.PlayerView;
import belote.domain.Rank;
import belote.domain.Recent;
import belote.domain.Rng;
import belote.domain.Seat;
import belote.domain.Suit;
import belote.domain.Team;

class TableActorTest {

    private static final long SEED = 42L;

    private static final long TURN = Timing.TURN_MS;
    private static final long TRICK_PAUSE = Timing.TRICK_DISPLAY_MS;
    private static final long SCORE_PAUSE = Timing.DEAL_SCORE_DISPLAY_MS;

    private final AtomicInteger refusals = new AtomicInteger();
    /** What the table told the lobby: {@code seatLeft:<token>} and {@code closed}, in order. */
    private final BlockingQueue<String> lobbyEvents = new LinkedBlockingQueue<>();
    /** The tokens the table told the lobby a seat was bound to ({@code seatTaken}), in order. */
    private final List<String> seatsTaken = new CopyOnWriteArrayList<>();
    private final TableEvents events = new TableEvents() {
        @Override
        public void seatTaken(String sessionToken) {
            seatsTaken.add(sessionToken);
        }

        @Override
        public void seatLeft(String sessionToken) {
            journal.add("lobby:seatLeft:" + sessionToken);
            lobbyEvents.add("seatLeft:" + sessionToken);
        }

        @Override
        public void closed() {
            journal.add("lobby:closed");
            lobbyEvents.add("closed");
        }
    };
    private final AtomicInteger seedDraws = new AtomicInteger();
    private final ManualClock clock = new ManualClock();
    private final ManualScheduler scheduler = new ManualScheduler(clock);
    /** The store's calls and the views and exits of every {@link Recorder}, in one order. */
    private final List<String> journal = new CopyOnWriteArrayList<>();
    private final RecordingStore store = new RecordingStore(journal);
    private final JsonTableStateCodec codec = new JsonTableStateCodec();
    /** The seed of the next game: a test may change it before the fourth Prêt. */
    private volatile long seed = SEED;
    private TableActor table;

    @BeforeEach
    void start() {
        table = new TableActor("t-1", events, () -> {
            seedDraws.incrementAndGet();
            return seed;
        }, clock, scheduler, store, codec);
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

        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.S, sitter));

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
        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.S, first));
        first.nextView();
        second.nextView();

        table.tell(takeSeat("c-2", "token-2", "Dominique", Seat.S, second));
        assertThat(second.nextRejected()).isEqualTo("c-2:SEAT_TAKEN");
        table.tell(takeSeat("c-3", "token-1", "Camille", Seat.N, first));
        assertThat(first.nextRejected()).isEqualTo("c-3:ALREADY_SEATED");

        assertThat(refusals).hasValue(2);
        assertNothingMore(first, second);
    }

    @Test
    void readyAndPlayFromAnUnboundSeatAreRefused() throws Exception {
        Recorder sitter = watch("conn-1", "token-1");
        sitter.nextView();
        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.S, sitter));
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
        // A watcher follows before the seats fill: a full table refuses a new one (TABLE_FULL).
        Recorder watcher = watch("conn-w", "token-w");
        Map<Seat, Recorder> seats = seatFour();
        watcher.nextViews(5);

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
    void aWholeDealIsPlayedThroughTheActorUntilTheTrickPause() throws Exception {
        // A watcher follows before the seats fill: a full table refuses a new one (TABLE_FULL).
        Recorder watcher = watch("conn-w", "token-w");
        Map<Seat, Recorder> seats = seatFour();
        watcher.nextViews(5);
        Map<Seat, TableView> views = readyAll(seats);
        watcher.nextViews(4);
        Map<Seat, List<Card>> dealt = new EnumMap<>(Seat.class);
        views.forEach((seat, view) -> dealt.put(seat, view.game().orElseThrow().hand()));

        int moves = 0;
        int autoMoves = 0;
        boolean bidPlaced = false;
        while (views.get(Seat.N).game().orElseThrow().phase() != Phase.DEAL_OVER) {
            assertThat(moves++).as("moves").isLessThan(200);
            PlayerView any = views.get(Seat.N).game().orElseThrow();
            assertThat(views.get(Seat.N).turnRemainingMs()).as("a full chrono per seat to act, clock still")
                    .isEqualTo(fullChrono(any.toAct()));
            if (forcedSeat(views).isPresent()) {
                // The table plays a forced move by itself: no command, no clock advance.
                Seat forced = forcedSeat(views).get();
                long before = views.get(forced).version();
                views = nextViews(seats);
                assertThat(views.get(forced).version()).isEqualTo(before + 1);
                Recent.Move last = views.get(Seat.N).game().orElseThrow().recent().lastMove().orElseThrow();
                assertThat(last.seat()).isEqualTo(forced);
                assertThat(last.auto()).isTrue();
                assertThat(watcher.nextView().game()).isEmpty();
                autoMoves++;
                continue;
            }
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
            assertThat(views.get(seat).game().orElseThrow().recent().lastMove().orElseThrow().auto()).isFalse();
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
        assertThat(autoMoves).as("at least the last trick goes out on its own").isGreaterThanOrEqualTo(3);
        assertThat(clock.nowMillis()).isZero();
        assertThat(scheduler.pendingCount()).as("the display timer only, no chrono in DEAL_OVER").isEqualTo(1);
        views.values().forEach(view -> {
            assertThat(view.turnRemainingMs()).isEmpty();
            assertThat(view.pause()).contains(Pause.TRICK);
        });

        table.tell(new Play("c-end", token(Seat.N), Seat.N, new Action.Pass(Seat.N), seats.get(Seat.N)));
        assertThat(seats.get(Seat.N).nextRejected()).isEqualTo("c-end:PAUSED");
    }

    @Test
    void aCompleteTrickOfOneToSevenHoldsNoPauseAndStaysBesideTheNextTrick() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = playByCommands(seats, readyAll(seats),
                game -> game.phase() == Phase.PLAYING && game.recent().lastTrick().isPresent());

        PlayerView game = views.get(Seat.N).game().orElseThrow();
        assertThat(game.currentTrick()).as("trick 1 complete, trick 2 not led").isEmpty();
        Seat leader = onlySeatToAct(views);
        for (TableView view : views.values()) {
            assertThat(view.pause()).isEmpty();
            assertThat(view.turnRemainingMs()).as("the leader's chrono starts at once").isEqualTo(Map.of(leader, TURN));
        }
        assertThat(scheduler.pendingCount()).isEqualTo(1);
        var lastTrick = game.recent().lastTrick().orElseThrow();
        assertThat(lastTrick.plays()).hasSize(4);

        Action lead = views.get(leader).game().orElseThrow().legalActions().getFirst();
        table.tell(new Play("c-lead", token(leader), leader, lead, seats.get(leader)));
        views = nextViews(seats);
        for (TableView view : views.values()) {
            PlayerView seen = view.game().orElseThrow();
            assertThat(seen.currentTrick().orElseThrow().plays()).hasSize(1);
            assertThat(seen.recent().lastTrick()).as("the last trick beside the trick in progress").contains(lastTrick);
            assertThat(view.pause()).isEmpty();
        }
        assertThat(clock.nowMillis()).isZero();
    }

    @Test
    void theEighthTrickIsShownThenTheDealScoreThenTheNextDealStartsOnItsOwn() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = playDealOut(seats);
        Recorder[] all = seats.values().toArray(Recorder[]::new);
        PlayerView over = views.get(Seat.N).game().orElseThrow();
        long version = views.get(Seat.N).version();
        assertThat(over.phase()).isEqualTo(Phase.DEAL_OVER);
        assertThat(over.recent().lastTrick().orElseThrow().plays()).as("the eighth trick, in full").hasSize(4);
        for (TableView view : views.values()) {
            assertThat(view.version()).isEqualTo(version);
            assertThat(view.pause()).contains(Pause.TRICK);
            assertThat(view.turnRemainingMs()).isEmpty();
        }
        assertThat(scheduler.pendingCount()).isEqualTo(1);

        scheduler.advance(TRICK_PAUSE - 1);
        assertNothingMore(all);
        scheduler.advance(1);
        views = nextViews(seats);
        for (TableView view : views.values()) {
            assertThat(view.version()).isEqualTo(version + 1);
            assertThat(view.pause()).contains(Pause.DEAL_SCORE);
            assertThat(view.turnRemainingMs()).isEmpty();
            assertThat(view.game().orElseThrow().phase()).isEqualTo(Phase.DEAL_OVER);
            assertThat(view.game().orElseThrow().recent().dealResult()).isPresent();
        }
        assertThat(scheduler.pendingCount()).isEqualTo(1);

        scheduler.advance(SCORE_PAUSE - 1);
        assertNothingMore(all);
        scheduler.advance(1);
        views = nextViews(seats);
        Seat dealer = over.dealer().next();
        Seat firstSpeaker = dealer.next();
        for (TableView view : views.values()) {
            PlayerView game = view.game().orElseThrow();
            assertThat(view.version()).isEqualTo(version + 2);
            assertThat(view.pause()).isEmpty();
            assertThat(game.phase()).isEqualTo(Phase.BIDDING);
            assertThat(game.dealer()).isEqualTo(dealer);
            assertThat(game.hand()).hasSize(8);
            assertThat(game.score()).isEqualTo(over.score());
            assertThat(game.toAct()).containsExactly(firstSpeaker);
            assertThat(view.turnRemainingMs()).isEqualTo(Map.of(firstSpeaker, TURN));
        }
        assertThat(scheduler.pendingCount()).isEqualTo(1);
    }

    @Test
    void aMoveDuringAPauseIsRefusedPausedAndChangesNothing() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        playDealOut(seats);
        Recorder north = seats.get(Seat.N);

        table.tell(new Play("c-1", token(Seat.N), Seat.N, new Action.Pass(Seat.N), north));
        assertThat(north.nextRejected()).isEqualTo("c-1:PAUSED");
        scheduler.advance(TRICK_PAUSE);
        nextViews(seats);
        table.tell(new Play("c-2", token(Seat.N), Seat.N, new Action.PlayCard(Seat.N, new Card(Rank.ACE, Suit.SPADES)),
                north));
        assertThat(north.nextRejected()).isEqualTo("c-2:PAUSED");
        assertNothingMore(seats.values().toArray(Recorder[]::new));
    }

    @Test
    void aStaleDisplayTimerIsIgnoredAndNoChronoNorForcedPlayRunsDuringAPause() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = playDealOut(seats);
        Recorder[] all = seats.values().toArray(Recorder[]::new);
        long version = views.get(Seat.N).version();

        table.tell(new DisplayOver(new TimerToken<>(version - 1, Timer.DISPLAY)));
        table.tell(new TurnTimeout(Seat.N, new TimerToken<>(version, Timer.TURN)));
        table.tell(new ForcedPlay(new TimerToken<>(version, Timer.FORCED)));
        assertNothingMore(all);

        scheduler.advance(TRICK_PAUSE);
        assertThat(nextViews(seats).get(Seat.N).pause()).contains(Pause.DEAL_SCORE);
        table.tell(new DisplayOver(new TimerToken<>(version, Timer.DISPLAY))); // the trick pause's, stale now
        assertNothingMore(all);

        scheduler.advance(SCORE_PAUSE - 1);
        assertNothingMore(all);
        scheduler.advance(1);
        assertThat(nextViews(seats).get(Seat.N).game().orElseThrow().phase()).isEqualTo(Phase.BIDDING);
    }

    @Test
    void forcedMovesWaitForTheNextDealThenGoOutAtOnce() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        playDealOut(seats);
        assertNothingMore(seats.values().toArray(Recorder[]::new));
        scheduler.advance(TRICK_PAUSE);
        nextViews(seats);
        scheduler.advance(SCORE_PAUSE);
        Map<Seat, TableView> views = nextViews(seats);
        long dealStart = clock.nowMillis();
        Seat first = onlySeatToAct(views);

        table.tell(new Play("c-capot", token(first), first, new Action.PlaceBid(first, Bid.CAPOT, Suit.CLUBS),
                seats.get(first)));
        nextViews(seats);
        Seat passer = first;
        for (int i = 0; i < 3; i++) {
            passer = passer.next();
            Recent.Move last = nextViews(seats).get(Seat.N).game().orElseThrow().recent().lastMove().orElseThrow();
            assertThat(last).isEqualTo(new Recent.Move(passer, new Action.Pass(passer), true));
        }
        assertThat(clock.nowMillis()).isEqualTo(dealStart);
    }

    @Test
    void aWholeGameIsPlayedByTheTableUntilGameOverAfterBothPauses() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);
        Recorder[] all = seats.values().toArray(Recorder[]::new);
        int deals = 0;
        List<Pause> gameOverPauses = new java.util.ArrayList<>();
        for (int steps = 0; !isOverWithoutPause(views); steps++) {
            assertThat(steps).as("steps").isLessThan(10_000);
            TableView north = views.get(Seat.N);
            if (north.game().orElseThrow().phase() == Phase.GAME_OVER) {
                gameOverPauses.add(north.pause().orElseThrow());
            }
            if (north.pause().isPresent()) {
                // AD-5: each pause lasts exactly its Timing duration, no chrono meanwhile.
                assertThat(north.turnRemainingMs()).isEmpty();
                assertThat(scheduler.pendingCount()).isEqualTo(1);
                long duration = north.pause().get() == Pause.TRICK ? TRICK_PAUSE : SCORE_PAUSE;
                deals += north.pause().get() == Pause.TRICK ? 1 : 0;
                if (deals <= 2) {
                    scheduler.advance(duration - 1);
                    assertNothingMore(all);
                    scheduler.advance(1);
                    views = nextViews(seats);
                    continue;
                }
            }
            views = tableStep(seats, views);
        }

        PlayerView game = views.get(Seat.N).game().orElseThrow();
        Team winner = game.score().ns() > game.score().ew() ? Team.NS : Team.EW;
        assertThat(game.score().of(winner)).isGreaterThanOrEqualTo(GameState.TARGET);
        assertThat(deals).isGreaterThan(1);
        assertThat(gameOverPauses).as("the winning deal's pauses").containsExactly(Pause.TRICK, Pause.DEAL_SCORE);
        assertThat(scheduler.pendingCount()).as("no timer, no next deal").isZero();
        assertThat(views.get(Seat.N).turnRemainingMs()).isEmpty();
        assertNothingMore(all);

        table.tell(new Play("c-end", token(Seat.N), Seat.N, new Action.Pass(Seat.N), seats.get(Seat.N)));
        assertThat(seats.get(Seat.N).nextRejected()).isEqualTo("c-end:GAME_OVER");

        // AD-10: the game counts started once and finished once; the snapshot of the end is the GAME_OVER state.
        assertThat(store.count(CounterIncrement.Event.STARTED, CounterIncrement.Kind.REAL)).isEqualTo(1);
        assertThat(store.count(CounterIncrement.Event.FINISHED, CounterIncrement.Kind.REAL)).isEqualTo(1);
        List<String> saves = journal.stream().filter(e -> e.startsWith("save:")).toList();
        assertThat(saves.stream().filter(e -> e.endsWith(":started/real"))).hasSize(1);
        String finished = saves.stream().filter(e -> e.endsWith(":finished/real")).findFirst().orElseThrow();
        assertThat(saves.stream().filter(e -> e.endsWith(":finished/real"))).hasSize(1);
        long finishedAt = Long.parseLong(finished.split(":")[2]);
        assertThat(saves.getLast()).as("the later changes count nothing").isEqualTo("save:t-1:" + views.get(Seat.N)
                .version());
        assertThat(finishedAt).isLessThan(views.get(Seat.N).version());
        TableState last = codec.decode(store.snapshot("t-1").orElseThrow().payload());
        assertThat(last.version()).isEqualTo(views.get(Seat.N).version());
        assertThat(last.game().orElseThrow().phase()).isEqualTo(Phase.GAME_OVER);
        assertThat(last.pause()).isEmpty();
    }

    @Test
    void anExactTieAtOrAbove1000IsDealtOnceMoreLikeAnyOtherDeal() throws Exception {
        seed = TieFinder.find();
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);
        for (int steps = 0; ; steps++) {
            assertThat(steps).as("steps").isLessThan(10_000);
            PlayerView game = views.get(Seat.N).game().orElseThrow();
            if (game.phase() == Phase.DEAL_OVER && game.score().ns() == game.score().ew()
                    && game.score().ns() >= GameState.TARGET) {
                break;
            }
            assertThat(game.phase()).isNotEqualTo(Phase.GAME_OVER);
            views = tableStep(seats, views);
        }
        GameState.Score tie = views.get(Seat.N).game().orElseThrow().score();
        assertThat(tie.ns()).isGreaterThanOrEqualTo(GameState.TARGET);

        scheduler.advance(TRICK_PAUSE);
        nextViews(seats);
        scheduler.advance(SCORE_PAUSE);
        PlayerView next = nextViews(seats).get(Seat.N).game().orElseThrow();
        assertThat(next.phase()).isEqualTo(Phase.BIDDING);
        assertThat(next.score()).isEqualTo(tie);
    }

    @Test
    void anUnwatchedConnectionGetsNoMoreViews() throws Exception {
        Recorder gone = watch("conn-0", "token-0");
        Recorder sitter = watch("conn-1", "token-1");
        gone.nextView();
        sitter.nextView();

        table.tell(new Unwatch("conn-0"));
        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.S, sitter));

        assertThat(sitter.nextView().version()).isEqualTo(1);
        assertNothingMore(gone);
    }

    @Test
    void aReloadOfASeatedSessionGetsItsSeatView() throws Exception {
        Recorder first = watch("conn-1", "token-1");
        first.nextView();
        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.E, first));
        first.nextView();

        Recorder second = watch("conn-2", "token-1");
        assertThat(second.nextView().seat()).contains(Seat.E);
    }

    @Test
    void aSeatThatNeverActsIsPlayedAt15sAndEverySeatSeesTheMoveMarkedAuto() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);
        Seat first = onlySeatToAct(views);
        views.values().forEach(view -> assertThat(view.turnRemainingMs()).isEqualTo(Map.of(first, TURN)));
        assertThat(scheduler.pendingCount()).isEqualTo(1);
        long before = views.get(first).version();

        scheduler.advance(TURN - 1);
        assertNothingMore(seats.values().toArray(Recorder[]::new));
        scheduler.advance(1);

        views = nextViews(seats);
        for (TableView view : views.values()) {
            assertThat(view.version()).isEqualTo(before + 1);
            Recent.Move last = view.game().orElseThrow().recent().lastMove().orElseThrow();
            assertThat(last).isEqualTo(new Recent.Move(first, new Action.Pass(first), true));
            assertThat(view.turnRemainingMs()).as("the next seat's fresh chrono").isEqualTo(Map.of(first.next(), TURN));
        }
    }

    @Test
    void aTimerMadeStaleByAMoveIsIgnored() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);
        Seat first = onlySeatToAct(views);
        Recorder[] all = seats.values().toArray(Recorder[]::new);

        scheduler.advance(10_000);
        table.tell(new Play("c-1", token(first), first, new Action.Pass(first), seats.get(first)));
        views = nextViews(seats);
        long version = views.get(first).version();
        assertThat(views.get(first).turnRemainingMs()).isEqualTo(Map.of(first.next(), TURN));

        scheduler.advance(5_000); // the first seat's old deadline
        table.tell(new TurnTimeout(first.next(), new TimerToken<>(version - 1, Timer.TURN)));
        table.tell(new TurnTimeout(first, new TimerToken<>(version - 1, Timer.TURN)));
        table.tell(new ForcedPlay(new TimerToken<>(version - 1, Timer.FORCED)));
        assertNothingMore(all);

        scheduler.advance(TURN - 5_000 - 1);
        assertNothingMore(all);
        scheduler.advance(1);
        Recent.Move last = nextViews(seats).get(first).game().orElseThrow().recent().lastMove().orElseThrow();
        assertThat(last).isEqualTo(new Recent.Move(first.next(), new Action.Pass(first.next()), true));
    }

    @Test
    void theForcedPassesAfterACapotGoOutAtOnce() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);
        Seat first = onlySeatToAct(views);

        table.tell(new Play("c-1", token(first), first, new Action.PlaceBid(first, Bid.CAPOT, Suit.HEARTS),
                seats.get(first)));
        nextViews(seats);
        Seat passer = first;
        for (int i = 0; i < 3; i++) {
            passer = passer.next();
            views = nextViews(seats);
            Recent.Move last = views.get(Seat.N).game().orElseThrow().recent().lastMove().orElseThrow();
            assertThat(last).isEqualTo(new Recent.Move(passer, new Action.Pass(passer), true));
        }

        PlayerView game = views.get(Seat.N).game().orElseThrow();
        assertThat(game.phase()).isEqualTo(Phase.PLAYING);
        assertThat(game.contract().orElseThrow().value()).isEqualTo(Bid.CAPOT);
        assertThat(clock.nowMillis()).as("no chrono waited for").isZero();
        assertThat(views.get(Seat.N).turnRemainingMs()).isEqualTo(fullChrono(game.toAct()));
        assertNothingMore(seats.values().toArray(Recorder[]::new));
    }

    @Test
    void anOlderForcedPlayIsIgnoredWhileASeatIsForcedAndAHumanCommandQueuedFirstWins() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);
        Seat first = onlySeatToAct(views);
        Seat second = first.next();
        Seat third = second.next();
        Seat fourth = third.next();
        long before = views.get(first).version();

        // Hold the actor inside a Watch, so every message below is queued before the table's own ForcedPlays.
        CountDownLatch release = new CountDownLatch(1);
        // The table is full: the blocking watcher is one of its seated sessions, so it is not refused TABLE_FULL.
        table.tell(new Watch("conn-block", "w-block", token(Seat.N), new TableViewSink() {
            @Override
            public void view(TableView view) {
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            @Override
            public void rejected(String cmdId, String code) {
            }

            @Override
            public void exit(String tableId, String reason) {
            }
        }));
        table.tell(new Play("c-1", token(first), first, new Action.PlaceBid(first, Bid.CAPOT, Suit.HEARTS),
                seats.get(first)));
        table.tell(new Play("c-2", token(second), second, new Action.Pass(second), seats.get(second)));
        // When it is handled, the third seat is forced at the current version: this older one must do nothing.
        table.tell(new ForcedPlay(new TimerToken<>(before, Timer.FORCED)));
        table.tell(new Play("c-3", token(third), third, new Action.Pass(third), seats.get(third)));
        release.countDown();

        nextViews(seats); // the capot
        for (Seat human : List.of(second, third)) {
            Recent.Move last = nextViews(seats).get(Seat.N).game().orElseThrow().recent().lastMove().orElseThrow();
            assertThat(last).isEqualTo(new Recent.Move(human, new Action.Pass(human), false));
        }
        views = nextViews(seats);
        assertThat(views.get(Seat.N).game().orElseThrow().recent().lastMove().orElseThrow())
                .isEqualTo(new Recent.Move(fourth, new Action.Pass(fourth), true));
        assertThat(views.get(Seat.N).version()).isEqualTo(before + 4);
        assertThat(views.get(Seat.N).game().orElseThrow().phase()).isEqualTo(Phase.PLAYING);
        assertNothingMore(seats.values().toArray(Recorder[]::new));
    }

    @Test
    void aSingleLegalCardIsPlayedAtOnceWithoutWaitingForTheChrono() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);
        Seat first = onlySeatToAct(views);
        table.tell(new Play("c-0", token(first), first, new Action.PlaceBid(first, Bid.MIN_VALUE, Suit.SPADES),
                seats.get(first)));
        views = nextViews(seats);

        int moves = 0;
        while (true) {
            assertThat(moves++).as("moves").isLessThan(100);
            Optional<Seat> forced = forcedSeat(views);
            if (forced.isPresent()) {
                PlayerView before = views.get(forced.get()).game().orElseThrow();
                views = nextViews(seats);
                Recent.Move last = views.get(Seat.N).game().orElseThrow().recent().lastMove().orElseThrow();
                assertThat(last.seat()).isEqualTo(forced.get());
                assertThat(last.auto()).isTrue();
                if (before.phase() == Phase.PLAYING) {
                    assertThat(last.action()).isEqualTo(before.legalActions().getFirst());
                    break;
                }
                continue;
            }
            Seat seat = onlySeatToAct(views);
            PlayerView game = views.get(seat).game().orElseThrow();
            Action action = game.phase() == Phase.BIDDING ? new Action.Pass(seat) : game.legalActions().getFirst();
            table.tell(new Play("c-" + moves, token(seat), seat, action, seats.get(seat)));
            views = nextViews(seats);
        }
        assertThat(clock.nowMillis()).isZero();
    }

    @Test
    void aLoneTrumpKingOrQueenWithItsDeclarationOpenIsNotForcedAndKeepsTheChrono() throws Exception {
        BeloteKeeper keeper = null;
        for (long candidate = 1; candidate < 2_000 && keeper == null; candidate++) {
            keeper = BeloteKeeper.find(candidate);
        }
        assertThat(keeper).as("a seed leading to the belote exception").isNotNull();
        seed = keeper.seed;
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);

        PlayerView held;
        int moves = 0;
        while (true) {
            assertThat(moves++).as("moves").isLessThan(100);
            if (forcedSeat(views).isPresent()) {
                views = nextViews(seats);
                continue;
            }
            Seat seat = onlySeatToAct(views);
            PlayerView game = views.get(seat).game().orElseThrow();
            if (keeper.reached(game)) {
                held = game;
                break;
            }
            table.tell(new Play("c-" + moves, token(seat), seat, keeper.choose(game), seats.get(seat)));
            views = nextViews(seats);
        }

        Card last = held.hand().getFirst();
        assertThat(last.suit()).isEqualTo(keeper.trump);
        assertThat(held.legalActions()).hasSize(2);
        assertNothingMore(seats.values().toArray(Recorder[]::new));
        assertThat(views.get(keeper.holder).turnRemainingMs()).containsEntry(keeper.holder, TURN);

        scheduler.advance(TURN);
        Recent.Move move = nextViews(seats).get(Seat.N).game().orElseThrow().recent().lastMove().orElseThrow();
        assertThat(move).isEqualTo(new Recent.Move(keeper.holder, new Action.PlayCard(keeper.holder, last), true));
    }

    @Test
    void bothDoubledSeatsHaveTheirOwnChronoAndThePartnerKeepsItsRemainingTime() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);
        Seat taker = onlySeatToAct(views);
        Seat doubler = taker.next();
        table.tell(new Play("c-1", token(taker), taker, new Action.PlaceBid(taker, Bid.MIN_VALUE, Suit.HEARTS),
                seats.get(taker)));
        nextViews(seats);
        table.tell(new Play("c-2", token(doubler), doubler, new Action.Double(doubler), seats.get(doubler)));
        views = nextViews(seats);
        assertThat(views.get(taker).game().orElseThrow().toAct()).containsExactlyInAnyOrder(taker, taker.partner());
        assertThat(views.get(taker).turnRemainingMs()).isEqualTo(Map.of(taker, TURN, taker.partner(), TURN));
        assertThat(scheduler.pendingCount()).isEqualTo(2);

        scheduler.advance(5_000);
        table.tell(new Play("c-3", token(taker), taker, new Action.Pass(taker), seats.get(taker)));
        views = nextViews(seats);
        assertThat(views.get(taker).turnRemainingMs()).isEqualTo(Map.of(taker.partner(), TURN - 5_000));

        scheduler.advance(TURN - 5_000 - 1);
        assertNothingMore(seats.values().toArray(Recorder[]::new));
        scheduler.advance(1);
        views = nextViews(seats);
        PlayerView game = views.get(Seat.N).game().orElseThrow();
        assertThat(game.recent().lastMove().orElseThrow())
                .isEqualTo(new Recent.Move(taker.partner(), new Action.Pass(taker.partner()), true));
        assertThat(game.phase()).isEqualTo(Phase.PLAYING);
        assertThat(game.contract().orElseThrow().level()).isEqualTo(Contract.Level.DOUBLED);
    }

    @Test
    void bothDoubledSeatsTimeOutEachOnItsOwnChrono() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);
        Seat taker = onlySeatToAct(views);
        Seat doubler = taker.next();
        table.tell(new Play("c-1", token(taker), taker, new Action.PlaceBid(taker, Bid.MIN_VALUE, Suit.HEARTS),
                seats.get(taker)));
        nextViews(seats);
        table.tell(new Play("c-2", token(doubler), doubler, new Action.Double(doubler), seats.get(doubler)));
        nextViews(seats);

        scheduler.advance(TURN);
        views = nextViews(seats);
        Seat firstOut = views.get(Seat.N).game().orElseThrow().recent().lastMove().orElseThrow().seat();
        Seat other = firstOut == taker ? taker.partner() : taker;
        assertThat(views.get(Seat.N).turnRemainingMs()).as("the other doubled seat's chrono ran out too")
                .isEqualTo(Map.of(other, 0L));
        scheduler.advance(0); // its timer, re-armed at the new version with no time left
        views = nextViews(seats);
        PlayerView game = views.get(Seat.N).game().orElseThrow();
        assertThat(game.recent().lastMove().orElseThrow()).isEqualTo(new Recent.Move(other, new Action.Pass(other), true));
        assertThat(game.contract().orElseThrow().level()).isEqualTo(Contract.Level.DOUBLED);
    }

    @Test
    void aDoubledThenRedoubledDealReachesTheRedoubledContractAndEverySeatSeesIt() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);
        Seat taker = onlySeatToAct(views);
        Seat doubler = taker.next();
        table.tell(new Play("c-1", token(taker), taker, new Action.PlaceBid(taker, Bid.MIN_VALUE, Suit.HEARTS),
                seats.get(taker)));
        views = nextViews(seats);
        assertThat(views.get(doubler).game().orElseThrow().legalActions()).contains(new Action.Double(doubler));
        table.tell(new Play("c-2", token(doubler), doubler, new Action.Double(doubler), seats.get(doubler)));
        views = nextViews(seats);
        for (TableView view : views.values()) {
            assertThat(view.game().orElseThrow().doubler()).contains(doubler);
        }
        Seat redoubler = taker.partner();
        assertThat(views.get(redoubler).game().orElseThrow().legalActions())
                .containsExactly(new Action.Pass(redoubler), new Action.Redouble(redoubler));

        table.tell(new Play("c-3", token(redoubler), redoubler, new Action.Redouble(redoubler),
                seats.get(redoubler)));
        views = nextViews(seats);
        for (TableView view : views.values()) {
            PlayerView game = view.game().orElseThrow();
            assertThat(game.phase()).isEqualTo(Phase.PLAYING);
            assertThat(game.contract()).contains(new Contract(taker, Bid.MIN_VALUE, Suit.HEARTS,
                    Contract.Level.REDOUBLED));
            assertThat(game.recent().lastMove()).contains(new Recent.Move(redoubler, new Action.Redouble(redoubler),
                    false));
        }
    }

    @Test
    void fourPassesByTimeoutRedealAndStartTheNewFirstSpeakersChrono() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);
        Seat dealer = views.get(Seat.N).game().orElseThrow().dealer();

        for (int i = 0; i < 4; i++) {
            scheduler.advance(TURN);
            views = nextViews(seats);
        }

        PlayerView game = views.get(Seat.N).game().orElseThrow();
        assertThat(game.phase()).isEqualTo(Phase.BIDDING);
        assertThat(game.dealer()).isEqualTo(dealer.next());
        assertThat(game.bids()).isEmpty();
        assertThat(game.hand()).hasSize(8);
        assertThat(game.toAct()).containsExactly(dealer.next().next());
        assertThat(views.get(Seat.N).turnRemainingMs()).isEqualTo(Map.of(dealer.next().next(), TURN));
        assertThat(scheduler.pendingCount()).isEqualTo(1);
    }

    @Test
    void aTableNobodyPlaysIsCancelledAtTheTwelfthTimeoutAndNotBefore() throws Exception {
        Recorder watcher = watch("conn-w", "token-w");
        Map<Seat, Recorder> seats = seatFour();
        watcher.nextViews(5);
        Map<Seat, TableView> views = readyAll(seats);
        watcher.nextViews(4);
        Seat dealer = views.get(Seat.N).game().orElseThrow().dealer();

        // Four passes by timeout redeal: every seat counts one more after each deal, 1 → 2 → 3.
        for (int timeouts = 1; timeouts <= 11; timeouts++) {
            scheduler.advance(TURN);
            views = nextViews(seats);
            watcher.nextView();
        }
        PlayerView game = views.get(Seat.N).game().orElseThrow();
        assertThat(game.phase()).isEqualTo(Phase.BIDDING);
        assertThat(game.dealer()).as("the third deal dealt").isEqualTo(dealer.next().next());
        assertThat(lobbyEvents).isEmpty();

        scheduler.advance(TURN);

        // The move that made the fourth seat absent is not shown: every connection goes home at once.
        for (Recorder recorder : seats.values()) {
            assertThat(recorder.events.poll(5, TimeUnit.SECONDS)).isEqualTo("exit:t-1:CANCELLED");
        }
        assertThat(watcher.events.poll(5, TimeUnit.SECONDS)).isEqualTo("exit:t-1:CANCELLED");
        for (Seat seat : Seat.values()) {
            assertThat(lobbyEvents.poll(5, TimeUnit.SECONDS)).isEqualTo("seatLeft:" + token(seat));
        }
        assertThat(lobbyEvents.poll(5, TimeUnit.SECONDS)).isEqualTo("closed");
        assertThat(scheduler.pendingCount()).as("no timer left").isZero();
        // The snapshot is gone before anybody is told, and a cancelled game is not finished.
        assertThat(store.snapshot("t-1")).isEmpty();
        assertThat(store.count(CounterIncrement.Event.FINISHED, CounterIncrement.Kind.REAL)).isZero();
        assertThat(store.count(CounterIncrement.Event.STARTED, CounterIncrement.Kind.REAL)).isEqualTo(1);
        int deleted = journal.indexOf("delete:t-1");
        assertThat(deleted).isPositive();
        assertThat(journal.subList(deleted + 1, journal.size())).noneMatch(e -> e.startsWith("save:"));
        assertThat(journal.subList(0, deleted)).noneMatch(e -> e.startsWith("exit:") || e.startsWith("lobby:"));

        Recorder late = new Recorder();
        table.tell(new Watch("conn-n2", "c-1", token(Seat.N), late));
        assertThat(late.nextRejected()).isEqualTo("c-1:UNKNOWN_TABLE");
        table.tell(new Play("c-2", token(Seat.N), Seat.N, new Action.Pass(Seat.N), late));
        assertThat(late.nextRejected()).isEqualTo("c-2:UNKNOWN_TABLE");
        assertNothingMore(watcher, late);
        assertNothingMore(seats.values().toArray(Recorder[]::new));
        assertThat(lobbyEvents).isEmpty();
    }

    @Test
    void aMoveOfThePlayerResetsItsCountAndDelaysTheCancellation() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);
        for (int timeouts = 1; timeouts <= 11; timeouts++) {
            scheduler.advance(TURN);
            views = nextViews(seats);
        }

        // The last seat, at two, passes on its own: it counts zero, the three others three.
        Seat last = onlySeatToAct(views);
        Seat dealer = views.get(Seat.N).game().orElseThrow().dealer();
        table.tell(new Play("c-1", token(last), last, new Action.Pass(last), seats.get(last)));
        views = nextViews(seats);
        assertThat(views.get(Seat.N).game().orElseThrow().dealer()).as("its pass redealt").isEqualTo(dealer.next());

        // Two more deals of timeouts bring it to two; the first timeout of the deal after brings it to three.
        for (int timeouts = 1; timeouts <= 8; timeouts++) {
            scheduler.advance(TURN);
            views = nextViews(seats);
        }
        assertThat(onlySeatToAct(views)).isEqualTo(last);
        assertThat(lobbyEvents).isEmpty();

        scheduler.advance(TURN);
        for (Recorder recorder : seats.values()) {
            assertThat(recorder.events.poll(5, TimeUnit.SECONDS)).isEqualTo("exit:t-1:CANCELLED");
        }
        for (Seat seat : Seat.values()) {
            assertThat(lobbyEvents.poll(5, TimeUnit.SECONDS)).isEqualTo("seatLeft:" + token(seat));
        }
        assertThat(lobbyEvents.poll(5, TimeUnit.SECONDS)).isEqualTo("closed");
    }

    @Test
    void threeAbsentSeatsDoNotCancelWhileTheFourthKeepsPlaying() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);
        Seat player = Seat.N;

        // Six deals of passes: the three others time out six times each, North passes on its own.
        for (int moves = 0; moves < 24; moves++) {
            Seat seat = onlySeatToAct(views);
            if (seat == player) {
                table.tell(new Play("p-" + moves, token(seat), seat, new Action.Pass(seat), seats.get(seat)));
            } else {
                scheduler.advance(TURN);
            }
            views = nextViews(seats);
        }

        assertThat(views.get(Seat.N).game().orElseThrow().phase()).isEqualTo(Phase.BIDDING);
        assertThat(lobbyEvents).isEmpty();
        assertThat(scheduler.pendingCount()).isEqualTo(1);
    }

    // --- helpers ---------------------------------------------------------------------------------------------

    private static boolean isOverWithoutPause(Map<Seat, TableView> views) {
        return views.get(Seat.N).game().orElseThrow().phase() == Phase.GAME_OVER && views.get(Seat.N).pause().isEmpty();
    }

    /** From the start of the game, plays the first deal by commands until its trick pause. */
    private Map<Seat, TableView> playDealOut(Map<Seat, Recorder> seats) throws InterruptedException {
        return playByCommands(seats, readyAll(seats), game -> game.phase() == Phase.DEAL_OVER);
    }

    /**
     * Plays by commands until {@code stop} holds on North's game: the first speaker bids the first legal bid, the
     * others pass, each card is the first legal one; forced moves go out on their own. The clock never moves.
     */
    private Map<Seat, TableView> playByCommands(Map<Seat, Recorder> seats, Map<Seat, TableView> views,
            Predicate<PlayerView> stop) throws InterruptedException {
        for (int moves = 0; !stop.test(views.get(Seat.N).game().orElseThrow()); moves++) {
            assertThat(moves).as("moves").isLessThan(200);
            if (forcedSeat(views).isPresent()) {
                views = nextViews(seats);
                continue;
            }
            Seat seat = onlySeatToAct(views);
            PlayerView game = views.get(seat).game().orElseThrow();
            Action action = game.phase() != Phase.BIDDING ? game.legalActions().getFirst()
                    : game.bids().isEmpty() ? firstBid(game) : new Action.Pass(seat);
            table.tell(new Play("m-" + moves, token(seat), seat, action, seats.get(seat)));
            views = nextViews(seats);
        }
        return views;
    }

    /**
     * One step of a game left to the table, as {@link TieFinder} replays it: a pause runs out, a forced move goes out,
     * a seat moves by command ({@link #commandOf}), or the seat to act runs out of time. North keeps playing so the
     * table, never left by all four, is not cancelled (FR-47).
     */
    private Map<Seat, TableView> tableStep(Map<Seat, Recorder> seats, Map<Seat, TableView> views)
            throws InterruptedException {
        TableView north = views.get(Seat.N);
        if (north.pause().isPresent()) {
            scheduler.advance(north.pause().get().durationMs());
            return nextViews(seats);
        }
        if (forcedSeat(views).isPresent()) {
            return nextViews(seats);
        }
        Seat seat = onlySeatToAct(views);
        Optional<Action> command = commandOf(seat, views.get(seat).game().orElseThrow());
        if (command.isPresent()) {
            table.tell(new Play("step-" + views.get(seat).version(), token(seat), seat, command.get(),
                    seats.get(seat)));
        } else {
            scheduler.advance(TURN);
        }
        return nextViews(seats);
    }

    /**
     * The move {@code seat} makes by command in a game left to the table, if any: the first speaker of a deal bids its
     * first legal bid; North passes the bidding otherwise and plays its first legal action. Every other move is a
     * timeout.
     */
    private static Optional<Action> commandOf(Seat seat, PlayerView game) {
        if (game.phase() == Phase.BIDDING && game.bids().isEmpty()) {
            return Optional.of(firstBid(game));
        }
        if (seat != Seat.N) {
            return Optional.empty();
        }
        return Optional.of(game.phase() == Phase.BIDDING ? new Action.Pass(seat) : game.legalActions().getFirst());
    }

    private static Action firstBid(PlayerView game) {
        return game.legalActions().stream().filter(Action.PlaceBid.class::isInstance).findFirst().orElseThrow();
    }

    /**
     * Finds a game seed whose game, left to the table as {@link #tableStep} plays it, ends a deal on an exact tie at
     * or above 1000 (FR-16): the engine then leaves the deal in {@code DEAL_OVER}, so one more deal is played.
     */
    private static final class TieFinder {

        static long find() {
            for (long candidate = 1; candidate < 5_000; candidate++) {
                if (endsADealOnATie(candidate)) {
                    return candidate;
                }
            }
            throw new AssertionError("no seed leads to an exact tie at or above 1000");
        }

        private static boolean endsADealOnATie(long seed) {
            GameState state = Engine.newGame(seed);
            for (int moves = 0; moves < 10_000 && state.phase() != Phase.GAME_OVER; moves++) {
                if (state.phase() == Phase.DEAL_OVER) {
                    if (state.score().ns() == state.score().ew() && state.score().ns() >= GameState.TARGET) {
                        return true;
                    }
                    state = Engine.nextDeal(state, Rng.of(state.dealSeed(), state.rngCounter())).state();
                    continue;
                }
                Optional<Seat> forced = Engine.forcedSeat(state);
                Seat seat = state.toAct().iterator().next();
                Action action = forced.isPresent() ? new Action.AutoPlay(forced.get(), Action.AutoPlay.Reason.FORCED)
                        : commandOf(seat, Engine.viewFor(state, seat))
                                .orElse(new Action.AutoPlay(seat, Action.AutoPlay.Reason.TIMEOUT));
                Decision decision = Engine.decide(state, action, Rng.of(state.dealSeed(), state.rngCounter()));
                state = ((Decision.Accepted) decision).state();
            }
            return false;
        }
    }

    private static Map<Seat, Long> fullChrono(Set<Seat> toAct) {
        Map<Seat, Long> chrono = new EnumMap<>(Seat.class);
        toAct.forEach(seat -> chrono.put(seat, TURN));
        return chrono;
    }

    private static Seat onlySeatToAct(Map<Seat, TableView> views) {
        Set<Seat> toAct = views.get(Seat.N).game().orElseThrow().toAct();
        assertThat(toAct).hasSize(1);
        return toAct.iterator().next();
    }

    /** The seat the table is about to auto-play, seen from that seat's own view: a single legal action (FR-20). */
    private static Optional<Seat> forcedSeat(Map<Seat, TableView> views) {
        return views.get(Seat.N).game().orElseThrow().toAct().stream()
                .filter(seat -> views.get(seat).game().orElseThrow().legalActions().size() == 1)
                .findFirst();
    }

    /**
     * A deal that reaches the belote exception (FR-20): the holder of a trump king and queen, the trump chosen by the
     * first speaker, keeps them to the end and plays the first without declaring, so its last card is the other one
     * with {@code REBELOTE} offered. {@link #find} replays the deal through the engine as the table would, forced
     * moves included, to tell whether a seed gets there.
     */
    private record BeloteKeeper(long seed, Seat holder, Suit trump) {

        static BeloteKeeper find(long seed) {
            GameState state = Engine.newGame(seed);
            BeloteKeeper keeper = null;
            for (Seat seat : Seat.values()) {
                for (Suit suit : Suit.values()) {
                    if (keeper == null && state.hand(seat).contains(new Card(Rank.KING, suit))
                            && state.hand(seat).contains(new Card(Rank.QUEEN, suit))) {
                        keeper = new BeloteKeeper(seed, seat, suit);
                    }
                }
            }
            if (keeper == null) {
                return null;
            }
            for (int moves = 0; moves < 100
                    && (state.phase() == Phase.BIDDING || state.phase() == Phase.PLAYING); moves++) {
                Optional<Seat> forced = Engine.forcedSeat(state);
                Action action;
                if (forced.isPresent()) {
                    action = new Action.AutoPlay(forced.get(), Action.AutoPlay.Reason.FORCED);
                } else {
                    PlayerView view = Engine.viewFor(state, state.toAct().iterator().next());
                    if (keeper.reached(view)) {
                        return keeper;
                    }
                    action = keeper.choose(view);
                }
                Decision decision = Engine.decide(state, action, Rng.of(state.dealSeed(), state.rngCounter()));
                if (!(decision instanceof Decision.Accepted accepted)) {
                    return null;
                }
                state = accepted.state();
            }
            return null;
        }

        boolean reached(PlayerView view) {
            return view.seat() == holder && view.phase() == Phase.PLAYING && view.hand().size() == 1
                    && view.legalActions().size() == 2;
        }

        /** The first speaker bids the holder's suit, everyone else passes; cards never declare. */
        Action choose(PlayerView view) {
            Seat seat = view.seat();
            if (view.phase() == Phase.BIDDING) {
                return view.bids().isEmpty() ? new Action.PlaceBid(seat, Bid.MIN_VALUE, trump) : new Action.Pass(seat);
            }
            List<Action> plain = view.legalActions().stream()
                    .filter(a -> a instanceof Action.PlayCard play && play.declaration() == Declaration.NONE).toList();
            if (seat == holder) {
                for (Action action : plain) {
                    Card card = ((Action.PlayCard) action).card();
                    if (card.suit() != trump || (card.rank() != Rank.KING && card.rank() != Rank.QUEEN)) {
                        return action;
                    }
                }
            }
            return plain.getFirst();
        }
    }

    @Test
    void aCreatorIsSeatedAtNorthFromBirth() throws Exception {
        TableActor created = new TableActor("t-2", "token-c", "Camille", events, () -> SEED, clock, scheduler,
                store, codec, false);
        created.start();
        try {
            Recorder creator = new Recorder();
            created.tell(new Watch("conn-c", "w-c", "token-c", creator));
            TableView view = creator.nextView();
            assertThat(view.seat()).contains(Seat.N);
            assertThat(view.seats().get(Seat.N.ordinal()).pseudo()).contains("Camille");
            assertThat(view.seats().get(Seat.N.ordinal()).ready()).isFalse();
        } finally {
            created.stop();
            assertThat(created.awaitStopped(Duration.ofSeconds(5))).isTrue();
        }
    }

    @Test
    void changingSeatMovesTheBindingToAFreeSeatNotReadyAndTellsEveryone() throws Exception {
        Recorder other = watch("conn-0", "token-0");
        other.nextView();
        Recorder mover = watch("conn-1", "token-1");
        mover.nextView();
        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.N, mover));
        mover.nextView();
        other.nextView();
        table.tell(new SetReady("c-2", "token-1", Seat.N, mover));
        mover.nextView();
        other.nextView();

        table.tell(new ChangeSeat("c-3", "token-1", Seat.N, Seat.E, mover));

        TableView own = mover.nextView();
        assertThat(own.version()).isEqualTo(3);
        assertThat(own.seat()).contains(Seat.E);
        assertThat(own.seats().get(Seat.N.ordinal()).pseudo()).isEmpty();
        assertThat(own.seats().get(Seat.E.ordinal()).pseudo()).contains("Camille");
        assertThat(own.seats().get(Seat.E.ordinal()).ready()).isFalse();
        TableView seen = other.nextView();
        assertThat(seen.version()).isEqualTo(3);
        assertThat(seen.seat()).isEmpty();
        assertThat(seen.seats().get(Seat.E.ordinal()).pseudo()).contains("Camille");
        assertNothingMore(mover, other);
    }

    @Test
    void aSeatChangeToATakenSeatOrFromAnotherSeatIsRefused() throws Exception {
        Recorder first = watch("conn-1", "token-1");
        Recorder second = watch("conn-2", "token-2");
        first.nextView();
        second.nextView();
        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.N, first));
        first.nextView();
        second.nextView();
        table.tell(takeSeat("c-2", "token-2", "Dominique", Seat.E, second));
        first.nextView();
        second.nextView();

        table.tell(new ChangeSeat("c-3", "token-1", Seat.N, Seat.E, first));
        assertThat(first.nextRejected()).isEqualTo("c-3:SEAT_TAKEN");
        table.tell(new ChangeSeat("c-4", "token-1", Seat.S, Seat.W, first));
        assertThat(first.nextRejected()).isEqualTo("c-4:NOT_YOUR_SEAT");
        table.tell(new ChangeSeat("c-5", "token-1", Seat.E, Seat.W, first));
        assertThat(first.nextRejected()).isEqualTo("c-5:NOT_YOUR_SEAT");
        table.tell(new Leave("c-6", "token-1", Seat.E, first));
        assertThat(first.nextRejected()).isEqualTo("c-6:NOT_YOUR_SEAT");
        assertNothingMore(first, second);
        assertThat(lobbyEvents).isEmpty();
    }

    @Test
    void noSeatChangeNorLeaveOnceTheGameHasStarted() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        readyAll(seats);

        table.tell(new ChangeSeat("c-1", token(Seat.N), Seat.N, Seat.E, seats.get(Seat.N)));
        assertThat(seats.get(Seat.N).nextRejected()).isEqualTo("c-1:GAME_STARTED");
        table.tell(new Leave("c-2", token(Seat.N), Seat.N, seats.get(Seat.N)));
        assertThat(seats.get(Seat.N).nextRejected()).isEqualTo("c-2:GAME_STARTED");
        assertThat(lobbyEvents).isEmpty();
    }

    @Test
    void leavingFreesTheSeatKeepsTheOthersReadyAndLetsEveryConnectionOfTheLeaverGo() throws Exception {
        Recorder stayer = watch("conn-0", "token-0");
        stayer.nextView();
        table.tell(takeSeat("c-0", "token-0", "Dominique", Seat.S, stayer));
        stayer.nextView();
        table.tell(new SetReady("c-1", "token-0", Seat.S, stayer));
        stayer.nextView();
        Recorder leaver = watch("conn-1", "token-1");
        Recorder leaverTab = watch("conn-2", "token-1");
        leaver.nextView();
        leaverTab.nextView();
        table.tell(takeSeat("c-2", "token-1", "Camille", Seat.N, leaver));
        stayer.nextView();
        leaver.nextView();
        leaverTab.nextView();

        table.tell(new Leave("c-3", "token-1", Seat.N, leaver));

        assertThat(leaver.events.poll(5, TimeUnit.SECONDS)).isEqualTo("exit:t-1:LEFT");
        assertThat(leaverTab.events.poll(5, TimeUnit.SECONDS)).isEqualTo("exit:t-1:LEFT");
        TableView seen = stayer.nextView();
        assertThat(seen.seats().get(Seat.N.ordinal()).pseudo()).isEmpty();
        assertThat(seen.seats().get(Seat.S.ordinal()).ready()).isTrue();
        assertThat(lobbyEvents.poll(5, TimeUnit.SECONDS)).isEqualTo("seatLeft:token-1");

        // The leaver no longer watches: the next change reaches the stayer only.
        table.tell(takeSeat("c-4", "token-9", "Eve", Seat.E, stayer));
        stayer.nextView();
        assertNothingMore(leaver, leaverTab);
        assertThat(lobbyEvents).isEmpty();
    }

    @Test
    void theLastOneLeavingClosesTheTableAndItRefusesEverythingAfter() throws Exception {
        Recorder watcher = watch("conn-0", "token-0");
        watcher.nextView();
        Recorder leaver = watch("conn-1", "token-1");
        leaver.nextView();
        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.N, leaver));
        watcher.nextView();
        leaver.nextView();

        table.tell(new Leave("c-2", "token-1", Seat.N, leaver));

        assertThat(leaver.events.poll(5, TimeUnit.SECONDS)).isEqualTo("exit:t-1:LEFT");
        assertThat(watcher.events.poll(5, TimeUnit.SECONDS)).isEqualTo("exit:t-1:CLOSED");
        assertThat(lobbyEvents.poll(5, TimeUnit.SECONDS)).isEqualTo("seatLeft:token-1");
        assertThat(lobbyEvents.poll(5, TimeUnit.SECONDS)).isEqualTo("closed");

        // Late messages, queued before the lobby stops the table: each command is refused, nothing is stuck.
        table.tell(new Watch("conn-3", "c-3", "token-3", watcher));
        assertThat(watcher.nextRejected()).isEqualTo("c-3:UNKNOWN_TABLE");
        assertThat(watcher.watchRefusedBy).containsExactly("t-1");
        int before = refusals.get();
        table.tell(takeSeat("c-4", "token-3", "Eve", Seat.S, watcher));
        assertThat(watcher.nextRejected()).isEqualTo("c-4:UNKNOWN_TABLE");
        assertThat(refusals).hasValue(before + 1);
        table.tell(new SetReady("c-5", "token-1", Seat.N, watcher));
        assertThat(watcher.nextRejected()).isEqualTo("c-5:UNKNOWN_TABLE");
        table.tell(new ChangeSeat("c-6", "token-1", Seat.N, Seat.E, watcher));
        assertThat(watcher.nextRejected()).isEqualTo("c-6:UNKNOWN_TABLE");
        table.tell(new Leave("c-7", "token-1", Seat.N, watcher));
        assertThat(watcher.nextRejected()).isEqualTo("c-7:UNKNOWN_TABLE");
        table.tell(new Play("c-8", "token-1", Seat.N, new Action.Pass(Seat.N), watcher));
        assertThat(watcher.nextRejected()).isEqualTo("c-8:UNKNOWN_TABLE");
        table.tell(new Unwatch("conn-0"));
        assertNothingMore(watcher, leaver);
        assertThat(lobbyEvents).isEmpty();
    }

    @Test
    void anExpiredSessionBeforeTheGameFreesItsSeatAndTheOthersKeepTheirReady() throws Exception {
        Recorder stayer = watch("conn-0", "token-0");
        stayer.nextView();
        table.tell(takeSeat("c-0", "token-0", "Dominique", Seat.S, stayer));
        stayer.nextView();
        table.tell(new SetReady("c-1", "token-0", Seat.S, stayer));
        stayer.nextView();
        Recorder expiring = watch("conn-1", "token-1");
        expiring.nextView();
        table.tell(takeSeat("c-2", "token-1", "Camille", Seat.N, expiring));
        stayer.nextView();
        TableView before = expiring.nextView();

        // A session seated nowhere changes nothing.
        table.tell(new SessionExpired("token-9"));
        table.tell(new SessionExpired("token-1"));

        assertThat(lobbyEvents.poll(5, TimeUnit.SECONDS)).isEqualTo("seatLeft:token-1");
        assertThat(expiring.events.poll(5, TimeUnit.SECONDS)).isEqualTo("exit:t-1:LEFT");
        TableView seen = stayer.nextView();
        assertThat(seen.version()).isEqualTo(before.version() + 1);
        assertThat(seen.seats().get(Seat.N.ordinal()).pseudo()).isEmpty();
        assertThat(seen.seats().get(Seat.S.ordinal()).ready()).isTrue();
        assertNothingMore(stayer, expiring);
        assertThat(lobbyEvents).isEmpty();
    }

    @Test
    void theLastExpiredSeatClosesTheTableWhichIgnoresAnyLaterExpiry() throws Exception {
        Recorder watcher = watch("conn-0", "token-0");
        watcher.nextView();
        Recorder expiring = watch("conn-1", "token-1");
        expiring.nextView();
        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.N, expiring));
        watcher.nextView();
        expiring.nextView();

        table.tell(new SessionExpired("token-1"));

        assertThat(expiring.events.poll(5, TimeUnit.SECONDS)).isEqualTo("exit:t-1:LEFT");
        assertThat(watcher.events.poll(5, TimeUnit.SECONDS)).isEqualTo("exit:t-1:CLOSED");
        assertThat(lobbyEvents.poll(5, TimeUnit.SECONDS)).isEqualTo("seatLeft:token-1");
        assertThat(lobbyEvents.poll(5, TimeUnit.SECONDS)).isEqualTo("closed");

        // A closed table ignores an expiry, as every message after close.
        table.tell(new SessionExpired("token-1"));
        table.tell(new SessionExpired("token-0"));
        assertNothingMore(watcher, expiring);
        assertThat(lobbyEvents).isEmpty();
    }

    @Test
    void anExpiredSessionDuringTheGameChangesNothing() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);

        table.tell(new SessionExpired(token(Seat.E)));

        assertNothingMore(seats.values().toArray(Recorder[]::new));
        assertThat(lobbyEvents).isEmpty();
        // The seat is still bound to the token: a return with it gets its seat view, at the same version.
        Recorder back = watch("conn-e2", token(Seat.E));
        TableView view = back.nextView();
        assertThat(view.seat()).contains(Seat.E);
        assertThat(view.version()).isEqualTo(views.get(Seat.E).version());
        assertThat(view.game()).isPresent();
    }

    @Test
    void aFullTableRefusesAnotherSessionButNotOneOfItsOwn() throws Exception {
        Map<Seat, Recorder> seats = seatFour();

        Recorder fifth = new Recorder();
        table.tell(new Watch("conn-5", "c-1", "token-5", fifth));
        assertThat(fifth.nextRejected()).isEqualTo("c-1:TABLE_FULL");
        assertThat(fifth.watchRefusedBy).containsExactly("t-1");

        Recorder ownTab = new Recorder();
        table.tell(new Watch("conn-n2", "c-2", token(Seat.N), ownTab));
        assertThat(ownTab.nextView().seat()).contains(Seat.N);

        // The fifth is no watcher: a change reaches the seats and the own tab only.
        table.tell(new SetReady("c-3", token(Seat.E), Seat.E, seats.get(Seat.E)));
        nextViews(seats);
        ownTab.nextView();
        assertNothingMore(fifth);
    }

    @Test
    void aWatcherFromBeforeTheTableFilledIsDroppedWhenItsWatchIsRefused() throws Exception {
        Recorder watcher = watch("conn-w", "token-w");
        Map<Seat, Recorder> seats = seatFour();
        watcher.nextViews(5);

        // The same connection opens the table again, now full: refused, and it follows the table no more.
        table.tell(new Watch("conn-w", "c-1", "token-w", watcher));
        assertThat(watcher.nextRejected()).isEqualTo("c-1:TABLE_FULL");
        assertThat(watcher.watchRefusedBy).containsExactly("t-1");

        table.tell(new SetReady("c-2", token(Seat.E), Seat.E, seats.get(Seat.E)));
        nextViews(seats);
        assertNothingMore(watcher);
    }

    // --- Snapshots (AD-3) -------------------------------------------------------------------------------

    @Test
    void everyChangeIsSavedBeforeAnyWatcherGetsItsView() throws Exception {
        Recorder watcher = watch("conn-w", "token-w");
        Map<Seat, Recorder> seats = seatFour();
        watcher.nextViews(5);
        Map<Seat, TableView> views = readyAll(seats);
        watcher.nextViews(4);
        Seat first = onlySeatToAct(views);
        table.tell(new Play("c-1", token(first), first, new Action.Pass(first), seats.get(first)));
        views = nextViews(seats);
        watcher.nextView();
        scheduler.advance(TURN); // a timer's change too
        views = nextViews(seats);
        watcher.nextView();

        long version = views.get(Seat.N).version();
        assertThat(version).isEqualTo(10);
        for (long v = 1; v <= version; v++) {
            String saved = "save:t-1:" + v;
            int at = indexOfPrefix(saved);
            assertThat(at).as(saved).isNotNegative();
            int firstView = journal.indexOf("view:t-1:" + v);
            assertThat(firstView).as("view " + v).isGreaterThan(at);
        }
        assertThat(journal).filteredOn(e -> e.startsWith("save:")).hasSize((int) version);
        assertThat(journal).contains("save:t-1:8:started/real");

        TableState saved = codec.decode(store.snapshot("t-1").orElseThrow().payload());
        assertThat(saved.version()).isEqualTo(version);
        assertThat(saved.seat(Seat.S).pseudo()).isEqualTo("PS");
        assertThat(saved.game().orElseThrow().recent().lastMove()).isEqualTo(
                views.get(Seat.N).game().orElseThrow().recent().lastMove());
        assertThat(store.snapshot("t-1").orElseThrow().schemaVersion()).isEqualTo(codec.schemaVersion());
    }

    @Test
    void aFailedSaveChangesNothingAndTheNextCommandWorksAgainstTheOldState() throws Exception {
        Recorder watcher = watch("conn-0", "token-0");
        watcher.nextView();
        Recorder sitter = watch("conn-1", "token-1");
        sitter.nextView();

        store.failNextSave();
        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.S, sitter));
        assertNothingMore(watcher, sitter);
        assertThat(refusals).hasValue(0);
        assertThat(store.snapshot("t-1")).isEmpty();

        // The old state still holds: S is free, the version is 0, so the retry is version 1.
        table.tell(takeSeat("c-2", "token-1", "Camille", Seat.S, sitter));
        TableView view = sitter.nextView();
        assertThat(view.version()).isEqualTo(1);
        assertThat(view.seat()).contains(Seat.S);
        assertThat(watcher.nextView().version()).isEqualTo(1);
        assertThat(journal).filteredOn(e -> e.startsWith("save")).containsExactly("saveFailed:t-1:1", "save:t-1:1");
    }

    @Test
    void aFailedSaveDuringTheGameKeepsTheTimersAndTheViews() throws Exception {
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);
        Recorder[] all = seats.values().toArray(Recorder[]::new);
        Seat first = onlySeatToAct(views);
        long version = views.get(first).version();
        scheduler.advance(10_000);
        int pending = scheduler.pendingCount();

        store.failNextSave();
        table.tell(new Play("c-1", token(first), first, new Action.Pass(first), seats.get(first)));
        assertNothingMore(all);
        assertThat(scheduler.pendingCount()).isEqualTo(pending);

        // The first seat's chrono runs on from its old deadline: it times out at TURN, not 10 s later.
        scheduler.advance(TURN - 10_000 - 1);
        assertNothingMore(all);
        scheduler.advance(1);
        views = nextViews(seats);
        assertThat(views.get(first).version()).isEqualTo(version + 1);
        assertThat(views.get(first).game().orElseThrow().recent().lastMove().orElseThrow())
                .isEqualTo(new Recent.Move(first, new Action.Pass(first), true));
    }

    @Test
    void theLastLeaveDeletesTheSnapshotBeforeAnyExitOrTheLobbyHearsIt() throws Exception {
        Recorder watcher = watch("conn-0", "token-0");
        watcher.nextView();
        Recorder leaver = watch("conn-1", "token-1");
        leaver.nextView();
        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.N, leaver));
        watcher.nextView();
        leaver.nextView();
        assertThat(store.snapshot("t-1")).isPresent();

        table.tell(new Leave("c-2", "token-1", Seat.N, leaver));
        assertThat(watcher.events.poll(5, TimeUnit.SECONDS)).isEqualTo("exit:t-1:CLOSED");
        assertThat(lobbyEvents.poll(5, TimeUnit.SECONDS)).isEqualTo("seatLeft:token-1");
        assertThat(lobbyEvents.poll(5, TimeUnit.SECONDS)).isEqualTo("closed");

        assertThat(store.snapshot("t-1")).isEmpty();
        int deleted = journal.indexOf("delete:t-1");
        assertThat(journal.subList(deleted, journal.size())).containsExactly("delete:t-1",
                "lobby:seatLeft:token-1", "exit:t-1:LEFT", "exit:t-1:CLOSED", "lobby:closed");
        assertThat(store.totals()).isEmpty();
    }

    @Test
    void aLeaveThatIsNotTheLastSavesBeforeTellingAnybody() throws Exception {
        Recorder stayer = watch("conn-0", "token-0");
        stayer.nextView();
        table.tell(takeSeat("c-0", "token-0", "Dominique", Seat.E, stayer));
        stayer.nextView();
        Recorder leaver = watch("conn-1", "token-1");
        leaver.nextView();
        table.tell(takeSeat("c-1", "token-1", "Camille", Seat.N, leaver));
        stayer.nextView();
        leaver.nextView();

        store.failNextSave();
        table.tell(new Leave("c-2", "token-1", Seat.N, leaver));
        assertNothingMore(stayer, leaver);
        assertThat(lobbyEvents).isEmpty();

        table.tell(new Leave("c-3", "token-1", Seat.N, leaver));
        assertThat(leaver.events.poll(5, TimeUnit.SECONDS)).isEqualTo("exit:t-1:LEFT");
        assertThat(stayer.nextView().version()).isEqualTo(3);
        int saved = journal.indexOf("save:t-1:3");
        assertThat(journal.subList(saved, journal.size())).startsWith("save:t-1:3", "lobby:seatLeft:token-1",
                "exit:t-1:LEFT", "view:t-1:3");
    }

    // --- test tables (entry 9) ---------------------------------------------------------------------------

    @Test
    void atATestTableOneSessionTakesTheFourSeatsAndGetsOneViewPerHeldSeat() throws Exception {
        useTestTable();
        Recorder me = watch("conn-me", "token-me");
        assertThat(me.nextView().test()).isTrue();

        for (Seat seat : Seat.values()) {
            table.tell(takeSeat("c-" + seat, "token-me", "Camille", seat, me));
            for (int i = 0; i <= seat.ordinal(); i++) {
                TableView view = me.nextView();
                assertThat(view.seat()).contains(Seat.values()[i]);
                assertThat(view.version()).isEqualTo(seat.ordinal() + 1);
                assertThat(view.test()).isTrue();
            }
        }
        // A held seat taken again is SEAT_TAKEN, and the session stays seated: no release of the lobby reservation.
        table.tell(takeSeat("c-again", "token-me", "Camille", Seat.N, me));
        assertThat(me.nextRejected()).isEqualTo("c-again:SEAT_TAKEN");
        assertThat(refusals).hasValue(0);

        for (Seat seat : Seat.values()) {
            table.tell(new SetReady("r-" + seat, "token-me", seat, me));
            me.nextViews(4);
        }
        assertThat(store.count(CounterIncrement.Event.STARTED, CounterIncrement.Kind.TEST)).isEqualTo(1);
        assertThat(store.count(CounterIncrement.Event.STARTED, CounterIncrement.Kind.REAL)).isZero();
        TableState saved = codec.decode(store.snapshot("t-1").orElseThrow().payload());
        assertThat(saved.test()).isTrue();
        assertThat(saved.game()).isPresent();
        assertNothingMore(me);
    }

    @Test
    void aSessionThatLeavesOneOfItsSeatsStaysAndOnlyItsLastSeatIsALeave() throws Exception {
        useTestTable();
        Recorder me = watch("conn-me", "token-me");
        Recorder myTab = watch("conn-tab", "token-me");
        me.nextView();
        myTab.nextView();
        table.tell(takeSeat("c-1", "token-me", "Camille", Seat.N, me));
        me.nextView();
        myTab.nextView();
        table.tell(takeSeat("c-2", "token-me", "Camille", Seat.E, me));
        me.nextViews(2);
        myTab.nextViews(2);

        table.tell(new Leave("c-3", "token-me", Seat.E, me));

        TableView left = me.nextView();
        assertThat(left.seat()).contains(Seat.N);
        assertThat(left.seats().get(Seat.E.ordinal()).pseudo()).isEmpty();
        assertThat(myTab.nextView().seat()).contains(Seat.N);
        assertNothingMore(me, myTab);
        assertThat(lobbyEvents).isEmpty();

        table.tell(new Leave("c-4", "token-me", Seat.N, me));

        assertThat(me.events.poll(5, TimeUnit.SECONDS)).isEqualTo("exit:t-1:LEFT");
        assertThat(myTab.events.poll(5, TimeUnit.SECONDS)).isEqualTo("exit:t-1:LEFT");
        assertThat(lobbyEvents.poll(5, TimeUnit.SECONDS)).isEqualTo("seatLeft:token-me");
        assertThat(lobbyEvents.poll(5, TimeUnit.SECONDS)).isEqualTo("closed");
    }

    @Test
    void anExpiredSessionHoldingSeveralSeatsBeforeTheGameFreesThemAll() throws Exception {
        useTestTable();
        Recorder stayer = watch("conn-0", "token-0");
        stayer.nextView();
        table.tell(takeSeat("c-0", "token-0", "Dominique", Seat.W, stayer));
        stayer.nextView();
        Recorder expiring = watch("conn-1", "token-1");
        expiring.nextView();
        for (Seat seat : List.of(Seat.N, Seat.E, Seat.S)) {
            table.tell(takeSeat("c-" + seat, "token-1", "Camille", seat, expiring));
            expiring.nextViews(seat.ordinal() + 1);
            stayer.nextView();
        }

        table.tell(new SessionExpired("token-1"));

        TableView seen = stayer.nextViews(3);
        assertThat(seen.seats()).extracting(s -> s.pseudo().isPresent()).containsExactly(false, false, false, true);
        assertThat(expiring.nextViews(2 + 1).seat()).contains(Seat.S);
        assertThat(expiring.events.poll(5, TimeUnit.SECONDS)).isEqualTo("exit:t-1:LEFT");
        assertThat(lobbyEvents.poll(5, TimeUnit.SECONDS)).isEqualTo("seatLeft:token-1");
        assertNothingMore(stayer, expiring);
        assertThat(lobbyEvents).isEmpty();
    }

    @Test
    void aTestGameIsPlayedAsARealOneAndCountsStartedAndFinishedAsTest() throws Exception {
        useTestTable();
        Map<Seat, Recorder> seats = seatFour();
        Map<Seat, TableView> views = readyAll(seats);
        assertThat(views.values()).allMatch(TableView::test);
        for (int steps = 0; !isOverWithoutPause(views); steps++) {
            assertThat(steps).as("steps").isLessThan(10_000);
            views = tableStep(seats, views);
        }

        PlayerView game = views.get(Seat.N).game().orElseThrow();
        assertThat(Math.max(game.score().ns(), game.score().ew())).isGreaterThanOrEqualTo(GameState.TARGET);
        assertThat(store.count(CounterIncrement.Event.STARTED, CounterIncrement.Kind.TEST)).isEqualTo(1);
        assertThat(store.count(CounterIncrement.Event.FINISHED, CounterIncrement.Kind.TEST)).isEqualTo(1);
        assertThat(store.count(CounterIncrement.Event.STARTED, CounterIncrement.Kind.REAL)).isZero();
        assertThat(store.count(CounterIncrement.Event.FINISHED, CounterIncrement.Kind.REAL)).isZero();
    }

    @Test
    void aWatcherOfOneSeatGetsThatSeatsViewWhenHeldAndTheWatcherViewOtherwise() throws Exception {
        useTestTable();
        Recorder all = watch("conn-all", "token-me");
        Recorder east = new Recorder();
        table.tell(new Watch("conn-e", "w-e", "token-me", Set.of(Seat.E), east));
        all.nextView();
        assertThat(east.nextView().seat()).as("nothing held yet: the watcher view").isEmpty();

        table.tell(takeSeat("c-1", "token-me", "Camille", Seat.N, all));
        assertThat(all.nextView().seat()).contains(Seat.N);
        TableView beforeE = east.nextView();
        assertThat(beforeE.seat()).as("N held, E not: still the watcher view").isEmpty();
        assertThat(beforeE.game()).isEmpty();

        table.tell(takeSeat("c-2", "token-me", "Camille", Seat.E, all));
        assertThat(all.nextViews(2).seat()).contains(Seat.E);
        assertThat(east.nextView().seat()).as("only E's view").contains(Seat.E);
        assertNothingMore(all, east);

        table.tell(new Leave("c-3", "token-me", Seat.E, all));
        assertThat(all.nextView().seat()).contains(Seat.N);
        TableView freed = east.nextView();
        assertThat(freed.seat()).as("E freed: told through the watcher view").isEmpty();
        assertThat(freed.seats().get(Seat.E.ordinal()).pseudo()).isEmpty();
        assertNothingMore(all, east);
    }

    @Test
    void aRealTableIgnoresWatchSeats() throws Exception {
        Recorder east = new Recorder();
        table.tell(new Watch("conn-e", "w-e", "token-me", Set.of(Seat.E), east));
        east.nextView();

        table.tell(takeSeat("c-1", "token-me", "Camille", Seat.N, east));

        assertThat(east.nextView().seat()).as("a real table sends the held seat's view").contains(Seat.N);
        assertNothingMore(east);
    }

    @Test
    void everySeatBoundIsToldToTheLobby() throws Exception {
        useTestTable();
        Recorder me = watch("conn-me", "token-me");
        me.nextView();
        table.tell(takeSeat("c-1", "token-me", "Camille", Seat.N, me));
        me.nextView();
        table.tell(takeSeat("c-2", "token-me", "Camille", Seat.E, me));
        me.nextViews(2);
        table.tell(new ChangeSeat("c-3", "token-me", Seat.E, Seat.S, me));
        me.nextViews(2);
        table.tell(takeSeat("c-4", "token-me", "Camille", Seat.N, me));
        assertThat(me.nextRejected()).isEqualTo("c-4:SEAT_TAKEN");

        assertThat(seatsTaken).containsExactly("token-me", "token-me", "token-me");
    }

    @Test
    void aRealTableViewCarriesNoTestFlag() throws Exception {
        Recorder watcher = watch("conn-0", "token-0");
        assertThat(watcher.nextView().test()).isFalse();
    }

    /** Replaces the table of this test by a test table, with its four seats free. */
    private void useTestTable() throws InterruptedException {
        table.stop();
        assertThat(table.awaitStopped(Duration.ofSeconds(5))).isTrue();
        table = new TableActor("t-1", events, () -> {
            seedDraws.incrementAndGet();
            return seed;
        }, clock, scheduler, store, codec, true);
        table.start();
    }

    private int indexOfPrefix(String entry) {
        for (int i = 0; i < journal.size(); i++) {
            if (journal.get(i).equals(entry) || journal.get(i).startsWith(entry + ":")) {
                return i;
            }
        }
        return -1;
    }

    private static String token(Seat seat) {
        return "token-" + seat;
    }

    private Recorder watch(String connId, String token) {
        Recorder recorder = new Recorder();
        table.tell(new Watch(connId, "w-" + connId, token, recorder));
        return recorder;
    }

    private TakeSeat takeSeat(String cmdId, String token, String pseudo, Seat seat, Recorder sink) {
        return new TakeSeat(cmdId, token, pseudo, seat, sink, refusals::incrementAndGet);
    }

    /** Four sessions watching and seated at their seat, every view consumed. */
    private Map<Seat, Recorder> seatFour() throws InterruptedException {
        Map<Seat, Recorder> seats = new EnumMap<>(Seat.class);
        for (Seat seat : Seat.values()) {
            Recorder recorder = watch("conn-" + seat, token(seat));
            recorder.nextView();
            seats.put(seat, recorder);
            table.tell(takeSeat("seat-" + seat, token(seat), "P" + seat, seat, recorder));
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

    /**
     * A sink feeding a queue: views as {@link TableView}, refusals as {@code "cmdId:code"}, exits as
     * {@code "exit:tableId:reason"}.
     */
    private final class Recorder implements TableViewSink {

        final BlockingQueue<Object> events = new LinkedBlockingQueue<>();
        final List<String> watchRefusedBy = new CopyOnWriteArrayList<>();

        @Override
        public void view(TableView view) {
            journal.add("view:" + view.tableId() + ":" + view.version());
            events.add(view);
        }

        @Override
        public void rejected(String cmdId, String code) {
            events.add(cmdId + ":" + code);
        }

        @Override
        public void exit(String tableId, String reason) {
            journal.add("exit:" + tableId + ":" + reason);
            events.add("exit:" + tableId + ":" + reason);
        }

        /** Recorded as a plain refusal, the refusing table kept aside. */
        @Override
        public void watchRefused(String tableId, String cmdId, String code) {
            watchRefusedBy.add(tableId);
            rejected(cmdId, code);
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
