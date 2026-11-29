package belote.domain;

import java.util.Objects;

/**
 * The result of a played-out deal (FR-12 to FR-15), computed by {@link Scoring}. {@link Engine} adds its points to
 * the game score ({@link GameState.Score#plus}).
 *
 * @param contract the contract played
 * @param made     whether the taker's team made it
 * @param line     the FR-14 barème line that applied
 * @param ns       the NS team's figures
 * @param ew       the EW team's figures
 */
public record DealResult(Contract contract, boolean made, Line line, TeamResult ns, TeamResult ew) {

    /** The nine lines of the FR-14 barème. */
    public enum Line {
        SIMPLE_MADE, SIMPLE_FAILED,
        DOUBLED_MADE, DOUBLED_FAILED,
        REDOUBLED_MADE, REDOUBLED_FAILED,
        CAPOT_MADE, CAPOT_FAILED,
        UNANNOUNCED_CAPOT;

        /** Whether this line is a made contract. */
        public boolean made() {
            return switch (this) {
                case SIMPLE_MADE, DOUBLED_MADE, REDOUBLED_MADE, CAPOT_MADE, UNANNOUNCED_CAPOT -> true;
                case SIMPLE_FAILED, DOUBLED_FAILED, REDOUBLED_FAILED, CAPOT_FAILED -> false;
            };
        }
    }

    /**
     * One team's figures.
     *
     * @param cardPoints raw card points of its tricks, dix de der included (the two teams total 162)
     * @param rounded    {@code cardPoints} rounded to the nearest ten, 5 rounding up (FR-12)
     * @param belote     the belote points it keeps: 20 when it declared belote and rebelote and FR-15 lets it keep
     *                   them, else 0
     * @param points     the deal points it scores, belote included (FR-14)
     */
    public record TeamResult(int cardPoints, int rounded, int belote, int points) {
        public TeamResult {
            if (cardPoints < 0 || rounded < 0 || belote < 0 || points < 0) {
                throw new IllegalArgumentException("negative figure");
            }
        }
    }

    public DealResult {
        Objects.requireNonNull(contract, "contract");
        Objects.requireNonNull(line, "line");
        Objects.requireNonNull(ns, "ns");
        Objects.requireNonNull(ew, "ew");
        if (made != line.made()) {
            throw new IllegalArgumentException("made " + made + " on line " + line);
        }
    }

    public TeamResult of(Team team) {
        return team == Team.NS ? ns : ew;
    }
}
