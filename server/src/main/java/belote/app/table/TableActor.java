package belote.app.table;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import belote.app.Actor;
import belote.app.Clock;
import belote.app.ScheduledTimer;
import belote.app.Scheduler;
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
import belote.domain.Action.AutoPlay;
import belote.domain.Decision;
import belote.domain.Engine;
import belote.domain.GameState;
import belote.domain.Phase;
import belote.domain.Rng;
import belote.domain.Seat;

/**
 * The single writer of one table (AD-1). It owns the {@link TableState}: seats, Prêt flags and the game. Every
 * command is checked against the seat binding (AD-13) and, for a player action, judged by the engine alone (AD-2). A
 * refusal changes nothing and answers the sender only; every accepted change bumps {@code version} and sends one full
 * view to every watcher (AD-6): the view of each seat its session holds, or the watcher view when it holds none.
 *
 * <p>Time (AD-5, AD-14): after every change, each seat in {@code toAct} has a turn chrono of
 * {@link Timing#TURN_MS}. A seat keeps its deadline while it stays in {@code toAct} (the partner of a doubled seat
 * that acts), and gets a fresh one when it enters {@code toAct} or acts and stays in it. A chrono that runs out sends
 * {@code AutoPlay(TIMEOUT)}; a seat {@link Engine#forcedSeat} names is sent {@code AutoPlay(FORCED)} at once, through
 * a {@link ForcedPlay} the table tells itself. Every timer carries a {@link TimerToken} of the version it was armed
 * at and is ignored once that version is gone. Deadlines live next to the {@link TableState}, not in it: they are
 * derived timing, re-armed from {@code toAct}. A played-out deal stays in {@code DEAL_OVER}, with no timer: the next
 * deal comes with a later entry.
 *
 * <p>Logs carry the {@code tableId}, the {@code version} and the game seed, never a pseudo or a token (AD-7).
 */
public final class TableActor extends Actor<TableMessage> {

    public static final String SEAT_TAKEN = "SEAT_TAKEN";
    public static final String ALREADY_SEATED = "ALREADY_SEATED";
    public static final String NOT_YOUR_SEAT = "NOT_YOUR_SEAT";
    public static final String GAME_STARTED = "GAME_STARTED";
    public static final String NO_GAME = "NO_GAME";
    public static final String WRONG_PHASE = "WRONG_PHASE";

    private static final Logger log = LoggerFactory.getLogger(TableActor.class);

    private final String tableId;
    private final LongSupplier seeds;
    private final Clock clock;
    private final Scheduler scheduler;
    private final Map<String, Watcher> watchers = new LinkedHashMap<>();
    /** The turn deadline, in {@link Clock} milliseconds, of each seat in {@code toAct}. */
    private final Map<Seat, Long> deadlines = new EnumMap<>(Seat.class);
    private final Map<Seat, ScheduledTimer> turnTimers = new EnumMap<>(Seat.class);
    private TableState state = TableState.INITIAL;

    /**
     * @param seeds     draws the seed of each new game ({@code SecureRandom} in production, fixed in tests)
     * @param clock     reads the time for the turn deadlines and the remaining times of the views
     * @param scheduler arms the turn timers (AD-5)
     */
    public TableActor(String tableId, LongSupplier seeds, Clock clock, Scheduler scheduler) {
        super("table-" + tableId);
        this.tableId = Objects.requireNonNull(tableId, "tableId");
        this.seeds = Objects.requireNonNull(seeds, "seeds");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
    }

    public String tableId() {
        return tableId;
    }

    @Override
    protected void handle(TableMessage message) {
        switch (message) {
            case Watch watch -> onWatch(watch);
            case Unwatch unwatch -> watchers.remove(unwatch.connId());
            case TakeSeat take -> onTakeSeat(take);
            case SetReady ready -> onSetReady(ready);
            case Play play -> onPlay(play);
            case TurnTimeout timeout -> onTurnTimeout(timeout);
            case ForcedPlay forced -> onForcedPlay(forced);
        }
    }

    @Override
    protected void onFailure(TableMessage message, Exception failure) {
        log.atError().addKeyValue("tableId", tableId).addKeyValue("version", state.version())
                .addKeyValue("exceptionClass", failure.getClass().getName()).log("table message failed: dropped");
    }

    private void onWatch(Watch watch) {
        Watcher watcher = new Watcher(watch.sessionToken(), watch.sink());
        watchers.put(watch.connId(), watcher);
        send(watcher);
    }

    private void onTakeSeat(TakeSeat take) {
        String refusal = !state.seatsOf(take.sessionToken()).isEmpty() ? ALREADY_SEATED
                : !state.seat(take.seat()).isEmpty() ? SEAT_TAKEN
                : null;
        if (refusal != null) {
            take.onRefused().run();
            reject(take.sink(), take.cmdId(), refusal);
            return;
        }
        change(state.withSeat(take.seat(), SeatState.bound(take.sessionToken(), take.pseudo())));
    }

    private void onSetReady(SetReady ready) {
        if (!state.seat(ready.seat()).isBoundTo(ready.sessionToken())) {
            reject(ready.sink(), ready.cmdId(), NOT_YOUR_SEAT);
            return;
        }
        if (state.game().isPresent()) {
            reject(ready.sink(), ready.cmdId(), GAME_STARTED);
            return;
        }
        if (state.seat(ready.seat()).ready()) {
            return; // already ready: nothing changes, so no new version
        }
        TableState next = state.withSeat(ready.seat(), state.seat(ready.seat()).asReady());
        if (next.allSeatedAndReady()) {
            long seed = seeds.getAsLong();
            next = next.withGame(Engine.newGame(seed));
            log.atInfo().addKeyValue("tableId", tableId).addKeyValue("version", state.version() + 1)
                    .addKeyValue("seed", seed).log("game started");
        }
        change(next);
    }

    private void onPlay(Play play) {
        if (!state.seat(play.seat()).isBoundTo(play.sessionToken())) {
            reject(play.sink(), play.cmdId(), NOT_YOUR_SEAT);
            return;
        }
        Optional<GameState> game = state.game();
        if (game.isEmpty()) {
            reject(play.sink(), play.cmdId(), NO_GAME);
            return;
        }
        GameState current = game.get();
        if (current.phase() == Phase.DEAL_OVER) {
            reject(play.sink(), play.cmdId(), WRONG_PHASE); // nothing is played until the next deal (entry 2)
            return;
        }
        Decision decision = Engine.decide(current, play.action(), Rng.of(current.dealSeed(), current.rngCounter()));
        switch (decision) {
            case Decision.Rejected rejected -> reject(play.sink(), play.cmdId(), rejected.code().name());
            case Decision.Accepted accepted -> accept(play.seat(), accepted);
        }
    }

    private void onTurnTimeout(TurnTimeout timeout) {
        Long deadline = deadlines.get(timeout.seat());
        if (!timeout.timer().isCurrent(state.version()) || deadline == null) {
            return; // stale: the table changed since it was armed
        }
        long remaining = deadline - clock.nowMillis();
        if (remaining > 0) {
            armTurn(timeout.seat(), remaining); // fired early against the clock: wait for the rest
            return;
        }
        autoPlay(timeout.seat(), AutoPlay.Reason.TIMEOUT);
    }

    private void onForcedPlay(ForcedPlay forced) {
        if (!forced.timer().isCurrent(state.version())) {
            return; // stale: a command came first
        }
        state.game().flatMap(Engine::forcedSeat).ifPresent(seat -> autoPlay(seat, AutoPlay.Reason.FORCED));
    }

    /** Plays for {@code seat}: the engine alone chooses the move (AD-14), marked {@code auto} in the views. */
    private void autoPlay(Seat seat, AutoPlay.Reason reason) {
        GameState current = state.game().orElseThrow();
        Decision decision = Engine.decide(current, new AutoPlay(seat, reason),
                Rng.of(current.dealSeed(), current.rngCounter()));
        switch (decision) {
            case Decision.Rejected rejected -> log.atWarn().addKeyValue("tableId", tableId)
                    .addKeyValue("version", state.version()).addKeyValue("seat", seat.name())
                    .addKeyValue("reason", reason.name()).addKeyValue("code", rejected.code().name())
                    .log("auto play rejected");
            case Decision.Accepted accepted -> {
                log.atInfo().addKeyValue("tableId", tableId).addKeyValue("version", state.version() + 1)
                        .addKeyValue("seat", seat.name()).addKeyValue("reason", reason.name()).log("auto play");
                accept(seat, accepted);
            }
        }
    }

    /** Adopts an accepted move of {@code seat}, which gets a fresh chrono should it stay in {@code toAct}. */
    private void accept(Seat seat, Decision.Accepted accepted) {
        deadlines.remove(seat);
        change(state.withGame(accepted.state()));
        if (accepted.state().phase() != Phase.BIDDING && accepted.state().phase() != Phase.PLAYING) {
            log.atInfo().addKeyValue("tableId", tableId).addKeyValue("version", state.version())
                    .addKeyValue("phase", accepted.state().phase().name()).log("deal played out");
        }
    }

    /**
     * Adopts {@code next} at the next version, re-arms the turn timers, tells itself a {@link ForcedPlay} if a seat is
     * forced, then sends the views. The forced message is queued before any view goes out, so it comes before any
     * command answering that view.
     */
    private void change(TableState next) {
        state = next.nextVersion();
        armTurns();
        state.game().flatMap(Engine::forcedSeat)
                .ifPresent(seat -> tell(new ForcedPlay(new TimerToken<>(state.version(), Timer.FORCED))));
        watchers.values().forEach(this::send);
    }

    /**
     * One turn timer per seat in {@code toAct}, at the current version: a seat already there keeps its deadline, a
     * new one gets {@link Timing#TURN_MS}. The timers of the previous version are cancelled.
     */
    private void armTurns() {
        turnTimers.values().forEach(ScheduledTimer::cancel);
        turnTimers.clear();
        Set<Seat> toAct = state.game().map(GameState::toAct).orElse(Set.of());
        deadlines.keySet().retainAll(toAct);
        long now = clock.nowMillis();
        for (Seat seat : toAct) {
            long deadline = deadlines.computeIfAbsent(seat, s -> now + Timing.TURN_MS);
            armTurn(seat, Math.max(0, deadline - now));
        }
    }

    private void armTurn(Seat seat, long delayMs) {
        TimerToken<Timer> token = new TimerToken<>(state.version(), Timer.TURN);
        turnTimers.put(seat, scheduler.schedule(this, new TurnTimeout(seat, token), delayMs));
    }

    private void send(Watcher watcher) {
        for (TableView view : viewsFor(watcher.sessionToken())) {
            watcher.sink().view(view);
        }
    }

    /** One view per seat bound to {@code token}, or the watcher view when it holds none (AD-6, AD-13). */
    List<TableView> viewsFor(String token) {
        List<TableView.SeatSummary> summaries = new ArrayList<>(Seat.values().length);
        for (Seat seat : Seat.values()) {
            SeatState seatState = state.seat(seat);
            summaries.add(new TableView.SeatSummary(seat, Optional.ofNullable(seatState.pseudo()), seatState.ready()));
        }
        List<Seat> seats = state.seatsOf(token);
        if (seats.isEmpty()) {
            return List.of(new TableView(tableId, state.version(), Optional.empty(), summaries, Optional.empty(),
                    Map.of()));
        }
        Map<Seat, Long> remaining = state.game().isPresent() ? turnRemainingMs() : Map.of();
        return seats.stream()
                .map(seat -> new TableView(tableId, state.version(), Optional.of(seat), summaries,
                        state.game().map(game -> Engine.viewFor(game, seat)), remaining))
                .toList();
    }

    /** The remaining turn time of each seat in {@code toAct}, now, never negative (AD-5). */
    private Map<Seat, Long> turnRemainingMs() {
        long now = clock.nowMillis();
        Map<Seat, Long> remaining = new EnumMap<>(Seat.class);
        deadlines.forEach((seat, deadline) -> remaining.put(seat, Math.max(0, deadline - now)));
        return remaining;
    }

    private void reject(TableViewSink sink, String cmdId, String code) {
        log.atInfo().addKeyValue("tableId", tableId).addKeyValue("version", state.version()).addKeyValue("code", code)
                .log("table command rejected");
        sink.rejected(cmdId, code);
    }

    private record Watcher(String sessionToken, TableViewSink sink) {
    }
}
