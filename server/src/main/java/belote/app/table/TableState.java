package belote.app.table;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import belote.domain.GameState;
import belote.domain.Seat;

/**
 * The whole state of a table (AD-14), immutable: the game once started, the four seats indexed by
 * {@link Seat#ordinal()} and the {@code version}, incremented by every change (AD-1, AD-6).
 */
public record TableState(Optional<GameState> game, List<SeatState> seats, long version) {

    public static final TableState INITIAL = new TableState(Optional.empty(),
            List.of(SeatState.EMPTY, SeatState.EMPTY, SeatState.EMPTY, SeatState.EMPTY), 0);

    public TableState {
        Objects.requireNonNull(game, "game");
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

    public boolean allSeatedAndReady() {
        return seats.stream().allMatch(seat -> !seat.isEmpty() && seat.ready());
    }

    /** This state with {@code seat} replaced. The version is left as is: {@link TableActor} bumps it. */
    TableState withSeat(Seat seat, SeatState state) {
        List<SeatState> next = new ArrayList<>(seats);
        next.set(seat.ordinal(), state);
        return new TableState(game, next, version);
    }

    TableState withGame(GameState state) {
        return new TableState(Optional.of(state), seats, version);
    }

    TableState nextVersion() {
        return new TableState(game, seats, version + 1);
    }
}
