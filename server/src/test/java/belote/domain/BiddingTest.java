package belote.domain;

import static belote.domain.GameStates.rngOf;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import belote.domain.Action.Pass;
import belote.domain.Action.PlaceBid;
import belote.domain.Decision.Accepted;
import belote.domain.Decision.Rejected;
import belote.domain.GameEvent.BidPlaced;
import belote.domain.GameEvent.BiddingClosed;
import belote.domain.GameEvent.Passed;

/** FR-3 (without double and capot) and FR-6 (without double): simple bidding, through decide and legalActions. */
class BiddingTest {

    @Test
    void openingLadderIsPassAndEveryBidFrom90To180InEachSuit() {
        GameState state = GameStates.bidding().build();
        List<Action> expected = new ArrayList<>();
        expected.add(new Pass(Seat.W));
        for (int value = 90; value <= 180; value += 10) {
            for (Suit suit : Suit.values()) {
                expected.add(new PlaceBid(Seat.W, value, suit));
            }
        }
        assertThat(Engine.legalActions(state, Seat.W)).containsExactlyInAnyOrderElementsOf(expected).hasSize(41);
    }

    @Test
    void aBidMustOutbidTheLastOne() {
        GameState state = GameStates.bidding().bid(Seat.W, 120, Suit.HEARTS).build();
        assertThat(state.toAct()).isEqualTo(Seat.S);

        List<Integer> values = Engine.legalActions(state, Seat.S).stream()
                .filter(PlaceBid.class::isInstance).map(a -> ((PlaceBid) a).value()).distinct().sorted().toList();
        assertThat(values).containsExactly(130, 140, 150, 160, 170, 180);
        assertThat(Engine.legalActions(state, Seat.S)).contains(new PlaceBid(Seat.S, 130, Suit.SPADES),
                new PlaceBid(Seat.S, 130, Suit.HEARTS), new Pass(Seat.S));

        assertRejected(state, new PlaceBid(Seat.S, 120, Suit.SPADES), RejectCode.ILLEGAL_BID);
        assertRejected(state, new PlaceBid(Seat.S, 110, Suit.CLUBS), RejectCode.ILLEGAL_BID);
        assertAccepted(state, new PlaceBid(Seat.S, 130, Suit.SPADES));
    }

    @Test
    void offLadderValuesAreIllegalBids() {
        GameState state = GameStates.bidding().build();
        for (int value : List.of(80, 95, 190, 250, 0, -10)) {
            assertRejected(state, new PlaceBid(Seat.W, value, Suit.DIAMONDS), RejectCode.ILLEGAL_BID);
        }
    }

    @Test
    void actingOutOfTurnIsRejected() {
        GameState state = GameStates.bidding().build();
        assertThat(state.toAct()).isEqualTo(Seat.W);
        assertRejected(state, new PlaceBid(Seat.E, 100, Suit.SPADES), RejectCode.NOT_YOUR_TURN);
        assertRejected(state, new Pass(Seat.E), RejectCode.NOT_YOUR_TURN);
        // turn is checked before the bid itself
        assertRejected(state, new PlaceBid(Seat.E, 85, Suit.SPADES), RejectCode.NOT_YOUR_TURN);
    }

    @Test
    void turnMovesToTheNextSeat() {
        GameState state = GameStates.bidding().build();
        Accepted accepted = assertAccepted(state, new PlaceBid(Seat.W, 100, Suit.CLUBS));
        assertThat(accepted.state().toAct()).isEqualTo(Seat.S);
        assertThat(accepted.state().bids()).containsExactly(new Bid(Seat.W, 100, Suit.CLUBS));
        assertThat(accepted.events()).containsExactly(new BidPlaced(Seat.W, 100, Suit.CLUBS));

        Accepted passed = assertAccepted(accepted.state(), new Pass(Seat.S));
        assertThat(passed.state().toAct()).isEqualTo(Seat.E);
        assertThat(passed.state().passesSinceLastBid()).isEqualTo(1);
        assertThat(passed.events()).containsExactly(new Passed(Seat.S));
    }

    @Test
    void threePassesAfterABidCloseBiddingOnTheLastBid() {
        GameState state = GameStates.bidding().dealer(Seat.N).build();
        state = assertAccepted(state, new PlaceBid(Seat.W, 100, Suit.SPADES)).state();
        state = assertAccepted(state, new PlaceBid(Seat.S, 110, Suit.HEARTS)).state();
        state = assertAccepted(state, new Pass(Seat.E)).state();
        state = assertAccepted(state, new Pass(Seat.N)).state();
        assertThat(state.phase()).isEqualTo(Phase.BIDDING);
        Accepted closed = assertAccepted(state, new Pass(Seat.W));

        Contract contract = new Contract(Seat.S, 110, Suit.HEARTS);
        assertThat(closed.state().phase()).isEqualTo(Phase.PLAYING);
        assertThat(closed.state().contract()).contains(contract);
        assertThat(closed.state().toAct()).isEqualTo(Seat.W); // leader: seat after the dealer (FR-7)
        assertThat(closed.events()).containsExactly(new Passed(Seat.W), new BiddingClosed(contract));
        for (Seat seat : Seat.values()) {
            assertThat(Engine.legalActions(closed.state(), seat)).isEmpty();
        }
    }

    @Test
    void aSeatThatPassedMaySpeakAgainAfterANewBid() {
        // turn order with dealer N: W, S, E, N, W, S...
        GameState state = GameStates.bidding().dealer(Seat.N).build();
        state = assertAccepted(state, new PlaceBid(Seat.W, 90, Suit.CLUBS)).state();
        state = assertAccepted(state, new Pass(Seat.S)).state();
        state = assertAccepted(state, new PlaceBid(Seat.E, 100, Suit.DIAMONDS)).state();
        state = assertAccepted(state, new Pass(Seat.N)).state();
        Accepted again = assertAccepted(state, new PlaceBid(Seat.W, 110, Suit.CLUBS));
        assertThat(again.state().phase()).isEqualTo(Phase.BIDDING);

        // S passed before, and speaks again after the new bids
        Accepted sAgain = assertAccepted(again.state(), new PlaceBid(Seat.S, 120, Suit.SPADES));
        assertThat(sAgain.state().lastBid()).contains(new Bid(Seat.S, 120, Suit.SPADES));
    }

    @Test
    void biddingOnlyHappensWhileBidding() {
        GameState playing = GameStates.bidding().bid(Seat.W, 100, Suit.SPADES)
                .contract(Seat.W, 100, Suit.SPADES).build();
        assertThat(playing.toAct()).isEqualTo(Seat.W);
        assertRejected(playing, new PlaceBid(Seat.W, 110, Suit.SPADES), RejectCode.WRONG_PHASE);
        assertRejected(playing, new Pass(Seat.W), RejectCode.WRONG_PHASE);
        assertRejected(playing, new PlaceBid(Seat.N, 110, Suit.SPADES), RejectCode.NOT_YOUR_TURN);
    }

    @Test
    void decideAcceptsExactlyTheLegalActions() {
        List<GameState> samples = sampleStates();
        assertThat(samples).hasSizeGreaterThan(100);
        assertThat(samples).anyMatch(s -> s.phase() == Phase.PLAYING);
        for (GameState state : samples) {
            for (Seat seat : Seat.values()) {
                List<Action> legal = Engine.legalActions(state, seat);
                for (Action candidate : candidates(seat)) {
                    Decision decision = Engine.decide(state, candidate, rngOf(state));
                    assertThat(decision instanceof Accepted)
                            .as("%s on %s", candidate, state)
                            .isEqualTo(legal.contains(candidate));
                }
                assertThat(candidates(seat)).containsAll(legal);
            }
        }
    }

    /** States reached by random legal play from many seeds, closed and redealt ones included. */
    private static List<GameState> sampleStates() {
        List<GameState> states = new ArrayList<>();
        for (long seed = 0; seed < 30; seed++) {
            GameState state = Engine.newGame(seed);
            Rng chooser = Rng.of(seed ^ 0x5DEECE66DL, 0);
            for (int step = 0; step < 30; step++) {
                states.add(state);
                List<Action> legal = Engine.legalActions(state, state.toAct());
                if (legal.isEmpty()) {
                    break;
                }
                // favour passes so that both closing and redealing are reached
                Action action = chooser.nextInt(3) > 0 ? legal.getFirst() : legal.get(chooser.nextInt(legal.size()));
                state = ((Accepted) Engine.decide(state, action, rngOf(state))).state();
            }
        }
        return states;
    }

    /** Every pass and bid a seat could send, on and off the ladder. */
    private static List<Action> candidates(Seat seat) {
        List<Action> actions = new ArrayList<>();
        actions.add(new Pass(seat));
        for (int value = 70; value <= 200; value += 5) {
            for (Suit suit : Suit.values()) {
                actions.add(new PlaceBid(seat, value, suit));
            }
        }
        actions.add(new PlaceBid(seat, 250, Suit.HEARTS));
        return actions;
    }

    private static Accepted assertAccepted(GameState state, Action action) {
        Rng rng = rngOf(state);
        Decision decision = Engine.decide(state, action, rng);
        assertThat(decision).isInstanceOf(Accepted.class);
        Accepted accepted = (Accepted) decision;
        assertThat(accepted.state().rngCounter()).isEqualTo(rng.counter());
        return accepted;
    }

    private static void assertRejected(GameState state, Action action, RejectCode code) {
        assertThat(Engine.decide(state, action, rngOf(state))).isEqualTo(new Rejected(code));
        assertThat(Engine.legalActions(state, action.seat())).doesNotContain(action);
    }
}
