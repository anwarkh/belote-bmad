package belote.domain;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import belote.domain.Action.Double;
import belote.domain.Action.Pass;
import belote.domain.Action.PlaceBid;
import belote.domain.Action.Redouble;
import belote.domain.Decision.Accepted;
import belote.domain.Decision.Rejected;
import belote.domain.GameEvent.BidPlaced;
import belote.domain.GameEvent.BiddingClosed;
import belote.domain.GameEvent.DealStarted;
import belote.domain.GameEvent.Doubled;
import belote.domain.GameEvent.Passed;
import belote.domain.GameEvent.Redealt;
import belote.domain.GameEvent.Redoubled;

/**
 * The pure rules engine (AD-2): no IO, no clock, randomness only through the {@link Rng} it is given (AD-12).
 * {@link #legalActions} is the only legality check: {@link #decide} accepts an action iff it is in that list.
 */
public final class Engine {

    private static final int CARDS_PER_HAND = 8;

    private Engine() {
    }

    /**
     * A new game. {@code Rng.of(seed, 0)} draws the first dealer (FR-2), then the first deal seed, so the same seed
     * always gives the same game.
     */
    public static GameState newGame(long seed) {
        Rng game = Rng.of(seed, 0);
        Seat dealer = Seat.values()[game.nextInt(Seat.values().length)];
        long dealSeed = game.nextLong();
        return deal(dealer, dealSeed, GameState.Score.ZERO);
    }

    /**
     * Applies {@code action} if it is legal. An illegal action is a {@link Rejected}, never an exception (AD-11).
     *
     * @param rng {@code Rng.of(state.dealSeed(), state.rngCounter())}; the accepted state stores its counter
     * @throws IllegalArgumentException if {@code rng} is not built from the state's deal seed and counter (a
     *                                  programming error)
     */
    public static Decision decide(GameState state, Action action, Rng rng) {
        if (rng.seed() != state.dealSeed() || rng.counter() != state.rngCounter()) {
            throw new IllegalArgumentException("rng is not Rng.of(state.dealSeed(), state.rngCounter())");
        }
        if (!legalActions(state, action.seat()).contains(action)) {
            return new Rejected(rejectCode(state, action));
        }
        return switch (action) {
            case PlaceBid bid -> placeBid(state, bid, rng);
            case Pass pass -> pass(state, pass, rng);
            case Double d -> doubleBid(state, d, rng);
            case Redouble redouble -> redouble(state, redouble, rng);
        };
    }

    /** Every action {@code seat} may take now; empty when {@code seat} is not in {@code toAct}. */
    public static List<Action> legalActions(GameState state, Seat seat) {
        if (!state.toAct().contains(seat)) {
            return List.of();
        }
        return switch (state.phase()) {
            case BIDDING -> biddingActions(state, seat);
            case PLAYING -> List.of(); // card play comes with entry 2.3
        };
    }

    /** {@code seat}'s view: its own hand and the public state only (AD-6). */
    public static PlayerView viewFor(GameState state, Seat seat) {
        return new PlayerView(seat, state.hand(seat), state.phase(), state.dealer(), state.toAct(), state.bids(),
                state.doubler(), state.contract(), state.score(), legalActions(state, seat));
    }

    // --- bidding ---------------------------------------------------------------------------------------------

    /**
     * After a double, the doubled team may only redouble or pass (FR-5). Otherwise: pass, any higher bid up to the
     * capot unless the capot is already bid (FR-4), and a double when the last bid is an opponent's and no capot.
     */
    private static List<Action> biddingActions(GameState state, Seat seat) {
        List<Action> actions = new ArrayList<>();
        actions.add(new Pass(seat));
        if (state.doubler().isPresent()) {
            actions.add(new Redouble(seat));
            return List.copyOf(actions);
        }
        Optional<Bid> last = state.lastBid();
        if (last.isPresent() && last.get().isCapot()) {
            return List.copyOf(actions);
        }
        int lowest = last.map(bid -> bid.value() + Bid.STEP).orElse(Bid.MIN_VALUE);
        for (int value = lowest; value <= Bid.MAX_VALUE; value += Bid.STEP) {
            for (Suit trump : Suit.values()) {
                actions.add(new PlaceBid(seat, value, trump));
            }
        }
        for (Suit trump : Suit.values()) {
            actions.add(new PlaceBid(seat, Bid.CAPOT, trump));
        }
        if (last.isPresent() && seat.team() != last.get().seat().team()) {
            actions.add(new Double(seat));
        }
        return List.copyOf(actions);
    }

    private static Decision placeBid(GameState state, PlaceBid action, Rng rng) {
        Bid bid = new Bid(action.seat(), action.value(), action.trump());
        List<Bid> bids = new ArrayList<>(state.bids());
        bids.add(bid);
        GameState next = bidding(state, Set.of(action.seat().next()), bids, Optional.empty(), 0, rng);
        return new Accepted(next, List.of(new BidPlaced(bid.seat(), bid.value(), bid.trump())));
    }

    /** Both doubled-team seats may then speak, in no fixed order (author's decision on FR-5). */
    private static Decision doubleBid(GameState state, Double action, Rng rng) {
        Seat bidder = state.lastBid().orElseThrow().seat();
        Set<Seat> doubled = EnumSet.of(bidder, bidder.partner());
        GameState next = bidding(state, doubled, state.bids(), Optional.of(action.seat()), 0, rng);
        return new Accepted(next, List.of(new Doubled(action.seat())));
    }

    private static Decision redouble(GameState state, Redouble action, Rng rng) {
        Contract contract = Contract.of(state.lastBid().orElseThrow(), Contract.Level.REDOUBLED);
        return new Accepted(closed(state, state.passesSinceLastBid(), contract, rng),
                List.of(new Redoubled(action.seat()), new BiddingClosed(contract)));
    }

    /**
     * Closes after three passes following a bid, or once both doubled-team seats have passed after a double (FR-6).
     * After a double, a seat that passes leaves {@code toAct} and has nothing left to do.
     */
    private static Decision pass(GameState state, Pass action, Rng rng) {
        int passes = state.passesSinceLastBid() + 1;
        Optional<Bid> last = state.lastBid();
        if (state.doubler().isPresent()) {
            Set<Seat> remaining = EnumSet.copyOf(state.toAct());
            remaining.remove(action.seat());
            if (remaining.isEmpty()) {
                Contract contract = Contract.of(last.orElseThrow(), Contract.Level.DOUBLED);
                return new Accepted(closed(state, passes, contract, rng),
                        List.of(new Passed(action.seat()), new BiddingClosed(contract)));
            }
            GameState next = bidding(state, remaining, state.bids(), state.doubler(), passes, rng);
            return new Accepted(next, List.of(new Passed(action.seat())));
        }
        if (last.isPresent() && passes == 3) {
            Contract contract = Contract.of(last.get(), Contract.Level.SIMPLE);
            return new Accepted(closed(state, passes, contract, rng),
                    List.of(new Passed(action.seat()), new BiddingClosed(contract)));
        }
        if (last.isEmpty() && passes == Seat.values().length) {
            Seat newDealer = state.dealer().next();
            GameState next = deal(newDealer, rng.nextLong(), state.score());
            return new Accepted(next,
                    List.of(new Passed(action.seat()), new Redealt(newDealer), new DealStarted(newDealer)));
        }
        GameState next = bidding(state, Set.of(action.seat().next()), state.bids(), Optional.empty(), passes, rng);
        return new Accepted(next, List.of(new Passed(action.seat())));
    }

    private static GameState bidding(GameState state, Set<Seat> toAct, List<Bid> bids, Optional<Seat> doubler,
            int passes, Rng rng) {
        return new GameState(Phase.BIDDING, state.dealer(), state.hands(), toAct, bids, doubler, passes,
                Optional.empty(), state.dealSeed(), rng.counter(), state.score());
    }

    /** Bidding is over: the seat after the dealer leads (FR-7). */
    private static GameState closed(GameState state, int passes, Contract contract, Rng rng) {
        return new GameState(Phase.PLAYING, state.dealer(), state.hands(), Set.of(state.dealer().next()),
                state.bids(), state.doubler(), passes, Optional.of(contract), state.dealSeed(), rng.counter(),
                state.score());
    }

    /** Rejection code for an action not in {@code legalActions}, by the precedence documented on {@link RejectCode}. */
    private static RejectCode rejectCode(GameState state, Action action) {
        if (!state.toAct().contains(action.seat())) {
            return RejectCode.NOT_YOUR_TURN;
        }
        if (state.phase() != Phase.BIDDING) {
            return RejectCode.WRONG_PHASE; // bids, passes, doubles and redoubles are only offered while bidding
        }
        return RejectCode.ILLEGAL_BID;
    }

    // --- dealing ---------------------------------------------------------------------------------------------

    /**
     * Deals with {@code Rng.of(dealSeed, 0)}: Fisher-Yates on {@link Card#DECK}, then 8 cards per seat. The first
     * speaker is the seat after the dealer (FR-3). The state keeps the deal's counter, so its next deal seed is
     * drawn from the same sequence.
     */
    private static GameState deal(Seat dealer, long dealSeed, GameState.Score score) {
        Rng rng = Rng.of(dealSeed, 0);
        List<Card> deck = new ArrayList<>(Card.DECK);
        for (int i = deck.size() - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            Card swap = deck.get(i);
            deck.set(i, deck.get(j));
            deck.set(j, swap);
        }
        Map<Seat, List<Card>> hands = new EnumMap<>(Seat.class);
        Seat seat = dealer.next();
        for (int i = 0; i < Seat.values().length; i++) {
            hands.put(seat, deck.subList(i * CARDS_PER_HAND, (i + 1) * CARDS_PER_HAND));
            seat = seat.next();
        }
        return new GameState(Phase.BIDDING, dealer, hands, Set.of(dealer.next()), List.of(), Optional.empty(), 0,
                Optional.empty(), dealSeed, rng.counter(), score);
    }
}
