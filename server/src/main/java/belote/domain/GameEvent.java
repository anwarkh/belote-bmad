package belote.domain;

/** What an accepted action did. Public information only: no event carries a hand or a seed. */
public sealed interface GameEvent {

    /** A new deal is dealt by {@code dealer}. */
    record DealStarted(Seat dealer) implements GameEvent {
    }

    record BidPlaced(Seat seat, int value, Suit trump) implements GameEvent {
    }

    record Passed(Seat seat) implements GameEvent {
    }

    record BiddingClosed(Contract contract) implements GameEvent {
    }

    /** All four seats passed without a bid: the cards are dealt again by {@code newDealer} (FR-6). */
    record Redealt(Seat newDealer) implements GameEvent {
    }
}
