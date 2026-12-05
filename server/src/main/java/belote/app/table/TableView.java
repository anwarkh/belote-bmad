package belote.app.table;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import belote.domain.PlayerView;
import belote.domain.Seat;

/**
 * What one connection sees of a table (AD-6, AD-13): a seat's view, with that seat's {@link PlayerView} once the
 * game has started, or the watcher view of a session holding no seat, with neither {@code seat} nor {@code game}.
 */
public record TableView(String tableId, long version, Optional<Seat> seat, List<SeatSummary> seats,
        Optional<PlayerView> game) {

    /** Public summary of one seat: who holds it, if anyone, and whether they are ready. */
    public record SeatSummary(Seat seat, Optional<String> pseudo, boolean ready) {
        public SeatSummary {
            Objects.requireNonNull(seat, "seat");
            Objects.requireNonNull(pseudo, "pseudo");
        }
    }

    public TableView {
        Objects.requireNonNull(tableId, "tableId");
        Objects.requireNonNull(seat, "seat");
        seats = List.copyOf(seats);
        Objects.requireNonNull(game, "game");
        if (seat.isEmpty() && game.isPresent()) {
            throw new IllegalArgumentException("a watcher view holds no game (AD-6)");
        }
        game.ifPresent(view -> {
            if (view.seat() != seat.get()) {
                throw new IllegalArgumentException("the game view of " + view.seat() + " in the view of " + seat);
            }
        });
    }
}
