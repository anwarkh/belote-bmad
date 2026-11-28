package belote.domain;

/**
 * The eight ranks, coded {@code 7 8 9 T J Q K A} (card convention), with their standard belote order and points
 * (FR-1). Trump order: J 9 A T K Q 8 7. Plain order: A T K Q J 9 8 7.
 */
public enum Rank {
    SEVEN('7', 0, 0, 0, 0),
    EIGHT('8', 1, 1, 0, 0),
    NINE('9', 6, 2, 14, 0),
    TEN('T', 4, 6, 10, 10),
    JACK('J', 7, 3, 20, 2),
    QUEEN('Q', 2, 4, 3, 3),
    KING('K', 3, 5, 4, 4),
    ACE('A', 5, 7, 11, 11);

    private final char code;
    private final int trumpStrength;
    private final int plainStrength;
    private final int trumpPoints;
    private final int plainPoints;

    Rank(char code, int trumpStrength, int plainStrength, int trumpPoints, int plainPoints) {
        this.code = code;
        this.trumpStrength = trumpStrength;
        this.plainStrength = plainStrength;
        this.trumpPoints = trumpPoints;
        this.plainPoints = plainPoints;
    }

    public char code() {
        return code;
    }

    /** Strength within the trump suit: higher beats lower (0 for the 7, 7 for the jack). */
    public int trumpStrength() {
        return trumpStrength;
    }

    /** Strength within a plain suit: higher beats lower (0 for the 7, 7 for the ace). */
    public int plainStrength() {
        return plainStrength;
    }

    /** Card points of this rank, in the trump suit or in a plain suit. */
    public int points(boolean trump) {
        return trump ? trumpPoints : plainPoints;
    }

    /** The rank coded {@code code}; throws {@link IllegalArgumentException} for any other character. */
    public static Rank of(char code) {
        for (Rank rank : values()) {
            if (rank.code == code) {
                return rank;
            }
        }
        throw new IllegalArgumentException("unknown rank code: " + code);
    }
}
