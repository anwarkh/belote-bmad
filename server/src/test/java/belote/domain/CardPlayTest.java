package belote.domain;

import static belote.domain.GameStates.rngOf;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import belote.domain.Action.Pass;
import belote.domain.Action.PlaceBid;
import belote.domain.Action.PlayCard;
import belote.domain.Decision.Accepted;
import belote.domain.Decision.Rejected;
import belote.domain.GameEvent.CardPlayed;
import belote.domain.GameEvent.DealPlayed;
import belote.domain.GameEvent.DealScored;
import belote.domain.GameEvent.TrickWon;

/**
 * FR-7 to FR-10 through decide and legalActions: one test per row of the card-play matrix. Trump hearts, dealer N,
 * so the order is W, S, E, N; teams NS and EW. With no chosen hand, W holds the spades, S the hearts, E the
 * diamonds and N the clubs (the builder deals {@link Card#DECK} in order from the seat after the dealer).
 */
class CardPlayTest {

    private static GameStates playing() {
        return GameStates.bidding().dealer(Seat.N).contract(Seat.S, 100, Suit.HEARTS);
    }

    @Test
    void theLeaderMayLeadAnyCard() {
        GameState state = playing().build();
        assertThat(state.toAct()).containsExactly(Seat.W);
        assertLegalCards(state, Seat.W, state.hand(Seat.W));
        assertThat(state.hand(Seat.W)).hasSize(8);
        assertRejected(state, play(Seat.W, "7H"), RejectCode.ILLEGAL_CARD); // held by S
        assertAccepted(state, play(Seat.W, "KS"));
    }

    @Test
    void aSeatHoldingTheLedSuitMustFollow() {
        GameState state = playing().trick(Seat.W, "7S")
                .hand(Seat.S, "AS", "KS", "7H", "8D", "9D", "TC", "JC", "QC").build();
        assertThat(state.toAct()).containsExactly(Seat.S);
        assertLegalCards(state, Seat.S, "AS", "KS");
        assertRejected(state, play(Seat.S, "7H"), RejectCode.ILLEGAL_CARD);
        assertRejected(state, play(Seat.S, "8D"), RejectCode.ILLEGAL_CARD);
        assertAccepted(state, play(Seat.S, "AS"));
    }

    @Test
    void aSeatThatCannotFollowMayPlayAnyCardWhenItsPartnerIsMaster() {
        GameState state = playing().trick(Seat.W, "AS", "7S")
                .hand(Seat.E, "7H", "8H", "7D", "8D", "9D", "7C", "8C", "9C").build();
        assertThat(state.toAct()).containsExactly(Seat.E);
        assertLegalCards(state, Seat.E, "7H", "8H", "7D", "8D", "9D", "7C", "8C", "9C");
        assertRejected(state, play(Seat.E, "KS"), RejectCode.ILLEGAL_CARD); // not held
        assertAccepted(state, play(Seat.E, "7D"));
    }

    /**
     * The partner is master because it trumped: a seat with no card of the led suit may still play any card, and
     * need not overtrump its partner though it holds a higher trump (FR-8).
     */
    @Test
    void aSeatThatCannotFollowMayPlayAnyCardWhenItsPartnerIsMasterByATrump() {
        GameState state = playing().trick(Seat.W, "7S", "9H", "AS")
                .hand(Seat.N, "JH", "7H", "7D", "8D", "9D", "7C", "8C", "9C").build();
        assertThat(state.toAct()).containsExactly(Seat.N);
        assertThat(state.currentTrick().orElseThrow().winner(Suit.HEARTS)).isEqualTo(Seat.S); // N's partner
        assertLegalCards(state, Seat.N, "JH", "7H", "7D", "8D", "9D", "7C", "8C", "9C");
        assertAccepted(state, play(Seat.N, "7H")); // under its partner's trump
        assertAccepted(state, play(Seat.N, "7D")); // no trump at all
    }

    @Test
    void aSeatThatCannotFollowMustTrumpWhenAnOpponentIsMaster() {
        GameState state = playing().trick(Seat.W, "7S", "AS")
                .hand(Seat.E, "7H", "8H", "7D", "8D", "9D", "7C", "8C", "9C").build();
        assertLegalCards(state, Seat.E, "7H", "8H");
        assertRejected(state, play(Seat.E, "7D"), RejectCode.ILLEGAL_CARD);
        assertAccepted(state, play(Seat.E, "8H"));
    }

    @Test
    void aSeatMustOvertrumpAnOpponentWhenItCan() {
        GameState state = playing().trick(Seat.W, "7S", "9H")
                .hand(Seat.E, "JH", "8H", "7D", "8D", "9D", "7C", "8C", "9C").build();
        assertLegalCards(state, Seat.E, "JH");
        assertRejected(state, play(Seat.E, "8H"), RejectCode.ILLEGAL_CARD);
        assertRejected(state, play(Seat.E, "7D"), RejectCode.ILLEGAL_CARD);
        assertAccepted(state, play(Seat.E, "JH"));
    }

    @Test
    void aSeatThatCannotOvertrumpMustStillUnderTrump() {
        GameState state = playing().trick(Seat.W, "7S", "9H")
                .hand(Seat.E, "8H", "QH", "7C", "8C", "9C", "TC", "JC", "QC").build();
        assertLegalCards(state, Seat.E, "8H", "QH"); // pisser
        assertRejected(state, play(Seat.E, "7C"), RejectCode.ILLEGAL_CARD);
        assertAccepted(state, play(Seat.E, "QH"));
    }

    @Test
    void aSeatWithNeitherTheLedSuitNorTrumpDiscardsAnyCard() {
        GameState state = playing().trick(Seat.W, "7S", "AS")
                .hand(Seat.E, "7D", "8D", "9D", "TD", "JD", "QD", "KD", "AD").build();
        assertLegalCards(state, Seat.E, "7D", "8D", "9D", "TD", "JD", "QD", "KD", "AD");
        assertRejected(state, play(Seat.E, "7H"), RejectCode.ILLEGAL_CARD); // not held
        assertAccepted(state, play(Seat.E, "7D"));
    }

    @Test
    void atTrumpASeatMustClimbEvenWhenItsPartnerIsMaster() {
        GameState state = playing().trick(Seat.W, "9H", "7H")
                .hand(Seat.E, "JH", "8H", "7D", "8D", "9D", "7C", "8C", "9C").build();
        assertThat(state.currentTrick().orElseThrow().winner(Suit.HEARTS)).isEqualTo(Seat.W); // E's partner
        assertLegalCards(state, Seat.E, "JH");
        assertRejected(state, play(Seat.E, "8H"), RejectCode.ILLEGAL_CARD);
        assertAccepted(state, play(Seat.E, "JH"));
    }

    @Test
    void atTrumpASeatThatCannotClimbPlaysAnyLowerTrump() {
        GameState state = playing().trick(Seat.W, "JH")
                .hand(Seat.S, "7H", "8H", "7D", "8D", "9D", "7C", "8C", "9C").build();
        assertLegalCards(state, Seat.S, "7H", "8H");
        assertRejected(state, play(Seat.S, "7D"), RejectCode.ILLEGAL_CARD);
        assertAccepted(state, play(Seat.S, "8H"));
    }

    @Test
    void atTrumpASeatWithoutTrumpDiscardsAnyCard() {
        GameState state = playing().trick(Seat.W, "JH")
                .hand(Seat.S, "7S", "8S", "9S", "7D", "8D", "9D", "7C", "8C").build();
        assertLegalCards(state, Seat.S, "7S", "8S", "9S", "7D", "8D", "9D", "7C", "8C");
        assertRejected(state, play(Seat.S, "KH"), RejectCode.ILLEGAL_CARD); // not held
        assertAccepted(state, play(Seat.S, "9S"));
    }

    @Test
    void theHighestTrumpElseTheHighestCardOfTheLedSuitWinsAndLeadsNext() {
        // a trump wins over the led suit
        GameState trumped = playing().trick(Seat.W, "7S", "AS", "9H")
                .hand(Seat.N, "KS", "7D", "8D", "9D", "7C", "8C", "9C", "TC").build();
        assertThat(trumped.toAct()).containsExactly(Seat.N);
        assertRejected(trumped, play(Seat.N, "7D"), RejectCode.ILLEGAL_CARD);
        Accepted won = assertAccepted(trumped, play(Seat.N, "KS"));
        Trick trick = trick(Seat.W, "7S", "AS", "9H", "KS");
        assertThat(won.events()).containsExactly(new CardPlayed(Seat.N, Card.parse("KS")), new TrickWon(trick));
        assertThat(trick.winner(Suit.HEARTS)).isEqualTo(Seat.E);
        assertThat(won.state().toAct()).containsExactly(Seat.E); // FR-7
        assertThat(won.state().tricks()).containsExactly(trick);
        assertThat(won.state().currentTrick()).isEmpty();
        assertRejected(won.state(), play(Seat.N, "7D"), RejectCode.NOT_YOUR_TURN);
        assertLegalCards(won.state(), Seat.E, won.state().hand(Seat.E)); // the winner leads any card

        // no trump: the highest card of the led suit wins, a higher card of another suit does not
        GameState plain = playing().trick(Seat.W, "7S", "AS", "AD")
                .hand(Seat.N, "TS", "7D", "8D", "9D", "7C", "8C", "9C", "TC").build();
        Accepted plainWon = assertAccepted(plain, play(Seat.N, "TS"));
        assertThat(plainWon.state().toAct()).containsExactly(Seat.S);
        assertThat(trick(Seat.W, "7S", "AS", "AD", "TS").winner(Suit.HEARTS)).isEqualTo(Seat.S);

        // at trump, trump order: the jack beats the nine, the nine beats the ace
        assertThat(trick(Seat.W, "AH", "9H", "TH", "KH").winner(Suit.HEARTS)).isEqualTo(Seat.S);
        assertThat(trick(Seat.W, "AH", "9H", "JH", "KH").winner(Suit.HEARTS)).isEqualTo(Seat.E);
        // the lead wins when nobody follows or trumps
        assertThat(trick(Seat.W, "7S", "AD", "AC", "KD").winner(Suit.HEARTS)).isEqualTo(Seat.W);
    }

    @Test
    void outOfTurnOrNotHeldCardsAreRejected() {
        GameState state = playing().build();
        assertRejected(state, play(Seat.S, "7H"), RejectCode.NOT_YOUR_TURN); // S holds it, W is to act
        assertRejected(state, play(Seat.S, "7S"), RejectCode.NOT_YOUR_TURN); // turn is checked first
        assertRejected(state, play(Seat.W, "7H"), RejectCode.ILLEGAL_CARD); // W does not hold it
        assertAccepted(state, play(Seat.W, "7S"));
    }

    @Test
    void playingACardWhileBiddingIsTheWrongPhase() {
        GameState state = GameStates.bidding().dealer(Seat.N).build();
        assertThat(state.hand(Seat.W)).contains(Card.parse("7S"));
        assertRejected(state, play(Seat.W, "7S"), RejectCode.WRONG_PHASE);
        assertRejected(state, play(Seat.S, "7H"), RejectCode.NOT_YOUR_TURN);
        assertAccepted(state, new Pass(Seat.W));
    }

    @Test
    void theEighthTrickEndsTheDealWithTheDixDeDerToTheLastWinnersTeam() {
        GameState state = playing().build();
        Accepted last = null;
        for (int card = 0; card < 32; card++) {
            assertThat(state.phase()).isEqualTo(Phase.PLAYING);
            Seat seat = GameStates.onlyToAct(state);
            last = assertAccepted(state, Engine.legalActions(state, seat).getFirst());
            state = last.state();
        }
        assertThat(last.events()).endsWith(new TrickWon(state.tricks().getLast()), new DealPlayed(),
                new DealScored(Scoring.score(state)));

        // from 0/0, no deal reaches the target: the game goes on and waits for the next deal
        assertThat(state.phase()).isEqualTo(Phase.DEAL_OVER);
        assertThat(state.score()).isEqualTo(GameState.Score.ZERO.plus(Scoring.score(state)));
        assertThat(state.toAct()).isEmpty();
        assertThat(state.currentTrick()).isEmpty();
        assertThat(state.tricks()).hasSize(8);
        for (Seat seat : Seat.values()) {
            assertThat(state.hand(seat)).isEmpty();
            assertThat(Engine.legalActions(state, seat)).isEmpty();
        }
        Team lastWinner = state.tricks().getLast().winner(Suit.HEARTS).team();
        for (Team team : Team.values()) {
            int won = state.tricks().stream().filter(t -> t.winner(Suit.HEARTS).team() == team)
                    .mapToInt(t -> t.points(Suit.HEARTS)).sum();
            assertThat(state.cardPoints(team)).isEqualTo(won + (team == lastWinner ? 10 : 0));
        }
        assertThat(state.cardPoints(Team.NS) + state.cardPoints(Team.EW)).isEqualTo(162);

        assertRejected(state, play(Seat.W, "7S"), RejectCode.NOT_YOUR_TURN);
        assertRejected(state, new Pass(Seat.N), RejectCode.NOT_YOUR_TURN);
        assertRejected(state, new PlaceBid(Seat.E, 100, Suit.CLUBS), RejectCode.NOT_YOUR_TURN);
    }

    @Test
    void recentCarriesTheLastMoveAndTheLastCompleteTrick() {
        GameState bidding = GameStates.bidding().dealer(Seat.N).build();
        assertThat(bidding.recent()).isEqualTo(Recent.NONE);
        Accepted passed = assertAccepted(bidding, new Pass(Seat.W));
        assertThat(passed.state().recent().lastMove()).contains(new Recent.Move(Seat.W, new Pass(Seat.W), false));

        GameState state = playing().build();
        Accepted led = assertAccepted(state, play(Seat.W, "AS"));
        assertThat(led.events()).containsExactly(new CardPlayed(Seat.W, Card.parse("AS")));
        assertThat(led.state().recent())
                .isEqualTo(new Recent(Optional.empty(),
                        Optional.of(new Recent.Move(Seat.W, play(Seat.W, "AS"), false)), Optional.empty(),
                        Optional.empty()));
        assertThat(led.state().currentTrick()).contains(trick(Seat.W, "AS"));
        assertThat(led.state().toAct()).containsExactly(Seat.S);

        state = assertAccepted(led.state(), play(Seat.S, "7H")).state();
        state = assertAccepted(state, play(Seat.E, "7D")).state();
        Accepted fourth = assertAccepted(state, play(Seat.N, "7C"));
        Trick complete = trick(Seat.W, "AS", "7H", "7D", "7C");
        assertThat(fourth.state().recent()).isEqualTo(new Recent(Optional.of(complete),
                Optional.of(new Recent.Move(Seat.N, play(Seat.N, "7C"), false)), Optional.empty(),
                Optional.empty()));
        assertThat(fourth.state().currentTrick()).isEmpty();
        assertThat(fourth.state().toAct()).containsExactly(Seat.S); // S trumped
        assertRejected(fourth.state(), play(Seat.N, "8C"), RejectCode.NOT_YOUR_TURN);

        // the next card keeps the last complete trick
        Accepted next = assertAccepted(fourth.state(), play(Seat.S, "8H"));
        assertThat(next.state().recent().lastTrick()).contains(complete);
        PlayerView view = Engine.viewFor(next.state(), Seat.E);
        assertThat(view.currentTrick()).contains(trick(Seat.S, "8H"));
        assertThat(view.recent()).isEqualTo(next.state().recent());
    }

    private static PlayCard play(Seat seat, String code) {
        return new PlayCard(seat, Card.parse(code));
    }

    private static Trick trick(Seat leader, String... codes) {
        Trick trick = Trick.ledBy(leader);
        for (String code : codes) {
            trick = trick.with(Card.parse(code));
        }
        return trick;
    }

    private static void assertLegalCards(GameState state, Seat seat, String... codes) {
        assertLegalCards(state, seat, Arrays.stream(codes).map(Card::parse).toList());
    }

    private static void assertLegalCards(GameState state, Seat seat, List<Card> cards) {
        List<Action> expected = new ArrayList<>();
        cards.forEach(card -> expected.add(new PlayCard(seat, card)));
        assertThat(Engine.legalActions(state, seat)).containsExactlyInAnyOrderElementsOf(expected);
    }

    private static Accepted assertAccepted(GameState state, Action action) {
        Decision decision = Engine.decide(state, action, rngOf(state));
        assertThat(decision).as("%s on %s", action, state).isInstanceOf(Accepted.class);
        assertThat(Engine.legalActions(state, action.seat())).contains(action);
        Accepted accepted = (Accepted) decision;
        if (action instanceof PlayCard) {
            assertThat(accepted.state().rngCounter()).isEqualTo(state.rngCounter()); // card play draws nothing
            assertThat(accepted.state().hand(action.seat())).doesNotContain(((PlayCard) action).card());
        }
        return accepted;
    }

    private static void assertRejected(GameState state, Action action, RejectCode code) {
        assertThat(Engine.decide(state, action, rngOf(state))).as("%s on %s", action, state)
                .isEqualTo(new Rejected(code));
        assertThat(Engine.legalActions(state, action.seat())).doesNotContain(action);
    }
}
