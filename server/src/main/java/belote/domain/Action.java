package belote.domain;

import java.util.Objects;

/**
 * A player action. Building one never checks the rules: an out-of-range bid is a valid object that
 * {@link Engine#decide} rejects (AD-11).
 */
public sealed interface Action {

    Seat seat();

    /** Bid {@code value} with {@code trump} as trump (FR-3); {@link Bid#CAPOT} bids the capot (FR-4). */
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

    /** Double the last bid (FR-5). */
    record Double(Seat seat) implements Action {
        public Double {
            Objects.requireNonNull(seat, "seat");
        }
    }

    /** Redouble a doubled bid, which closes bidding at once (FR-5, FR-6). */
    record Redouble(Seat seat) implements Action {
        public Redouble {
            Objects.requireNonNull(seat, "seat");
        }
    }

    /**
     * Play {@code card} from the hand (FR-8 to FR-10), declaring {@code declaration} with it: belote or rebelote on a
     * card of the trump king-queen pair (FR-11), else {@link Declaration#NONE}.
     */
    record PlayCard(Seat seat, Card card, Declaration declaration) implements Action {
        public PlayCard {
            Objects.requireNonNull(seat, "seat");
            Objects.requireNonNull(card, "card");
            Objects.requireNonNull(declaration, "declaration");
        }

        /** Plays {@code card} without declaring anything. */
        public PlayCard(Seat seat, Card card) {
            this(seat, card, Declaration.NONE);
        }
    }
}
