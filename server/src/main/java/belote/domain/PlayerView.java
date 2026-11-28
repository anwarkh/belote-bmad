package belote.domain;

import java.util.List;
import java.util.Optional;

/**
 * What one seat may see (AD-6): its own hand and the public state, never another hand, the deal seed or the
 * {@link Rng} counter. {@code legalActions} is the only source of legality for clients and robots (AD-2).
 */
public record PlayerView(
        Seat seat,
        List<Card> hand,
        Phase phase,
        Seat dealer,
        Seat toAct,
        List<Bid> bids,
        Optional<Contract> contract,
        GameState.Score score,
        List<Action> legalActions) {

    public PlayerView {
        hand = List.copyOf(hand);
        bids = List.copyOf(bids);
        legalActions = List.copyOf(legalActions);
    }
}
