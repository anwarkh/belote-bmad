package belote.app.table;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import belote.app.Actor;
import belote.app.table.TableMessage.Play;
import belote.app.table.TableMessage.SetReady;
import belote.app.table.TableMessage.TakeSeat;
import belote.app.table.TableMessage.Unwatch;
import belote.app.table.TableMessage.Watch;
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
 * <p>This entry has no chrono, no automatic play and no next deal: a played-out deal stays in {@code DEAL_OVER}.
 * Logs carry the {@code tableId}, the {@code version} and the game seed, never a pseudo or a token (AD-7).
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
    private final Map<String, Watcher> watchers = new LinkedHashMap<>();
    private TableState state = TableState.INITIAL;

    /** @param seeds draws the seed of each new game ({@code SecureRandom} in production, fixed in tests) */
    public TableActor(String tableId, LongSupplier seeds) {
        super("table-" + tableId);
        this.tableId = Objects.requireNonNull(tableId, "tableId");
        this.seeds = Objects.requireNonNull(seeds, "seeds");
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
        watchers.putIfAbsent(take.connId(), new Watcher(take.sessionToken(), take.sink()));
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
            case Decision.Accepted accepted -> {
                change(state.withGame(accepted.state()));
                if (accepted.state().phase() != Phase.BIDDING && accepted.state().phase() != Phase.PLAYING) {
                    log.atInfo().addKeyValue("tableId", tableId).addKeyValue("version", state.version())
                            .addKeyValue("phase", accepted.state().phase().name()).log("deal played out");
                }
            }
        }
    }

    private void change(TableState next) {
        state = next.nextVersion();
        watchers.values().forEach(this::send);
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
            return List.of(new TableView(tableId, state.version(), Optional.empty(), summaries, Optional.empty()));
        }
        return seats.stream()
                .map(seat -> new TableView(tableId, state.version(), Optional.of(seat), summaries,
                        state.game().map(game -> Engine.viewFor(game, seat))))
                .toList();
    }

    private void reject(TableViewSink sink, String cmdId, String code) {
        log.atInfo().addKeyValue("tableId", tableId).addKeyValue("version", state.version()).addKeyValue("code", code)
                .log("table command rejected");
        sink.rejected(cmdId, code);
    }

    private record Watcher(String sessionToken, TableViewSink sink) {
    }
}
