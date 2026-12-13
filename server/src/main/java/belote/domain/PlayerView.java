package belote.domain;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * What one seat may see (AD-6): its own hand and the public state, never another hand, the deal seed, the
 * {@link Rng} counter or a finished trick other than {@code recent.lastTrick}. {@code legalActions} is the only
 * source of legality for clients and robots (AD-2).
 *
 * @param declarations every belote and rebelote declared in the current deal, in order, by any seat: declarations
 *                     are public (FR-11); empty before the first one and at the start of every deal. Unlike
 *                     {@code recent.belote}, which only holds the last one, it shows whether the belote was declared
 *                     once the rebelote is declared too (A12)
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
        Optional<Trick> currentTrick,
        Recent recent,
        List<Recent.Declared> declarations,
        GameState.Score score,
        List<Action> legalActions) {

    public PlayerView {
        Objects.requireNonNull(doubler, "doubler");
        Objects.requireNonNull(currentTrick, "currentTrick");
        Objects.requireNonNull(recent, "recent");
        Set<Seat> seats = EnumSet.noneOf(Seat.class);
        seats.addAll(toAct);
        toAct = Collections.unmodifiableSet(seats);
        hand = List.copyOf(hand);
        bids = List.copyOf(bids);
        declarations = List.copyOf(declarations);
        legalActions = List.copyOf(legalActions);
    }
}
