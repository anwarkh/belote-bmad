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
 * @param phase              phase of the current deal
 * @param dealer             dealer of the current deal
 * @param hands              each seat's cards
 * @param toAct              the seats whose turn it is, never empty: the next speaker while bidding, or after a
 *                           double the doubled-team seats that have not passed yet (in no fixed order); the leader
 *                           once bidding closes
 * @param bids               bids of the current deal, oldest first
 * @param doubler            the seat that doubled the last bid, empty until a double (FR-5)
 * @param passesSinceLastBid passes in a row since the last bid or double, or since the deal started when there is
 *                           none
 * @param contract           the contract, once bidding has closed
 * @param dealSeed           seed of the current deal (AD-12)
 * @param rngCounter         draws already made from {@code Rng.of(dealSeed, 0)}
 * @param score              cumulated game score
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
        long dealSeed,
        long rngCounter,
        Score score) {

    public GameState {
        Objects.requireNonNull(phase, "phase");
        Objects.requireNonNull(dealer, "dealer");
        Objects.requireNonNull(toAct, "toAct");
        if (toAct.isEmpty()) {
            throw new IllegalArgumentException("no seat to act");
        }
        toAct = Collections.unmodifiableSet(EnumSet.copyOf(toAct)); // EnumSet: seats always iterate N, E, S, W
        Objects.requireNonNull(doubler, "doubler");
        Objects.requireNonNull(contract, "contract");
        Objects.requireNonNull(score, "score");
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

    /** Cumulated points of each team. */
    public record Score(int ns, int ew) {
        public static final Score ZERO = new Score(0, 0);

        public int of(Team team) {
            return team == Team.NS ? ns : ew;
        }
    }
}
