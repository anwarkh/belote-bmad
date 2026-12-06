package belote.adapters.ws.protocol;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;

import belote.adapters.ws.protocol.Messages.Seat;
import belote.adapters.ws.protocol.Messages.Suit;
import belote.domain.Action;
import belote.domain.Bid;
import belote.domain.Card;
import belote.domain.Contract;
import belote.domain.DealResult;
import belote.domain.Declaration;
import belote.domain.GameState;
import belote.domain.PlayerView;
import belote.domain.Recent;
import belote.domain.Trick;

/**
 * The JSON shape of a {@code tableView} and its mapping from the application's {@link belote.app.table.TableView}.
 * Absent values are omitted ({@code null} here), never sent as {@code Optional}. Cards are codes such as {@code JH}.
 *
 * <p>This entry has no double, redouble nor belote declaration on the wire: {@link Action.Double},
 * {@link Action.Redouble} and declaring {@link Action.PlayCard}s are left out of {@code legalActions}, and a
 * {@code playCard} command maps back to the card played without declaration.
 */
public final class TableViews {

    private TableViews() {
    }

    public enum Phase { BIDDING, PLAYING, DEAL_OVER, GAME_OVER }

    public enum Level { SIMPLE, DOUBLED, REDOUBLED }

    public enum Line {
        SIMPLE_MADE, SIMPLE_FAILED, DOUBLED_MADE, DOUBLED_FAILED, REDOUBLED_MADE, REDOUBLED_FAILED, CAPOT_MADE,
        CAPOT_FAILED, UNANNOUNCED_CAPOT
    }

    public enum DeclarationKind { BELOTE, REBELOTE }

    /** The display pause on after the eighth trick (AD-5), in camelCase on the wire. */
    public enum PauseKind {
        @JsonProperty("trick") TRICK,
        @JsonProperty("dealScore") DEAL_SCORE
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SeatInfo(Seat seat, String pseudo, boolean ready) {
    }

    /**
     * One seat's game. {@code turnRemainingMs} holds the remaining turn time of each seat in {@code toAct}, keyed by
     * seat, in milliseconds as of when the view was sent (AD-5); it is absent when {@code toAct} is empty.
     * {@code pause} names the display pause on after the eighth trick, absent otherwise.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Game(List<String> hand, Phase phase, Seat dealer, List<Seat> toAct,
            Map<Seat, Long> turnRemainingMs, PauseKind pause, List<BidInfo> bids, Seat doubler, ContractInfo contract,
            TrickInfo currentTrick, RecentInfo recent, Score score, List<LegalAction> legalActions) {
    }

    public record BidInfo(Seat seat, int value, Suit trump) {
    }

    public record ContractInfo(Seat taker, int value, Suit trump, Level level) {
    }

    public record TrickInfo(Seat leader, List<PlayInfo> plays) {
    }

    public record PlayInfo(Seat seat, String card) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RecentInfo(TrickInfo lastTrick, Move lastMove, Declared belote, DealResultInfo dealResult) {
    }

    public record Move(Seat seat, LegalAction action, boolean auto) {
    }

    public record Declared(Seat seat, DeclarationKind declaration) {
    }

    public record DealResultInfo(ContractInfo contract, boolean made, Line line, TeamResult ns, TeamResult ew) {
    }

    public record TeamResult(int cardPoints, int rounded, int belote, int points) {
    }

    public record Score(int ns, int ew) {
    }

    /** A player action on the wire, in {@code legalActions} and {@code recent.lastMove}, discriminated by {@code kind}. */
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "kind")
    @JsonSubTypes({
            @JsonSubTypes.Type(BidAction.class),
            @JsonSubTypes.Type(PassAction.class),
            @JsonSubTypes.Type(PlayCardAction.class)
    })
    public sealed interface LegalAction permits BidAction, PassAction, PlayCardAction {
    }

    @JsonTypeName("bid")
    public record BidAction(int value, Suit trump) implements LegalAction {
    }

    @JsonTypeName("pass")
    public record PassAction() implements LegalAction {
    }

    @JsonTypeName("playCard")
    public record PlayCardAction(String card) implements LegalAction {
    }

    // --- domain -> protocol ------------------------------------------------------------------------------

    public static Messages.TableView toMessage(belote.app.table.TableView view) {
        List<SeatInfo> seats = view.seats().stream()
                .map(s -> new SeatInfo(seat(s.seat()), s.pseudo().orElse(null), s.ready()))
                .toList();
        return new Messages.TableView(view.tableId(), view.version(), view.seat().map(TableViews::seat).orElse(null),
                seats, view.game().map(game -> game(game, view.turnRemainingMs(), view.pause())).orElse(null));
    }

    static Game game(PlayerView view, Map<belote.domain.Seat, Long> turnRemainingMs,
            Optional<belote.app.table.Pause> pause) {
        Map<Seat, Long> remaining = null;
        if (!turnRemainingMs.isEmpty()) {
            remaining = new EnumMap<>(Seat.class);
            for (Map.Entry<belote.domain.Seat, Long> entry : turnRemainingMs.entrySet()) {
                remaining.put(seat(entry.getKey()), entry.getValue());
            }
        }
        List<LegalAction> legal = new ArrayList<>();
        for (Action action : view.legalActions()) {
            action(action).ifPresent(legal::add);
        }
        return new Game(
                view.hand().stream().map(Card::code).toList(),
                Phase.valueOf(view.phase().name()),
                seat(view.dealer()),
                view.toAct().stream().map(TableViews::seat).toList(),
                remaining,
                pause.map(p -> switch (p) {
                    case TRICK -> PauseKind.TRICK;
                    case DEAL_SCORE -> PauseKind.DEAL_SCORE;
                }).orElse(null),
                view.bids().stream().map(TableViews::bid).toList(),
                view.doubler().map(TableViews::seat).orElse(null),
                view.contract().map(TableViews::contract).orElse(null),
                view.currentTrick().map(TableViews::trick).orElse(null),
                recent(view.recent()),
                score(view.score()),
                legal);
    }

    /**
     * The wire form of a player action, empty for the actions this entry keeps off the wire: double, redouble and
     * a card played with a declaration (the same card without one is also legal, and is the one offered).
     */
    static Optional<LegalAction> action(Action action) {
        return switch (action) {
            case Action.PlaceBid bid -> Optional.of(new BidAction(bid.value(), suit(bid.trump())));
            case Action.Pass ignored -> Optional.of(new PassAction());
            case Action.PlayCard play -> play.declaration() == Declaration.NONE
                    ? Optional.of(new PlayCardAction(play.card().code())) : Optional.empty();
            case Action.Double ignored -> Optional.empty();
            case Action.Redouble ignored -> Optional.empty();
            case Action.AutoPlay ignored -> Optional.empty();
        };
    }

    private static RecentInfo recent(Recent recent) {
        return new RecentInfo(
                recent.lastTrick().map(TableViews::trick).orElse(null),
                recent.lastMove().flatMap(TableViews::move).orElse(null),
                recent.belote().map(d -> new Declared(seat(d.seat()), DeclarationKind.valueOf(d.declaration().name())))
                        .orElse(null),
                recent.dealResult().map(TableViews::dealResult).orElse(null));
    }

    /** A move is shown with its card even when declared: the declaration itself is entry 4's. */
    private static Optional<Move> move(Recent.Move move) {
        Action action = move.action() instanceof Action.PlayCard play && play.declaration() != Declaration.NONE
                ? new Action.PlayCard(play.seat(), play.card()) : move.action();
        return action(action).map(a -> new Move(seat(move.seat()), a, move.auto()));
    }

    private static DealResultInfo dealResult(DealResult result) {
        return new DealResultInfo(contract(result.contract()), result.made(), Line.valueOf(result.line().name()),
                teamResult(result.ns()), teamResult(result.ew()));
    }

    private static TeamResult teamResult(DealResult.TeamResult team) {
        return new TeamResult(team.cardPoints(), team.rounded(), team.belote(), team.points());
    }

    private static BidInfo bid(Bid bid) {
        return new BidInfo(seat(bid.seat()), bid.value(), suit(bid.trump()));
    }

    private static ContractInfo contract(Contract contract) {
        return new ContractInfo(seat(contract.taker()), contract.value(), suit(contract.trump()),
                Level.valueOf(contract.level().name()));
    }

    private static TrickInfo trick(Trick trick) {
        return new TrickInfo(seat(trick.leader()),
                trick.plays().stream().map(p -> new PlayInfo(seat(p.seat()), p.card().code())).toList());
    }

    private static Score score(GameState.Score score) {
        return new Score(score.ns(), score.ew());
    }

    public static Seat seat(belote.domain.Seat seat) {
        return Seat.valueOf(seat.name());
    }

    public static belote.domain.Seat seat(Seat seat) {
        return belote.domain.Seat.valueOf(seat.name());
    }

    public static Suit suit(belote.domain.Suit suit) {
        return Suit.valueOf(String.valueOf(suit.code()));
    }

    public static belote.domain.Suit suit(Suit suit) {
        return belote.domain.Suit.of(suit.name().charAt(0));
    }
}
