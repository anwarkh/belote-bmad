package belote.domain;

import static belote.domain.GameStates.rngOf;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import belote.domain.Action.AutoPlay;
import belote.domain.Action.PlayCard;
import belote.domain.Decision.Accepted;
import belote.domain.Decision.Rejected;
import belote.domain.GameEvent.CardPlayed;
import belote.domain.GameEvent.Declared;

/**
 * FR-11 through decide and legalActions: one test per row of the belote matrix. Trump hearts, dealer N, so the order
 * is W, S, E, N. With no chosen hand, W holds the spades, S the hearts (so S holds the trump king and queen), E the
 * diamonds and N the clubs.
 */
class BeloteTest {

    private static final Declaration NONE = Declaration.NONE;
    private static final Declaration BELOTE = Declaration.BELOTE;
    private static final Declaration REBELOTE = Declaration.REBELOTE;

    private static GameStates playing() {
        return GameStates.bidding().dealer(Seat.N).contract(Seat.S, 100, Suit.HEARTS);
    }

    @Test
    void beloteIsOfferedOnTheFirstCardOfThePairBesideThePlainCard() {
        GameState state = playing().trick(Seat.W, "7S").build(); // S cannot follow: any trump
        assertLegal(state, Seat.S, plain(Seat.S, "7H", "8H", "9H", "TH", "JH", "QH", "KH", "AH"),
                play(Seat.S, "QH", BELOTE), play(Seat.S, "KH", BELOTE));
        assertIllegalDeclaration(state, play(Seat.S, "KH", REBELOTE));
        assertIllegalDeclaration(state, play(Seat.S, "QH", REBELOTE));
        assertAccepted(state, play(Seat.S, "KH", NONE));
        assertAccepted(state, play(Seat.S, "QH", BELOTE));

        Accepted belote = assertAccepted(state, play(Seat.S, "KH", BELOTE));
        assertThat(belote.events()).containsExactly(new Declared(Seat.S, BELOTE),
                new CardPlayed(Seat.S, Card.parse("KH")));
        assertThat(belote.state().declarations()).containsExactly(new Recent.Declared(Seat.S, BELOTE));
    }

    @Test
    void rebeloteIsOfferedOnTheSecondCardAfterABelote() {
        GameState state = playing().trick(Seat.W, "7S", "KH", "7D", "7C").declared(Seat.S, BELOTE).build();
        assertThat(state.toAct()).containsExactly(Seat.S); // S won with the trump king
        assertLegal(state, Seat.S, plain(Seat.S, "7H", "8H", "9H", "TH", "JH", "QH", "AH"),
                play(Seat.S, "QH", REBELOTE));
        assertIllegalDeclaration(state, play(Seat.S, "QH", BELOTE));
        assertIllegalCard(state, play(Seat.S, "KH", REBELOTE)); // already played

        Accepted rebelote = assertAccepted(state, play(Seat.S, "QH", REBELOTE));
        assertThat(rebelote.events()).containsExactly(new Declared(Seat.S, REBELOTE),
                new CardPlayed(Seat.S, Card.parse("QH")));
        assertThat(rebelote.state().declarations()).containsExactly(new Recent.Declared(Seat.S, BELOTE),
                new Recent.Declared(Seat.S, REBELOTE));
    }

    @Test
    void rebeloteIsOfferedOnTheKingWhenTheQueenCameFirst() {
        GameState state = playing().trick(Seat.W, "7S").build();
        state = assertAccepted(state, play(Seat.S, "QH", BELOTE)).state();
        state = assertAccepted(state, play(Seat.E, "7D")).state();
        state = assertAccepted(state, play(Seat.N, "7C")).state(); // S won with the trump queen, leads
        assertLegal(state, Seat.S, plain(Seat.S, "7H", "8H", "9H", "TH", "JH", "KH", "AH"),
                play(Seat.S, "KH", REBELOTE));
        assertIllegalDeclaration(state, play(Seat.S, "KH", BELOTE));
        state = assertAccepted(state, play(Seat.S, "KH", REBELOTE)).state();
        assertThat(state.belotePoints(Team.NS)).isEqualTo(GameState.BELOTE_POINTS);
    }

    @Test
    void rebeloteIsOfferedEvenWithoutABelote() {
        GameState state = playing().trick(Seat.W, "7S", "KH", "7D", "7C").build();
        assertLegal(state, Seat.S, plain(Seat.S, "7H", "8H", "9H", "TH", "JH", "QH", "AH"),
                play(Seat.S, "QH", REBELOTE));
        assertIllegalDeclaration(state, play(Seat.S, "QH", BELOTE));
        Accepted rebelote = assertAccepted(state, play(Seat.S, "QH", REBELOTE));
        assertThat(rebelote.state().recent().belote()).contains(new Recent.Declared(Seat.S, REBELOTE));
    }

    @Test
    void noDeclarationIsOfferedWhenThePairIsSplit() {
        GameState state = playing().trick(Seat.W, "7S")
                .hand(Seat.S, "7H", "8H", "9H", "TH", "JH", "KH", "AH", "7D")
                .hand(Seat.E, "QH", "8D", "9D", "TD", "JD", "QD", "KD", "AD").build();
        assertLegal(state, Seat.S, plain(Seat.S, "7H", "8H", "9H", "TH", "JH", "KH", "AH"));
        assertIllegalDeclaration(state, play(Seat.S, "KH", BELOTE));
        assertIllegalDeclaration(state, play(Seat.S, "KH", REBELOTE));

        state = assertAccepted(state, play(Seat.S, "KH")).state();
        assertLegal(state, Seat.E, plain(Seat.E, "QH")); // must trump, cannot overtrump the king
        assertIllegalDeclaration(state, play(Seat.E, "QH", BELOTE));
        assertIllegalDeclaration(state, play(Seat.E, "QH", REBELOTE));
    }

    @Test
    void noDeclarationIsOfferedOutsideTheTrumpKingAndQueen() {
        GameState state = playing().trick(Seat.W, "7S", "7H", "7D", "7C")
                .hand(Seat.S, "KS", "8H", "9H", "JH", "QH", "KH", "AH").build(); // S won, leads
        assertLegal(state, Seat.S, plain(Seat.S, "KS", "8H", "9H", "JH", "QH", "KH", "AH"),
                play(Seat.S, "QH", BELOTE), play(Seat.S, "KH", BELOTE));
        assertIllegalDeclaration(state, play(Seat.S, "KS", BELOTE));
        assertIllegalDeclaration(state, play(Seat.S, "KS", REBELOTE));
        assertIllegalDeclaration(state, play(Seat.S, "JH", BELOTE));
        assertIllegalDeclaration(state, play(Seat.S, "JH", REBELOTE));
        assertAccepted(state, play(Seat.S, "KS"));
    }

    @Test
    void anIllegalKingStaysIllegalWithADeclaration() {
        GameState state = playing().trick(Seat.W, "7S")
                .hand(Seat.S, "8S", "7H", "8H", "9H", "TH", "QH", "KH", "AH").build(); // S must follow spades
        assertLegal(state, Seat.S, plain(Seat.S, "8S"));
        assertIllegalCard(state, play(Seat.S, "KH"));
        assertIllegalCard(state, play(Seat.S, "KH", BELOTE));
        assertIllegalCard(state, play(Seat.S, "QH", BELOTE));
        assertAccepted(state, play(Seat.S, "8S"));
    }

    @Test
    void bothDeclarationsEarnTheHoldersTeamTwentyPoints() {
        GameState state = playing().trick(Seat.W, "7S").build();
        state = assertAccepted(state, play(Seat.S, "KH", BELOTE)).state();
        state = assertAccepted(state, play(Seat.E, "7D")).state();
        state = assertAccepted(state, play(Seat.N, "7C")).state(); // S won with the king, leads
        assertThat(state.belotePoints(Team.NS)).isZero();
        state = assertAccepted(state, play(Seat.S, "QH", REBELOTE)).state();
        assertThat(state.belotePoints(Team.NS)).isEqualTo(GameState.BELOTE_POINTS);
        assertThat(state.belotePoints(Team.EW)).isZero();
    }

    @Test
    void oneDeclarationAloneEarnsNothing() {
        GameState none = playing().trick(Seat.W, "7S", "KH", "7D", "7C").build();
        GameState belote = playing().trick(Seat.W, "7S", "KH", "7D", "7C").declared(Seat.S, BELOTE).build();
        GameState beloteOnly = assertAccepted(belote, play(Seat.S, "QH")).state();
        GameState rebeloteOnly = assertAccepted(none, play(Seat.S, "QH", REBELOTE)).state();
        GameState neither = assertAccepted(none, play(Seat.S, "QH")).state();
        for (GameState state : List.of(beloteOnly, rebeloteOnly, neither)) {
            assertThat(state.belotePoints(Team.NS)).as("%s", state.declarations()).isZero();
            assertThat(state.belotePoints(Team.EW)).as("%s", state.declarations()).isZero();
        }
        assertThat(beloteOnly.declarations()).containsExactly(new Recent.Declared(Seat.S, BELOTE));
        assertThat(rebeloteOnly.declarations()).containsExactly(new Recent.Declared(Seat.S, REBELOTE));
        assertThat(neither.declarations()).isEmpty();
    }

    @Test
    void recentCarriesTheLastDeclarationAndTheLastMoveTheWholePlay() {
        GameState state = playing().trick(Seat.W, "7S").build();
        assertThat(state.recent().belote()).isEmpty();
        Accepted belote = assertAccepted(state, play(Seat.S, "KH", BELOTE));
        Recent recent = belote.state().recent();
        assertThat(recent.belote()).contains(new Recent.Declared(Seat.S, BELOTE));
        assertThat(recent.lastMove()).contains(new Recent.Move(Seat.S, play(Seat.S, "KH", BELOTE), false));
        for (Seat seat : Seat.values()) {
            assertThat(Engine.viewFor(belote.state(), seat).recent()).isEqualTo(recent);
        }

        // the next plain card keeps the declaration, and completing the trick too
        GameState next = assertAccepted(belote.state(), play(Seat.E, "7D")).state();
        next = assertAccepted(next, play(Seat.N, "7C")).state();
        assertThat(next.recent().belote()).contains(new Recent.Declared(Seat.S, BELOTE));
        assertThat(next.recent().lastTrick()).isPresent();

        GameState rebelote = assertAccepted(next, play(Seat.S, "QH", REBELOTE)).state();
        assertThat(rebelote.recent().belote()).contains(new Recent.Declared(Seat.S, REBELOTE));
    }

    /**
     * The mixed paths of precisions-regles (FR-11, FR-20): W the spades, S the trump king and queen with diamonds, E
     * the clubs, N the other trumps with the diamond king and ace. W leads the 7S; S, unable to follow, must trump.
     */
    private static GameStates mixed() {
        return playing().trick(Seat.W, "7S")
                .hand(Seat.S, "KH", "QH", "7D", "8D", "9D", "TD", "JD", "QD")
                .hand(Seat.E, "7C", "8C", "9C", "TC", "JC", "QC", "KC", "AC")
                .hand(Seat.N, "7H", "8H", "9H", "TH", "JH", "AH", "KD", "AD");
    }

    @Test
    void aRebeloteAfterAnAutoPlayedKingIsAcceptedAndEarnsNothing() {
        // the first counter that draws the king (index 0 of the legal KH, QH)
        long counter = 0;
        while (Rng.of(GameStates.DEAL_SEED, counter).nextInt(2) != 0) {
            counter++;
        }
        GameState state = mixed().rngCounter(counter).build();
        Accepted auto = (Accepted) Engine.decide(state, new AutoPlay(Seat.S, AutoPlay.Reason.TIMEOUT), rngOf(state));
        assertThat(auto.events()).containsExactly(new CardPlayed(Seat.S, Card.parse("KH")));
        state = auto.state();
        assertThat(state.declarations()).isEmpty();
        state = assertAccepted(state, play(Seat.E, "7C")).state();
        state = assertAccepted(state, play(Seat.N, "KD")).state(); // S won with the trump king, leads
        assertThat(Engine.legalActions(state, Seat.S)).contains(play(Seat.S, "QH", REBELOTE));
        Accepted rebelote = assertAccepted(state, play(Seat.S, "QH", REBELOTE));
        assertThat(rebelote.events()).containsExactly(new Declared(Seat.S, REBELOTE),
                new CardPlayed(Seat.S, Card.parse("QH")));
        state = rebelote.state();
        assertThat(state.declarations()).containsExactly(new Recent.Declared(Seat.S, REBELOTE));
        assertThat(state.belotePoints(Team.NS)).isZero();
        assertScoredWithoutBelote(playOut(state));
    }

    @Test
    void aBeloteFollowedByAnAutoPlayedQueenEarnsNothing() {
        GameState state = mixed().build();
        state = assertAccepted(state, play(Seat.S, "KH", BELOTE)).state();
        state = assertAccepted(state, play(Seat.E, "7C")).state();
        state = assertAccepted(state, play(Seat.N, "KD")).state(); // S won with the trump king, leads
        state = assertAccepted(state, play(Seat.S, "7D")).state();
        state = assertAccepted(state, play(Seat.E, "8C")).state();
        state = assertAccepted(state, play(Seat.N, "AD")).state();
        state = assertAccepted(state, play(Seat.W, "8S")).state(); // N won with the diamond ace, leads
        state = assertAccepted(state, play(Seat.N, "JH")).state();
        state = assertAccepted(state, play(Seat.W, "9S")).state();
        // S must follow trump and cannot climb the jack: the queen alone, with rebelote offered, so not forced
        assertLegal(state, Seat.S, plain(Seat.S, "QH"), play(Seat.S, "QH", REBELOTE));
        assertThat(Engine.forcedSeat(state)).isEmpty();
        Accepted auto = (Accepted) Engine.decide(state, new AutoPlay(Seat.S, AutoPlay.Reason.TIMEOUT), rngOf(state));
        assertThat(auto.events()).containsExactly(new CardPlayed(Seat.S, Card.parse("QH")));
        state = auto.state();
        assertThat(state.declarations()).containsExactly(new Recent.Declared(Seat.S, BELOTE));
        assertThat(state.belotePoints(Team.NS)).isZero();
        assertScoredWithoutBelote(playOut(state));
    }

    /** Plays the deal out from {@code state}, each seat its first legal plain card. */
    private static GameState playOut(GameState state) {
        while (state.phase() == Phase.PLAYING) {
            Seat seat = GameStates.onlyToAct(state);
            state = assertAccepted(state, Engine.legalActions(state, seat).getFirst()).state();
        }
        return state;
    }

    private static void assertScoredWithoutBelote(GameState state) {
        assertThat(state.phase()).isEqualTo(Phase.DEAL_OVER);
        DealResult result = state.recent().dealResult().orElseThrow();
        assertThat(result.ns().belote()).isZero();
        assertThat(result.ew().belote()).isZero();
        assertThat(state.belotePoints(Team.NS) + state.belotePoints(Team.EW)).isZero();
        assertThat(result).isEqualTo(Scoring.score(state));
    }

    @Test
    void aPlainPlayIsThePlayWithNoDeclaration() {
        assertThat(new PlayCard(Seat.S, Card.parse("KH")))
                .isEqualTo(new PlayCard(Seat.S, Card.parse("KH"), Declaration.NONE));
        assertThat(GameStates.bidding().build().declarations()).isEmpty();
        assertThat(Recent.NONE.belote()).isEmpty();
    }

    private static PlayCard play(Seat seat, String code) {
        return new PlayCard(seat, Card.parse(code));
    }

    private static PlayCard play(Seat seat, String code, Declaration declaration) {
        return new PlayCard(seat, Card.parse(code), declaration);
    }

    private static List<Action> plain(Seat seat, String... codes) {
        List<Action> actions = new ArrayList<>();
        for (String code : codes) {
            actions.add(play(seat, code));
        }
        return actions;
    }

    private static void assertLegal(GameState state, Seat seat, List<Action> plain, Action... declared) {
        List<Action> expected = new ArrayList<>(plain);
        expected.addAll(List.of(declared));
        assertThat(Engine.legalActions(state, seat)).containsExactlyInAnyOrderElementsOf(expected);
    }

    private static Accepted assertAccepted(GameState state, Action action) {
        Decision decision = Engine.decide(state, action, rngOf(state));
        assertThat(decision).as("%s on %s", action, state).isInstanceOf(Accepted.class);
        assertThat(Engine.legalActions(state, action.seat())).contains(action);
        return (Accepted) decision;
    }

    /** The card itself is not legal, declaration or not. */
    private static void assertIllegalCard(GameState state, Action action) {
        assertRejected(state, action, RejectCode.ILLEGAL_CARD);
    }

    /** The card is legal without declaration, but this declaration is not offered with it (retro A8). */
    private static void assertIllegalDeclaration(GameState state, PlayCard action) {
        assertThat(Engine.legalActions(state, action.seat())).contains(new PlayCard(action.seat(), action.card()));
        assertRejected(state, action, RejectCode.ILLEGAL_DECLARATION);
    }

    private static void assertRejected(GameState state, Action action, RejectCode code) {
        assertThat(Engine.decide(state, action, rngOf(state))).as("%s on %s", action, state)
                .isEqualTo(new Rejected(code));
        assertThat(Engine.legalActions(state, action.seat())).doesNotContain(action);
    }
}
