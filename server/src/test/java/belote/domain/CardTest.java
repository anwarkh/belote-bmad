package belote.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

import org.junit.jupiter.api.Test;

/** FR-1: 32 cards, standard order and points, card codes. */
class CardTest {

    @Test
    void deckHas32DistinctCardsInAFixedOrder() {
        assertThat(Card.DECK).hasSize(32);
        assertThat(new HashSet<>(Card.DECK)).hasSize(32);
        assertThat(Card.DECK.getFirst().code()).isEqualTo("7S");
        assertThat(Card.DECK.get(7).code()).isEqualTo("AS");
        assertThat(Card.DECK.getLast().code()).isEqualTo("AC");
    }

    @Test
    void codesRoundTrip() {
        assertThat(new Card(Rank.JACK, Suit.HEARTS).code()).isEqualTo("JH");
        assertThat(Card.parse("TD")).isEqualTo(new Card(Rank.TEN, Suit.DIAMONDS));
        Card.DECK.forEach(card -> assertThat(Card.parse(card.code())).isEqualTo(card));
    }

    @Test
    void invalidCodesAreRefused() {
        for (String code : List.of("", "J", "JHX", "1H", "JX", "jh")) {
            assertThatIllegalArgumentException().isThrownBy(() -> Card.parse(code));
        }
        assertThatIllegalArgumentException().isThrownBy(() -> Card.parse(null));
    }

    @Test
    void trumpOrderIsJ9ATKQ87() {
        assertThat(strongestFirst(Comparator.comparingInt(Rank::trumpStrength))).isEqualTo("J9ATKQ87");
    }

    @Test
    void plainOrderIsATKQJ987() {
        assertThat(strongestFirst(Comparator.comparingInt(Rank::plainStrength))).isEqualTo("ATKQJ987");
    }

    @Test
    void trumpPoints() {
        assertThat(points(true)).isEqualTo("7:0 8:0 9:14 T:10 J:20 Q:3 K:4 A:11");
    }

    @Test
    void plainPoints() {
        assertThat(points(false)).isEqualTo("7:0 8:0 9:0 T:10 J:2 Q:3 K:4 A:11");
    }

    @Test
    void cardPointsDependOnTheTrumpSuit() {
        assertThat(Card.parse("JH").points(Suit.HEARTS)).isEqualTo(20);
        assertThat(Card.parse("JH").points(Suit.SPADES)).isEqualTo(2);
        int total = Card.DECK.stream().mapToInt(card -> card.points(Suit.CLUBS)).sum();
        assertThat(total).isEqualTo(152); // 162 with the ten of der (FR-12)
    }

    private static String strongestFirst(Comparator<Rank> order) {
        return Arrays.stream(Rank.values()).sorted(order.reversed())
                .map(rank -> String.valueOf(rank.code())).reduce("", String::concat);
    }

    private static String points(boolean trump) {
        return String.join(" ", Arrays.stream(Rank.values()).map(r -> r.code() + ":" + r.points(trump)).toList());
    }
}
