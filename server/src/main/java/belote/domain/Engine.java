package belote.domain;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import belote.domain.Action.Pass;
import belote.domain.Action.PlaceBid;
import belote.domain.Decision.Accepted;
import belote.domain.Decision.Rejected;
import belote.domain.GameEvent.BidPlaced;
import belote.domain.GameEvent.BiddingClosed;
import belote.domain.GameEvent.DealStarted;
import belote.domain.GameEvent.Passed;
import belote.domain.GameEvent.Redealt;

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
        };
    }

    /** Every action {@code seat} may take now; empty when it is not its turn. */
    public static List<Action> legalActions(GameState state, Seat seat) {
        if (seat != state.toAct()) {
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
                state.contract(), state.score(), legalActions(state, seat));
    }

    // --- bidding ---------------------------------------------------------------------------------------------

    private static List<Action> biddingActions(GameState state, Seat seat) {
        List<Action> actions = new ArrayList<>();
        actions.add(new Pass(seat));
        int lowest = state.lastBid().map(bid -> bid.value() + Bid.STEP).orElse(Bid.MIN_VALUE);
        for (int value = lowest; value <= Bid.MAX_VALUE; value += Bid.STEP) {
            for (Suit trump : Suit.values()) {
                actions.add(new PlaceBid(seat, value, trump));
            }
        }
        return List.copyOf(actions);
    }

    private static Decision placeBid(GameState state, PlaceBid action, Rng rng) {
        Bid bid = new Bid(action.seat(), action.value(), action.trump());
        List<Bid> bids = new ArrayList<>(state.bids());
        bids.add(bid);
        GameState next = new GameState(Phase.BIDDING, state.dealer(), state.hands(), action.seat().next(), bids, 0,
                Optional.empty(), state.dealSeed(), rng.counter(), state.score());
        return new Accepted(next, List.of(new BidPlaced(bid.seat(), bid.value(), bid.trump())));
    }

    private static Decision pass(GameState state, Pass action, Rng rng) {
        int passes = state.passesSinceLastBid() + 1;
        Optional<Bid> last = state.lastBid();
        if (last.isPresent() && passes == 3) {
            Contract contract = Contract.of(last.get());
            GameState next = new GameState(Phase.PLAYING, state.dealer(), state.hands(), state.dealer().next(),
                    state.bids(), passes, Optional.of(contract), state.dealSeed(), rng.counter(), state.score());
            return new Accepted(next, List.of(new Passed(action.seat()), new BiddingClosed(contract)));
        }
        if (last.isEmpty() && passes == Seat.values().length) {
            Seat newDealer = state.dealer().next();
            GameState next = deal(newDealer, rng.nextLong(), state.score());
            return new Accepted(next,
                    List.of(new Passed(action.seat()), new Redealt(newDealer), new DealStarted(newDealer)));
        }
        GameState next = new GameState(Phase.BIDDING, state.dealer(), state.hands(), action.seat().next(),
                state.bids(), passes, Optional.empty(), state.dealSeed(), rng.counter(), state.score());
        return new Accepted(next, List.of(new Passed(action.seat())));
    }

    /** Rejection code for an action not in {@code legalActions}, by the precedence documented on {@link RejectCode}. */
    private static RejectCode rejectCode(GameState state, Action action) {
        if (action.seat() != state.toAct()) {
            return RejectCode.NOT_YOUR_TURN;
        }
        if (state.phase() != Phase.BIDDING) {
            return RejectCode.WRONG_PHASE; // bids and passes are only offered while bidding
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
        return new GameState(Phase.BIDDING, dealer, hands, dealer.next(), List.of(), 0, Optional.empty(), dealSeed,
                rng.counter(), score);
    }
}
