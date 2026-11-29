package belote.domain;

import static belote.domain.GameStates.rngOf;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import belote.domain.Action.AutoPlay;
import belote.domain.Action.AutoPlay.Reason;
import belote.domain.Action.Pass;
import belote.domain.Action.PlayCard;
import belote.domain.Decision.Accepted;
import belote.domain.Decision.Rejected;
import belote.domain.GameEvent.CardPlayed;
import belote.domain.GameEvent.DealStarted;
import belote.domain.GameEvent.Passed;
import belote.domain.GameEvent.Redealt;

/**
 * FR-19, FR-20 and AD-14 through decide and forcedSeat: one test per row of the AutoPlay matrix. Trump hearts once
 * playing, dealer N unless said otherwise, so the order is W, S, E, N.
 */
class AutoPlayTest {

    private static GameStates playing() {
        return GameStates.bidding().dealer(Seat.N).contract(Seat.S, 100, Suit.HEARTS);
    }

    /** W leads the 7S and S holds three spades: S must follow with one of 8S, 9S, TS. */
    private static GameStates threeLegalCards() {
        return playing().hand(Seat.S, "8S", "9S", "TS", "7H", "8H", "7D", "8D", "9D").trick(Seat.W, "7S");
    }

    @Test
    void aTimeoutWhileBiddingIsAPass() {
        GameState state = GameStates.bidding().dealer(Seat.S).build();
        assertThat(state.toAct()).containsExactly(Seat.E);
        Accepted pass = (Accepted) Engine.decide(state, new Pass(Seat.E), rngOf(state));
        Accepted auto = (Accepted) Engine.decide(state, new AutoPlay(Seat.E, Reason.TIMEOUT), rngOf(state));
        assertThat(auto.events()).isEqualTo(pass.events()).containsExactly(new Passed(Seat.E));
        assertThat(auto.state()).isEqualTo(markedAuto(pass.state(), 0));
        assertThat(auto.state().recent().lastMove()).contains(new Recent.Move(Seat.E, new Pass(Seat.E), true));
    }

    @Test
    void fourAutoPassesRedealWithTheNextDealer() {
        for (long seed = 0; seed < 10; seed++) {
            GameState start = Engine.newGame(seed);
            GameState auto = start;
            GameState passed = start;
            List<GameEvent> events = List.of();
            for (int i = 0; i < 4; i++) {
                Seat seat = GameStates.onlyToAct(auto);
                Accepted accepted = (Accepted) Engine.decide(auto, new AutoPlay(seat, Reason.ABSENT), rngOf(auto));
                events = accepted.events();
                auto = accepted.state();
                passed = ((Accepted) Engine.decide(passed, new Pass(seat), rngOf(passed))).state();
            }
            Seat newDealer = start.dealer().next();
            assertThat(events).endsWith(new Redealt(newDealer), new DealStarted(newDealer));
            assertThat(auto.phase()).isEqualTo(Phase.BIDDING);
            assertThat(auto.dealer()).isEqualTo(newDealer);
            assertThat(auto.dealSeed()).isNotEqualTo(start.dealSeed());
            // the very deal four passes give, which starts without a last move, as after nextDeal
            assertThat(auto).isEqualTo(passed);
            assertThat(auto.recent().lastMove()).isEmpty();
            assertThat(auto.recent()).isEqualTo(Recent.NONE);
        }
    }

    @Test
    void afterADoubleEitherDoubledSeatMayBeAutoPlayed() {
        GameState state = GameStates.bidding().bid(Seat.N, 100, Suit.HEARTS).doubled(Seat.E).build();
        assertThat(state.toAct()).containsExactlyInAnyOrder(Seat.N, Seat.S);
        Accepted auto = (Accepted) Engine.decide(state, new AutoPlay(Seat.S, Reason.TIMEOUT), rngOf(state));
        assertThat(auto.events()).containsExactly(new Passed(Seat.S));
        assertThat(auto.state().phase()).isEqualTo(Phase.BIDDING);
        assertThat(auto.state().toAct()).containsExactly(Seat.N);
        Accepted pass = (Accepted) Engine.decide(state, new Pass(Seat.S), rngOf(state));
        assertThat(auto.state()).isEqualTo(markedAuto(pass.state(), 0));
        assertThat(Engine.decide(state, new AutoPlay(Seat.N, Reason.ABSENT), rngOf(state)))
                .isInstanceOf(Accepted.class);
    }

    @Test
    void aTimeoutWhilePlayingPlaysALegalCardDrawnByTheRng() {
        Set<Card> drawn = new HashSet<>();
        List<Card> legal = List.of(Card.parse("8S"), Card.parse("9S"), Card.parse("TS"));
        for (long counter = 0; counter < 40; counter++) {
            GameState state = threeLegalCards().rngCounter(counter).build();
            assertThat(Engine.forcedSeat(state)).isEmpty();
            Accepted auto = (Accepted) Engine.decide(state, new AutoPlay(Seat.S, Reason.TIMEOUT), rngOf(state));
            Card card = legal.get(rngOf(state).nextInt(legal.size()));
            PlayCard chosen = new PlayCard(Seat.S, card, Declaration.NONE);
            assertThat(auto.events()).containsExactly(new CardPlayed(Seat.S, card));
            assertThat(auto.state().rngCounter()).isEqualTo(counter + 1);
            Accepted played = (Accepted) Engine.decide(state, chosen, rngOf(state));
            assertThat(auto.state()).isEqualTo(markedAuto(played.state(), 1));
            assertThat(auto.state().recent().lastMove()).contains(new Recent.Move(Seat.S, chosen, true));
            drawn.add(card);
        }
        assertThat(drawn).containsExactlyInAnyOrderElementsOf(legal);
    }

    @Test
    void theSameSeedAndCounterDrawTheSameCard() {
        for (long seed = 0; seed < 20; seed++) {
            GameState state = threeLegalCards().dealSeed(seed).rngCounter(seed * 7).build();
            AutoPlay auto = new AutoPlay(Seat.S, Reason.TIMEOUT);
            assertThat(Engine.decide(state, auto, rngOf(state))).isEqualTo(Engine.decide(state, auto, rngOf(state)));
            assertThat(Engine.decide(state, new AutoPlay(Seat.S, Reason.ABSENT), rngOf(state)))
                    .isEqualTo(Engine.decide(state, auto, rngOf(state)));
        }
    }

    @Test
    void aSingleLegalCardIsForced() {
        // W leads the 7S, S holds a single spade
        GameState state = playing().hand(Seat.S, "8S", "7H", "8H", "9H", "7D", "8D", "9D", "TD").trick(Seat.W, "7S")
                .rngCounter(5).build();
        assertThat(Engine.forcedSeat(state)).contains(Seat.S);
        Accepted auto = (Accepted) Engine.decide(state, new AutoPlay(Seat.S, Reason.FORCED), rngOf(state));
        PlayCard chosen = new PlayCard(Seat.S, Card.parse("8S"));
        assertThat(auto.events()).containsExactly(new CardPlayed(Seat.S, Card.parse("8S")));
        Accepted played = (Accepted) Engine.decide(state, chosen, rngOf(state));
        assertThat(auto.state()).isEqualTo(markedAuto(played.state(), 1));
        assertThat(auto.state().rngCounter()).isEqualTo(6);

        // a lone trump king is forced when no declaration comes with it: the queen is elsewhere and unplayed
        GameState loneKing = playing().hand(Seat.S, "KH", "7D", "8D", "9D", "TD", "JD", "QD", "KD").trick(Seat.W, "7S")
                .build();
        assertThat(Engine.legalActions(loneKing, Seat.S)).containsExactly(new PlayCard(Seat.S, Card.parse("KH")));
        assertThat(Engine.forcedSeat(loneKing)).contains(Seat.S);

        // the last card of a deal is forced
        GameState last = GameStates.oneCardFromTheEnd().contract(Seat.S, 100, Suit.HEARTS).build();
        assertThat(Engine.forcedSeat(last)).contains(Seat.W);
        Accepted end = (Accepted) Engine.decide(last, new AutoPlay(Seat.W, Reason.FORCED), rngOf(last));
        assertThat(end.state().phase()).isEqualTo(Phase.DEAL_OVER);
        assertThat(end.state().recent().lastMove())
                .contains(new Recent.Move(Seat.W, new PlayCard(Seat.W, Card.parse("7H")), true));
    }

    /**
     * The trump king alone legal with the trump queen in hand cannot happen: whenever the king is legal, so is the
     * queen. The closest state has both legal, with belote offered on each: not forced, and an auto play never
     * declares.
     */
    @Test
    void theTrumpKingWithBeloteOfferedIsNotForced() {
        GameStates belote = playing().hand(Seat.S, "KH", "QH", "7D", "8D", "9D", "TD", "JD", "QD").trick(Seat.W, "7S");
        GameState state = belote.build();
        assertThat(Engine.legalActions(state, Seat.S))
                .contains(new PlayCard(Seat.S, Card.parse("KH"), Declaration.BELOTE));
        assertThat(Engine.forcedSeat(state)).isEmpty();
        assertThat(Engine.decide(state, new AutoPlay(Seat.S, Reason.FORCED), rngOf(state)))
                .isEqualTo(new Rejected(RejectCode.NOT_FORCED));

        // the first counter that draws the king (index 0 of the legal KH, QH)
        long counter = 0;
        while (Rng.of(GameStates.DEAL_SEED, counter).nextInt(2) != 0) {
            counter++;
        }
        GameState drawsKing = belote.rngCounter(counter).build();
        Accepted auto = (Accepted) Engine.decide(drawsKing, new AutoPlay(Seat.S, Reason.TIMEOUT), rngOf(drawsKing));
        assertThat(auto.events()).containsExactly(new CardPlayed(Seat.S, Card.parse("KH")));
        assertThat(auto.state().declarations()).isEmpty();
        assertThat(auto.state().recent().belote()).isEmpty();
    }

    @Test
    void theTrumpQueenWithRebeloteOfferedIsNotForced() {
        // S trumped with the king in the first trick; E leads the ace of trumps in the third, S holds the queen only
        GameState state = playing().hand(Seat.S, "QH", "8D", "9D", "TD", "JD", "QD")
                .trick(Seat.W, "7S", "KH", "8S", "9S")
                .trick(Seat.S, "7C", "AC", "8C", "9C")
                .trick(Seat.E, "AH", "8H", "7H").build();
        assertThat(state.toAct()).containsExactly(Seat.S);
        assertThat(Engine.legalActions(state, Seat.S)).containsExactly(new PlayCard(Seat.S, Card.parse("QH")),
                new PlayCard(Seat.S, Card.parse("QH"), Declaration.REBELOTE));
        assertThat(Engine.forcedSeat(state)).isEmpty();
        assertThat(Engine.decide(state, new AutoPlay(Seat.S, Reason.FORCED), rngOf(state)))
                .isEqualTo(new Rejected(RejectCode.NOT_FORCED));
        Accepted auto = (Accepted) Engine.decide(state, new AutoPlay(Seat.S, Reason.TIMEOUT), rngOf(state));
        assertThat(auto.state().recent().lastMove())
                .contains(new Recent.Move(Seat.S, new PlayCard(Seat.S, Card.parse("QH")), true));
        assertThat(auto.state().declarations()).isEmpty();
    }

    /** After a capot the pass is the only legal action: it is forced, at once, without the chrono (FR-20, FR-19). */
    @Test
    void thePassLeftAfterACapotIsForced() {
        GameStates capot = GameStates.bidding().bid(Seat.W, Bid.CAPOT, Suit.SPADES);
        GameState first = capot.build(); // S speaks right after the capot
        assertThat(first.toAct()).containsExactly(Seat.S);
        assertThat(Engine.legalActions(first, Seat.S)).containsExactly(new Pass(Seat.S));
        assertThat(Engine.forcedSeat(first)).contains(Seat.S);

        GameState state = capot.passes(2).rngCounter(3).build(); // N speaks last
        assertThat(state.toAct()).containsExactly(Seat.N);
        assertThat(Engine.forcedSeat(state)).contains(Seat.N);
        Accepted auto = (Accepted) Engine.decide(state, new AutoPlay(Seat.N, Reason.FORCED), rngOf(state));
        Accepted pass = (Accepted) Engine.decide(state, new Pass(Seat.N), rngOf(state));
        assertThat(auto.events()).isEqualTo(pass.events());
        assertThat(auto.state()).isEqualTo(markedAuto(pass.state(), 0));
        assertThat(auto.state().recent().lastMove()).contains(new Recent.Move(Seat.N, new Pass(Seat.N), true));
        assertThat(auto.state().phase()).isEqualTo(Phase.PLAYING);
    }

    @Test
    void severalLegalCardsOrBiddingChoicesAreNotForced() {
        GameState several = threeLegalCards().build();
        GameState opening = GameStates.bidding().build();
        GameState bidding = GameStates.bidding().bid(Seat.W, 180, Suit.SPADES).passes(2).build();
        GameState doubled = GameStates.bidding().bid(Seat.N, 100, Suit.HEARTS).doubled(Seat.E).build();
        GameState oneDoubledLeft = GameStates.bidding().bid(Seat.N, 100, Suit.HEARTS).doubled(Seat.E).passes(1)
                .toAct(Seat.S).build();
        GameState dealOver = GameStates.playedOut().contract(Seat.S, 100, Suit.HEARTS).build();
        for (GameState state : List.of(several, opening, bidding, doubled, oneDoubledLeft, dealOver)) {
            assertThat(Engine.forcedSeat(state)).as("%s", state).isEmpty();
        }
        // after a double each doubled seat may pass or redouble
        for (Seat seat : List.of(Seat.N, Seat.S)) {
            assertThat(Engine.legalActions(doubled, seat)).containsExactly(new Pass(seat), new Action.Redouble(seat));
            assertThat(Engine.decide(doubled, new AutoPlay(seat, Reason.FORCED), rngOf(doubled)))
                    .isEqualTo(new Rejected(RejectCode.NOT_FORCED));
        }
        for (GameState state : List.of(several, opening, bidding, oneDoubledLeft)) {
            Seat seat = GameStates.onlyToAct(state);
            assertThat(Engine.decide(state, new AutoPlay(seat, Reason.FORCED), rngOf(state)))
                    .isEqualTo(new Rejected(RejectCode.NOT_FORCED));
        }
    }

    @Test
    void aSeatNotToActIsRejected() {
        GameState bidding = GameStates.bidding().build(); // W to speak
        GameState play = threeLegalCards().build(); // S to play
        GameState dealOver = GameStates.playedOut().contract(Seat.S, 100, Suit.HEARTS).build();
        for (Reason reason : Reason.values()) {
            assertThat(Engine.decide(bidding, new AutoPlay(Seat.S, reason), rngOf(bidding)))
                    .isEqualTo(new Rejected(RejectCode.NOT_YOUR_TURN));
            assertThat(Engine.decide(play, new AutoPlay(Seat.E, reason), rngOf(play)))
                    .isEqualTo(new Rejected(RejectCode.NOT_YOUR_TURN));
            for (Seat seat : Seat.values()) {
                assertThat(Engine.decide(dealOver, new AutoPlay(seat, reason), rngOf(dealOver)))
                        .isEqualTo(new Rejected(RejectCode.NOT_YOUR_TURN));
            }
        }
    }

    @Test
    void aFinishedGameRejectsEveryAutoPlay() {
        GameState last = GameStates.oneCardFromTheEnd().contract(Seat.S, 100, Suit.HEARTS).score(950, 0).build();
        GameState over = ((Accepted) Engine.decide(last, new AutoPlay(Seat.W, Reason.FORCED), rngOf(last))).state();
        assertThat(over.phase()).isEqualTo(Phase.GAME_OVER);
        assertThat(Engine.forcedSeat(over)).isEmpty();
        for (Reason reason : Reason.values()) {
            for (Seat seat : Seat.values()) {
                assertThat(Engine.decide(over, new AutoPlay(seat, reason), rngOf(over)))
                        .isEqualTo(new Rejected(RejectCode.GAME_OVER));
            }
        }
    }

    @Test
    void autoPlayIsNeverALegalAction() {
        for (GameState state : List.of(GameStates.bidding().build(), threeLegalCards().build())) {
            for (Seat seat : Seat.values()) {
                assertThat(Engine.legalActions(state, seat)).noneMatch(AutoPlay.class::isInstance);
                assertThat(Engine.viewFor(state, seat).legalActions()).noneMatch(AutoPlay.class::isInstance);
            }
        }
        // an auto play is shown as the player action it chose, never as AutoPlay
        GameState state = GameStates.bidding().build();
        Accepted auto = (Accepted) Engine.decide(state, new AutoPlay(Seat.W, Reason.TIMEOUT), rngOf(state));
        assertThat(auto.state().recent().lastMove().orElseThrow().action()).isNotInstanceOf(AutoPlay.class);
    }

    /** {@code state} as an auto play leaves it: its last move marked auto, {@code draws} more draws on its counter. */
    private static GameState markedAuto(GameState state, int draws) {
        Recent.Move move = state.recent().lastMove().orElseThrow();
        Recent recent = state.recent().withLastMove(new Recent.Move(move.seat(), move.action(), true));
        return new GameState(state.phase(), state.dealer(), state.hands(), state.toAct(), state.bids(),
                state.doubler(), state.passesSinceLastBid(), state.contract(), state.currentTrick(), state.tricks(),
                state.declarations(), recent, state.dealSeed(), state.rngCounter() + draws, state.score());
    }
}
