package belote.domain;

import static belote.domain.GameStates.onlyToAct;
import static belote.domain.GameStates.rngOf;
import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import belote.domain.Action.Pass;
import belote.domain.Action.PlaceBid;
import belote.domain.Action.PlayCard;
import belote.domain.Decision.Accepted;

/** AD-6: a view holds its own hand and the public state only. */
class ViewTest {

    @Test
    void viewHoldsOwnHandAndPublicState() {
        GameState state = Engine.newGame(42);
        Seat speaker = onlyToAct(state);
        state = ((Accepted) Engine.decide(state, new PlaceBid(speaker, 100, Suit.HEARTS), rngOf(state))).state();

        PlayerView view = Engine.viewFor(state, Seat.S);

        assertThat(view.seat()).isEqualTo(Seat.S);
        assertThat(view.hand()).isEqualTo(state.hand(Seat.S));
        assertThat(view.phase()).isEqualTo(Phase.BIDDING);
        assertThat(view.dealer()).isEqualTo(state.dealer());
        assertThat(view.toAct()).isEqualTo(state.toAct());
        assertThat(view.bids()).containsExactly(new Bid(speaker, 100, Suit.HEARTS));
        assertThat(view.contract()).isEmpty();
        assertThat(view.score()).isEqualTo(GameState.Score.ZERO);
    }

    @Test
    void legalActionsAreEmptyUnlessTheSeatIsToAct() {
        GameState state = GameStates.bidding().dealer(Seat.N).build(); // W to act
        assertThat(Engine.viewFor(state, Seat.W).legalActions()).isEqualTo(Engine.legalActions(state, Seat.W))
                .contains(new Pass(Seat.W));
        for (Seat other : List.of(Seat.N, Seat.E, Seat.S)) {
            assertThat(Engine.viewFor(state, other).legalActions()).isEmpty();
        }
    }

    @Test
    void viewCarriesTheContractOnceBiddingIsClosed() {
        GameState state = GameStates.bidding().bid(Seat.W, 130, Suit.CLUBS).passes(2).build();
        assertThat(state.toAct()).containsExactly(Seat.N);
        state = ((Accepted) Engine.decide(state, new Pass(Seat.N), rngOf(state))).state();

        PlayerView view = Engine.viewFor(state, Seat.S);
        assertThat(view.contract()).contains(new Contract(Seat.W, 130, Suit.CLUBS, Contract.Level.SIMPLE));
        assertThat(view.phase()).isEqualTo(Phase.PLAYING);
        assertThat(view.legalActions()).isEmpty();
    }

    /**
     * Retro A12: {@code recent.belote} holds only the last declaration, so every seat's view carries every declaration
     * of the deal, in order. Trump hearts, dealer N: W holds the spades, S the hearts, E the diamonds, N the clubs.
     */
    @Test
    void everySeatSeesEveryDeclarationOfTheDealInOrder() {
        GameState state = GameStates.bidding().dealer(Seat.N).contract(Seat.S, 100, Suit.HEARTS).trick(Seat.W, "7S")
                .build();
        for (Seat seat : Seat.values()) {
            assertThat(Engine.viewFor(state, seat).declarations()).isEmpty();
        }
        state = accept(state, new PlayCard(Seat.S, Card.parse("KH"), Declaration.BELOTE));
        state = accept(state, new PlayCard(Seat.E, Card.parse("7D")));
        state = accept(state, new PlayCard(Seat.N, Card.parse("7C"))); // S won with the trump king, leads
        state = accept(state, new PlayCard(Seat.S, Card.parse("QH"), Declaration.REBELOTE));

        for (Seat seat : Seat.values()) {
            PlayerView view = Engine.viewFor(state, seat);
            assertThat(view.declarations()).containsExactly(new Recent.Declared(Seat.S, Declaration.BELOTE),
                    new Recent.Declared(Seat.S, Declaration.REBELOTE));
            assertThat(view.recent().belote()).contains(new Recent.Declared(Seat.S, Declaration.REBELOTE));
            assertThat(view.hand()).isEqualTo(state.hand(seat));
        }
    }

    private static GameState accept(GameState state, Action action) {
        return ((Accepted) Engine.decide(state, action, rngOf(state))).state();
    }

    @Test
    void noViewHoldsAnotherHandTheSeedOrTheCounter() {
        List<String> components = Arrays.stream(PlayerView.class.getRecordComponents())
                .map(RecordComponent::getName).toList();
        assertThat(components).noneMatch(name -> name.toLowerCase().contains("seed"))
                .noneMatch(name -> name.toLowerCase().contains("counter"))
                .noneMatch(name -> name.toLowerCase().contains("rng"))
                .doesNotContain("hands", "tricks");

        for (long seed = 0; seed < 20; seed++) {
            GameState state = Engine.newGame(seed);
            for (Seat seat : Seat.values()) {
                PlayerView view = Engine.viewFor(state, seat);
                assertThat(view.toString()).doesNotContain(Long.toString(state.dealSeed()));
                for (Seat other : Seat.values()) {
                    if (other != seat) {
                        assertThat(view.hand()).doesNotContainAnyElementsOf(state.hand(other));
                    }
                }
            }
        }
    }
}
