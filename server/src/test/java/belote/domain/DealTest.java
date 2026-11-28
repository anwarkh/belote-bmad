package belote.domain;

import static belote.domain.GameStates.onlyToAct;
import static belote.domain.GameStates.rngOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import belote.domain.Action.Pass;
import belote.domain.Decision.Accepted;
import belote.domain.GameEvent.DealStarted;
import belote.domain.GameEvent.Passed;
import belote.domain.GameEvent.Redealt;

/** FR-1, FR-2, FR-6 (redeal) and AD-12: reproducible deals. */
class DealTest {

    @Test
    void sameSeedGivesTheSameGame() {
        assertThat(Engine.newGame(42)).isEqualTo(Engine.newGame(42));
    }

    @Test
    void eachSeatGets8CardsAndTheDeckIsComplete() {
        for (long seed = 0; seed < 50; seed++) {
            assertCompleteDeal(Engine.newGame(seed));
        }
    }

    @Test
    void newGameStartsBiddingWithNothingPlayed() {
        GameState state = Engine.newGame(42);
        assertThat(state.phase()).isEqualTo(Phase.BIDDING);
        assertThat(state.bids()).isEmpty();
        assertThat(state.passesSinceLastBid()).isZero();
        assertThat(state.contract()).isEmpty();
        assertThat(state.score()).isEqualTo(GameState.Score.ZERO);
        assertThat(state.rngCounter()).isEqualTo(31); // one draw per Fisher-Yates swap
    }

    @Test
    void firstSpeakerIsTheSeatAfterTheDealer() {
        for (long seed = 0; seed < 20; seed++) {
            GameState state = Engine.newGame(seed);
            assertThat(state.toAct()).containsExactly(state.dealer().next());
        }
        assertThat(GameStates.bidding().dealer(Seat.N).build().toAct()).containsExactly(Seat.W);
    }

    @Test
    void firstDealerIsDrawnAtRandomAndCardsAreShuffled() {
        Set<Seat> dealers = new HashSet<>();
        Set<List<Card>> hands = new HashSet<>();
        for (long seed = 0; seed < 40; seed++) {
            GameState state = Engine.newGame(seed);
            dealers.add(state.dealer());
            hands.add(state.hand(Seat.N));
        }
        assertThat(dealers).containsExactlyInAnyOrder(Seat.values());
        assertThat(hands).hasSize(40);
    }

    @Test
    void fourPassesRedealWithTheNextDealerAndANewSeed() {
        GameState state = Engine.newGame(42);
        List<GameEvent> events = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Accepted accepted = (Accepted) Engine.decide(state, new Pass(onlyToAct(state)), rngOf(state));
            events.addAll(accepted.events());
            if (i < 3) {
                assertThat(accepted.state().dealSeed()).isEqualTo(state.dealSeed());
            }
            state = accepted.state();
        }
        GameState first = Engine.newGame(42);
        Seat newDealer = first.dealer().next();

        assertThat(state.dealer()).isEqualTo(newDealer);
        assertThat(state.toAct()).containsExactly(newDealer.next());
        assertThat(state.dealSeed()).isNotEqualTo(first.dealSeed());
        assertThat(state.hands()).isNotEqualTo(first.hands());
        assertThat(state.phase()).isEqualTo(Phase.BIDDING);
        assertThat(state.bids()).isEmpty();
        assertThat(state.passesSinceLastBid()).isZero();
        assertCompleteDeal(state);
        assertThat(events.subList(4, 6)).containsExactly(new Redealt(newDealer), new DealStarted(newDealer));
        assertThat(events.subList(0, 4)).allMatch(Passed.class::isInstance);
    }

    @Test
    void redealIsReproducible() {
        assertThat(passFourTimes(Engine.newGame(7))).isEqualTo(passFourTimes(Engine.newGame(7)));
    }

    @Test
    void acceptedStateKeepsTheCounterOfTheRngItUsed() {
        GameState state = GameStates.bidding().rngCounter(5).build();
        Rng rng = rngOf(state);
        Accepted accepted = (Accepted) Engine.decide(state, new Pass(Seat.W), rng);
        assertThat(accepted.state().rngCounter()).isEqualTo(rng.counter()).isEqualTo(5);
        assertThat(accepted.state().dealSeed()).isEqualTo(rng.seed());
    }

    @Test
    void redealStateResumesTheNewDealSequence() {
        GameState redealt = passFourTimes(Engine.newGame(3));
        // the new deal was shuffled with Rng.of(dealSeed, 0): 31 draws, and the state resumes right after them
        assertThat(redealt.rngCounter()).isEqualTo(31);
        Rng resumed = rngOf(redealt);
        Rng straight = Rng.of(redealt.dealSeed(), 0);
        for (int i = 0; i < 31; i++) {
            straight.nextLong();
        }
        assertThat(resumed.nextLong()).isEqualTo(straight.nextLong());
    }

    @Test
    void rngFromAnotherSeedIsAProgrammingError() {
        GameState state = Engine.newGame(1);
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Engine.decide(state, new Pass(onlyToAct(state)), Rng.of(state.dealSeed() + 1, 0)));
    }

    @Test
    void rngAtAnotherCounterIsAProgrammingError() {
        GameState state = Engine.newGame(1);
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Engine.decide(state, new Pass(onlyToAct(state)), Rng.of(state.dealSeed(), 0)));
    }

    @Test
    void handsIterateInSeatOrder() {
        assertThat(Engine.newGame(5).hands().keySet()).containsExactly(Seat.values());
    }

    @Test
    void chosenHandsNeverShareACardWithTheOthers() {
        GameState state = GameStates.bidding().hand(Seat.S, "JH", "9H", "7S", "8S", "9S", "TS", "JS", "QS").build();
        Set<Card> all = new HashSet<>();
        int count = 0;
        for (Seat seat : Seat.values()) {
            all.addAll(state.hand(seat));
            count += state.hand(seat).size();
        }
        assertThat(all).hasSize(count).hasSize(32);
        assertThat(state.hand(Seat.S)).containsExactly(Card.parse("JH"), Card.parse("9H"), Card.parse("7S"),
                Card.parse("8S"), Card.parse("9S"), Card.parse("TS"), Card.parse("JS"), Card.parse("QS"));
        assertThatIllegalArgumentException().isThrownBy(() -> GameStates.bidding()
                .hand(Seat.S, "JH", "7S", "8S", "9S", "TS", "JS", "QS", "KS")
                .hand(Seat.N, "JH", "7D", "8D", "9D", "TD", "JD", "QD", "KD").build());
        // a chosen hand holds 8 cards minus the cards its seat played
        assertThatIllegalArgumentException().isThrownBy(() -> GameStates.bidding().hand(Seat.S, "JH").build());
    }

    private static GameState passFourTimes(GameState state) {
        for (int i = 0; i < 4; i++) {
            state = ((Accepted) Engine.decide(state, new Pass(onlyToAct(state)), rngOf(state))).state();
        }
        return state;
    }

    private static void assertCompleteDeal(GameState state) {
        Set<Card> all = new HashSet<>();
        for (Seat seat : Seat.values()) {
            assertThat(state.hand(seat)).hasSize(8);
            all.addAll(state.hand(seat));
        }
        assertThat(all).containsExactlyInAnyOrderElementsOf(Card.DECK);
    }
}
