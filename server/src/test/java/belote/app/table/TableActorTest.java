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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import belote.app.ManualClock;
import belote.app.ManualScheduler;
import belote.app.TimerToken;
import belote.app.Timing;
import belote.app.table.TableMessage.ForcedPlay;
import belote.app.table.TableMessage.Play;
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

class TableActorTest {

    private static final long SEED = 42L;

    private static final long TURN = Timing.TURN_MS;

    private final AtomicInteger refusals = new AtomicInteger();
    private final AtomicInteger seedDraws = new AtomicInteger();
    private final ManualClock clock = new ManualClock();
    private final ManualScheduler scheduler = new ManualScheduler(clock);
    /** The seed of the next game: a test may change it before the fourth Prêt. */
    private volatile long seed = SEED;
    private TableActor table;

    @BeforeEach
    void start() {
        table = new TableActor("t-1", () -> {
            seedDraws.incrementAndGet();
            return seed;
        }, clock, scheduler);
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
        assertThat(scheduler.pendingCount()).as("no timer in DEAL_OVER").isZero();
        views.values().forEach(view -> assertThat(view.turnRemainingMs()).isEmpty());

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
        table.tell(new Watch("conn-block", "token-block", new TableViewSink() {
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

    // --- helpers ---------------------------------------------------------------------------------------------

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


    private static String token(Seat seat) {
        return "token-" + seat;
    }

    private Recorder watch(String connId, String token) {
        Recorder recorder = new Recorder();
        table.tell(new Watch(connId, token, recorder));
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
