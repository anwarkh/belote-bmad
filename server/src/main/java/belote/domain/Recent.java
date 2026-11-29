package belote.domain;

import java.util.Objects;
import java.util.Optional;

/**
 * What just happened, shown to every seat: the last complete trick of the deal, the last accepted move, the last
 * belote or rebelote of the deal and the result of the last scored deal.
 *
 * @param lastTrick  the last complete trick of the current deal, empty before the first one is complete
 * @param lastMove   the last accepted player action, bids and auto-played ones included, empty at the start of a
 *                   game and of every new deal, whether dealt by {@link Engine#nextDeal} or by a redeal after four
 *                   passes (FR-6, FR-17)
 * @param belote     the last belote or rebelote declared in the current deal, empty before the first one
 * @param dealResult the result of the last scored deal (FR-12 to FR-15, FR-17): set by the eighth trick, kept
 *                   across the next deal (redeals included) until the following one is scored; empty until the
 *                   first deal of the game is scored
 */
public record Recent(Optional<Trick> lastTrick, Optional<Move> lastMove, Optional<Declared> belote,
        Optional<DealResult> dealResult) {

    public static final Recent NONE = new Recent(Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.empty());

    /**
     * An accepted action by {@code seat}.
     *
     * @param auto true when the action came from an {@link Action.AutoPlay}: the server played it for the seat (FR-19,
     *             FR-20); {@code action} is then the player action the engine chose
     */
    public record Move(Seat seat, Action action, boolean auto) {
        public Move {
            Objects.requireNonNull(seat, "seat");
            Objects.requireNonNull(action, "action");
        }
    }

    /** {@code seat} declared belote or rebelote (FR-11); never {@link Declaration#NONE}. */
    public record Declared(Seat seat, Declaration declaration) {
        public Declared {
            Objects.requireNonNull(seat, "seat");
            Objects.requireNonNull(declaration, "declaration");
            if (declaration == Declaration.NONE) {
                throw new IllegalArgumentException("NONE is not a declaration");
            }
        }
    }

    public Recent {
        Objects.requireNonNull(lastTrick, "lastTrick");
        Objects.requireNonNull(lastMove, "lastMove");
        Objects.requireNonNull(belote, "belote");
        Objects.requireNonNull(dealResult, "dealResult");
    }

    public Recent withLastTrick(Trick trick) {
        return new Recent(Optional.of(trick), lastMove, belote, dealResult);
    }

    public Recent withLastMove(Move move) {
        return new Recent(lastTrick, Optional.of(move), belote, dealResult);
    }

    public Recent withBelote(Declared declared) {
        return new Recent(lastTrick, lastMove, Optional.of(declared), dealResult);
    }

    public Recent withDealResult(DealResult result) {
        return new Recent(lastTrick, lastMove, belote, Optional.of(result));
    }
}
