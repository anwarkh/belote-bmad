package belote.domain;

import static belote.domain.GameStates.rngOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import belote.domain.Action.PlayCard;
import belote.domain.Contract.Level;
import belote.domain.DealResult.Line;
import belote.domain.DealResult.TeamResult;
import belote.domain.Decision.Accepted;
import belote.domain.GameEvent.DealPlayed;
import belote.domain.GameEvent.DealScored;
import belote.domain.GameEvent.TrickWon;

/**
 * FR-12 to FR-15: one test per barème line, priority rule and belote rule, and per row of the scoring matrix. Most
 * tests score raw figures; the last ones go through played-out states. Unless stated, S takes (team NS) at hearts.
 * Arguments of {@link #score}: raw card points NS / EW, belote points NS / EW, tricks won by the taker's team.
 */
class ScoringTest {

    private static final int B = GameState.BELOTE_POINTS;

    private static DealResult score(int value, Level level, int ns, int ew, int nsBelote, int ewBelote, int tricks) {
        return Scoring.score(new Contract(Seat.S, value, Suit.HEARTS, level), ns, ew, nsBelote, ewBelote, tricks);
    }

    private static DealResult simple(int value, int ns, int ew, int nsBelote, int ewBelote, int tricks) {
        return score(value, Level.SIMPLE, ns, ew, nsBelote, ewBelote, tricks);
    }

    private static DealResult capot(int ns, int ew, int nsBelote, int ewBelote, int tricks) {
        return score(Bid.CAPOT, Level.SIMPLE, ns, ew, nsBelote, ewBelote, tricks);
    }

    private static void assertResult(DealResult result, Line line, int ns, int ew) {
        assertThat(result.line()).as("%s", result).isEqualTo(line);
        assertThat(result.made()).isEqualTo(line.made());
        assertThat(result.ns().points()).as("NS of %s", result).isEqualTo(ns);
        assertThat(result.ew().points()).as("EW of %s", result).isEqualTo(ew);
        assertThat(result.of(Team.NS)).isSameAs(result.ns());
        assertThat(result.of(Team.EW)).isSameAs(result.ew());
    }

    // --- rounding (FR-12) ------------------------------------------------------------------------------------

    @Test
    void roundingGoesToTheNearestTenWithFiveRoundingUp() {
        assertThat(Scoring.round(85)).isEqualTo(90);
        assertThat(Scoring.round(84)).isEqualTo(80);
        assertThat(Scoring.round(162)).isEqualTo(160);
        assertThat(Scoring.round(77)).isEqualTo(80);
        assertThat(Scoring.round(78)).isEqualTo(80);
        assertThat(Scoring.round(5)).isEqualTo(10);
        assertThat(Scoring.round(4)).isZero();
        assertThat(Scoring.round(0)).isZero();
        assertThatThrownBy(() -> Scoring.round(-1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void eachTeamIsRoundedSeparately() {
        DealResult up = simple(80, 85, 77, 0, 0, 5);
        assertThat(up.ns()).isEqualTo(new TeamResult(85, 90, 0, 90));
        assertThat(up.ew()).isEqualTo(new TeamResult(77, 80, 0, 80));
        DealResult down = simple(80, 84, 78, 0, 0, 5);
        assertThat(down.ns()).isEqualTo(new TeamResult(84, 80, 0, 80));
        assertThat(down.ew()).isEqualTo(new TeamResult(78, 80, 0, 80));
    }

    // --- simple contract -------------------------------------------------------------------------------------

    @Test
    void simpleMadePaysEachTeamItsRoundedPoints() {
        DealResult result = simple(100, 102, 60, 0, 0, 6);
        assertResult(result, Line.SIMPLE_MADE, 100, 60);
        assertThat(result.contract()).isEqualTo(new Contract(Seat.S, 100, Suit.HEARTS, Level.SIMPLE));
        assertThat(result.ns()).isEqualTo(new TeamResult(102, 100, 0, 100));
        assertThat(result.ew()).isEqualTo(new TeamResult(60, 60, 0, 60));
    }

    @Test
    void simpleMadeAddsEachTeamsOwnBelote() {
        DealResult takers = simple(90, 95, 67, B, 0, 5);
        assertResult(takers, Line.SIMPLE_MADE, 120, 70);
        assertThat(takers.ns()).isEqualTo(new TeamResult(95, 100, B, 120));
        DealResult defense = simple(90, 112, 50, 0, B, 6); // the defense keeps its belote (FR-14)
        assertResult(defense, Line.SIMPLE_MADE, 110, 70);
        assertThat(defense.ew()).isEqualTo(new TeamResult(50, 50, B, 70));
    }

    @Test
    void theBeloteCountsTowardsTheThreshold() {
        DealResult result = simple(100, 84, 78, B, 0, 4); // 80 + 20 = 100
        assertResult(result, Line.SIMPLE_MADE, 100, 80);
        assertResult(simple(100, 84, 78, 0, 0, 4), Line.SIMPLE_FAILED, 0, 160);
    }

    @Test
    void theThresholdIsOnTheRoundedPoints() {
        assertResult(simple(100, 95, 67, 0, 0, 5), Line.SIMPLE_MADE, 100, 70); // 95 rounds to 100
        assertResult(simple(100, 94, 68, 0, 0, 5), Line.SIMPLE_FAILED, 0, 160); // 94 rounds to 90
    }

    @Test
    void simpleFailedPays160ToTheDefensePlusItsBelote() {
        DealResult result = simple(110, 100, 62, 0, 0, 5);
        assertResult(result, Line.SIMPLE_FAILED, 0, 160);
        assertThat(result.ns()).isEqualTo(new TeamResult(100, 100, 0, 0));
        assertThat(result.ew()).isEqualTo(new TeamResult(62, 60, 0, 160));
        DealResult withBelote = simple(110, 100, 62, 0, B, 5);
        assertResult(withBelote, Line.SIMPLE_FAILED, 0, 180);
        assertThat(withBelote.ew().belote()).isEqualTo(B);
    }

    @Test
    void aFailedContractLosesTheTakersBelote() {
        DealResult result = simple(120, 92, 70, B, 0, 5); // 90 + 20 = 110 < 120
        assertResult(result, Line.SIMPLE_FAILED, 0, 160);
        assertThat(result.ns()).isEqualTo(new TeamResult(92, 90, 0, 0));
    }

    @Test
    void theValueIsOnlyAThreshold() {
        assertResult(simple(160, 162, 0, 0, 0, 7), Line.SIMPLE_MADE, 160, 0); // all points but not all tricks
        assertResult(simple(90, 130, 32, 0, 0, 6), Line.SIMPLE_MADE, 130, 30);
    }

    // --- doubled and redoubled -------------------------------------------------------------------------------

    @Test
    void doubledMadePays320AndTheDefenseLosesItsBelote() {
        assertResult(score(100, Level.DOUBLED, 102, 60, 0, 0, 6), Line.DOUBLED_MADE, 320, 0);
        assertResult(score(100, Level.DOUBLED, 102, 60, B, 0, 6), Line.DOUBLED_MADE, 340, 0);
        DealResult defenseBelote = score(100, Level.DOUBLED, 102, 60, 0, B, 6);
        assertResult(defenseBelote, Line.DOUBLED_MADE, 320, 0);
        assertThat(defenseBelote.ew()).isEqualTo(new TeamResult(60, 60, 0, 0));
    }

    @Test
    void doubledFailedPays320ToTheDefensePlusItsBelote() {
        assertResult(score(100, Level.DOUBLED, 90, 72, 0, 0, 4), Line.DOUBLED_FAILED, 0, 320);
        assertResult(score(100, Level.DOUBLED, 90, 72, 0, B, 4), Line.DOUBLED_FAILED, 0, 340);
        DealResult takerBelote = score(110, Level.DOUBLED, 82, 80, B, 0, 4); // 80 + 20 = 100 < 110
        assertResult(takerBelote, Line.DOUBLED_FAILED, 0, 320);
        assertThat(takerBelote.ns().belote()).isZero();
    }

    @Test
    void redoubledMadePays640AndTheDefenseLosesItsBelote() {
        assertResult(score(100, Level.REDOUBLED, 102, 60, 0, 0, 6), Line.REDOUBLED_MADE, 640, 0);
        assertResult(score(100, Level.REDOUBLED, 102, 60, B, 0, 6), Line.REDOUBLED_MADE, 660, 0);
        assertResult(score(100, Level.REDOUBLED, 102, 60, 0, B, 6), Line.REDOUBLED_MADE, 640, 0);
    }

    @Test
    void redoubledFailedPays640ToTheDefensePlusItsBelote() {
        assertResult(score(100, Level.REDOUBLED, 90, 72, 0, 0, 4), Line.REDOUBLED_FAILED, 0, 640);
        assertResult(score(100, Level.REDOUBLED, 90, 72, 0, B, 4), Line.REDOUBLED_FAILED, 0, 660);
        assertResult(score(110, Level.REDOUBLED, 82, 80, B, 0, 4), Line.REDOUBLED_FAILED, 0, 640); // 100 < 110
    }

    // --- capots ----------------------------------------------------------------------------------------------

    @Test
    void announcedCapotMadePays500AndTheDefenseLosesItsBelote() {
        assertResult(capot(162, 0, 0, 0, 8), Line.CAPOT_MADE, 500, 0);
        assertResult(capot(162, 0, B, 0, 8), Line.CAPOT_MADE, 520, 0);
        DealResult defenseBelote = capot(162, 0, 0, B, 8);
        assertResult(defenseBelote, Line.CAPOT_MADE, 500, 0);
        assertThat(defenseBelote.ew().belote()).isZero();
    }

    @Test
    void announcedCapotFailedPays500ToTheDefensePlusItsBelote() {
        assertResult(capot(152, 10, 0, 0, 7), Line.CAPOT_FAILED, 0, 500);
        assertResult(capot(152, 10, 0, B, 7), Line.CAPOT_FAILED, 0, 520);
        assertResult(capot(152, 10, B, 0, 7), Line.CAPOT_FAILED, 0, 500);
        // the defense won a trick worth nothing: all the points, yet not all the tricks
        assertResult(capot(162, 0, 0, 0, 7), Line.CAPOT_FAILED, 0, 500);
    }

    @Test
    void aSimpleContractWithAllTricksIsPaidAsAnUnannouncedCapot() {
        assertResult(simple(80, 162, 0, 0, 0, 8), Line.UNANNOUNCED_CAPOT, 250, 0);
        assertResult(simple(80, 162, 0, B, 0, 8), Line.UNANNOUNCED_CAPOT, 270, 0);
        DealResult defenseBelote = simple(80, 162, 0, 0, B, 8);
        assertResult(defenseBelote, Line.UNANNOUNCED_CAPOT, 250, 0);
        assertThat(defenseBelote.ew()).isEqualTo(new TeamResult(0, 0, 0, 0));
    }

    @Test
    void aDoubledOrRedoubledContractWithAllTricksIsPaidOnItsOwnLine() {
        assertResult(score(80, Level.DOUBLED, 162, 0, 0, 0, 8), Line.DOUBLED_MADE, 320, 0);
        assertResult(score(80, Level.REDOUBLED, 162, 0, 0, 0, 8), Line.REDOUBLED_MADE, 640, 0);
        assertResult(score(80, Level.DOUBLED, 162, 0, B, 0, 8), Line.DOUBLED_MADE, 340, 0);
    }

    @Test
    void allTricksAlwaysMakeTheContractWhateverItsValue() {
        // 160 rounded, no belote: short of 170 or 180, yet made (author's decision, 2026-11-29)
        assertResult(simple(180, 162, 0, 0, 0, 8), Line.UNANNOUNCED_CAPOT, 250, 0);
        assertResult(simple(170, 162, 0, 0, 0, 8), Line.UNANNOUNCED_CAPOT, 250, 0);
        assertResult(score(180, Level.DOUBLED, 162, 0, 0, 0, 8), Line.DOUBLED_MADE, 320, 0);
        assertResult(score(180, Level.REDOUBLED, 162, 0, 0, 0, 8), Line.REDOUBLED_MADE, 640, 0);
    }

    // --- taker and defense are teams -------------------------------------------------------------------------

    @Test
    void theTakerIsATeam() {
        Contract ew = new Contract(Seat.W, 100, Suit.SPADES, Level.SIMPLE);
        assertResult(Scoring.score(ew, 60, 102, 0, 0, 6), Line.SIMPLE_MADE, 60, 100);
        assertResult(Scoring.score(ew, 100, 62, B, 0, 3), Line.SIMPLE_FAILED, 180, 0);
        assertResult(Scoring.score(new Contract(Seat.E, 100, Suit.SPADES, Level.DOUBLED), 72, 90, B, 0, 4),
                Line.DOUBLED_FAILED, 340, 0);
        // N takes for its team just as S does
        assertResult(Scoring.score(new Contract(Seat.N, 100, Suit.HEARTS, Level.SIMPLE), 102, 60, 0, 0, 6),
                Line.SIMPLE_MADE, 100, 60);
    }

    @Test
    void inconsistentFiguresAreRefused() {
        assertThatThrownBy(() -> simple(100, 100, 61, 0, 0, 5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> simple(100, 100, 62, B, B, 5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> simple(100, 100, 62, 10, 0, 5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> simple(100, 152, 10, 0, 0, 8)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> simple(100, 100, 62, 0, 0, 9)).isInstanceOf(IllegalArgumentException.class);
    }

    // --- through played-out states and the engine ------------------------------------------------------------

    /**
     * Dealer N, trump hearts, so W leads the first trick: S holds every heart and wins all 8 tricks, W plays the
     * spades, E the diamonds, N the clubs; S declares belote on the trump king and rebelote on the queen.
     */
    private static GameStates allTricksToS(Level level, int value) {
        return GameStates.bidding().dealer(Seat.N).contract(Seat.S, value, Suit.HEARTS, level)
                .trick(Seat.W, "7S", "JH", "7D", "7C")
                .trick(Seat.S, "9H", "8D", "8C", "8S")
                .trick(Seat.S, "AH", "9D", "9C", "9S")
                .trick(Seat.S, "TH", "TD", "TC", "TS")
                .trick(Seat.S, "KH", "JD", "JC", "JS")
                .trick(Seat.S, "QH", "QD", "QC", "QS")
                .trick(Seat.S, "8H", "KD", "KC", "KS")
                .declared(Seat.S, Declaration.BELOTE)
                .declared(Seat.S, Declaration.REBELOTE);
    }

    @Test
    void aPlayedOutStateIsScoredFromItsTricksAndDeclarations() {
        GameState state = allTricksToS(Level.SIMPLE, 80).trick(Seat.S, "7H", "AD", "AC", "AS").build();
        assertThat(state.phase()).isEqualTo(Phase.DEAL_OVER);
        DealResult result = Scoring.score(state);
        assertResult(result, Line.UNANNOUNCED_CAPOT, 270, 0);
        assertThat(result.ns()).isEqualTo(new TeamResult(162, 160, B, 270));
        assertThat(state.recent().dealResult()).contains(result);

        GameState doubled = allTricksToS(Level.DOUBLED, 180).trick(Seat.S, "7H", "AD", "AC", "AS").build();
        assertResult(Scoring.score(doubled), Line.DOUBLED_MADE, 340, 0);
    }

    @Test
    void scoringNeedsAPlayedOutDeal() {
        GameState playing = allTricksToS(Level.SIMPLE, 80).trick(Seat.S, "7H", "AD", "AC").build();
        assertThat(playing.phase()).isEqualTo(Phase.PLAYING);
        assertThat(playing.recent().dealResult()).isEmpty();
        assertThatThrownBy(() -> Scoring.score(playing)).isInstanceOf(IllegalStateException.class);
        GameState bidding = GameStates.bidding().build();
        assertThatThrownBy(() -> Scoring.score(bidding)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void theEighthCardScoresTheDeal() {
        GameState state = allTricksToS(Level.SIMPLE, 80).trick(Seat.S, "7H", "AD", "AC").build();
        assertThat(state.toAct()).containsExactly(Seat.W);
        PlayCard last = new PlayCard(Seat.W, Card.parse("AS"));
        Accepted accepted = (Accepted) Engine.decide(state, last, rngOf(state));
        GameState over = accepted.state();
        assertThat(over.phase()).isEqualTo(Phase.DEAL_OVER);
        assertThat(over.rngCounter()).isEqualTo(state.rngCounter()); // scoring draws nothing
        DealResult result = Scoring.score(over);
        assertResult(result, Line.UNANNOUNCED_CAPOT, 270, 0);
        assertThat(accepted.events()).endsWith(new TrickWon(over.tricks().getLast()), new DealPlayed(),
                new DealScored(result));
        assertThat(accepted.events()).filteredOn(DealScored.class::isInstance).hasSize(1);
        assertThat(over.recent().dealResult()).contains(result);
        assertThat(over.recent().lastMove()).contains(new Recent.Move(Seat.W, last, false));
        assertThat(Engine.viewFor(over, Seat.E).recent().dealResult()).contains(result);
        assertThat(over.score()).isEqualTo(new GameState.Score(270, 0)); // the result is added to the score
        assertThat(over.winner()).isEmpty();
    }
}
