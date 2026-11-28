package belote.domain;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * What one seat may see (AD-6): its own hand and the public state, never another hand, the deal seed or the
 * {@link Rng} counter. {@code legalActions} is the only source of legality for clients and robots (AD-2).
 */
public record PlayerView(
        Seat seat,
        List<Card> hand,
        Phase phase,
        Seat dealer,
        Set<Seat> toAct,
        List<Bid> bids,
        Optional<Seat> doubler,
        Optional<Contract> contract,
        GameState.Score score,
        List<Action> legalActions) {

    public PlayerView {
        Objects.requireNonNull(doubler, "doubler");
        toAct = Collections.unmodifiableSet(EnumSet.copyOf(toAct));
        hand = List.copyOf(hand);
        bids = List.copyOf(bids);
        legalActions = List.copyOf(legalActions);
    }
}
