package belote.domain;

import static belote.domain.GameStates.rngOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import belote.domain.Action.Pass;
import belote.domain.Action.PlayCard;
import belote.domain.Decision.Accepted;
import belote.domain.Decision.Rejected;
import belote.domain.GameEvent.DealPlayed;
import belote.domain.GameEvent.DealScored;
import belote.domain.GameEvent.DealStarted;
import belote.domain.GameEvent.GameOver;
import belote.domain.GameEvent.TrickWon;
import belote.domain.GameState.Score;

/**
 * FR-2, FR-16 and FR-17 through decide and nextDeal: one test per row of the game-end matrix. Each row plays the
 * last card of {@link GameStates#oneCardFromTheEnd}, a deal worth NS 100 / EW 60 when S takes at 100, NS 160 / EW 0
 * when W takes at 80 and fails; the cumulated scores before it are chosen so that the deal gives the row's case.
 * The rows' own figures are also checked on {@link Score} alone.
 */
class GameEndTest {

    private static final PlayCard LAST_CARD = new PlayCard(Seat.W, Card.parse("7H"));

    /** S takes at 100 and makes it: NS 100 / EW 60. */
    private static GameStates made(int ns, int ew) {
        return GameStates.oneCardFromTheEnd().contract(Seat.S, 100, Suit.HEARTS).score(ns, ew);
    }

    /** W takes at 80 and fails: NS 160 / EW 0. */
    private static GameStates failedByEw(int ns, int ew) {
        return GameStates.oneCardFromTheEnd().contract(Seat.W, 80, Suit.HEARTS).score(ns, ew);
    }

    private static Accepted playLastCard(GameStates builder) {
        GameState state = builder.build();
        assertThat(state.phase()).isEqualTo(Phase.PLAYING);
        assertThat(state.toAct()).containsExactly(Seat.W);
        assertThat(state.hand(Seat.W)).containsExactly(LAST_CARD.card());
        Decision decision = Engine.decide(state, LAST_CARD, rngOf(state));
        assertThat(decision).isInstanceOf(Accepted.class);
        Accepted accepted = (Accepted) decision;
        DealResult result = accepted.state().recent().dealResult().orElseThrow();
        // the deal is scored once, and added once
        assertThat(accepted.events()).filteredOn(DealScored.class::isInstance).containsExactly(new DealScored(result));
        assertThat(accepted.state().score()).isEqualTo(state.score().plus(result));
        assertThat(accepted.state().rngCounter()).isEqualTo(state.rngCounter());
        return accepted;
    }

    private static Score score(int ns, int ew) {
        return new Score(ns, ew);
    }

    /** A result paying {@code ns} and {@code ew}; only the points matter to the score. */
    private static DealResult paying(int ns, int ew) {
        return new DealResult(new Contract(Seat.S, 80, Suit.HEARTS, Contract.Level.SIMPLE), true,
                DealResult.Line.SIMPLE_MADE, new DealResult.TeamResult(ns, ns, 0, ns),
                new DealResult.TeamResult(ew, ew, 0, ew));
    }

    @Test
    void theRowsFiguresOnTheScore() {
        assertThat(score(300, 200).plus(paying(120, 70))).isEqualTo(score(420, 270));
        assertThat(score(420, 270).winner()).isEmpty();
        assertThat(score(900, 500).plus(paying(160, 0)).winner()).contains(Team.NS);
        assertThat(score(880, 400).plus(paying(120, 0))).isEqualTo(score(1000, 400));
        assertThat(score(1000, 400).winner()).contains(Team.NS);
        assertThat(score(950, 980).plus(paying(100, 60))).isEqualTo(score(1050, 1040));
        assertThat(score(1050, 1040).winner()).contains(Team.NS);
        assertThat(score(1040, 1050).winner()).contains(Team.EW);
        assertThat(score(950, 970).plus(paying(80, 60))).isEqualTo(score(1030, 1030));
        assertThat(score(1030, 1030).winner()).isEmpty();
        assertThat(score(400, 400).winner()).isEmpty();
        assertThat(score(999, 0).winner()).isEmpty();
        assertThat(score(0, 1000).winner()).contains(Team.EW);
    }

    @Test
    void theScoreAddsUp() {
        Accepted accepted = playLastCard(made(300, 200));
        GameState state = accepted.state();
        assertThat(state.recent().dealResult().orElseThrow().line()).isEqualTo(DealResult.Line.SIMPLE_MADE);
        assertThat(state.score()).isEqualTo(score(400, 260));
        assertThat(state.phase()).isEqualTo(Phase.DEAL_OVER);
        assertThat(state.winner()).isEmpty();
        assertThat(accepted.events()).noneMatch(GameOver.class::isInstance);
    }

    @Test
    void oneTeamWins() {
        Accepted accepted = playLastCard(failedByEw(900, 500));
        GameState state = accepted.state();
        assertThat(state.recent().dealResult().orElseThrow().line()).isEqualTo(DealResult.Line.SIMPLE_FAILED);
        assertThat(state.score()).isEqualTo(score(1060, 500));
        assertThat(state.phase()).isEqualTo(Phase.GAME_OVER);
        assertThat(state.winner()).contains(Team.NS);
        assertThat(state.toAct()).isEmpty();
        assertThat(accepted.events()).endsWith(new TrickWon(state.tricks().getLast()), new DealPlayed(),
                new DealScored(state.recent().dealResult().get()), new GameOver(Team.NS));
        // the view shows the end: phase, final score, last deal and trick, nothing to do
        for (Seat seat : Seat.values()) {
            PlayerView view = Engine.viewFor(state, seat);
            assertThat(view.phase()).isEqualTo(Phase.GAME_OVER);
            assertThat(view.score()).isEqualTo(score(1060, 500));
            assertThat(view.recent()).isEqualTo(state.recent());
            assertThat(view.recent().lastTrick()).contains(state.tricks().getLast());
            assertThat(view.legalActions()).isEmpty();
        }
    }

    @Test
    void exactlyTheTargetWins() {
        GameState state = playLastCard(made(900, 400)).state();
        assertThat(state.score()).isEqualTo(score(1000, 460));
        assertThat(state.phase()).isEqualTo(Phase.GAME_OVER);
        assertThat(state.winner()).contains(Team.NS);
    }

    @Test
    void whenBothPassTheTargetTheHigherScoreWins() {
        GameState state = playLastCard(made(950, 980)).state();
        assertThat(state.score()).isEqualTo(score(1050, 1040));
        assertThat(state.winner()).contains(Team.NS);

        GameState ew = playLastCard(made(900, 990)).state();
        assertThat(ew.score()).isEqualTo(score(1000, 1050));
        assertThat(ew.phase()).isEqualTo(Phase.GAME_OVER);
        assertThat(ew.winner()).contains(Team.EW);
    }

    @Test
    void anExactTieAboveTheTargetPlaysOneMoreDeal() {
        Accepted accepted = playLastCard(made(950, 990));
        GameState state = accepted.state();
        assertThat(state.score()).isEqualTo(score(1050, 1050));
        assertThat(state.phase()).isEqualTo(Phase.DEAL_OVER);
        assertThat(state.winner()).isEmpty();
        assertThat(accepted.events()).noneMatch(GameOver.class::isInstance);
        GameState next = Engine.nextDeal(state, rngOf(state)).state();
        assertThat(next.phase()).isEqualTo(Phase.BIDDING);
        assertThat(next.score()).isEqualTo(score(1050, 1050));
    }

    @Test
    void aTieUnderTheTargetIsNoTieCase() {
        GameState state = playLastCard(made(300, 340)).state();
        assertThat(state.score()).isEqualTo(score(400, 400));
        assertThat(state.phase()).isEqualTo(Phase.DEAL_OVER);
        assertThat(state.winner()).isEmpty();
    }

    @Test
    void aDealOverWaitsForTheNextDeal() {
        GameState state = playLastCard(made(300, 200)).state();
        assertThat(state.phase()).isEqualTo(Phase.DEAL_OVER);
        assertThat(state.toAct()).isEmpty();
        assertThat(state.recent().dealResult()).isPresent();
        assertThat(state.recent().lastTrick()).contains(state.tricks().getLast());
        for (Seat seat : Seat.values()) {
            assertThat(Engine.legalActions(state, seat)).isEmpty();
            for (Action action : BiddingTest.candidates(seat)) {
                assertThat(Engine.decide(state, action, rngOf(state))).as("%s", action)
                        .isEqualTo(new Rejected(RejectCode.NOT_YOUR_TURN));
            }
            PlayerView view = Engine.viewFor(state, seat);
            assertThat(view.score()).isEqualTo(score(400, 260));
            assertThat(view.recent().dealResult()).isEqualTo(state.recent().dealResult());
        }
    }

    @Test
    void theNextDealIsDealtByTheNextDealerFromTheDealsRng() {
        // the builder does not check the leaders: dealer W, the same played-out deal
        GameState state = GameStates.playedOut().dealer(Seat.W)
                .contract(Seat.S, 100, Suit.HEARTS).score(300, 200).dealSeed(42).rngCounter(31).build();
        assertThat(state.phase()).isEqualTo(Phase.DEAL_OVER);
        DealResult last = state.recent().dealResult().orElseThrow();

        Accepted accepted = Engine.nextDeal(state, rngOf(state));
        GameState next = accepted.state();
        assertThat(accepted.events()).containsExactly(new DealStarted(Seat.S));
        assertThat(next.phase()).isEqualTo(Phase.BIDDING);
        assertThat(next.dealer()).isEqualTo(Seat.S);
        assertThat(next.toAct()).containsExactly(Seat.E); // the seat after the dealer speaks first (FR-3)
        assertThat(next.dealSeed()).isEqualTo(Rng.of(42, 31).nextLong());
        assertThat(next.score()).isEqualTo(state.score());
        assertThat(next.recent()).isEqualTo(Recent.NONE.withDealResult(last));
        assertThat(next.bids()).isEmpty();
        assertThat(next.contract()).isEmpty();
        assertThat(next.tricks()).isEmpty();
        assertThat(next.declarations()).isEmpty();
        List<Card> dealt = new ArrayList<>();
        for (Seat seat : Seat.values()) {
            assertThat(next.hand(seat)).hasSize(8);
            dealt.addAll(next.hand(seat));
        }
        assertThat(dealt).containsExactlyInAnyOrderElementsOf(Card.DECK);
        assertThat(Engine.nextDeal(state, rngOf(state)).state()).as("pure").isEqualTo(next);
        assertThat(Engine.viewFor(next, Seat.E).recent().dealResult()).contains(last);
    }

    @Test
    void theLastResultSurvivesARedealOfTheNextDeal() {
        GameState over = playLastCard(made(300, 200)).state();
        DealResult last = over.recent().dealResult().orElseThrow();
        GameState state = Engine.nextDeal(over, rngOf(over)).state();
        for (int i = 0; i < 4; i++) {
            state = ((Accepted) Engine.decide(state, new Pass(GameStates.onlyToAct(state)), rngOf(state))).state();
        }
        assertThat(state.phase()).isEqualTo(Phase.BIDDING);
        assertThat(state.dealer()).isEqualTo(over.dealer().next().next());
        assertThat(state.recent().dealResult()).contains(last);
        // a redeal in the middle of a game keeps the cumulated score and starts without a last move (FR-6, FR-17)
        assertThat(over.score()).isEqualTo(score(400, 260));
        assertThat(state.score()).isEqualTo(score(400, 260));
        assertThat(state.recent().lastMove()).isEmpty();
        assertThat(state.recent()).isEqualTo(Recent.NONE.withDealResult(last));
    }

    @Test
    void nextDealOutsideDealOverIsAProgrammingError() {
        GameState playing = made(300, 200).build();
        assertThatThrownBy(() -> Engine.nextDeal(playing, rngOf(playing))).isInstanceOf(IllegalStateException.class);
        GameState bidding = Engine.newGame(7);
        assertThatThrownBy(() -> Engine.nextDeal(bidding, rngOf(bidding))).isInstanceOf(IllegalStateException.class);
        GameState gameOver = playLastCard(failedByEw(900, 500)).state();
        assertThatThrownBy(() -> Engine.nextDeal(gameOver, rngOf(gameOver)))
                .isInstanceOf(IllegalStateException.class);
        GameState dealOver = playLastCard(made(300, 200)).state();
        assertThatThrownBy(() -> Engine.nextDeal(dealOver, Rng.of(dealOver.dealSeed(), dealOver.rngCounter() + 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void everyActionAfterTheEndIsRejectedWithGameOver() {
        GameState state = playLastCard(failedByEw(900, 500)).state();
        assertThat(state.phase()).isEqualTo(Phase.GAME_OVER);
        for (Seat seat : Seat.values()) {
            assertThat(Engine.legalActions(state, seat)).isEmpty();
            for (Action action : BiddingTest.candidates(seat)) {
                assertThat(Engine.decide(state, action, rngOf(state))).as("%s", action)
                        .isEqualTo(new Rejected(RejectCode.GAME_OVER));
            }
        }
    }

    @Test
    void aGameOverStateNeedsAWinner() {
        GameState over = playLastCard(made(300, 200)).state();
        assertThatThrownBy(() -> new GameState(Phase.GAME_OVER, over.dealer(), over.hands(), over.toAct(),
                over.bids(), over.doubler(), over.passesSinceLastBid(), over.contract(), over.currentTrick(),
                over.tricks(), over.declarations(), over.recent(), over.dealSeed(), over.rngCounter(),
                score(1030, 1030))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GameState(Phase.GAME_OVER, over.dealer(), over.hands(), Set.of(Seat.N),
                over.bids(), over.doubler(), over.passesSinceLastBid(),
                over.contract(), over.currentTrick(), over.tricks(), over.declarations(), over.recent(),
                over.dealSeed(), over.rngCounter(), score(1060, 500))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aDealOverStateHasNoWinner() {
        assertThatThrownBy(() -> GameStates.playedOut().contract(Seat.S, 100, Suit.HEARTS).score(1000, 0).build())
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GameStates.playedOut().contract(Seat.S, 100, Suit.HEARTS).score(990, 1100).build())
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(GameStates.playedOut().contract(Seat.S, 100, Suit.HEARTS).score(1030, 1030).build().phase())
                .isEqualTo(Phase.DEAL_OVER); // an exact tie goes on
    }
}
