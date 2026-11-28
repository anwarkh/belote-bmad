package belote.domain;

import static belote.domain.GameStates.rngOf;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import belote.domain.Action.Double;
import belote.domain.Action.Pass;
import belote.domain.Action.PlaceBid;
import belote.domain.Action.Redouble;
import belote.domain.Contract.Level;
import belote.domain.Decision.Accepted;
import belote.domain.Decision.Rejected;
import belote.domain.GameEvent.BidPlaced;
import belote.domain.GameEvent.BiddingClosed;
import belote.domain.GameEvent.Doubled;
import belote.domain.GameEvent.Passed;
import belote.domain.GameEvent.Redoubled;

/**
 * FR-4 (capot), FR-5 (double and redouble) and the FR-6 closings that involve them, one test per row of the plan's
 * matrix. Dealer N, so the turn order is W, S, E, N. After a double both doubled-team seats may speak, in no fixed
 * order (the author's decision on FR-5).
 */
class DoubleAndCapotTest {

    @Test
    void capotIsOfferedWithNoBidOrAbove180() {
        GameState opening = GameStates.bidding().build();
        GameState after180 = GameStates.bidding().bid(Seat.W, 180, Suit.SPADES).build();
        for (Suit suit : Suit.values()) {
            assertThat(Engine.legalActions(opening, Seat.W)).contains(new PlaceBid(Seat.W, Bid.CAPOT, suit));
            assertThat(Engine.legalActions(after180, Seat.S)).contains(new PlaceBid(Seat.S, Bid.CAPOT, suit));
        }
        Accepted accepted = assertAccepted(after180, new PlaceBid(Seat.S, Bid.CAPOT, Suit.DIAMONDS));
        assertThat(accepted.state().lastBid()).hasValueSatisfying(bid -> assertThat(bid.isCapot()).isTrue());
        assertThat(accepted.events()).containsExactly(new BidPlaced(Seat.S, Bid.CAPOT, Suit.DIAMONDS));
        assertRejected(after180, new PlaceBid(Seat.S, 190, Suit.DIAMONDS), RejectCode.ILLEGAL_BID);
    }

    @Test
    void capotIsTheCeiling() {
        GameState state = assertAccepted(GameStates.bidding().build(), new PlaceBid(Seat.W, Bid.CAPOT, Suit.HEARTS))
                .state();
        for (Seat seat : List.of(Seat.S, Seat.E, Seat.N)) {
            assertThat(state.toAct()).containsExactly(seat);
            assertThat(Engine.legalActions(state, seat)).containsExactly(new Pass(seat));
            assertRejected(state, new PlaceBid(seat, Bid.CAPOT, Suit.SPADES), RejectCode.ILLEGAL_BID);
            assertRejected(state, new PlaceBid(seat, Bid.CAPOT, Suit.HEARTS), RejectCode.ILLEGAL_BID);
            assertRejected(state, new Double(seat), RejectCode.ILLEGAL_BID);
            assertRejected(state, new Redouble(seat), RejectCode.ILLEGAL_BID);
            if (seat != Seat.N) {
                state = assertAccepted(state, new Pass(seat)).state();
            }
        }
    }

    @Test
    void capotClosesAfterThreePasses() {
        GameState state = GameStates.bidding().bid(Seat.W, Bid.CAPOT, Suit.HEARTS).passes(2).build();
        assertThat(state.toAct()).containsExactly(Seat.N);
        assertRejected(state, new Double(Seat.N), RejectCode.ILLEGAL_BID);
        Accepted closed = assertAccepted(state, new Pass(Seat.N));

        Contract contract = new Contract(Seat.W, Bid.CAPOT, Suit.HEARTS, Level.SIMPLE);
        assertThat(contract.isCapot()).isTrue();
        assertThat(closed.state().phase()).isEqualTo(Phase.PLAYING);
        assertThat(closed.state().contract()).contains(contract);
        assertThat(closed.state().toAct()).containsExactly(Seat.W);
        assertThat(closed.events()).containsExactly(new Passed(Seat.N), new BiddingClosed(contract));
    }

    @Test
    void eitherOpponentMayDouble() {
        GameState afterBid = GameStates.bidding().bid(Seat.W, 100, Suit.CLUBS).build();
        Accepted bySouth = assertAccepted(afterBid, new Double(Seat.S));
        assertThat(bySouth.state().doubler()).contains(Seat.S);
        assertThat(bySouth.events()).containsExactly(new Doubled(Seat.S));

        GameState nToAct = GameStates.bidding().bid(Seat.W, 100, Suit.CLUBS).passes(2).build();
        assertThat(nToAct.toAct()).containsExactly(Seat.N);
        Accepted byNorth = assertAccepted(nToAct, new Double(Seat.N));
        assertThat(byNorth.state().doubler()).contains(Seat.N);
        assertThat(byNorth.events()).containsExactly(new Doubled(Seat.N));
        assertRejected(nToAct, new Redouble(Seat.N), RejectCode.ILLEGAL_BID);
    }

    @Test
    void partnerOfTheBidderMayNotDouble() {
        GameState state = GameStates.bidding().bid(Seat.W, 100, Suit.CLUBS).passes(1).build();
        assertThat(state.toAct()).containsExactly(Seat.E);
        assertRejected(state, new Double(Seat.E), RejectCode.ILLEGAL_BID);
        assertAccepted(state, new Pass(Seat.E));
    }

    @Test
    void noDoubleWithoutABidNorTwice() {
        GameState noBid = GameStates.bidding().build();
        assertRejected(noBid, new Double(Seat.W), RejectCode.ILLEGAL_BID);
        assertAccepted(noBid, new PlaceBid(Seat.W, 90, Suit.CLUBS));

        GameState doubled = GameStates.bidding().bid(Seat.W, 100, Suit.CLUBS).doubled(Seat.S).build();
        assertThat(doubled.toAct()).containsExactlyInAnyOrder(Seat.W, Seat.E);
        assertRejected(doubled, new Double(Seat.E), RejectCode.ILLEGAL_BID);
        assertRejected(doubled, new Double(Seat.W), RejectCode.ILLEGAL_BID);
        assertAccepted(doubled, new Redouble(Seat.E));
    }

    @Test
    void afterADoubleBothDoubledSeatsMayOnlyRedoubleOrPass() {
        GameState state = GameStates.bidding().bid(Seat.W, 100, Suit.CLUBS).build();
        state = assertAccepted(state, new Double(Seat.S)).state();

        assertThat(state.toAct()).containsExactlyInAnyOrder(Seat.W, Seat.E);
        assertThat(Engine.viewFor(state, Seat.N).toAct()).containsExactlyInAnyOrder(Seat.W, Seat.E);
        assertThat(Engine.viewFor(state, Seat.N).doubler()).contains(Seat.S);
        for (Seat seat : List.of(Seat.W, Seat.E)) {
            assertThat(Engine.legalActions(state, seat)).containsExactlyInAnyOrder(new Redouble(seat),
                    new Pass(seat));
            assertRejected(state, new PlaceBid(seat, 110, Suit.CLUBS), RejectCode.ILLEGAL_BID);
            assertRejected(state, new PlaceBid(seat, Bid.CAPOT, Suit.CLUBS), RejectCode.ILLEGAL_BID);
            assertRejected(state, new Double(seat), RejectCode.ILLEGAL_BID);
            assertAccepted(state, new Pass(seat));
        }
    }

    @Test
    void eitherDoubledSeatMaySpeakFirst() {
        GameState doubled = GameStates.bidding().bid(Seat.W, 100, Suit.CLUBS).doubled(Seat.S).build();
        for (Seat first : List.of(Seat.E, Seat.W)) {
            Seat other = first.partner();
            Accepted passed = assertAccepted(doubled, new Pass(first));
            assertThat(passed.state().phase()).isEqualTo(Phase.BIDDING);
            assertThat(passed.state().toAct()).containsExactly(other);
            assertThat(passed.events()).containsExactly(new Passed(first));
            assertThat(Engine.legalActions(passed.state(), other)).containsExactlyInAnyOrder(new Redouble(other),
                    new Pass(other));
            // a seat that passed has nothing left to do
            assertThat(Engine.legalActions(passed.state(), first)).isEmpty();
            assertRejected(passed.state(), new Pass(first), RejectCode.NOT_YOUR_TURN);
            assertRejected(passed.state(), new Redouble(first), RejectCode.NOT_YOUR_TURN);
        }

        // N doubles: the same two seats
        GameState byNorth = GameStates.bidding().bid(Seat.W, 100, Suit.CLUBS).passes(2).build();
        byNorth = assertAccepted(byNorth, new Double(Seat.N)).state();
        assertThat(byNorth.toAct()).containsExactlyInAnyOrder(Seat.W, Seat.E);
    }

    @Test
    void doublersTeamCannotActAfterTheDouble() {
        GameState doubled = GameStates.bidding().bid(Seat.W, 100, Suit.CLUBS).doubled(Seat.S).build();
        GameState ePassed = GameStates.bidding().bid(Seat.W, 100, Suit.CLUBS).doubled(Seat.S).passes(1)
                .toAct(Seat.W).build();
        for (GameState state : List.of(doubled, ePassed)) {
            for (Seat defender : List.of(Seat.S, Seat.N)) {
                assertThat(Engine.legalActions(state, defender)).isEmpty();
                for (Action action : List.of(new Pass(defender), new Double(defender), new Redouble(defender),
                        new PlaceBid(defender, 110, Suit.CLUBS), new PlaceBid(defender, Bid.CAPOT, Suit.CLUBS))) {
                    assertRejected(state, action, RejectCode.NOT_YOUR_TURN);
                }
            }
        }
        assertAccepted(doubled, new Pass(Seat.E));
        assertAccepted(ePassed, new Pass(Seat.W));
    }

    @Test
    void bothDoubledSeatsPassingClosesDoubled() {
        Contract contract = new Contract(Seat.W, 100, Suit.CLUBS, Level.DOUBLED);
        for (List<Seat> order : List.of(List.of(Seat.W, Seat.E), List.of(Seat.E, Seat.W))) {
            GameState state = GameStates.bidding().bid(Seat.W, 100, Suit.CLUBS).build();
            state = assertAccepted(state, new Double(Seat.S)).state();
            state = assertAccepted(state, new Pass(order.get(0))).state();
            assertThat(state.phase()).isEqualTo(Phase.BIDDING);
            assertRejected(state, new Pass(order.get(0)), RejectCode.NOT_YOUR_TURN);
            assertRejected(state, new PlaceBid(order.get(1), 110, Suit.CLUBS), RejectCode.ILLEGAL_BID);
            Accepted closed = assertAccepted(state, new Pass(order.get(1)));

            assertThat(closed.state().phase()).isEqualTo(Phase.PLAYING);
            assertThat(closed.state().contract()).contains(contract);
            assertThat(closed.state().toAct()).containsExactly(Seat.W); // leader
            assertThat(closed.events()).containsExactly(new Passed(order.get(1)), new BiddingClosed(contract));
        }
    }

    @Test
    void redoubleClosesAtOnce() {
        Contract contract = new Contract(Seat.W, 100, Suit.CLUBS, Level.REDOUBLED);
        GameState doubled = GameStates.bidding().bid(Seat.W, 100, Suit.CLUBS).build();
        doubled = assertAccepted(doubled, new Double(Seat.S)).state();

        // E redoubles at once, without waiting for W
        Accepted atOnce = assertAccepted(doubled, new Redouble(Seat.E));
        assertThat(atOnce.state().phase()).isEqualTo(Phase.PLAYING);
        assertThat(atOnce.state().contract()).contains(contract);
        assertThat(atOnce.state().toAct()).containsExactly(Seat.W);
        assertThat(atOnce.events()).containsExactly(new Redoubled(Seat.E), new BiddingClosed(contract));
        assertThat(Engine.legalActions(atOnce.state(), Seat.E)).isEmpty();

        // W passes, then E redoubles
        GameState wPassed = assertAccepted(doubled, new Pass(Seat.W)).state();
        assertRejected(wPassed, new Double(Seat.E), RejectCode.ILLEGAL_BID);
        Accepted afterPass = assertAccepted(wPassed, new Redouble(Seat.E));
        assertThat(afterPass.state().contract()).contains(contract);
        assertThat(afterPass.events()).containsExactly(new Redoubled(Seat.E), new BiddingClosed(contract));
    }

    @Test
    void noRedoubleWithoutADouble() {
        GameState noBid = GameStates.bidding().build();
        assertRejected(noBid, new Redouble(Seat.W), RejectCode.ILLEGAL_BID);
        GameState afterBid = GameStates.bidding().bid(Seat.W, 100, Suit.CLUBS).passes(1).build();
        assertThat(afterBid.toAct()).containsExactly(Seat.E);
        assertRejected(afterBid, new Redouble(Seat.E), RejectCode.ILLEGAL_BID);
        assertAccepted(afterBid, new Pass(Seat.E));
    }

    @Test
    void doubleAndRedoubleAreRefusedInPlay() {
        GameState playing = GameStates.bidding().bid(Seat.W, 100, Suit.CLUBS).doubled(Seat.S)
                .contract(Seat.W, 100, Suit.CLUBS, Level.DOUBLED).build();
        assertThat(playing.phase()).isEqualTo(Phase.PLAYING);
        assertThat(playing.toAct()).containsExactly(Seat.W);
        assertRejected(playing, new Double(Seat.W), RejectCode.WRONG_PHASE);
        assertRejected(playing, new Redouble(Seat.W), RejectCode.WRONG_PHASE);
        assertRejected(playing, new Double(Seat.S), RejectCode.NOT_YOUR_TURN);
    }

    private static Accepted assertAccepted(GameState state, Action action) {
        Rng rng = rngOf(state);
        Decision decision = Engine.decide(state, action, rng);
        assertThat(decision).as("%s on %s", action, state).isInstanceOf(Accepted.class);
        assertThat(Engine.legalActions(state, action.seat())).contains(action);
        Accepted accepted = (Accepted) decision;
        assertThat(accepted.state().rngCounter()).isEqualTo(rng.counter());
        return accepted;
    }

    private static void assertRejected(GameState state, Action action, RejectCode code) {
        assertThat(Engine.decide(state, action, rngOf(state))).as("%s on %s", action, state)
                .isEqualTo(new Rejected(code));
        assertThat(Engine.legalActions(state, action.seat())).doesNotContain(action);
    }
}
