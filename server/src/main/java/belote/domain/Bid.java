package belote.domain;

import java.util.Objects;

/** A bid placed during the auction: a value from 90 to 180 by steps of 10, and a trump suit (FR-3). */
public record Bid(Seat seat, int value, Suit trump) {

    public static final int MIN_VALUE = 90;
    public static final int MAX_VALUE = 180;
    public static final int STEP = 10;

    public Bid {
        Objects.requireNonNull(seat, "seat");
        Objects.requireNonNull(trump, "trump");
    }
}
