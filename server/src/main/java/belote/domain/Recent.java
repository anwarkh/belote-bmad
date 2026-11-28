package belote.domain;

import java.util.Objects;
import java.util.Optional;

/**
 * What just happened, shown to every seat: the last complete trick of the deal and the last accepted move. Entries
 * 2.4 and 2.5 add the belote and the deal result here.
 *
 * @param lastTrick the last complete trick of the current deal, empty before the first one is complete
 * @param lastMove  the last accepted player action, bids included, empty at the start of a game
 */
public record Recent(Optional<Trick> lastTrick, Optional<Move> lastMove) {

    public static final Recent NONE = new Recent(Optional.empty(), Optional.empty());

    /**
     * An accepted action by {@code seat}.
     *
     * @param auto true when the server played it for the seat (FR-19); always false until entry 2.7
     */
    public record Move(Seat seat, Action action, boolean auto) {
        public Move {
            Objects.requireNonNull(seat, "seat");
            Objects.requireNonNull(action, "action");
        }
    }

    public Recent {
        Objects.requireNonNull(lastTrick, "lastTrick");
        Objects.requireNonNull(lastMove, "lastMove");
    }

    public Recent withLastTrick(Trick trick) {
        return new Recent(Optional.of(trick), lastMove);
    }

    public Recent withLastMove(Move move) {
        return new Recent(lastTrick, Optional.of(move));
    }
}
