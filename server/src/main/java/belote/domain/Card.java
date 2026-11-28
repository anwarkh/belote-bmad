package belote.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** A card of the 32-card deck (FR-1), coded rank + suit, e.g. {@code JH} for the jack of hearts. */
public record Card(Rank rank, Suit suit) {

    /** The 32 cards in a fixed order: suits S H D C, each from 7 to ace. Every shuffle starts from this order. */
    public static final List<Card> DECK = deck();

    public Card {
        Objects.requireNonNull(rank, "rank");
        Objects.requireNonNull(suit, "suit");
    }

    public String code() {
        return String.valueOf(rank.code()) + suit.code();
    }

    /** The card coded {@code code}; throws {@link IllegalArgumentException} if it is not a card code. */
    public static Card parse(String code) {
        if (code == null || code.length() != 2) {
            throw new IllegalArgumentException("not a card code: " + code);
        }
        return new Card(Rank.of(code.charAt(0)), Suit.of(code.charAt(1)));
    }

    /** Card points when {@code trump} is the trump suit. */
    public int points(Suit trump) {
        return rank.points(suit == trump);
    }

    @Override
    public String toString() {
        return code();
    }

    private static List<Card> deck() {
        List<Card> cards = new ArrayList<>(32);
        for (Suit suit : Suit.values()) {
            for (Rank rank : Rank.values()) {
                cards.add(new Card(rank, suit));
            }
        }
        return List.copyOf(cards);
    }
}
