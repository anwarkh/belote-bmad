package belote.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A trick: the cards played in turn from the {@code leader}, at most one per seat (FR-7). The first card is the
 * lead and gives the led suit.
 *
 * @param leader the seat that led the trick
 * @param plays  the cards played so far, in turn order from the leader
 */
public record Trick(Seat leader, List<Play> plays) {

    public static final int SIZE = 4;

    /** One card played by one seat. */
    public record Play(Seat seat, Card card) {
        public Play {
            Objects.requireNonNull(seat, "seat");
            Objects.requireNonNull(card, "card");
        }
    }

    public Trick {
        Objects.requireNonNull(leader, "leader");
        plays = List.copyOf(plays);
        if (plays.size() > SIZE) {
            throw new IllegalArgumentException("more than four cards in a trick: " + plays);
        }
        Seat expected = leader;
        for (Play play : plays) {
            if (play.seat() != expected) {
                throw new IllegalArgumentException("plays out of turn order from " + leader + ": " + plays);
            }
            expected = expected.next();
        }
    }

    /** A trick {@code leader} is about to lead. */
    public static Trick ledBy(Seat leader) {
        return new Trick(leader, List.of());
    }

    /** This trick with {@code card} played by the next seat in turn. */
    public Trick with(Card card) {
        if (isComplete()) {
            throw new IllegalStateException("trick already complete: " + this);
        }
        List<Play> next = new ArrayList<>(plays);
        next.add(new Play(nextSeat(), card));
        return new Trick(leader, next);
    }

    /** The seat that plays next in this trick; the leader when it is empty. */
    public Seat nextSeat() {
        Seat seat = leader;
        for (int i = 0; i < plays.size(); i++) {
            seat = seat.next();
        }
        return seat;
    }

    public boolean isComplete() {
        return plays.size() == SIZE;
    }

    /** The suit of the lead; throws when nothing is played yet. */
    public Suit ledSuit() {
        if (plays.isEmpty()) {
            throw new IllegalStateException("no card led yet");
        }
        return plays.getFirst().card().suit();
    }

    /**
     * The seat holding the trick so far: the highest trump on the table, else the highest card of the led suit.
     * Defined for any non-empty trick, so it also tells who is master of a trick in progress.
     */
    public Seat winner(Suit trump) {
        Suit led = ledSuit();
        Play best = plays.getFirst();
        for (Play play : plays) {
            if (beats(play.card(), best.card(), led, trump)) {
                best = play;
            }
        }
        return best.seat();
    }

    /** Card points of the cards in this trick, {@code trump} being the trump suit (FR-1). */
    public int points(Suit trump) {
        return plays.stream().mapToInt(play -> play.card().points(trump)).sum();
    }

    private static boolean beats(Card card, Card best, Suit led, Suit trump) {
        if (card.suit() == trump) {
            return best.suit() != trump || card.rank().trumpStrength() > best.rank().trumpStrength();
        }
        if (best.suit() == trump || card.suit() != led) {
            return false;
        }
        return card.rank().plainStrength() > best.rank().plainStrength();
    }
}
