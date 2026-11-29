package belote.domain;

import belote.domain.DealResult.Line;
import belote.domain.DealResult.TeamResult;

/**
 * The deal count (FR-12 to FR-15), and the only place it lives. The taker and the defense are teams: the taker's
 * team and the other one. Order of decision, taker team T, defense D:
 * <ol>
 * <li>an announced capot is made iff T wins all 8 tricks: 500 + T's belote, else failed;</li>
 * <li>otherwise, T winning all 8 tricks always makes the contract, whatever its value: a simple one is paid as an
 * unannounced capot (250 + T's belote), a doubled or redoubled one on its own made line (author's decision,
 * 2026-11-29);</li>
 * <li>otherwise, a numbered contract is made iff T's rounded points plus its belote reach the value (FR-13); the
 * value is only a threshold, never added;</li>
 * <li>failed: T scores 0 and loses its belote, D scores 160, 320, 640 or 500 by level, plus its own belote. Made
 * with D at 0 (doubled, redoubled, capots): D's belote is lost too. Simple made: each team scores its rounded
 * points plus its own belote (FR-14, FR-15).</li>
 * </ol>
 */
public final class Scoring {

    /** Points of every card plus the dix de der. */
    public static final int TOTAL_POINTS = 162;
    static final int SIMPLE_FAILED = 160;
    static final int DOUBLED = 320;
    static final int REDOUBLED = 640;
    static final int CAPOT = 500;
    static final int UNANNOUNCED_CAPOT = 250;

    private Scoring() {
    }

    /**
     * The result of the played-out deal {@code state}; throws {@link IllegalStateException} before
     * {@code DEAL_OVER}.
     */
    public static DealResult score(GameState state) {
        if (state.phase() != Phase.DEAL_OVER) {
            throw new IllegalStateException("the deal is not played out: " + state.phase());
        }
        Contract contract = state.contract().orElseThrow();
        Team taker = contract.taker().team();
        int takerTricks = (int) state.tricks().stream()
                .filter(trick -> trick.winner(contract.trump()).team() == taker).count();
        return score(contract, state.cardPoints(Team.NS), state.cardPoints(Team.EW), state.belotePoints(Team.NS),
                state.belotePoints(Team.EW), takerTricks);
    }

    /**
     * The result from the raw figures of a played-out deal.
     *
     * @param takerTricks the tricks the taker's team won, 0 to 8
     */
    static DealResult score(Contract contract, int nsCardPoints, int ewCardPoints, int nsBelote, int ewBelote,
            int takerTricks) {
        if (nsCardPoints < 0 || ewCardPoints < 0 || nsCardPoints + ewCardPoints != TOTAL_POINTS) {
            throw new IllegalArgumentException("card points must total 162: " + nsCardPoints + "/" + ewCardPoints);
        }
        if (!isBelote(nsBelote) || !isBelote(ewBelote) || nsBelote + ewBelote > GameState.BELOTE_POINTS) {
            throw new IllegalArgumentException("belote points " + nsBelote + "/" + ewBelote);
        }
        if (takerTricks < 0 || takerTricks > GameState.TRICKS_PER_DEAL) {
            throw new IllegalArgumentException("taker tricks " + takerTricks);
        }
        Team taker = contract.taker().team();
        int takerPoints = taker == Team.NS ? nsCardPoints : ewCardPoints;
        int takerBelote = taker == Team.NS ? nsBelote : ewBelote;
        int defensePoints = TOTAL_POINTS - takerPoints;
        int defenseBelote = taker == Team.NS ? ewBelote : nsBelote;
        if (takerTricks == GameState.TRICKS_PER_DEAL && defensePoints != 0) {
            throw new IllegalArgumentException("all tricks to the taker, yet the defense has " + defensePoints);
        }
        boolean allTricks = takerTricks == GameState.TRICKS_PER_DEAL;

        Line line;
        if (contract.isCapot()) {
            line = allTricks ? Line.CAPOT_MADE : Line.CAPOT_FAILED;
        } else {
            boolean made = allTricks || round(takerPoints) + takerBelote >= contract.value();
            line = switch (contract.level()) {
                case SIMPLE -> !made ? Line.SIMPLE_FAILED : allTricks ? Line.UNANNOUNCED_CAPOT : Line.SIMPLE_MADE;
                case DOUBLED -> made ? Line.DOUBLED_MADE : Line.DOUBLED_FAILED;
                case REDOUBLED -> made ? Line.REDOUBLED_MADE : Line.REDOUBLED_FAILED;
            };
        }

        TeamResult takerResult;
        TeamResult defenseResult;
        if (line == Line.SIMPLE_MADE) {
            takerResult = team(takerPoints, takerBelote, round(takerPoints) + takerBelote);
            defenseResult = team(defensePoints, defenseBelote, round(defensePoints) + defenseBelote);
        } else if (line.made()) {
            takerResult = team(takerPoints, takerBelote, base(line) + takerBelote);
            defenseResult = team(defensePoints, 0, 0);
        } else {
            takerResult = team(takerPoints, 0, 0);
            defenseResult = team(defensePoints, defenseBelote, base(line) + defenseBelote);
        }
        TeamResult ns = taker == Team.NS ? takerResult : defenseResult;
        TeamResult ew = taker == Team.NS ? defenseResult : takerResult;
        return new DealResult(contract, line.made(), line, ns, ew);
    }

    /** {@code points} rounded to the nearest ten, 5 rounding up: 85 to 90, 84 to 80, 162 to 160 (FR-12). */
    public static int round(int points) {
        if (points < 0) {
            throw new IllegalArgumentException("negative points: " + points);
        }
        return (points + 5) / 10 * 10;
    }

    /** The points a line pays the team it pays, before belote; not defined for {@code SIMPLE_MADE}. */
    private static int base(Line line) {
        return switch (line) {
            case SIMPLE_FAILED -> SIMPLE_FAILED;
            case DOUBLED_MADE, DOUBLED_FAILED -> DOUBLED;
            case REDOUBLED_MADE, REDOUBLED_FAILED -> REDOUBLED;
            case CAPOT_MADE, CAPOT_FAILED -> CAPOT;
            case UNANNOUNCED_CAPOT -> UNANNOUNCED_CAPOT;
            case SIMPLE_MADE -> throw new IllegalArgumentException("a simple made contract pays the rounded points");
        };
    }

    private static TeamResult team(int cardPoints, int belote, int points) {
        return new TeamResult(cardPoints, round(cardPoints), belote, points);
    }

    private static boolean isBelote(int points) {
        return points == 0 || points == GameState.BELOTE_POINTS;
    }
}
