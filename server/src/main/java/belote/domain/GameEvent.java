package belote.domain;

/** What an accepted action did. Public information only: no event carries a hand or a seed. */
public sealed interface GameEvent {

    /** A new deal is dealt by {@code dealer}: after a redeal (FR-6) or by {@link Engine#nextDeal}. */
    record DealStarted(Seat dealer) implements GameEvent {
    }

    record BidPlaced(Seat seat, int value, Suit trump) implements GameEvent {
    }

    record Passed(Seat seat) implements GameEvent {
    }

    /** {@code seat} doubled the last bid (FR-5). */
    record Doubled(Seat seat) implements GameEvent {
    }

    /** {@code seat} redoubled; bidding closes right after (FR-6). */
    record Redoubled(Seat seat) implements GameEvent {
    }

    record BiddingClosed(Contract contract) implements GameEvent {
    }

    /** All four seats passed without a bid: the cards are dealt again by {@code newDealer} (FR-6). */
    record Redealt(Seat newDealer) implements GameEvent {
    }

    /** {@code seat} declared belote or rebelote (FR-11). Emitted right before the {@link CardPlayed} of that card. */
    record Declared(Seat seat, Declaration declaration) implements GameEvent {
    }

    /** {@code seat} played {@code card} into the current trick. */
    record CardPlayed(Seat seat, Card card) implements GameEvent {
    }

    /** {@code trick} is complete; its winner leads the next one (FR-7). */
    record TrickWon(Trick trick) implements GameEvent {
    }

    /** The eighth trick is complete: the deal is played out. Emitted right after the last {@link TrickWon}. */
    record DealPlayed() implements GameEvent {
    }

    /** The played-out deal is scored (FR-12 to FR-15). Emitted right after {@link DealPlayed}. */
    record DealScored(DealResult result) implements GameEvent {
    }

    /**
     * The game is over: {@code winner} reached the target first, or with the higher score (FR-16). Emitted right after
     * the {@link DealScored} of the last deal.
     */
    record GameOver(Team winner) implements GameEvent {
    }
}
