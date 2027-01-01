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
import belote.app.store.CounterIncrement;
import belote.app.store.Snapshot;
import belote.app.store.SnapshotStore;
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
 * derived timing, re-armed from {@code toAct}.
 *
 * <p>After the eighth trick (AD-5), the change that accepts its last card also sets the {@link Pause#TRICK} display
 * pause; its end sets {@link Pause#DEAL_SCORE}; the end of that one deals the next deal ({@link Engine#nextDeal}),
 * or, in {@code GAME_OVER}, only lifts the pause. Each is its own change. A pause is table state, shown in the views;
 * while it is on no turn chrono runs, nothing is auto-played, and a move is refused {@link #PAUSED}. Tricks 1 to 7
 * hold no pause: the next leader may lead at once.
 *
 * <p>Seats before the game (entry 6): a seated session may move to a free seat, which clears its Prêt, or leave. A
 * leave is told to the lobby through {@link TableEvents#seatLeft}, and every connection of the leaver gets
 * {@code exit LEFT}. The table alone decides it is empty (AD-1): when the last seated player leaves, every other
 * watcher gets {@code exit CLOSED}, then the lobby is told {@link TableEvents#closed}. From then on the table refuses
 * every message with {@link #UNKNOWN_TABLE} (a {@code TakeSeat} also runs its {@code onRefused}), until the lobby
 * stops it. A table whose four seats are held by other sessions refuses a new watcher with {@link #TABLE_FULL}.
 *
 * <p>Test tables (entry 9, FR-42): a table born {@code test} stays so. There a session may hold several seats; a leave
 * of one of them frees that seat only, and only its last seat is a leave as above. Its counters are {@code kind = test}
 * (AD-10). Rules, chrono, auto-play and absence are those of a real table.
 *
 * <p>Every seat bound ({@code TakeSeat}, the new seat of a {@code ChangeSeat}) is told to the lobby through
 * {@link TableEvents#seatTaken}, so a release handled after it cannot make the lobby forget the session (AD-8). Each
 * watcher of a test table may name seats ({@link Watch#watchSeats()}, entry 9): it gets the views of the held seats
 * among them, or the watcher view when the session holds none of them. A real table ignores them.
 *
 * <p>Expired sessions (entry 11): the lobby tells {@link SessionExpired} when a session that holds this table
 * expires. Before the game its seats are freed exactly as by a leave, the last one freed closing the table. Once the
 * game has started, {@code GAME_OVER} included, nothing changes: the seat stays bound to the token, auto-play plays
 * for it, and a return with that token finds its seat again.
 *
 * <p>Absence (FR-47, AD-14): each {@link SeatState} counts the automatic moves played for it in a row, in the same
 * change as the move: an accepted {@code AutoPlay(TIMEOUT)} adds one, a forced move nothing, an accepted move of the
 * player resets it. When the four seats are absent, the table cancels the game: the move that made the last seat
 * absent is not shown, every watcher gets {@code exit CANCELLED} and the lobby is told {@link TableEvents#closed},
 * the same close as an empty table.
 *
 * <p>Snapshots (AD-3): every change is encoded and saved through the {@link SnapshotStore}, with the counter
 * increments of that change, before it is adopted: encode, save, adopt, arm the timers, broadcast. A save that throws
 * changes nothing (no new state, no timer, no view) and the message is dropped by {@link #onFailure}. The game start
 * counts {@code started}, the move that reaches {@code GAME_OVER} counts {@code finished}; a cancelled game counts
 * nothing. Every close deletes the snapshot first, before any {@code exit} goes out or the lobby is told.
 *
 * <p>Logs carry the {@code tableId}, the {@code version} and the game seed, never a pseudo or a token (AD-7), nor a
 * snapshot payload, which holds both.
 */
public final class TableActor extends Actor<TableMessage> {

    public static final String SEAT_TAKEN = "SEAT_TAKEN";
    public static final String ALREADY_SEATED = "ALREADY_SEATED";
    public static final String NOT_YOUR_SEAT = "NOT_YOUR_SEAT";
    public static final String GAME_STARTED = "GAME_STARTED";
    public static final String NO_GAME = "NO_GAME";
    public static final String UNKNOWN_TABLE = "UNKNOWN_TABLE";
    public static final String TABLE_FULL = "TABLE_FULL";
    /** Exit reason: the session left the table. */
    public static final String LEFT = "LEFT";
    /** Exit reason: the table closed, its last seated player gone. */
    public static final String CLOSED = "CLOSED";
    /** Exit reason: the table cancelled the game, nobody playing it any more (FR-47). */
    public static final String CANCELLED = "CANCELLED";
    /** A move during a display pause: not a player error, the table is only showing the end of a deal. */
    public static final String PAUSED = "PAUSED";

    private static final Logger log = LoggerFactory.getLogger(TableActor.class);


    private final String tableId;
    private final LongSupplier seeds;
    private final Clock clock;
    private final Scheduler scheduler;
    private final TableEvents events;
    private final SnapshotStore snapshots;
    private final TableStateCodec codec;
    private final Map<String, Watcher> watchers = new LinkedHashMap<>();
    /** The turn deadline, in {@link Clock} milliseconds, of each seat in {@code toAct}. */
    private final Map<Seat, Long> deadlines = new EnumMap<>(Seat.class);
    private final Map<Seat, ScheduledTimer> turnTimers = new EnumMap<>(Seat.class);
    private ScheduledTimer displayTimer;
    private TableState state;
    /** Set once the last seated player has left: every later message is refused, nothing changes any more. */
    private boolean closed;

    /**
     * A new table with its creator already bound to N, not ready (AD-8): every table has someone seated from birth.
     *
     * @param events    tells the lobby of a leave and of the close
     * @param seeds     draws the seed of each new game ({@code SecureRandom} in production, fixed in tests)
     * @param clock     reads the time for the turn deadlines and the remaining times of the views
     * @param scheduler arms the turn and display timers (AD-5)
     * @param snapshots saves each change and deletes the snapshot on close (AD-3)
     * @param codec     encodes each change into its snapshot payload
     * @param test      whether this is a test table (FR-42), for good
     */
    public TableActor(String tableId, String creatorToken, String creatorPseudo, TableEvents events,
            LongSupplier seeds, Clock clock, Scheduler scheduler, SnapshotStore snapshots, TableStateCodec codec,
            boolean test) {
        this(tableId, initial(test).withSeat(Seat.N, SeatState.bound(creatorToken, creatorPseudo)), events,
                seeds, clock, scheduler, snapshots, codec);
    }

    /** A table with its four seats free (tests of the table alone). */
    TableActor(String tableId, TableEvents events, LongSupplier seeds, Clock clock, Scheduler scheduler,
            SnapshotStore snapshots, TableStateCodec codec) {
        this(tableId, events, seeds, clock, scheduler, snapshots, codec, false);
    }

    /** A real or test table with its four seats free (tests of the table alone). */
    TableActor(String tableId, TableEvents events, LongSupplier seeds, Clock clock, Scheduler scheduler,
            SnapshotStore snapshots, TableStateCodec codec, boolean test) {
        this(tableId, initial(test), events, seeds, clock, scheduler, snapshots, codec);
    }

    private static TableState initial(boolean test) {
        return test ? TableState.forTest() : TableState.INITIAL;
    }

    private TableActor(String tableId, TableState initial, TableEvents events, LongSupplier seeds, Clock clock,
            Scheduler scheduler, SnapshotStore snapshots, TableStateCodec codec) {
        super("table-" + tableId);
        this.snapshots = Objects.requireNonNull(snapshots, "snapshots");
        this.codec = Objects.requireNonNull(codec, "codec");
        this.tableId = Objects.requireNonNull(tableId, "tableId");
        this.state = Objects.requireNonNull(initial, "initial");
        this.events = Objects.requireNonNull(events, "events");
        this.seeds = Objects.requireNonNull(seeds, "seeds");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
    }

    public String tableId() {
        return tableId;
    }

    @Override
    protected void handle(TableMessage message) {
        if (closed) {
            refuseClosed(message);
            return;
        }
        switch (message) {
            case Watch watch -> onWatch(watch);
            case Unwatch unwatch -> watchers.remove(unwatch.connId());
            case TakeSeat take -> onTakeSeat(take);
            case SetReady ready -> onSetReady(ready);
            case ChangeSeat move -> onChangeSeat(move);
            case Leave leave -> onLeave(leave);
            case SessionExpired expired -> onSessionExpired(expired);
            case Play play -> onPlay(play);
            case TurnTimeout timeout -> onTurnTimeout(timeout);
            case ForcedPlay forced -> onForcedPlay(forced);
            case DisplayOver over -> onDisplayOver(over);
        }
    }

    @Override
    protected void onFailure(TableMessage message, Exception failure) {
        log.atError().addKeyValue("tableId", tableId).addKeyValue("version", state.version())
                .addKeyValue("exceptionClass", failure.getClass().getName()).log("table message failed: dropped");
    }

    /**
     * A message reaching a closed table, still queued or sent before the lobby removed it: a command is refused
     * {@link #UNKNOWN_TABLE}, and a {@code TakeSeat} releases its reservation, so nothing stays stuck. Unwatches and
     * timers have nothing left to act on.
     */
    private void refuseClosed(TableMessage message) {
        switch (message) {
            case Watch watch -> refuseWatch(watch, UNKNOWN_TABLE);
            case TakeSeat take -> {
                take.onRefused().run();
                reject(take.sink(), take.cmdId(), UNKNOWN_TABLE);
            }
            case SetReady ready -> reject(ready.sink(), ready.cmdId(), UNKNOWN_TABLE);
            case ChangeSeat move -> reject(move.sink(), move.cmdId(), UNKNOWN_TABLE);
            case Leave leave -> reject(leave.sink(), leave.cmdId(), UNKNOWN_TABLE);
            case Play play -> reject(play.sink(), play.cmdId(), UNKNOWN_TABLE);
            case Unwatch ignored -> { }
            case SessionExpired ignored -> { }
            case TurnTimeout ignored -> { }
            case ForcedPlay ignored -> { }
            case DisplayOver ignored -> { }
        }
    }

    private void onWatch(Watch watch) {
        if (state.fullWithout(watch.sessionToken())) {
            watchers.remove(watch.connId()); // a watcher from before the table filled follows it no more either
            refuseWatch(watch, TABLE_FULL);
            return;
        }
        Watcher watcher = new Watcher(watch.sessionToken(), watch.watchSeats(), watch.sink());
        watchers.put(watch.connId(), watcher);
        send(watcher);
    }

    /**
     * Binds the free {@code seat} to the session. At a real table a session holds one seat at most; at a test table it
     * may hold several. A refusal releases the lobby's reservation, except for a session already seated at this test
     * table: it stays seated.
     */
    private void onTakeSeat(TakeSeat take) {
        boolean seatedHere = !state.seatsOf(take.sessionToken()).isEmpty();
        String refusal = seatedHere && !state.test() ? ALREADY_SEATED
                : !state.seat(take.seat()).isEmpty() ? SEAT_TAKEN
                : null;
        if (refusal != null) {
            if (!(seatedHere && state.test())) {
                take.onRefused().run();
            }
            reject(take.sink(), take.cmdId(), refusal);
            return;
        }
        bind(state.withSeat(take.seat(), SeatState.bound(take.sessionToken(), take.pseudo())), take.sessionToken());
    }

    /**
     * Saves {@code next}, where a seat was just bound to {@code token}, tells the lobby ({@link TableEvents#seatTaken})
     * and only then adopts it: the lobby knows before any view goes out, as for a leave.
     */
    private void bind(TableState next, String token) {
        TableState saved = persist(next, List.of());
        events.seatTaken(token);
        adopt(saved);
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
        if (!next.allSeatedAndReady()) {
            change(next, List.of());
            return;
        }
        long seed = seeds.getAsLong();
        change(next.withGame(Engine.newGame(seed)), counted(CounterIncrement.Event.STARTED));
        log.atInfo().addKeyValue("tableId", tableId).addKeyValue("version", state.version())
                .addKeyValue("seed", seed).log("game started");
    }

    /** Before the game, the seat binding moves to the free seat {@code to}, not ready (AD-13). */
    private void onChangeSeat(ChangeSeat move) {
        SeatState from = state.seat(move.seat());
        String refusal = !from.isBoundTo(move.sessionToken()) ? NOT_YOUR_SEAT
                : state.game().isPresent() ? GAME_STARTED
                : !state.seat(move.to()).isEmpty() ? SEAT_TAKEN
                : null;
        if (refusal != null) {
            reject(move.sink(), move.cmdId(), refusal);
            return;
        }
        bind(state.withSeat(move.seat(), SeatState.EMPTY)
                .withSeat(move.to(), SeatState.bound(from.sessionToken(), from.pseudo())), from.sessionToken());
    }

    /**
     * Before the game, frees the seat; the others keep their Prêt. The lobby is told first, so the session is released
     * before its connections hear {@code exit LEFT} and may sit elsewhere. The last one to leave closes the table.
     */
    private void onLeave(Leave leave) {
        String refusal = !state.seat(leave.seat()).isBoundTo(leave.sessionToken()) ? NOT_YOUR_SEAT
                : state.game().isPresent() ? GAME_STARTED
                : null;
        if (refusal != null) {
            reject(leave.sink(), leave.cmdId(), refusal);
            return;
        }
        freeSeat(leave.seat(), leave.sessionToken());
    }

    /**
     * Before the game, every seat of the expired session is freed as by a leave, one change each (several only at a
     * test table); during the game nothing changes.
     */
    private void onSessionExpired(SessionExpired expired) {
        if (state.game().isPresent()) {
            return;
        }
        for (Seat seat : state.seatsOf(expired.sessionToken())) {
            if (closed) {
                return;
            }
            freeSeat(seat, expired.sessionToken());
        }
    }

    /**
     * Frees {@code seat}, bound to {@code token}. When {@code token} still holds another seat here (a test table), it
     * is only a change: saved, adopted, shown to every watcher. Otherwise it is a leave: the lobby is told first, then
     * every connection of {@code token} gets {@code exit LEFT}, then the others get one view, or {@code exit CLOSED}
     * when nobody is seated any more. The snapshot is saved, or deleted for a close, before anybody is told: a store
     * failure changes nothing.
     */
    private void freeSeat(Seat seat, String token) {
        TableState next = state.withSeat(seat, SeatState.EMPTY);
        if (!next.seatsOf(token).isEmpty()) {
            change(next, List.of());
            return;
        }
        boolean last = next.noneSeated();
        TableState saved = last ? null : persist(next, List.of());
        if (last) {
            snapshots.delete(tableId, List.of());
        }
        events.seatLeft(token);
        List<Watcher> leaving = watchers.values().stream().filter(w -> w.sessionToken().equals(token)).toList();
        watchers.values().removeIf(w -> w.sessionToken().equals(token));
        leaving.forEach(watcher -> watcher.sink().exit(tableId, LEFT));
        if (last) {
            shut(next, CLOSED);
        } else {
            adopt(saved);
        }
    }

    /**
     * The table is empty ({@link #CLOSED}) or nobody plays it any more ({@link #CANCELLED}): every remaining watcher
     * hears {@code exit} with {@code reason} before the lobby is told (AD-1). Every session still seated is released
     * first, as {@link #onLeave} does, so it may sit elsewhere as soon as it hears its {@code exit}. The snapshot is
     * deleted before anything else: if that throws, the table neither closes nor tells anybody.
     */
    private void close(TableState last, String reason) {
        snapshots.delete(tableId, List.of());
        shut(last, reason);
    }

    /** {@link #close} once the snapshot is deleted. */
    private void shut(TableState last, String reason) {
        state = last.nextVersion();
        closed = true;
        turnTimers.values().forEach(ScheduledTimer::cancel);
        turnTimers.clear();
        deadlines.clear();
        if (displayTimer != null) {
            displayTimer.cancel();
            displayTimer = null;
        }
        last.seats().stream().filter(seat -> !seat.isEmpty()).map(SeatState::sessionToken).distinct()
                .forEach(events::seatLeft);
        List<Watcher> remaining = List.copyOf(watchers.values());
        watchers.clear();
        remaining.forEach(watcher -> watcher.sink().exit(tableId, reason));
        log.atInfo().addKeyValue("tableId", tableId).addKeyValue("version", state.version())
                .addKeyValue("reason", reason).log("table closed");
        events.closed();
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
        if (state.pause().isPresent()) {
            reject(play.sink(), play.cmdId(), PAUSED); // the end of the deal is on show; GAME_OVER is the engine's
            return;
        }
        GameState current = game.get();
        Decision decision = Engine.decide(current, play.action(), Rng.of(current.dealSeed(), current.rngCounter()));
        switch (decision) {
            case Decision.Rejected rejected -> reject(play.sink(), play.cmdId(), rejected.code().name());
            case Decision.Accepted accepted ->
                    accept(play.seat(), state.seat(play.seat()).afterOwnMove(), accepted);
        }
    }

    private void onTurnTimeout(TurnTimeout timeout) {
        Long deadline = deadlines.get(timeout.seat());
        if (!timeout.timer().isCurrent(state.version()) || deadline == null || state.pause().isPresent()) {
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
        if (!forced.timer().isCurrent(state.version()) || state.pause().isPresent()) {
            return; // stale: a command came first
        }
        state.game().flatMap(Engine::forcedSeat).ifPresent(seat -> autoPlay(seat, AutoPlay.Reason.FORCED));
    }

    /**
     * Ends the pause on at the token's version: {@code TRICK} gives way to {@code DEAL_SCORE}, which gives way to the
     * next deal, or to a {@code GAME_OVER} without a pause.
     */
    private void onDisplayOver(DisplayOver over) {
        if (!over.timer().isCurrent(state.version()) || state.pause().isEmpty()) {
            return; // stale: the table changed since it was armed
        }
        GameState game = state.game().orElseThrow();
        switch (state.pause().get()) {
            case TRICK -> change(state.withPause(Pause.DEAL_SCORE), List.of());
            case DEAL_SCORE -> {
                if (game.phase() == Phase.DEAL_OVER) {
                    GameState next = Engine.nextDeal(game, Rng.of(game.dealSeed(), game.rngCounter())).state();
                    change(state.withoutPause().withGame(next), List.of());
                    log.atInfo().addKeyValue("tableId", tableId).addKeyValue("version", state.version())
                            .addKeyValue("seed", next.dealSeed()).addKeyValue("dealer", next.dealer().name())
                            .log("next deal");
                } else {
                    change(state.withoutPause(), List.of());
                    log.atInfo().addKeyValue("tableId", tableId).addKeyValue("version", state.version())
                            .addKeyValue("winner", game.winner().map(Enum::name).orElse("")).log("game over");
                }
            }
        }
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
                accept(seat, state.seat(seat).afterAutoPlay(reason), accepted);
                log.atInfo().addKeyValue("tableId", tableId).addKeyValue("version", state.version())
                        .addKeyValue("seat", seat.name()).addKeyValue("reason", reason.name()).log("auto play");
            }
        }
    }

    /**
     * Adopts an accepted move of {@code seat}, which gets a fresh chrono should it stay in {@code toAct}, with its
     * absence count {@code counted} in the same change (FR-47). The move that plays out the deal sets the
     * {@link Pause#TRICK} pause in the same change. The move that reaches {@code GAME_OVER} counts {@code finished}.
     * The move that leaves the four seats absent cancels the game, which counts nothing.
     */
    private void accept(Seat seat, SeatState counted, Decision.Accepted accepted) {
        GameState next = accepted.state();
        boolean playedOut = next.phase() == Phase.DEAL_OVER || next.phase() == Phase.GAME_OVER;
        TableState after = state.withSeat(seat, counted).withGame(next);
        if (after.allAbsent()) {
            close(after, CANCELLED);
            return;
        }
        TableState saved = persist(playedOut ? after.withPause(Pause.TRICK) : after,
                next.phase() == Phase.GAME_OVER ? counted(CounterIncrement.Event.FINISHED) : List.of());
        deadlines.remove(seat); // once saved: a failed save keeps the seat's chrono as it was
        adopt(saved);
        if (playedOut) {
            log.atInfo().addKeyValue("tableId", tableId).addKeyValue("version", state.version())
                    .addKeyValue("phase", next.phase().name()).log("deal played out");
        }
    }

    /** The increment of {@code event} for this table's kind (AD-10): {@code test} for a test table. */
    private List<CounterIncrement> counted(CounterIncrement.Event event) {
        return List.of(CounterIncrement.of(event,
                state.test() ? CounterIncrement.Kind.TEST : CounterIncrement.Kind.REAL));
    }

    /** Saves {@code next} at the next version with {@code increments}, then adopts it ({@link #adopt}). */
    private void change(TableState next, List<CounterIncrement> increments) {
        adopt(persist(next, increments));
    }

    /**
     * Encodes {@code next} at the next version and saves it with {@code increments} (AD-3), changing nothing else:
     * if the save throws, the table is as it was. Returns the saved state, to adopt. The payload is never logged.
     */
    private TableState persist(TableState next, List<CounterIncrement> increments) {
        TableState versioned = next.nextVersion();
        snapshots.save(new Snapshot(tableId, versioned.version(), codec.schemaVersion(), codec.encode(versioned)),
                increments);
        return versioned;
    }

    /**
     * Adopts {@code saved}, already at its version, and re-arms the timers, then sends the views. With a pause on,
     * only its display timer is armed. Otherwise the turn timers are, and the table tells itself a {@link ForcedPlay}
     * if a seat is forced: that message is queued before any view goes out, so it comes before any command answering
     * that view.
     */
    private void adopt(TableState saved) {
        state = saved;
        if (displayTimer != null) {
            displayTimer.cancel();
            displayTimer = null;
        }
        if (state.pause().isPresent()) {
            Pause pause = state.pause().get();
            turnTimers.values().forEach(ScheduledTimer::cancel);
            turnTimers.clear();
            deadlines.clear();
            displayTimer = scheduler.schedule(this,
                    new DisplayOver(new TimerToken<>(state.version(), Timer.DISPLAY)), pause.durationMs());
            log.atInfo().addKeyValue("tableId", tableId).addKeyValue("version", state.version())
                    .addKeyValue("pause", pause.name()).log("display pause");
        } else {
            armTurns();
            state.game().flatMap(Engine::forcedSeat)
                    .ifPresent(seat -> tell(new ForcedPlay(new TimerToken<>(state.version(), Timer.FORCED))));
        }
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
        for (TableView view : viewsFor(watcher.sessionToken(), watcher.watchSeats())) {
            watcher.sink().view(view);
        }
    }

    /** {@link #viewsFor(String, Set)} for a watcher of every seat. */
    List<TableView> viewsFor(String token) {
        return viewsFor(token, Set.of());
    }

    /**
     * One view per seat bound to {@code token}, or the watcher view when it holds none (AD-6, AD-13). At a test table,
     * with {@code watchSeats} (entry 9), only the held seats among them; the watcher view when it holds none of them,
     * so a tab of a seat not held, yet or any more, still sees the table. A real table ignores {@code watchSeats}.
     */
    List<TableView> viewsFor(String token, Set<Seat> watchSeats) {
        List<TableView.SeatSummary> summaries = new ArrayList<>(Seat.values().length);
        for (Seat seat : Seat.values()) {
            SeatState seatState = state.seat(seat);
            summaries.add(new TableView.SeatSummary(seat, Optional.ofNullable(seatState.pseudo()), seatState.ready()));
        }
        List<Seat> seats = state.seatsOf(token).stream()
                .filter(seat -> !state.test() || watchSeats.isEmpty() || watchSeats.contains(seat)).toList();
        if (seats.isEmpty()) {
            return List.of(new TableView(tableId, state.version(), Optional.empty(), summaries, Optional.empty(),
                    Map.of(), Optional.empty(), state.test()));
        }
        Map<Seat, Long> remaining = state.game().isPresent() ? turnRemainingMs() : Map.of();
        return seats.stream()
                .map(seat -> new TableView(tableId, state.version(), Optional.of(seat), summaries,
                        state.game().map(game -> Engine.viewFor(game, seat)), remaining, state.pause(),
                        state.test()))
                .toList();
    }

    /** The remaining turn time of each seat in {@code toAct}, now, never negative (AD-5). */
    private Map<Seat, Long> turnRemainingMs() {
        long now = clock.nowMillis();
        Map<Seat, Long> remaining = new EnumMap<>(Seat.class);
        deadlines.forEach((seat, deadline) -> remaining.put(seat, Math.max(0, deadline - now)));
        return remaining;
    }

    /** Like {@link #reject}, naming this table, so the connection forgets it if it was the one it watched. */
    private void refuseWatch(Watch watch, String code) {
        log.atInfo().addKeyValue("tableId", tableId).addKeyValue("version", state.version()).addKeyValue("code", code)
                .log("table watch rejected");
        watch.sink().watchRefused(tableId, watch.cmdId(), code);
    }

    private void reject(TableViewSink sink, String cmdId, String code) {
        log.atInfo().addKeyValue("tableId", tableId).addKeyValue("version", state.version()).addKeyValue("code", code)
                .log("table command rejected");
        sink.rejected(cmdId, code);
    }

    /** One connection following the table: its session, the seats of its {@code hello} (empty: every seat). */
    private record Watcher(String sessionToken, Set<Seat> watchSeats, TableViewSink sink) {
    }
}
