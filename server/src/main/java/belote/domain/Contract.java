package belote.domain;

import java.util.Objects;

/** What the taker must make once bidding closes: the last bid (FR-6). Double and capot come in entry 2.2. */
public record Contract(Seat taker, int value, Suit trump) {

    public Contract {
        Objects.requireNonNull(taker, "taker");
        Objects.requireNonNull(trump, "trump");
    }

    static Contract of(Bid bid) {
        return new Contract(bid.seat(), bid.value(), bid.trump());
    }
}
