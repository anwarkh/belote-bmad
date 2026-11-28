package belote.domain;

import java.util.Objects;

/**
 * A player action. Building one never checks the rules: an out-of-range bid is a valid object that
 * {@link Engine#decide} rejects (AD-11).
 */
public sealed interface Action {

    Seat seat();

    /** Bid {@code value} with {@code trump} as trump (FR-3). */
    record PlaceBid(Seat seat, int value, Suit trump) implements Action {
        public PlaceBid {
            Objects.requireNonNull(seat, "seat");
            Objects.requireNonNull(trump, "trump");
        }
    }

    record Pass(Seat seat) implements Action {
        public Pass {
            Objects.requireNonNull(seat, "seat");
        }
    }
}
