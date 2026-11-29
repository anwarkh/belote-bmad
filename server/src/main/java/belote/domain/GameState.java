package belote.domain;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * The whole game, immutable. Hidden information (hands, deal seed, {@link Rng} counter) lives here and never in a
 * {@link PlayerView}.
 *
 * @param phase              phase of the game
 * @param dealer             dealer of the current deal
 * @param hands              each seat's cards
 * @param toAct              the seats whose turn it is: the next speaker while bidding, or after a double the
 *                           doubled-team seats that have not passed yet (in no fixed order); during play the seat
 *                           to play. Empty iff no seat can act: in {@code DEAL_OVER} and {@code GAME_OVER}
 * @param bids               bids of the current deal, oldest first
 * @param doubler            the seat that doubled the last bid, empty until a double (FR-5)
 * @param passesSinceLastBid passes in a row since the last bid or double, or since the deal started when there is
 *                           none
 * @param contract           the contract, once bidding has closed
 * @param currentTrick       the trick being played, with 1 to 3 cards; empty between tricks (no card led yet)
 *                           and outside play
 * @param tricks             the complete tricks of the current deal, in order
 * @param declarations       the belotes and rebelotes declared in the current deal, in order (FR-11)
 * @param recent             the last complete trick, the last accepted move and the last declaration, shown to
 *                           every seat
 * @param dealSeed           seed of the current deal (AD-12)
 * @param rngCounter         draws already made from {@code Rng.of(dealSeed, 0)}
 * @param score              cumulated game score, the last scored deal included; it has a winner
 *                           ({@link Score#winner}) in {@code GAME_OVER} and never in {@code DEAL_OVER}
 */
public record GameState(
        Phase phase,
        Seat dealer,
        Map<Seat, List<Card>> hands,
        Set<Seat> toAct,
        List<Bid> bids,
        Optional<Seat> doubler,
        int passesSinceLastBid,
        Optional<Contract> contract,
        Optional<Trick> currentTrick,
        List<Trick> tricks,
        List<Recent.Declared> declarations,
        Recent recent,
        long dealSeed,
        long rngCounter,
        Score score) {

    /** Tricks in a deal: 8 cards per hand. */
    public static final int TRICKS_PER_DEAL = 8;
    /** Points of the last trick, the dix de der (FR-12). */
    public static final int DIX_DE_DER = 10;
    /** Points of a belote-rebelote, when both were declared (FR-11). */
    public static final int BELOTE_POINTS = 20;
    /** Points a team must reach or pass to win the game, fixed in the MVP (FR-16). */
    public static final int TARGET = 1000;

    public GameState {
        Objects.requireNonNull(phase, "phase");
        Objects.requireNonNull(dealer, "dealer");
        Objects.requireNonNull(toAct, "toAct");
        if (toAct.isEmpty() != (phase == Phase.DEAL_OVER || phase == Phase.GAME_OVER)) {
            throw new IllegalArgumentException("toAct " + toAct + " in phase " + phase);
        }
        Set<Seat> seats = EnumSet.noneOf(Seat.class); // EnumSet: seats always iterate N, E, S, W
        seats.addAll(toAct);
        toAct = Collections.unmodifiableSet(seats);
        Objects.requireNonNull(doubler, "doubler");
        Objects.requireNonNull(contract, "contract");
        Objects.requireNonNull(currentTrick, "currentTrick");
        Objects.requireNonNull(recent, "recent");
        tricks = List.copyOf(tricks);
        declarations = List.copyOf(declarations);
        if (currentTrick.filter(trick -> trick.plays().isEmpty() || trick.isComplete()).isPresent()) {
            throw new IllegalArgumentException("the current trick holds 1 to 3 cards: " + currentTrick);
        }
        Objects.requireNonNull(score, "score");
        if (phase == Phase.GAME_OVER && score.winner().isEmpty()) {
            throw new IllegalArgumentException("game over without a winner: " + score);
        }
        if (phase == Phase.DEAL_OVER && score.winner().isPresent()) {
            throw new IllegalArgumentException("deal over with a winner, the game is over: " + score);
        }
        EnumMap<Seat, List<Card>> copy = new EnumMap<>(Seat.class);
        for (Seat seat : Seat.values()) {
            copy.put(seat, List.copyOf(hands.getOrDefault(seat, List.of())));
        }
        hands = Collections.unmodifiableMap(copy); // EnumMap: seats always iterate N, E, S, W
        bids = List.copyOf(bids);
        if (passesSinceLastBid < 0 || rngCounter < 0) {
            throw new IllegalArgumentException("negative passes or counter");
        }
    }

    public List<Card> hand(Seat seat) {
        return hands.get(seat);
    }

    public Optional<Bid> lastBid() {
        return bids.isEmpty() ? Optional.empty() : Optional.of(bids.getLast());
    }

    /**
     * Card points of the tricks {@code team} won in this deal, plus the 10 of the dix de der when it won the eighth
     * trick (FR-12). Both teams total 162 once the deal is played out. Not rounded: {@link Scoring} rounds and
     * scores.
     */
    public int cardPoints(Team team) {
        if (contract.isEmpty()) {
            return 0;
        }
        Suit trump = contract.get().trump();
        int points = 0;
        for (Trick trick : tricks) {
            if (trick.winner(trump).team() == team) {
                points += trick.points(trump);
            }
        }
        if (tricks.size() == TRICKS_PER_DEAL && tricks.getLast().winner(trump).team() == team) {
            points += DIX_DE_DER;
        }
        return points;
    }

    /**
     * {@link #BELOTE_POINTS} when one seat of {@code team} declared both belote and rebelote in this deal, else 0
     * (FR-11). Only one seat can hold the trump king and queen, so at most one team gets them. Whether a failed
     * contract keeps them is decided by {@link Scoring} (FR-15).
     */
    public int belotePoints(Team team) {
        for (Seat seat : Seat.values()) {
            if (seat.team() == team && declarations.contains(new Recent.Declared(seat, Declaration.BELOTE))
                    && declarations.contains(new Recent.Declared(seat, Declaration.REBELOTE))) {
                return BELOTE_POINTS;
            }
        }
        return 0;
    }

    /** The team that won the game, present iff the phase is {@code GAME_OVER} (FR-16). */
    public Optional<Team> winner() {
        return phase == Phase.GAME_OVER ? score.winner() : Optional.empty();
    }

    /** Cumulated points of each team. */
    public record Score(int ns, int ew) {
        public static final Score ZERO = new Score(0, 0);

        public int of(Team team) {
            return team == Team.NS ? ns : ew;
        }

        /** This score plus the points each team scored in {@code result}. */
        public Score plus(DealResult result) {
            return new Score(ns + result.ns().points(), ew + result.ew().points());
        }

        /**
         * The team that wins with this score, checked after each deal (FR-16): when a team has reached or passed
         * {@link #TARGET}, the higher score wins; empty when no team has, or on an exact tie, which plays one more
         * deal.
         */
        public Optional<Team> winner() {
            if ((ns < TARGET && ew < TARGET) || ns == ew) {
                return Optional.empty();
            }
            return Optional.of(ns > ew ? Team.NS : Team.EW);
        }
    }
}
