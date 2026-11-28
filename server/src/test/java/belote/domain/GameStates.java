package belote.domain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Builds game states for tests, shared by the engine entries. Defaults: dealer N; the seats without a chosen hand
 * get the cards of {@link Card#DECK} no chosen hand holds, in order, 8 per seat starting after the dealer;
 * {@code toAct} the seat after the last speaker (after a double, both doubled-team seats), deal seed 1,
 * counter 0, score 0/0. Setting a contract moves the state to {@code PLAYING} with the leader to act.
 */
final class GameStates {

    static final long DEAL_SEED = 1L;

    private Seat dealer = Seat.N;
    private final Map<Seat, List<Card>> hands = new EnumMap<>(Seat.class);
    private Set<Seat> toAct;
    private final List<Bid> bids = new ArrayList<>();
    private Integer passes;
    private Seat doubler;
    private Contract contract;
    private long dealSeed = DEAL_SEED;
    private long rngCounter;
    private GameState.Score score = GameState.Score.ZERO;

    private GameStates() {
    }

    static GameStates bidding() {
        return new GameStates();
    }

    GameStates dealer(Seat dealer) {
        this.dealer = dealer;
        return this;
    }

    /** {@code seat}'s hand, as card codes such as {@code "JH"}. */
    GameStates hand(Seat seat, String... codes) {
        hands.put(seat, Arrays.stream(codes).map(Card::parse).toList());
        return this;
    }

    GameStates toAct(Seat... seats) {
        this.toAct = EnumSet.copyOf(Arrays.asList(seats));
        return this;
    }

    /** Appends a bid; the passes since the last bid restart at 0 unless set with {@link #passes}. */
    GameStates bid(Seat seat, int value, Suit trump) {
        bids.add(new Bid(seat, value, trump));
        return this;
    }

    /**
     * {@code seat} doubled the last bid; the passes then count those of the doubled team since the double. After one
     * pass, say which seat is left with {@link #toAct}.
     */
    GameStates doubled(Seat seat) {
        this.doubler = seat;
        return this;
    }

    GameStates passes(int passes) {
        this.passes = passes;
        return this;
    }

    GameStates contract(Seat taker, int value, Suit trump) {
        return contract(taker, value, trump, Contract.Level.SIMPLE);
    }

    GameStates contract(Seat taker, int value, Suit trump, Contract.Level level) {
        this.contract = new Contract(taker, value, trump, level);
        return this;
    }

    GameStates dealSeed(long dealSeed) {
        this.dealSeed = dealSeed;
        return this;
    }

    GameStates rngCounter(long rngCounter) {
        this.rngCounter = rngCounter;
        return this;
    }

    GameStates score(int ns, int ew) {
        this.score = new GameState.Score(ns, ew);
        return this;
    }

    GameState build() {
        Set<Card> chosen = new HashSet<>();
        hands.values().forEach(hand -> hand.forEach(card -> {
            if (!chosen.add(card)) {
                throw new IllegalArgumentException("card in two hands: " + card);
            }
        }));
        List<Card> rest = Card.DECK.stream().filter(card -> !chosen.contains(card)).toList();
        Map<Seat, List<Card>> dealt = new EnumMap<>(Seat.class);
        Seat seat = dealer.next();
        int next = 0;
        for (int i = 0; i < 4; i++) {
            if (hands.containsKey(seat)) {
                dealt.put(seat, hands.get(seat));
            } else {
                int end = Math.min(next + 8, rest.size());
                dealt.put(seat, rest.subList(next, end));
                next = end;
            }
            seat = seat.next();
        }
        int passCount = passes != null ? passes : 0;
        Phase phase = contract != null ? Phase.PLAYING : Phase.BIDDING;
        Set<Seat> acting = toAct != null ? toAct : defaultToAct(passCount);
        return new GameState(phase, dealer, dealt, acting, bids, Optional.ofNullable(doubler), passCount,
                Optional.ofNullable(contract), dealSeed, rngCounter, score);
    }

    /**
     * The leader once a contract is set; after a double, the doubled-team seats that have not passed (both, as the
     * builder cannot tell which one passed); else the seat after the last bidder (or dealer) and the passes since.
     */
    private Set<Seat> defaultToAct(int passCount) {
        if (contract != null) {
            return Set.of(dealer.next());
        }
        if (doubler != null) {
            if (passCount != 0) {
                throw new IllegalStateException("after a double and a pass, set toAct to the seat left");
            }
            Seat bidder = bids.getLast().seat();
            return EnumSet.of(bidder, bidder.partner());
        }
        Seat lastBidder = bids.isEmpty() ? dealer : bids.getLast().seat();
        Seat next = lastBidder.next();
        for (int i = 0; i < passCount; i++) {
            next = next.next();
        }
        return Set.of(next);
    }

    /** The one seat to act; fails when {@code toAct} holds several (after a double). */
    static Seat onlyToAct(GameState state) {
        if (state.toAct().size() != 1) {
            throw new IllegalStateException("several seats to act: " + state.toAct());
        }
        return state.toAct().iterator().next();
    }

    /** The Rng the caller builds from {@code state} (Design Notes). */
    static Rng rngOf(GameState state) {
        return Rng.of(state.dealSeed(), state.rngCounter());
    }
}
