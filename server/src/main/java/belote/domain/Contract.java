package belote.domain;

import java.util.Objects;

/** What the taker must make once bidding closes: the last bid, at its level (FR-6). */
public record Contract(Seat taker, int value, Suit trump, Level level) {

    /** Simple, doubled or redoubled (FR-5). */
    public enum Level {
        SIMPLE, DOUBLED, REDOUBLED
    }

    public Contract {
        Objects.requireNonNull(taker, "taker");
        Objects.requireNonNull(trump, "trump");
        Objects.requireNonNull(level, "level");
    }

    /** The taker must make every trick (FR-13). */
    public boolean isCapot() {
        return value == Bid.CAPOT;
    }

    static Contract of(Bid bid, Level level) {
        return new Contract(bid.seat(), bid.value(), bid.trump(), level);
    }
}
