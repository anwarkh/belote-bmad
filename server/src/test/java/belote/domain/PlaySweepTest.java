package belote.domain;

import static belote.domain.GameStates.rngOf;
import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import belote.domain.Action.AutoPlay;
import belote.domain.Action.AutoPlay.Reason;
import belote.domain.Action.Pass;
import belote.domain.Action.PlayCard;
import belote.domain.DealResult.Line;
import belote.domain.Decision.Accepted;
import belote.domain.GameEvent.DealScored;
import belote.domain.GameEvent.DealStarted;
import belote.domain.GameEvent.GameOver;
import belote.domain.GameEvent.Passed;
import belote.domain.GameEvent.Redealt;

/**
 * Whole deals played from many seeds by random choice among {@code legalActions}, bidding included, declarations
 * favoured when offered. At every state, every candidate (a card play of each of the 32 cards with each declaration
 * and every bidding action, for every seat) is accepted iff it is legal; every deal played out totals 162 card
 * points over 8 tricks, 0 or 20 belote points, and is scored once by its barème line (FR-7 to FR-15). Whole games
 * are then played to {@code GAME_OVER}, the table's {@link Engine#nextDeal} between deals (FR-2, FR-16, FR-17), with
 * players choosing every action, then with random legal bids and every card auto-played, {@code FORCED} when
 * {@link Engine#forcedSeat} says so and {@code TIMEOUT} otherwise, then with each card from a player or auto-played
 * at random, through both mixed belote paths; and long runs of all-auto deals redeal, the dealer turning each time
 * (FR-6, FR-19, FR-20). At every state of the auto sweeps, an {@link AutoPlay} is accepted iff its seat is to act,
 * and {@code FORCED} iff {@code forcedSeat} names it. A redeal leaves the new deal without a last move.
 */
class PlaySweepTest {

    private static final int SEEDS = 40;
    private static final int GAME_SEEDS = 30;
    private static final int AUTO_GAME_SEEDS = 12;
    private static final int MIXED_GAME_SEEDS = 30;
    private static final int REDEAL_SEEDS = 4;
    private static final int REDEALS = 40;

    /**
     * A game as played: {@code states.get(0)} is {@code newGame}, and {@code actions.get(i)} led from state {@code i}
     * to state {@code i + 1}; {@code null} stands for the table's {@link Engine#nextDeal}.
     */
    private record Game(List<GameState> states, List<Action> actions) {
    }

    @Test
    void decideAcceptsExactlyTheLegalActionsThroughWholeDeals() {
        int dealsOver = 0;
        int playStates = 0;
        int beloteDeals = 0;
        for (long seed = 0; seed < SEEDS; seed++) {
            GameState state = Engine.newGame(seed);
            Rng chooser = Rng.of(seed ^ 0x2545F4914F6CDD1DL, 0);
            List<GameEvent> scored = new ArrayList<>();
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
                Accepted accepted = (Accepted) Engine.decide(state, choose(legal, chooser), rngOf(state));
                accepted.events().stream().filter(DealScored.class::isInstance).forEach(scored::add);
                state = accepted.state();
            }
            assertThat(state.phase()).as("seed %d", seed).isEqualTo(Phase.DEAL_OVER);
            assertCandidates(state);
            assertDealOver(state);
            assertThat(scored).as("seed %d", seed).containsExactly(new DealScored(state.recent().dealResult().get()));
            // from 0/0 no deal reaches the target: the first deal waits for the next one, its points added
            assertThat(state.score()).isEqualTo(GameState.Score.ZERO.plus(state.recent().dealResult().get()));
            dealsOver++;
            if (state.belotePoints(Team.NS) + state.belotePoints(Team.EW) == GameState.BELOTE_POINTS) {
                beloteDeals++;
            }
        }
        assertThat(dealsOver).isEqualTo(SEEDS);
        assertThat(beloteDeals).as("deals with a belote-rebelote").isPositive();
        assertThat(playStates).isGreaterThanOrEqualTo(SEEDS * 32);
    }

    @Test
    void wholeGamesEndWithAWinnerAndReplayFromTheirSeed() {
        int deals = 0;
        for (long seed = 0; seed < GAME_SEEDS; seed++) {
            Game game = playGame(seed);
            deals += assertGame(seed, game);
            assertThat(playGame(seed)).as("replay of seed %d", seed).isEqualTo(game);
            // players chose every action: each one is the last move it left, never auto, but for the fourth pass
            // that redeals: the new deal starts without a last move (FR-6, FR-17)
            for (int i = 0; i < game.actions().size(); i++) {
                Action action = game.actions().get(i);
                if (action != null) {
                    Optional<Recent.Move> move = game.states().get(i + 1).recent().lastMove();
                    if (redealt(game, i)) {
                        assertThat(action).isInstanceOf(Pass.class);
                        assertThat(move).isEmpty();
                    } else {
                        assertThat(move).contains(new Recent.Move(action.seat(), action, false));
                    }
                }
            }
        }
        assertThat(deals).as("deals scored").isGreaterThan(GAME_SEEDS);
    }

    @Test
    void wholeAutoPlayedGamesEndWithAWinnerAndReplay() {
        int deals = 0;
        int forced = 0;
        int autoCards = 0;
        for (long seed = 0; seed < AUTO_GAME_SEEDS; seed++) {
            Game game = playAutoGame(seed);
            for (GameState state : game.states()) {
                assertCandidates(state);
                assertViews(state);
                assertAutoPlay(state);
            }
            for (int i = 0; i < game.actions().size(); i++) {
                if (game.actions().get(i) instanceof AutoPlay auto) {
                    autoCards++;
                    forced += auto.reason() == Reason.FORCED ? 1 : 0;
                    Recent.Move move = game.states().get(i + 1).recent().lastMove().orElseThrow();
                    assertThat(move.auto()).isTrue();
                    assertThat(move.seat()).isEqualTo(auto.seat());
                    assertThat(move.action()).isInstanceOf(PlayCard.class);
                    assertThat(((PlayCard) move.action()).declaration()).isEqualTo(Declaration.NONE);
                    assertThat(game.states().get(i + 1).rngCounter())
                            .isEqualTo(game.states().get(i).rngCounter() + 1);
                }
            }
            // auto plays never declare, so no deal of these games has a declaration
            assertThat(game.states()).allMatch(state -> state.declarations().isEmpty());
            deals += assertGame(seed, game);
            assertThat(playAutoGame(seed)).as("replay of seed %d", seed).isEqualTo(game);
        }
        assertThat(deals).as("deals scored").isGreaterThan(AUTO_GAME_SEEDS);
        assertThat(forced).as("forced auto plays").isPositive();
        assertThat(autoCards).isGreaterThan(forced);
    }

    /**
     * Whole games where each card comes from a player or from {@link AutoPlay}, at random, and every forced action,
     * the pass after a capot included, is auto-played at once as the table does (FR-19, FR-20). Both mixed belote
     * paths of precisions-regles occur by construction: the first card of the pair auto-played then the rebelote
     * declared (a), and the belote declared then the second card auto-played (b); neither earns the 20 points.
     */
    @Test
    void mixedPlayerAndAutoPlayedGamesEndWithAWinnerAndReplay() {
        int deals = 0;
        int autoActions = 0;
        int playerCards = 0;
        int forcedPasses = 0;
        int[] paths = new int[2];
        for (long seed = 0; seed < MIXED_GAME_SEEDS; seed++) {
            Game game = playMixedGame(seed);
            for (GameState state : game.states()) {
                assertCandidates(state);
                assertViews(state);
                assertAutoPlay(state);
                if (state.phase() == Phase.DEAL_OVER || state.phase() == Phase.GAME_OVER) {
                    assertDealOver(state); // 20 belote points iff the same seat declared both
                }
            }
            for (int i = 0; i < game.actions().size(); i++) {
                Action action = game.actions().get(i);
                GameState before = game.states().get(i);
                if (action instanceof AutoPlay auto) {
                    autoActions++;
                    forcedPasses += auto.reason() == Reason.FORCED && before.phase() == Phase.BIDDING ? 1 : 0;
                } else if (action instanceof PlayCard) {
                    playerCards++;
                }
            }
            int[] found = mixedBelotePaths(game);
            paths[0] += found[0];
            paths[1] += found[1];
            deals += assertGame(seed, game);
            assertThat(playMixedGame(seed)).as("replay of seed %d", seed).isEqualTo(game);
        }
        assertThat(deals).as("deals scored").isGreaterThan(MIXED_GAME_SEEDS);
        assertThat(autoActions).as("auto-played actions").isPositive();
        assertThat(playerCards).as("cards played by players").isPositive();
        assertThat(forcedPasses).as("forced passes after a capot").isPositive();
        assertThat(paths[0]).as("auto first card, then rebelote").isPositive();
        assertThat(paths[1]).as("belote, then auto second card").isPositive();
    }

    @Test
    void allAutoDealsRedealWithTheDealerTurningEachTime() {
        for (long seed = 0; seed < REDEAL_SEEDS; seed++) {
            GameState state = Engine.newGame(seed);
            int redeals = 0;
            while (redeals < REDEALS) {
                assertCandidates(state);
                assertViews(state);
                assertAutoPlay(state);
                assertThat(state.phase()).isEqualTo(Phase.BIDDING);
                Seat seat = GameStates.onlyToAct(state);
                Reason reason = redeals % 2 == 0 ? Reason.ABSENT : Reason.TIMEOUT;
                Accepted accepted = (Accepted) Engine.decide(state, new AutoPlay(seat, reason), rngOf(state));
                if (accepted.events().size() > 1) {
                    Seat dealer = state.dealer().next();
                    assertThat(accepted.events()).containsExactly(new Passed(seat), new Redealt(dealer),
                            new DealStarted(dealer));
                    assertThat(accepted.state().dealer()).isEqualTo(dealer);
                    assertThat(accepted.state().toAct()).containsExactly(dealer.next());
                    assertThat(accepted.state().dealSeed()).isNotEqualTo(state.dealSeed());
                    assertThat(accepted.state().score()).isEqualTo(GameState.Score.ZERO);
                    assertThat(accepted.state().recent().lastMove()).isEmpty();
                    redeals++;
                } else {
                    assertThat(accepted.events()).containsExactly(new Passed(seat));
                    assertThat(accepted.state().dealer()).isEqualTo(state.dealer());
                    assertThat(accepted.state().recent().lastMove())
                            .contains(new Recent.Move(seat, new Pass(seat), true));
                }
                state = accepted.state();
            }
        }
    }

    /**
     * Like {@link #playGame}, but players only bid, among the legal bidding actions: every card is an
     * {@link AutoPlay}, {@code FORCED} when {@link Engine#forcedSeat} names the seat, else {@code TIMEOUT}.
     */
    private static Game playAutoGame(long seed) {
        GameState state = Engine.newGame(seed);
        Rng chooser = Rng.of(seed ^ 0x9E3779B97F4A7C15L, 0);
        List<GameState> states = new ArrayList<>(List.of(state));
        List<Action> actions = new ArrayList<>();
        for (int step = 0; step < 50_000 && state.phase() != Phase.GAME_OVER; step++) {
            Action action = null;
            if (state.phase() == Phase.DEAL_OVER) {
                state = Engine.nextDeal(state, rngOf(state)).state();
            } else {
                List<Seat> toAct = List.copyOf(state.toAct());
                Seat seat = toAct.get(chooser.nextInt(toAct.size()));
                if (state.phase() == Phase.BIDDING) {
                    action = choose(Engine.legalActions(state, seat), chooser);
                } else {
                    Reason reason = Engine.forcedSeat(state).equals(Optional.of(seat)) ? Reason.FORCED
                            : Reason.TIMEOUT;
                    action = new AutoPlay(seat, reason);
                }
                state = ((Accepted) Engine.decide(state, action, rngOf(state))).state();
            }
            actions.add(action);
            states.add(state);
        }
        return new Game(states, actions);
    }

    /**
     * Like {@link #playGame}, but a forced action is auto-played ({@code FORCED}) and each card is, at random, chosen
     * by the player ({@link #choose}) or auto-played ({@code TIMEOUT}). With a declaration offered, the choice leans
     * to the mixed belote paths: the auto play is taken 3 times in 4 when it would play a card of the trump pair with
     * belote offered on it or after the seat's belote; otherwise {@link #choose} picks, declarations favoured.
     */
    private static Game playMixedGame(long seed) {
        GameState state = Engine.newGame(seed);
        Rng chooser = Rng.of(seed ^ 0xC2B2AE3D27D4EB4FL, 0);
        List<GameState> states = new ArrayList<>(List.of(state));
        List<Action> actions = new ArrayList<>();
        for (int step = 0; step < 50_000 && state.phase() != Phase.GAME_OVER; step++) {
            Action action = null;
            if (state.phase() == Phase.DEAL_OVER) {
                state = Engine.nextDeal(state, rngOf(state)).state();
            } else {
                List<Seat> toAct = List.copyOf(state.toAct());
                Seat seat = toAct.get(chooser.nextInt(toAct.size()));
                List<Action> legal = Engine.legalActions(state, seat);
                if (Engine.forcedSeat(state).equals(Optional.of(seat))) {
                    action = new AutoPlay(seat, Reason.FORCED);
                } else if (state.phase() == Phase.BIDDING) {
                    action = choose(legal, chooser);
                } else {
                    action = chooseCard(state, seat, legal, chooser);
                }
                state = ((Accepted) Engine.decide(state, action, rngOf(state))).state();
            }
            actions.add(action);
            states.add(state);
        }
        return new Game(states, actions);
    }

    /** A card for {@code seat}, as {@link #playMixedGame} says: from the player or auto-played. */
    private static Action chooseCard(GameState state, Seat seat, List<Action> legal, Rng chooser) {
        AutoPlay auto = new AutoPlay(seat, Reason.TIMEOUT);
        boolean offered = legal.stream().anyMatch(a -> ((PlayCard) a).declaration() != Declaration.NONE);
        if (!offered) {
            return chooser.nextInt(2) == 0 ? auto : choose(legal, chooser);
        }
        Card card = autoCard(state, auto);
        boolean belote = state.declarations().contains(new Recent.Declared(seat, Declaration.BELOTE));
        boolean leans = isPairCard(state, card)
                && (belote || legal.contains(new PlayCard(seat, card, Declaration.BELOTE)));
        return leans && chooser.nextInt(4) != 0 ? auto : choose(legal, chooser);
    }

    /** The card an {@link AutoPlay} would play on {@code state}. */
    private static Card autoCard(GameState state, AutoPlay auto) {
        Accepted accepted = (Accepted) Engine.decide(state, auto, rngOf(state));
        return ((PlayCard) accepted.state().recent().lastMove().orElseThrow().action()).card();
    }

    private static boolean isPairCard(GameState state, Card card) {
        Suit trump = state.contract().orElseThrow().trump();
        return card.suit() == trump && (card.rank() == Rank.KING || card.rank() == Rank.QUEEN);
    }

    /**
     * Counts, in {@code game}, the two mixed belote paths: (a) a seat's first card of the trump pair auto-played
     * while belote was offered on it, then the second played by the player with rebelote; (b) belote declared by the
     * player, then the second card auto-played. Checks that the auto play declared nothing, and that the seat's team
     * then has no belote points.
     */
    private static int[] mixedBelotePaths(Game game) {
        int[] paths = new int[2];
        List<Seat> autoFirst = new ArrayList<>();
        for (int i = 0; i < game.actions().size(); i++) {
            Action action = game.actions().get(i);
            GameState before = game.states().get(i);
            GameState after = game.states().get(i + 1);
            if (action == null) {
                autoFirst.clear();
                continue;
            }
            if (before.phase() != Phase.PLAYING) {
                continue;
            }
            Seat seat = action.seat();
            PlayCard played = (PlayCard) after.recent().lastMove().orElseThrow().action();
            if (!isPairCard(before, played.card())) {
                continue;
            }
            List<Action> legal = Engine.legalActions(before, seat);
            boolean belote = before.declarations().contains(new Recent.Declared(seat, Declaration.BELOTE));
            if (action instanceof AutoPlay) {
                assertThat(played.declaration()).isEqualTo(Declaration.NONE);
                if (legal.contains(new PlayCard(seat, played.card(), Declaration.BELOTE))) {
                    autoFirst.add(seat);
                } else if (belote && legal.contains(new PlayCard(seat, played.card(), Declaration.REBELOTE))) {
                    paths[1]++;
                    assertThat(after.declarations()).containsExactly(new Recent.Declared(seat, Declaration.BELOTE));
                    assertThat(after.belotePoints(seat.team())).isZero();
                }
            } else if (played.declaration() == Declaration.REBELOTE && autoFirst.contains(seat)) {
                paths[0]++;
                assertThat(after.declarations()).containsExactly(new Recent.Declared(seat, Declaration.REBELOTE));
                assertThat(after.belotePoints(seat.team())).isZero();
            }
        }
        return paths;
    }

    /**
     * Every {@link AutoPlay} on {@code state}, for every seat and reason, is accepted iff the seat is to act and,
     * for {@code FORCED}, {@link Engine#forcedSeat} names it; it then plays a legal plain action of that seat, marked
     * auto, or redeals with no last move. {@code forcedSeat} names a seat iff it is to act, bidding or in play, with a
     * single legal action: a plain card, or the pass left after a capot (FR-20, FR-19). No view holds the seed or the
     * counter.
     */
    private static void assertAutoPlay(GameState state) {
        Optional<Seat> forced = Engine.forcedSeat(state);
        if (forced.isPresent()) {
            assertThat(state.phase()).isIn(Phase.BIDDING, Phase.PLAYING);
            List<Action> only = Engine.legalActions(state, forced.get());
            assertThat(only).hasSize(1);
            if (state.phase() == Phase.BIDDING) {
                assertThat(only).containsExactly(new Pass(forced.get()));
                assertThat(state.lastBid().orElseThrow().isCapot()).isTrue();
            } else {
                assertThat(((PlayCard) only.getFirst()).declaration()).isEqualTo(Declaration.NONE);
            }
        } else if (state.phase() == Phase.BIDDING || state.phase() == Phase.PLAYING) {
            for (Seat seat : state.toAct()) {
                assertThat(Engine.legalActions(state, seat)).hasSizeGreaterThan(1);
            }
        }
        for (Seat seat : Seat.values()) {
            List<Action> legal = Engine.legalActions(state, seat);
            for (Reason reason : Reason.values()) {
                Decision decision = Engine.decide(state, new AutoPlay(seat, reason), rngOf(state));
                boolean expected = state.toAct().contains(seat)
                        && (reason != Reason.FORCED || forced.equals(Optional.of(seat)));
                assertThat(decision instanceof Accepted).as("%s %s on %s", seat, reason, state).isEqualTo(expected);
                if (decision instanceof Accepted accepted
                        && accepted.events().stream().anyMatch(DealStarted.class::isInstance)) {
                    // the fourth pass redealt: the new deal starts without a last move
                    assertThat(legal).contains(new Pass(seat));
                    assertThat(accepted.events()).startsWith(new Passed(seat));
                    assertThat(accepted.state().recent().lastMove()).isEmpty();
                } else if (decision instanceof Accepted accepted) {
                    Recent.Move move = accepted.state().recent().lastMove().orElseThrow();
                    assertThat(move.auto()).isTrue();
                    assertThat(move.seat()).isEqualTo(seat);
                    assertThat(legal).contains(move.action());
                    assertThat(move.action()).isInstanceOfAny(Pass.class, PlayCard.class);
                    if (move.action() instanceof PlayCard play) {
                        assertThat(play.declaration()).isEqualTo(Declaration.NONE);
                    }
                } else {
                    RejectCode code = state.phase() == Phase.GAME_OVER ? RejectCode.GAME_OVER
                            : !state.toAct().contains(seat) ? RejectCode.NOT_YOUR_TURN : RejectCode.NOT_FORCED;
                    assertThat(decision).isEqualTo(new Decision.Rejected(code));
                }
            }
            PlayerView view = Engine.viewFor(state, seat);
            assertThat(view.legalActions()).noneMatch(AutoPlay.class::isInstance);
            assertThat(view.toString()).doesNotContain(Long.toString(state.dealSeed()));
        }
        // a view has no field for the seed or the counter, nor any long or Rng that could hold one
        assertThat(Arrays.stream(PlayerView.class.getRecordComponents()).map(RecordComponent::getType).toList())
                .doesNotContain(long.class, Long.class, Rng.class, GameState.class);
    }

    /**
     * The game of {@code seed}, every state and action, from {@code newGame} to {@code GAME_OVER}: random legal
     * actions, and {@code nextDeal} at each {@code DEAL_OVER}. The chooser is seeded from {@code seed}, so a game
     * replays.
     */
    private static Game playGame(long seed) {
        GameState state = Engine.newGame(seed);
        Rng chooser = Rng.of(seed ^ 0x5DEECE66DL, 0);
        List<GameState> states = new ArrayList<>(List.of(state));
        List<Action> actions = new ArrayList<>();
        for (int step = 0; step < 50_000 && state.phase() != Phase.GAME_OVER; step++) {
            Action action = null;
            if (state.phase() == Phase.DEAL_OVER) {
                state = Engine.nextDeal(state, rngOf(state)).state();
            } else {
                List<Seat> toAct = List.copyOf(state.toAct());
                Seat seat = toAct.get(chooser.nextInt(toAct.size()));
                action = choose(Engine.legalActions(state, seat), chooser);
                state = ((Accepted) Engine.decide(state, action, rngOf(state))).state();
            }
            actions.add(action);
            states.add(state);
        }
        return new Game(states, actions);
    }

    /**
     * Replays {@code game} from its recorded actions through the engine, checking each transition: every deal is
     * scored once and added once, a deal over either waits ({@code DEAL_OVER}) or ends the game, the dealer turns at
     * every deal and redeal, and the game ends with a winner at or past the target and strictly ahead. Returns the
     * number of deals scored.
     */
    private static int assertGame(long seed, Game game) {
        List<GameState> states = game.states();
        assertThat(game.actions()).hasSize(states.size() - 1);
        GameState.Score expected = GameState.Score.ZERO;
        int scored = 0;
        int gameOvers = 0;
        for (int i = 1; i < states.size(); i++) {
            GameState before = states.get(i - 1);
            GameState after = states.get(i);
            List<GameEvent> events;
            Action action = game.actions().get(i - 1);
            assertThat(action == null).isEqualTo(before.phase() == Phase.DEAL_OVER);
            if (action == null) {
                Accepted next = Engine.nextDeal(before, rngOf(before));
                assertThat(next.state()).isEqualTo(after);
                events = next.events();
                assertThat(after.recent().dealResult()).isEqualTo(before.recent().dealResult());
            } else {
                Accepted accepted = (Accepted) Engine.decide(before, action, rngOf(before));
                assertThat(accepted.state()).as("seed %d, %s", seed, action).isEqualTo(after);
                events = accepted.events();
                if (events.stream().anyMatch(DealStarted.class::isInstance)) {
                    assertThat(events).startsWith(new Passed(action.seat()));
                    assertThat(after.recent().lastMove()).isEmpty();
                } else {
                    assertThat(after.recent().lastMove().orElseThrow().seat()).isEqualTo(action.seat());
                }
            }
            for (GameEvent event : events) {
                switch (event) {
                    case DealScored dealScored -> {
                        scored++;
                        expected = expected.plus(dealScored.result());
                        assertThat(after.recent().dealResult()).contains(dealScored.result());
                    }
                    case DealStarted started -> {
                        assertThat(started.dealer()).isEqualTo(before.dealer().next());
                        assertThat(after.dealer()).isEqualTo(started.dealer());
                    }
                    case GameOver over -> {
                        gameOvers++;
                        assertThat(after.winner()).contains(over.winner());
                    }
                    default -> {
                    }
                }
            }
            assertThat(after.score()).as("seed %d, state %d", seed, i).isEqualTo(expected);
            if (after.dealer() != before.dealer()) {
                assertThat(events).contains(new DealStarted(after.dealer()));
            }
            if (after.phase() == Phase.DEAL_OVER || after.phase() == Phase.GAME_OVER) {
                assertThat(events).filteredOn(DealScored.class::isInstance).hasSize(1);
                assertThat(after.phase() == Phase.GAME_OVER).isEqualTo(after.score().winner().isPresent());
            }
        }
        GameState last = states.getLast();
        assertThat(last.phase()).as("seed %d", seed).isEqualTo(Phase.GAME_OVER);
        assertThat(gameOvers).isEqualTo(1);
        Team winner = last.winner().orElseThrow();
        Team loser = winner == Team.NS ? Team.EW : Team.NS;
        assertThat(last.score().of(winner)).isGreaterThanOrEqualTo(GameState.TARGET)
                .isGreaterThan(last.score().of(loser));
        assertThat(last.toAct()).isEmpty();
        for (Seat seat : Seat.values()) {
            assertThat(Engine.legalActions(last, seat)).isEmpty();
            assertThat(Engine.decide(last, new Action.Pass(seat), rngOf(last)))
                    .isEqualTo(new Decision.Rejected(RejectCode.GAME_OVER));
            assertThat(Engine.viewFor(last, seat).score()).isEqualTo(last.score());
        }
        return scored;
    }

    /** Whether {@code game}'s action {@code i} started a new deal: the fourth pass of a deal, which redeals. */
    private static boolean redealt(Game game, int i) {
        return game.states().get(i + 1).dealer() != game.states().get(i).dealer();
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
        assertDealResult(state);
    }

    /**
     * {@code recent.dealResult} is the deal's own: its figures come from the state, and the points of both teams are
     * those its barème line pays (FR-12 to FR-15).
     */
    private static void assertDealResult(GameState state) {
        assertThat(state.recent().dealResult()).as("deal result").isPresent();
        DealResult result = state.recent().dealResult().get();
        Contract contract = state.contract().orElseThrow();
        assertThat(result.contract()).isEqualTo(contract);
        assertThat(result.made()).isEqualTo(result.line().made());
        assertThat(result.ns().cardPoints() + result.ew().cardPoints()).isEqualTo(162);
        Team takerTeam = contract.taker().team();
        Team defenseTeam = takerTeam == Team.NS ? Team.EW : Team.NS;
        for (Team team : Team.values()) {
            DealResult.TeamResult figures = result.of(team);
            assertThat(figures.cardPoints()).isEqualTo(state.cardPoints(team));
            assertThat(figures.rounded()).isEqualTo(Scoring.round(state.cardPoints(team)));
            assertThat(figures.belote()).isIn(0, state.belotePoints(team));
        }
        DealResult.TeamResult taker = result.of(takerTeam);
        DealResult.TeamResult defense = result.of(defenseTeam);
        boolean allTricks = state.tricks().stream()
                .allMatch(trick -> trick.winner(contract.trump()).team() == takerTeam);
        boolean reached = Scoring.round(state.cardPoints(takerTeam)) + state.belotePoints(takerTeam)
                >= contract.value();
        Line expected;
        if (contract.isCapot()) {
            expected = allTricks ? Line.CAPOT_MADE : Line.CAPOT_FAILED;
        } else {
            boolean made = allTricks || reached;
            expected = switch (contract.level()) {
                case SIMPLE -> !made ? Line.SIMPLE_FAILED : allTricks ? Line.UNANNOUNCED_CAPOT : Line.SIMPLE_MADE;
                case DOUBLED -> made ? Line.DOUBLED_MADE : Line.DOUBLED_FAILED;
                case REDOUBLED -> made ? Line.REDOUBLED_MADE : Line.REDOUBLED_FAILED;
            };
        }
        assertThat(result.line()).as("line of %s", result).isEqualTo(expected);
        if (result.line() == Line.SIMPLE_MADE) {
            assertThat(taker.belote()).isEqualTo(state.belotePoints(takerTeam));
            assertThat(defense.belote()).isEqualTo(state.belotePoints(defenseTeam));
            assertThat(taker.rounded() + state.belotePoints(takerTeam)).isGreaterThanOrEqualTo(contract.value());
            assertThat(allTricks).isFalse();
            assertThat(taker.points()).isEqualTo(taker.rounded() + state.belotePoints(takerTeam));
            assertThat(defense.points()).isEqualTo(defense.rounded() + state.belotePoints(defenseTeam));
            return;
        }
        int base = switch (result.line()) {
            case SIMPLE_FAILED -> 160;
            case DOUBLED_MADE, DOUBLED_FAILED -> 320;
            case REDOUBLED_MADE, REDOUBLED_FAILED -> 640;
            case CAPOT_MADE, CAPOT_FAILED -> 500;
            case UNANNOUNCED_CAPOT -> 250;
            case SIMPLE_MADE -> throw new AssertionError();
        };
        if (result.made()) {
            // the defense is not paid: it scores 0 and loses its belote (FR-15)
            assertThat(taker.points()).isEqualTo(base + state.belotePoints(takerTeam));
            assertThat(defense.points()).isZero();
            assertThat(defense.belote()).isZero();
        } else {
            assertThat(allTricks).isFalse();
            assertThat(taker.points()).isZero();
            assertThat(taker.belote()).isZero();
            assertThat(defense.points()).isEqualTo(base + state.belotePoints(defenseTeam));
        }
    }
}
