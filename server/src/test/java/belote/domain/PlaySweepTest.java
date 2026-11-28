package belote.domain;

import static belote.domain.GameStates.rngOf;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import belote.domain.Action.PlayCard;
import belote.domain.Decision.Accepted;

/**
 * Whole deals played from many seeds by random choice among {@code legalActions}, bidding included, declarations
 * favoured when offered. At every state, every candidate (a card play of each of the 32 cards with each declaration
 * and every bidding action, for every seat) is accepted iff it is legal; every deal played out totals 162 card
 * points over 8 tricks, and 0 or 20 belote points (FR-7 to FR-12).
 */
class PlaySweepTest {

    private static final int SEEDS = 40;

    @Test
    void decideAcceptsExactlyTheLegalActionsThroughWholeDeals() {
        int dealsOver = 0;
        int playStates = 0;
        int beloteDeals = 0;
        for (long seed = 0; seed < SEEDS; seed++) {
            GameState state = Engine.newGame(seed);
            Rng chooser = Rng.of(seed ^ 0x2545F4914F6CDD1DL, 0);
            for (int step = 0; step < 500 && state.phase() != Phase.DEAL_OVER; step++) {
                assertCandidates(state);
                if (state.phase() == Phase.PLAYING) {
                    playStates++;
                    assertViews(state);
                }
                List<Seat> toAct = List.copyOf(state.toAct());
                Seat seat = toAct.get(chooser.nextInt(toAct.size()));
                List<Action> legal = Engine.legalActions(state, seat);
                assertThat(legal).as("legal actions of %s on %s", seat, state).isNotEmpty();
                state = ((Accepted) Engine.decide(state, choose(legal, chooser), rngOf(state))).state();
            }
            assertThat(state.phase()).as("seed %d", seed).isEqualTo(Phase.DEAL_OVER);
            assertCandidates(state);
            assertDealOver(state);
            dealsOver++;
            if (state.belotePoints(Team.NS) + state.belotePoints(Team.EW) == GameState.BELOTE_POINTS) {
                beloteDeals++;
            }
        }
        assertThat(dealsOver).isEqualTo(SEEDS);
        assertThat(beloteDeals).as("deals with a belote-rebelote").isPositive();
        assertThat(playStates).isGreaterThanOrEqualTo(SEEDS * 32);
    }

    /** A declared play, picked at random among the declared ones, 3 times in 4 when one is legal; else any action. */
    private static Action choose(List<Action> legal, Rng chooser) {
        List<Action> declared = legal.stream()
                .filter(action -> action instanceof PlayCard play && play.declaration() != Declaration.NONE).toList();
        if (!declared.isEmpty() && chooser.nextInt(4) != 0) {
            return declared.get(chooser.nextInt(declared.size()));
        }
        return legal.get(chooser.nextInt(legal.size()));
    }

    private static void assertCandidates(GameState state) {
        for (Seat seat : Seat.values()) {
            List<Action> legal = Engine.legalActions(state, seat);
            List<Action> candidates = BiddingTest.candidates(seat);
            for (Action candidate : candidates) {
                Decision decision = Engine.decide(state, candidate, rngOf(state));
                assertThat(decision instanceof Accepted).as("%s on %s", candidate, state)
                        .isEqualTo(legal.contains(candidate));
            }
            assertThat(candidates).containsAll(legal);
            if (state.phase() == Phase.PLAYING) {
                assertThat(legal).allMatch(PlayCard.class::isInstance)
                        .allMatch(action -> state.hand(seat).contains(((PlayCard) action).card()));
                // a declared play is a variant of a legal plain play, on the trump king or queen only (FR-11)
                Suit trump = state.contract().orElseThrow().trump();
                for (Action action : legal) {
                    PlayCard play = (PlayCard) action;
                    if (play.declaration() != Declaration.NONE) {
                        assertThat(legal).contains(new PlayCard(seat, play.card()));
                        assertThat(play.card().suit()).isEqualTo(trump);
                        assertThat(play.card().rank()).isIn(Rank.KING, Rank.QUEEN);
                    }
                }
            }
        }
    }

    /** A view holds its own hand, the current trick and {@code recent}, and nothing of the other hands. */
    private static void assertViews(GameState state) {
        for (Seat seat : Seat.values()) {
            PlayerView view = Engine.viewFor(state, seat);
            assertThat(view.hand()).isEqualTo(state.hand(seat));
            assertThat(view.currentTrick()).isEqualTo(state.currentTrick());
            assertThat(view.recent()).isEqualTo(state.recent());
            for (Seat other : Seat.values()) {
                if (other != seat && !state.hand(other).isEmpty()) {
                    assertThat(view.hand()).doesNotContainAnyElementsOf(state.hand(other));
                }
            }
            // of the finished tricks, only the last one shows
            assertThat(view.recent().lastTrick())
                    .isEqualTo(state.tricks().isEmpty() ? Optional.empty() : Optional.of(state.tricks().getLast()));
        }
    }

    private static void assertDealOver(GameState state) {
        assertThat(state.toAct()).isEmpty();
        assertThat(state.currentTrick()).isEmpty();
        assertThat(state.tricks()).hasSize(8).allMatch(Trick::isComplete);
        List<Card> played = new ArrayList<>();
        state.tricks().forEach(trick -> trick.plays().forEach(play -> played.add(play.card())));
        assertThat(played).containsExactlyInAnyOrderElementsOf(Card.DECK);
        for (Seat seat : Seat.values()) {
            assertThat(state.hand(seat)).isEmpty();
        }
        Suit trump = state.contract().orElseThrow().trump();
        for (int i = 1; i < state.tricks().size(); i++) {
            assertThat(state.tricks().get(i).leader()).isEqualTo(state.tricks().get(i - 1).winner(trump)); // FR-7
        }
        assertThat(state.tricks().getFirst().leader()).isEqualTo(state.dealer().next());
        assertThat(state.cardPoints(Team.NS) + state.cardPoints(Team.EW)).isEqualTo(162);
        // 20 for a team iff one of its seats played the trump king and queen, declaring belote then rebelote
        Card king = new Card(Rank.KING, trump);
        Card queen = new Card(Rank.QUEEN, trump);
        for (Team team : Team.values()) {
            boolean earned = false;
            for (Seat seat : Seat.values()) {
                List<Card> cards = new ArrayList<>();
                state.tricks().forEach(trick -> trick.plays().stream().filter(play -> play.seat() == seat)
                        .forEach(play -> cards.add(play.card())));
                List<Declaration> declared = state.declarations().stream()
                        .filter(declaration -> declaration.seat() == seat).map(Recent.Declared::declaration).toList();
                earned |= seat.team() == team && cards.contains(king) && cards.contains(queen)
                        && declared.equals(List.of(Declaration.BELOTE, Declaration.REBELOTE));
            }
            assertThat(state.belotePoints(team)).as("%s on %s", team, state.declarations())
                    .isEqualTo(earned ? GameState.BELOTE_POINTS : 0);
        }
        assertThat(state.recent().lastTrick()).contains(state.tricks().getLast());
    }
}
