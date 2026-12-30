package belote.app.table;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import belote.domain.PlayerView;
import belote.domain.Seat;

/**
 * What one connection sees of a table (AD-6, AD-13): a seat's view, with that seat's {@link PlayerView} once the
 * game has started, or the watcher view of a session holding no seat, with neither {@code seat} nor {@code game}.
 *
 * @param turnRemainingMs the remaining turn time of each seat in {@code toAct}, in milliseconds, as of when the view
 *                        was built (AD-5): never a date, never negative. Empty without a game or a seat to act.
 * @param pause           the display pause on after the eighth trick, if any (AD-5); only with a game, and never
 *                        with turn times
 * @param test            whether the table is a test table (FR-42), on every view of it
 */
public record TableView(String tableId, long version, Optional<Seat> seat, List<SeatSummary> seats,
        Optional<PlayerView> game, Map<Seat, Long> turnRemainingMs, Optional<Pause> pause, boolean test) {

    /** A view of a real table. */
    public TableView(String tableId, long version, Optional<Seat> seat, List<SeatSummary> seats,
            Optional<PlayerView> game, Map<Seat, Long> turnRemainingMs, Optional<Pause> pause) {
        this(tableId, version, seat, seats, game, turnRemainingMs, pause, false);
    }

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
        Objects.requireNonNull(turnRemainingMs, "turnRemainingMs");
        Map<Seat, Long> remaining = new EnumMap<>(Seat.class);
        remaining.putAll(turnRemainingMs);
        turnRemainingMs = Collections.unmodifiableMap(remaining);
        if (seat.isEmpty() && game.isPresent()) {
            throw new IllegalArgumentException("a watcher view holds no game (AD-6)");
        }
        if (game.isEmpty() && !turnRemainingMs.isEmpty()) {
            throw new IllegalArgumentException("turn times come with a game view");
        }
        Objects.requireNonNull(pause, "pause");
        if (pause.isPresent() && (game.isEmpty() || !turnRemainingMs.isEmpty())) {
            throw new IllegalArgumentException("a pause comes with a game view and no turn time");
        }
        if (turnRemainingMs.values().stream().anyMatch(ms -> ms < 0)) {
            throw new IllegalArgumentException("a negative remaining time");
        }
        game.ifPresent(view -> {
            if (view.seat() != seat.get()) {
                throw new IllegalArgumentException("the game view of " + view.seat() + " in the view of " + seat);
            }
        });
    }
}
