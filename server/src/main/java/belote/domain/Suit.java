package belote.domain;

/** The four suits, coded {@code S H D C} (card convention). */
public enum Suit {
    SPADES('S'), HEARTS('H'), DIAMONDS('D'), CLUBS('C');

    private final char code;

    Suit(char code) {
        this.code = code;
    }

    public char code() {
        return code;
    }

    /** The suit coded {@code code}; throws {@link IllegalArgumentException} for any other character. */
    public static Suit of(char code) {
        for (Suit suit : values()) {
            if (suit.code == code) {
                return suit;
            }
        }
        throw new IllegalArgumentException("unknown suit code: " + code);
    }
}
