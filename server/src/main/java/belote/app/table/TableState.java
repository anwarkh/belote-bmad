package belote.app.table;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import belote.domain.GameState;
import belote.domain.Phase;
import belote.domain.Seat;

/**
 * The whole state of a table (AD-14), immutable: the game once started, the four seats indexed by
 * {@link Seat#ordinal()}, the display {@link Pause} on after a played-out deal, if any, and the {@code version},
 * incremented by every change (AD-1, AD-6). {@code test} marks a test table (FR-42, AD-10): set at birth, never
 * changed; there one session may hold several seats.
 */
public record TableState(Optional<GameState> game, List<SeatState> seats, Optional<Pause> pause, long version,
        boolean test) {

    public static final TableState INITIAL = new TableState(Optional.empty(),
            List.of(SeatState.EMPTY, SeatState.EMPTY, SeatState.EMPTY, SeatState.EMPTY), Optional.empty(), 0);

    /** A real table's state. */
    public TableState(Optional<GameState> game, List<SeatState> seats, Optional<Pause> pause, long version) {
        this(game, seats, pause, version, false);
    }

    /** The initial state of a test table: {@link #INITIAL}, marked {@code test}. */
    public static TableState forTest() {
        return new TableState(INITIAL.game, INITIAL.seats, INITIAL.pause, INITIAL.version, true);
    }

    public TableState {
        Objects.requireNonNull(game, "game");
        Objects.requireNonNull(pause, "pause");
        if (pause.isPresent() && game.map(g -> g.phase() != Phase.DEAL_OVER && g.phase() != Phase.GAME_OVER)
                .orElse(true)) {
            throw new IllegalArgumentException("a pause comes only after a played-out deal");
        }
        seats = List.copyOf(seats);
        if (seats.size() != Seat.values().length) {
            throw new IllegalArgumentException("a table has four seats: " + seats.size());
        }
        if (version < 0) {
            throw new IllegalArgumentException("negative version");
        }
    }

    public SeatState seat(Seat seat) {
        return seats.get(seat.ordinal());
    }

    /** The seats bound to {@code token}, in N, E, S, W order. */
    public List<Seat> seatsOf(String token) {
        List<Seat> bound = new ArrayList<>();
        for (Seat seat : Seat.values()) {
            if (seat(seat).isBoundTo(token)) {
                bound.add(seat);
            }
        }
        return bound;
    }

    /** Whether no seat is bound: the table closes once its last seated player leaves. */
    public boolean noneSeated() {
        return seats.stream().allMatch(SeatState::isEmpty);
    }

    /** Whether the four seats are bound, none of them to {@code token}. */
    public boolean fullWithout(String token) {
        return seats.stream().noneMatch(SeatState::isEmpty) && seatsOf(token).isEmpty();
    }

    public boolean allSeatedAndReady() {
        return seats.stream().allMatch(seat -> !seat.isEmpty() && seat.ready());
    }

    /** Whether the four seats are bound and every one of them is absent (FR-47): nobody plays this table any more. */
    public boolean allAbsent() {
        return seats.stream().allMatch(seat -> !seat.isEmpty() && seat.isAbsent());
    }

    /** This state with {@code seat} replaced. The version is left as is: {@link TableActor} bumps it. */
    TableState withSeat(Seat seat, SeatState state) {
        List<SeatState> next = new ArrayList<>(seats);
        next.set(seat.ordinal(), state);
        return new TableState(game, next, pause, version, test);
    }

    TableState withGame(GameState state) {
        return new TableState(Optional.of(state), seats, pause, version, test);
    }

    TableState withPause(Pause next) {
        return new TableState(game, seats, Optional.of(next), version, test);
    }

    TableState withoutPause() {
        return new TableState(game, seats, Optional.empty(), version, test);
    }

    TableState nextVersion() {
        return new TableState(game, seats, pause, version + 1, test);
    }
}
