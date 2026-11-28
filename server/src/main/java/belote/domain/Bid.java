package belote.domain;

import java.util.Objects;

/**
 * A bid placed during the auction: a value from 90 to 180 by steps of 10, or the capot, and a trump suit (FR-3,
 * FR-4).
 */
public record Bid(Seat seat, int value, Suit trump) {

    public static final int MIN_VALUE = 90;
    public static final int MAX_VALUE = 180;
    public static final int STEP = 10;
    /**
     * The capot's bid value, above {@link #MAX_VALUE}: the ceiling of the auction (FR-4). It orders bids, it is not
     * a score: scoring uses {@link #isCapot()}.
     */
    public static final int CAPOT = 250;

    public Bid {
        Objects.requireNonNull(seat, "seat");
        Objects.requireNonNull(trump, "trump");
    }

    public boolean isCapot() {
        return value == CAPOT;
    }
}
