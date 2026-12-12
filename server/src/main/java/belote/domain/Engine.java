package belote.domain;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import belote.domain.Action.AutoPlay;
import belote.domain.Action.Double;
import belote.domain.Action.Pass;
import belote.domain.Action.PlaceBid;
import belote.domain.Action.PlayCard;
import belote.domain.Action.Redouble;
import belote.domain.Decision.Accepted;
import belote.domain.Decision.Rejected;
import belote.domain.GameEvent.BidPlaced;
import belote.domain.GameEvent.BiddingClosed;
import belote.domain.GameEvent.CardPlayed;
import belote.domain.GameEvent.DealPlayed;
import belote.domain.GameEvent.DealScored;
import belote.domain.GameEvent.DealStarted;
import belote.domain.GameEvent.Declared;
import belote.domain.GameEvent.Doubled;
import belote.domain.GameEvent.GameOver;
import belote.domain.GameEvent.Passed;
import belote.domain.GameEvent.Redealt;
import belote.domain.GameEvent.Redoubled;
import belote.domain.GameEvent.TrickWon;

/**
 * The pure rules engine (AD-2): no IO, no clock, randomness only through the {@link Rng} it is given (AD-12).
 * {@link #legalActions} is the only legality check for player actions: {@link #decide} accepts a player action iff
 * it is in that list. The engine action {@link AutoPlay} is never in it: {@code decide} turns it into the player action
 * the engine picks (FR-19, FR-20).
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
        return deal(dealer, dealSeed, GameState.Score.ZERO, Optional.empty());
    }

    /**
     * Deals the next deal of a game that goes on, once the table has shown the scored deal: the next dealer deals
     * (FR-2) with a seed drawn from the current deal's {@code rng}, so one game seed replays the whole game (AD-12).
     * The score and {@code recent.dealResult} are kept (FR-17); the rest of {@code recent} starts afresh. Emits
     * {@link DealStarted}.
     *
     * @param rng {@code Rng.of(state.dealSeed(), state.rngCounter())}, as for {@link #decide}
     * @throws IllegalStateException    outside {@code DEAL_OVER} (a programming error)
     * @throws IllegalArgumentException if {@code rng} is not built from the state's deal seed and counter
     */
    public static Accepted nextDeal(GameState state, Rng rng) {
        if (state.phase() != Phase.DEAL_OVER) {
            throw new IllegalStateException("no next deal in phase " + state.phase());
        }
        checkRng(state, rng);
        Seat newDealer = state.dealer().next();
        GameState next = deal(newDealer, rng.nextLong(), state.score(), state.recent().dealResult());
        return new Accepted(next, List.of(new DealStarted(newDealer)));
    }

    /**
     * Applies {@code action} if it is legal. An illegal action is a {@link Rejected}, never an exception (AD-11). An
     * {@link AutoPlay} is applied as the player action the engine picks for its seat (see {@link #autoPlay}).
     *
     * @param rng {@code Rng.of(state.dealSeed(), state.rngCounter())}; the accepted state stores its counter
     * @throws IllegalArgumentException if {@code rng} is not built from the state's deal seed and counter (a
     *                                  programming error)
     */
    public static Decision decide(GameState state, Action action, Rng rng) {
        checkRng(state, rng);
        if (action instanceof AutoPlay auto) {
            return autoPlay(state, auto, rng);
        }
        if (!legalActions(state, action.seat()).contains(action)) {
            return new Rejected(rejectCode(state, action));
        }
        return apply(state, action, rng, false);
    }

    /**
     * Plays for {@code auto.seat()} (FR-19, FR-20, AD-14). Accepted iff the game is not over, the seat is in
     * {@code toAct} (after a double, either doubled-team seat) and, for {@code FORCED}, {@link #forcedSeat} is that
     * seat. While bidding it is exactly {@link Pass}, redeal after four passes included (FR-6). While playing it is a
     * {@link PlayCard} without declaration, the card drawn by {@code rng.nextInt(n)} among the seat's {@code n} legal
     * cards in hand order (AD-12), so the accepted state's counter includes that draw. The events are those of the
     * chosen action, and {@code recent.lastMove} is that action, marked {@code auto}, unless it redealt (see
     * {@link #apply}).
     */
    private static Decision autoPlay(GameState state, AutoPlay auto, Rng rng) {
        Seat seat = auto.seat();
        if (state.phase() == Phase.GAME_OVER) {
            return new Rejected(RejectCode.GAME_OVER);
        }
        if (!state.toAct().contains(seat)) {
            return new Rejected(RejectCode.NOT_YOUR_TURN);
        }
        if (auto.reason() == AutoPlay.Reason.FORCED && !forcedSeat(state).equals(Optional.of(seat))) {
            return new Rejected(RejectCode.NOT_FORCED);
        }
        Action chosen = switch (state.phase()) {
            case BIDDING -> new Pass(seat);
            case PLAYING -> {
                Suit trump = state.contract().orElseThrow().trump();
                List<Card> cards = legalCards(state.hand(seat), state.currentTrick(), seat, trump);
                yield new PlayCard(seat, cards.get(rng.nextInt(cards.size())));
            }
            // toAct is empty in DEAL_OVER, and GAME_OVER is rejected above
            case DEAL_OVER, GAME_OVER -> throw new IllegalStateException("no seat to act in " + state.phase());
        };
        return apply(state, chosen, rng, true);
    }

    /**
     * Applies the legal player action {@code action} and records it as the last move, bids included, except when it
     * started a new deal: the fourth pass that redeals leaves the new deal without a last move, as {@link #nextDeal}
     * does (FR-6, FR-17, precisions-regles); its {@link Passed} and {@link Redealt} events still show it.
     */
    private static Accepted apply(GameState state, Action action, Rng rng, boolean auto) {
        Accepted accepted = switch (action) {
            case PlaceBid bid -> placeBid(state, bid, rng);
            case Pass pass -> pass(state, pass, rng);
            case Double d -> doubleBid(state, d, rng);
            case Redouble redouble -> redouble(state, redouble, rng);
            case PlayCard play -> playCard(state, play, rng);
            case AutoPlay a -> throw new IllegalStateException("AutoPlay goes through autoPlay: " + a);
        };
        if (accepted.events().stream().anyMatch(DealStarted.class::isInstance)) {
            return accepted;
        }
        Recent.Move move = new Recent.Move(action.seat(), action, auto);
        return new Accepted(withRecent(accepted.state(), accepted.state().recent().withLastMove(move)),
                accepted.events());
    }

    /**
     * The seat the table must auto-play at once with {@code AutoPlay(FORCED)} (FR-20, FR-19): present iff the phase is
     * {@code BIDDING} or {@code PLAYING} and a seat to act has exactly one legal action. While playing, that is one
     * legal card and no declaration offered with it: a lone legal trump king or queen with belote or rebelote offered
     * is not forced, the player plays it with the normal chrono and chooses whether to declare (FR-11). While bidding,
     * that is only ever the pass left after a capot (precisions-regles); after a double each doubled seat may pass or
     * redouble, so neither is forced.
     */
    public static Optional<Seat> forcedSeat(GameState state) {
        if (state.phase() != Phase.BIDDING && state.phase() != Phase.PLAYING) {
            return Optional.empty();
        }
        return state.toAct().stream().filter(seat -> legalActions(state, seat).size() == 1).findFirst();
    }

    private static void checkRng(GameState state, Rng rng) {
        if (rng.seed() != state.dealSeed() || rng.counter() != state.rngCounter()) {
            throw new IllegalArgumentException("rng is not Rng.of(state.dealSeed(), state.rngCounter())");
        }
    }

    /**
     * Every action {@code seat} may take now; empty when {@code seat} is not in {@code toAct}, so always empty in
     * {@code DEAL_OVER} and {@code GAME_OVER}.
     */
    public static List<Action> legalActions(GameState state, Seat seat) {
        if (!state.toAct().contains(seat)) {
            return List.of();
        }
        return switch (state.phase()) {
            case BIDDING -> biddingActions(state, seat);
            case PLAYING -> playActions(state, seat);
            case DEAL_OVER, GAME_OVER -> List.of();
        };
    }

    /** {@code seat}'s view: its own hand and the public state only (AD-6). */
    public static PlayerView viewFor(GameState state, Seat seat) {
        return new PlayerView(seat, state.hand(seat), state.phase(), state.dealer(), state.toAct(), state.bids(),
                state.doubler(), state.contract(), state.currentTrick(), state.recent(), state.declarations(),
                state.score(), legalActions(state, seat));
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

    private static Accepted placeBid(GameState state, PlaceBid action, Rng rng) {
        Bid bid = new Bid(action.seat(), action.value(), action.trump());
        List<Bid> bids = new ArrayList<>(state.bids());
        bids.add(bid);
        GameState next = bidding(state, Set.of(action.seat().next()), bids, Optional.empty(), 0, rng);
        return new Accepted(next, List.of(new BidPlaced(bid.seat(), bid.value(), bid.trump())));
    }

    /** Both doubled-team seats may then speak, in no fixed order (author's decision on FR-5). */
    private static Accepted doubleBid(GameState state, Double action, Rng rng) {
        Seat bidder = state.lastBid().orElseThrow().seat();
        Set<Seat> doubled = EnumSet.of(bidder, bidder.partner());
        GameState next = bidding(state, doubled, state.bids(), Optional.of(action.seat()), 0, rng);
        return new Accepted(next, List.of(new Doubled(action.seat())));
    }

    private static Accepted redouble(GameState state, Redouble action, Rng rng) {
        Contract contract = Contract.of(state.lastBid().orElseThrow(), Contract.Level.REDOUBLED);
        return new Accepted(closed(state, state.passesSinceLastBid(), contract, rng),
                List.of(new Redoubled(action.seat()), new BiddingClosed(contract)));
    }

    /**
     * Closes after three passes following a bid, or once both doubled-team seats have passed after a double (FR-6).
     * After a double, a seat that passes leaves {@code toAct} and has nothing left to do.
     */
    private static Accepted pass(GameState state, Pass action, Rng rng) {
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
            GameState next = deal(newDealer, rng.nextLong(), state.score(), state.recent().dealResult());
            return new Accepted(next,
                    List.of(new Passed(action.seat()), new Redealt(newDealer), new DealStarted(newDealer)));
        }
        GameState next = bidding(state, Set.of(action.seat().next()), state.bids(), Optional.empty(), passes, rng);
        return new Accepted(next, List.of(new Passed(action.seat())));
    }

    private static GameState bidding(GameState state, Set<Seat> toAct, List<Bid> bids, Optional<Seat> doubler,
            int passes, Rng rng) {
        return new GameState(Phase.BIDDING, state.dealer(), state.hands(), toAct, bids, doubler, passes,
                Optional.empty(), Optional.empty(), List.of(), List.of(), state.recent(), state.dealSeed(),
                rng.counter(), state.score());
    }

    /** Bidding is over: the seat after the dealer leads (FR-7). */
    private static GameState closed(GameState state, int passes, Contract contract, Rng rng) {
        return new GameState(Phase.PLAYING, state.dealer(), state.hands(), Set.of(state.dealer().next()),
                state.bids(), state.doubler(), passes, Optional.of(contract), Optional.empty(), List.of(), List.of(),
                state.recent(), state.dealSeed(), rng.counter(), state.score());
    }

    // --- card play -------------------------------------------------------------------------------------------

    /**
     * A {@link PlayCard} for each legal card of {@code seat}'s hand, in hand order (FR-8 to FR-10). A legal trump king
     * or queen also comes with {@code BELOTE} when the other card of the pair is still in the hand, or with
     * {@code REBELOTE} when the seat already played it in this deal, belote declared or not (FR-11,
     * precisions-regles).
     */
    private static List<Action> playActions(GameState state, Seat seat) {
        Suit trump = state.contract().orElseThrow().trump();
        List<Action> actions = new ArrayList<>();
        for (Card card : legalCards(state.hand(seat), state.currentTrick(), seat, trump)) {
            actions.add(new PlayCard(seat, card));
            if (card.suit() == trump && (card.rank() == Rank.KING || card.rank() == Rank.QUEEN)) {
                Card other = new Card(card.rank() == Rank.KING ? Rank.QUEEN : Rank.KING, trump);
                if (state.hand(seat).contains(other)) {
                    actions.add(new PlayCard(seat, card, Declaration.BELOTE));
                } else if (hasPlayed(state, seat, other)) {
                    actions.add(new PlayCard(seat, card, Declaration.REBELOTE));
                }
            }
        }
        return List.copyOf(actions);
    }

    /** Whether {@code seat} played {@code card} in this deal, in a finished trick. */
    private static boolean hasPlayed(GameState state, Seat seat, Card card) {
        Trick.Play play = new Trick.Play(seat, card);
        return state.tricks().stream().anyMatch(trick -> trick.plays().contains(play));
    }

    /**
     * The cards {@code seat} may play into {@code trick}. Leading: any card. Holding the led suit: that suit, and
     * at trump a higher trump when held (FR-9). Otherwise: any card when the partner is master of the trick; else a
     * trump, higher than every trump on the table when one is held, lower otherwise (pisser); else any card (FR-8).
     */
    private static List<Card> legalCards(List<Card> hand, Optional<Trick> trick, Seat seat, Suit trump) {
        if (trick.isEmpty()) {
            return hand;
        }
        Trick current = trick.get();
        Suit led = current.ledSuit();
        List<Card> following = hand.stream().filter(card -> card.suit() == led).toList();
        if (!following.isEmpty()) {
            return led == trump ? climbing(following, current, trump) : following;
        }
        if (current.winner(trump) == seat.partner()) {
            return hand;
        }
        List<Card> trumps = hand.stream().filter(card -> card.suit() == trump).toList();
        return trumps.isEmpty() ? hand : climbing(trumps, current, trump);
    }

    /** The {@code trumps} above every trump on the table when one of them is, else all of them. */
    private static List<Card> climbing(List<Card> trumps, Trick trick, Suit trump) {
        int highest = trick.plays().stream().map(Trick.Play::card).filter(card -> card.suit() == trump)
                .mapToInt(card -> card.rank().trumpStrength()).max().orElse(-1);
        List<Card> above = trumps.stream().filter(card -> card.rank().trumpStrength() > highest).toList();
        return above.isEmpty() ? trumps : above;
    }

    /**
     * Plays the card into the current trick, recording its declaration if any (FR-11). A complete trick goes to its
     * winner, who leads the next one (FR-7); the eighth ends the deal, which is then scored and added to the score.
     * The game is then over when a team wins with that score ({@link GameState.Score#winner}, FR-16), else the deal
     * stays in {@code DEAL_OVER} until {@link #nextDeal}. Draws nothing from {@code rng}.
     */
    private static Accepted playCard(GameState state, PlayCard action, Rng rng) {
        Suit trump = state.contract().orElseThrow().trump();
        Map<Seat, List<Card>> hands = new EnumMap<>(state.hands());
        List<Card> hand = new ArrayList<>(hands.get(action.seat()));
        hand.remove(action.card());
        hands.put(action.seat(), hand);
        Trick trick = state.currentTrick().orElse(Trick.ledBy(action.seat())).with(action.card());
        List<GameEvent> events = new ArrayList<>();
        List<Recent.Declared> declarations = new ArrayList<>(state.declarations());
        Recent recent = state.recent();
        if (action.declaration() != Declaration.NONE) {
            Recent.Declared declared = new Recent.Declared(action.seat(), action.declaration());
            declarations.add(declared);
            recent = recent.withBelote(declared);
            events.add(new Declared(action.seat(), action.declaration()));
        }
        events.add(new CardPlayed(action.seat(), action.card()));
        if (!trick.isComplete()) {
            GameState next = played(state, Phase.PLAYING, hands, Set.of(trick.nextSeat()), Optional.of(trick),
                    state.tricks(), declarations, recent, rng);
            return new Accepted(next, events);
        }
        List<Trick> tricks = new ArrayList<>(state.tricks());
        tricks.add(trick);
        events.add(new TrickWon(trick));
        recent = recent.withLastTrick(trick);
        if (tricks.size() == GameState.TRICKS_PER_DEAL) {
            events.add(new DealPlayed());
            GameState over = played(state, Phase.DEAL_OVER, hands, Set.of(), Optional.empty(), tricks,
                    declarations, recent, rng);
            DealResult result = Scoring.score(over);
            events.add(new DealScored(result));
            GameState.Score score = state.score().plus(result);
            Optional<Team> winner = score.winner();
            winner.ifPresent(team -> events.add(new GameOver(team)));
            GameState scored = new GameState(winner.isPresent() ? Phase.GAME_OVER : Phase.DEAL_OVER, over.dealer(),
                    over.hands(), over.toAct(), over.bids(), over.doubler(), over.passesSinceLastBid(),
                    over.contract(), over.currentTrick(), over.tricks(), over.declarations(),
                    recent.withDealResult(result), over.dealSeed(), over.rngCounter(), score);
            return new Accepted(scored, events);
        }
        GameState next = played(state, Phase.PLAYING, hands, Set.of(trick.winner(trump)), Optional.empty(), tricks,
                declarations, recent, rng);
        return new Accepted(next, events);
    }

    private static GameState played(GameState state, Phase phase, Map<Seat, List<Card>> hands, Set<Seat> toAct,
            Optional<Trick> currentTrick, List<Trick> tricks, List<Recent.Declared> declarations, Recent recent,
            Rng rng) {
        return new GameState(phase, state.dealer(), hands, toAct, state.bids(), state.doubler(),
                state.passesSinceLastBid(), state.contract(), currentTrick, tricks, declarations, recent,
                state.dealSeed(), rng.counter(), state.score());
    }

    private static GameState withRecent(GameState state, Recent recent) {
        return new GameState(state.phase(), state.dealer(), state.hands(), state.toAct(), state.bids(),
                state.doubler(), state.passesSinceLastBid(), state.contract(), state.currentTrick(), state.tricks(),
                state.declarations(), recent, state.dealSeed(), state.rngCounter(), state.score());
    }

    /** Rejection code for an action not in {@code legalActions}, by the precedence documented on {@link RejectCode}. */
    private static RejectCode rejectCode(GameState state, Action action) {
        if (state.phase() == Phase.GAME_OVER) {
            return RejectCode.GAME_OVER;
        }
        if (!state.toAct().contains(action.seat())) {
            return RejectCode.NOT_YOUR_TURN;
        }
        if (action instanceof PlayCard play) {
            if (state.phase() != Phase.PLAYING) {
                return RejectCode.WRONG_PHASE;
            }
            boolean declaring = play.declaration() != Declaration.NONE;
            return declaring && legalActions(state, play.seat()).contains(new PlayCard(play.seat(), play.card()))
                    ? RejectCode.ILLEGAL_DECLARATION
                    : RejectCode.ILLEGAL_CARD;
        }
        // bids, passes, doubles and redoubles are only offered while bidding
        return state.phase() == Phase.BIDDING ? RejectCode.ILLEGAL_BID : RejectCode.WRONG_PHASE;
    }

    // --- dealing ---------------------------------------------------------------------------------------------

    /**
     * Deals with {@code Rng.of(dealSeed, 0)}: Fisher-Yates on {@link Card#DECK}, then 8 cards per seat. The first
     * speaker is the seat after the dealer (FR-3). The state keeps the deal's counter, so its next deal seed is
     * drawn from the same sequence. {@code recent} starts afresh but for {@code lastResult}, the last scored deal.
     */
    private static GameState deal(Seat dealer, long dealSeed, GameState.Score score,
            Optional<DealResult> lastResult) {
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
        Recent recent = lastResult.map(Recent.NONE::withDealResult).orElse(Recent.NONE);
        return new GameState(Phase.BIDDING, dealer, hands, Set.of(dealer.next()), List.of(), Optional.empty(), 0,
                Optional.empty(), Optional.empty(), List.of(), List.of(), recent, dealSeed, rng.counter(), score);
    }
}
