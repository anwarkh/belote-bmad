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
 * get the cards of {@link Card#DECK} that no chosen hand or trick holds, in order, starting after the dealer, 8 per
 * seat minus the cards that seat played in the tricks; {@code toAct} the seat after the last speaker (after a
 * double, both doubled-team seats), deal seed 1, counter 0, score 0/0. Setting a contract moves the state to
 * {@code PLAYING} with the seat to play to act (see {@link #trick}), or to {@code DEAL_OVER} after 8 tricks, with
 * {@code recent.dealResult} set by {@link Scoring#score}; the score is the cumulated one as given, the builder never
 * adds the deal to it.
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
    private final List<Trick> tricks = new ArrayList<>();
    private Trick currentTrick;
    private final List<Recent.Declared> declarations = new ArrayList<>();

    private GameStates() {
    }

    static GameStates bidding() {
        return new GameStates();
    }

    /**
     * Dealer N, trump hearts once a contract is set, one card from the end: 7 tricks and the 3-card eighth trick,
     * where W is left to play its 7H. Every trick holds one suit and goes to its highest card: W wins the first three
     * (JH 9H AH TH, then the diamond and club jacks to sevens) for 59 card points, S the rest and the dix de der for
     * 103. So a contract of S at 100 is made, NS 100 / EW 60, and one of W at 80 fails, NS 160 / EW 0. Set the
     * contract and the score.
     */
    static GameStates oneCardFromTheEnd() {
        return sevenTricks().trick(Seat.S, "KH", "QH", "8H");
    }

    /** {@link #oneCardFromTheEnd} played out: W's 7H completes the eighth trick, so the state is {@code DEAL_OVER}. */
    static GameStates playedOut() {
        return sevenTricks().trick(Seat.S, "KH", "QH", "8H", "7H");
    }

    private static GameStates sevenTricks() {
        return bidding().dealer(Seat.N)
                .trick(Seat.W, "JH", "9H", "AH", "TH")
                .trick(Seat.W, "JD", "9D", "8D", "7D")
                .trick(Seat.W, "JC", "9C", "8C", "7C")
                .trick(Seat.W, "QS", "AS", "KS", "TS")
                .trick(Seat.S, "JS", "9S", "8S", "7S")
                .trick(Seat.S, "AD", "TD", "KD", "QD")
                .trick(Seat.S, "AC", "TC", "KC", "QC");
    }

    GameStates dealer(Seat dealer) {
        this.dealer = dealer;
        return this;
    }

    /** {@code seat}'s hand, as card codes such as {@code "JH"}: 8 cards minus those the seat played in tricks. */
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

    /**
     * A trick led by {@code leader}, its cards played in turn from there. With 4 cards it is appended to the
     * finished tricks; with 1 to 3 it is the current trick, and must be the last trick given. Its cards count as
     * held, so no hand may hold them too.
     */
    GameStates trick(Seat leader, String... codes) {
        if (currentTrick != null) {
            throw new IllegalStateException("the current trick must be the last one");
        }
        if (codes.length == 0 || codes.length > Trick.SIZE) {
            throw new IllegalArgumentException("a trick holds 1 to 4 cards: " + Arrays.toString(codes));
        }
        Trick trick = Trick.ledBy(leader);
        for (String code : codes) {
            trick = trick.with(Card.parse(code));
        }
        if (trick.isComplete()) {
            tricks.add(trick);
        } else {
            currentTrick = trick;
        }
        return this;
    }

    /**
     * {@code seat} declared {@code declaration} in this deal, after the declarations already given. The builder does
     * not check it against the tricks: give the trick that holds the declared card too. The last one given is
     * {@code recent.belote}.
     */
    GameStates declared(Seat seat, Declaration declaration) {
        declarations.add(new Recent.Declared(seat, declaration));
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
        if (contract == null && (!tricks.isEmpty() || currentTrick != null)) {
            throw new IllegalStateException("tricks need a contract");
        }
        List<Trick> allTricks = new ArrayList<>(tricks);
        if (currentTrick != null) {
            allTricks.add(currentTrick);
        }
        Set<Card> chosen = new HashSet<>();
        Map<Seat, Integer> played = new EnumMap<>(Seat.class);
        for (Trick trick : allTricks) {
            for (Trick.Play play : trick.plays()) {
                hold(chosen, play.card());
                played.merge(play.seat(), 1, Integer::sum);
            }
        }
        hands.values().forEach(hand -> hand.forEach(card -> hold(chosen, card)));
        List<Card> rest = Card.DECK.stream().filter(card -> !chosen.contains(card)).toList();
        Map<Seat, List<Card>> dealt = new EnumMap<>(Seat.class);
        Seat seat = dealer.next();
        int next = 0;
        for (int i = 0; i < 4; i++) {
            int size = 8 - played.getOrDefault(seat, 0);
            if (hands.containsKey(seat)) {
                if (hands.get(seat).size() != size) {
                    throw new IllegalArgumentException(seat + " must hold " + size + " cards: " + hands.get(seat));
                }
                dealt.put(seat, hands.get(seat));
            } else {
                dealt.put(seat, rest.subList(next, next + size));
                next += size;
            }
            seat = seat.next();
        }
        int passCount = passes != null ? passes : 0;
        Phase phase = contract == null ? Phase.BIDDING
                : tricks.size() == GameState.TRICKS_PER_DEAL ? Phase.DEAL_OVER : Phase.PLAYING;
        Set<Seat> acting = toAct != null ? toAct : phase == Phase.DEAL_OVER ? Set.of() : defaultToAct(passCount);
        if (contract == null && !declarations.isEmpty()) {
            throw new IllegalStateException("declarations need a contract");
        }
        Recent recent = new Recent(tricks.isEmpty() ? Optional.empty() : Optional.of(tricks.getLast()),
                Optional.empty(), declarations.isEmpty() ? Optional.empty() : Optional.of(declarations.getLast()),
                Optional.empty());
        GameState state = new GameState(phase, dealer, dealt, acting, bids, Optional.ofNullable(doubler), passCount,
                Optional.ofNullable(contract), Optional.ofNullable(currentTrick), tricks, declarations, recent,
                dealSeed, rngCounter, score);
        if (phase != Phase.DEAL_OVER) {
            return state;
        }
        // a played-out deal is scored, as the engine does
        return new GameState(phase, dealer, dealt, acting, bids, Optional.ofNullable(doubler), passCount,
                Optional.ofNullable(contract), Optional.ofNullable(currentTrick), tricks, declarations,
                recent.withDealResult(Scoring.score(state)), dealSeed, rngCounter, score);
    }

    private static void hold(Set<Card> held, Card card) {
        if (!held.add(card)) {
            throw new IllegalArgumentException("card held twice: " + card);
        }
    }

    /**
     * Once a contract is set, the seat after the last card of the current trick, else the last finished trick's
     * winner, else the leader (the seat after the dealer); after a double, the doubled-team seats that have not
     * passed (both, as the builder cannot tell which one passed); else the seat after the last bidder (or dealer)
     * and the passes since.
     */
    private Set<Seat> defaultToAct(int passCount) {
        if (contract != null) {
            if (currentTrick != null) {
                return Set.of(currentTrick.nextSeat());
            }
            if (!tricks.isEmpty()) {
                return Set.of(tricks.getLast().winner(contract.trump()));
            }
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
