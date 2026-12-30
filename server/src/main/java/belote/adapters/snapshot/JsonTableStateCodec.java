package belote.adapters.snapshot;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import belote.app.table.Pause;
import belote.app.table.SeatState;
import belote.app.table.TableState;
import belote.app.table.TableStateCodec;
import belote.domain.Action;
import belote.domain.Bid;
import belote.domain.Card;
import belote.domain.Contract;
import belote.domain.DealResult;
import belote.domain.Declaration;
import belote.domain.GameState;
import belote.domain.Phase;
import belote.domain.Recent;
import belote.domain.Seat;
import belote.domain.Suit;
import belote.domain.Trick;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The JSON encoding of a {@link TableState}, schema version {@value #SCHEMA_VERSION} (AD-3). The domain and the
 * application layer carry no annotation: the state is copied into the private records below, which fix the stored
 * shape on their own. Cards are their codes ({@code JH}), enums their names, an empty {@code Optional} is
 * {@code null}, and the seats and the hands are lists in N, E, S, W order. Decoding goes back through the domain
 * constructors, so a payload that breaks one of their invariants is refused.
 *
 * <p>The mapper is this adapter's own, not Spring's, so the stored format does not move with the web settings.
 */
public final class JsonTableStateCodec implements TableStateCodec {

    public static final int SCHEMA_VERSION = 1;

    private final ObjectMapper mapper = JsonMapper.builder()
            .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING)
            .disable(EnumFeature.READ_ENUMS_USING_TO_STRING)
            .enable(EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    @Override
    public int schemaVersion() {
        return SCHEMA_VERSION;
    }

    @Override
    public String encode(TableState state) {
        return mapper.writeValueAsString(TableDto.of(state));
    }

    @Override
    public TableState decode(String payload) {
        try {
            TableDto dto = mapper.readValue(payload, TableDto.class);
            if (dto == null) {
                throw new IllegalArgumentException("not a table state");
            }
            return dto.toState();
        } catch (RuntimeException e) {
            // The class only: the message may quote the payload, which holds tokens and pseudos. This covers the
            // domain constructors' and Card.parse's IllegalArgumentException too.
            throw new IllegalArgumentException("not a table state of schema " + SCHEMA_VERSION + ": "
                    + e.getClass().getSimpleName());
        }
    }

    private static <T, R> R orNull(Optional<T> value, Function<T, R> map) {
        return value.map(map).orElse(null);
    }

    private static List<String> codes(List<Card> cards) {
        return cards.stream().map(Card::code).toList();
    }

    private static List<Card> cards(List<String> codes) {
        return codes.stream().map(Card::parse).toList();
    }

    record TableDto(long version, List<SeatDto> seats, Pause pause, GameDto game, boolean test) {

        static TableDto of(TableState state) {
            return new TableDto(state.version(), state.seats().stream().map(SeatDto::of).toList(),
                    state.pause().orElse(null), orNull(state.game(), GameDto::of), state.test());
        }

        TableState toState() {
            return new TableState(Optional.ofNullable(game).map(GameDto::toState),
                    seats.stream().map(SeatDto::toState).toList(), Optional.ofNullable(pause), version, test);
        }
    }

    record SeatDto(String sessionToken, String pseudo, boolean ready, int absences) {

        static SeatDto of(SeatState seat) {
            return new SeatDto(seat.sessionToken(), seat.pseudo(), seat.ready(), seat.absences());
        }

        SeatState toState() {
            return new SeatState(sessionToken, pseudo, ready, absences);
        }
    }

    record GameDto(Phase phase, Seat dealer, List<List<String>> hands, Set<Seat> toAct, List<BidDto> bids,
            Seat doubler, int passesSinceLastBid, ContractDto contract, TrickDto currentTrick, List<TrickDto> tricks,
            List<DeclaredDto> declarations, RecentDto recent, long dealSeed, long rngCounter, ScoreDto score) {

        static GameDto of(GameState game) {
            List<List<String>> hands = new ArrayList<>(Seat.values().length);
            for (Seat seat : Seat.values()) {
                hands.add(codes(game.hand(seat)));
            }
            return new GameDto(game.phase(), game.dealer(), hands, game.toAct(),
                    game.bids().stream().map(BidDto::of).toList(), game.doubler().orElse(null),
                    game.passesSinceLastBid(), orNull(game.contract(), ContractDto::of),
                    orNull(game.currentTrick(), TrickDto::of), game.tricks().stream().map(TrickDto::of).toList(),
                    game.declarations().stream().map(DeclaredDto::of).toList(), RecentDto.of(game.recent()),
                    game.dealSeed(), game.rngCounter(), ScoreDto.of(game.score()));
        }

        GameState toState() {
            if (hands.size() != Seat.values().length) {
                throw new IllegalStateException("four hands expected");
            }
            Map<Seat, List<Card>> bySeat = new EnumMap<>(Seat.class);
            for (Seat seat : Seat.values()) {
                bySeat.put(seat, cards(hands.get(seat.ordinal())));
            }
            return new GameState(phase, dealer, bySeat, toAct, bids.stream().map(BidDto::toBid).toList(),
                    Optional.ofNullable(doubler), passesSinceLastBid,
                    Optional.ofNullable(contract).map(ContractDto::toContract),
                    Optional.ofNullable(currentTrick).map(TrickDto::toTrick),
                    tricks.stream().map(TrickDto::toTrick).toList(),
                    declarations.stream().map(DeclaredDto::toDeclared).toList(), recent.toRecent(), dealSeed,
                    rngCounter, score.toScore());
        }
    }

    record ScoreDto(int ns, int ew) {

        static ScoreDto of(GameState.Score score) {
            return new ScoreDto(score.ns(), score.ew());
        }

        GameState.Score toScore() {
            return new GameState.Score(ns, ew);
        }
    }

    record BidDto(Seat seat, int value, Suit trump) {

        static BidDto of(Bid bid) {
            return new BidDto(bid.seat(), bid.value(), bid.trump());
        }

        Bid toBid() {
            return new Bid(seat, value, trump);
        }
    }

    record ContractDto(Seat taker, int value, Suit trump, Contract.Level level) {

        static ContractDto of(Contract contract) {
            return new ContractDto(contract.taker(), contract.value(), contract.trump(), contract.level());
        }

        Contract toContract() {
            return new Contract(taker, value, trump, level);
        }
    }

    /** The cards in turn order from the leader: each play's seat follows from it. */
    record TrickDto(Seat leader, List<String> cards) {

        static TrickDto of(Trick trick) {
            return new TrickDto(trick.leader(), trick.plays().stream().map(play -> play.card().code()).toList());
        }

        Trick toTrick() {
            Trick trick = Trick.ledBy(leader);
            for (String code : cards) {
                if (trick.isComplete()) {
                    throw new IllegalStateException("more than four cards in a trick");
                }
                trick = trick.with(Card.parse(code));
            }
            return trick;
        }
    }

    record DeclaredDto(Seat seat, Declaration declaration) {

        static DeclaredDto of(Recent.Declared declared) {
            return new DeclaredDto(declared.seat(), declared.declaration());
        }

        Recent.Declared toDeclared() {
            return new Recent.Declared(seat, declaration);
        }
    }

    record RecentDto(TrickDto lastTrick, MoveDto lastMove, DeclaredDto belote, DealResultDto dealResult) {

        static RecentDto of(Recent recent) {
            return new RecentDto(orNull(recent.lastTrick(), TrickDto::of), orNull(recent.lastMove(), MoveDto::of),
                    orNull(recent.belote(), DeclaredDto::of), orNull(recent.dealResult(), DealResultDto::of));
        }

        Recent toRecent() {
            return new Recent(Optional.ofNullable(lastTrick).map(TrickDto::toTrick),
                    Optional.ofNullable(lastMove).map(MoveDto::toMove),
                    Optional.ofNullable(belote).map(DeclaredDto::toDeclared),
                    Optional.ofNullable(dealResult).map(DealResultDto::toResult));
        }
    }

    record MoveDto(Seat seat, ActionDto action, boolean auto) {

        static MoveDto of(Recent.Move move) {
            return new MoveDto(move.seat(), ActionDto.of(move.action()), move.auto());
        }

        Recent.Move toMove() {
            return new Recent.Move(seat, action.toAction(), auto);
        }
    }

    /** Every {@link Action}, tagged by {@code type}; the fields a type does not use are {@code null}. */
    record ActionDto(ActionType type, Seat seat, Integer value, Suit trump, String card, Declaration declaration,
            Action.AutoPlay.Reason reason) {

        enum ActionType {
            BID, PASS, DOUBLE, REDOUBLE, PLAY_CARD, AUTO_PLAY
        }

        static ActionDto of(Action action) {
            return switch (action) {
                case Action.PlaceBid bid ->
                        new ActionDto(ActionType.BID, bid.seat(), bid.value(), bid.trump(), null, null, null);
                case Action.Pass pass -> new ActionDto(ActionType.PASS, pass.seat(), null, null, null, null, null);
                case Action.Double dbl -> new ActionDto(ActionType.DOUBLE, dbl.seat(), null, null, null, null, null);
                case Action.Redouble redouble ->
                        new ActionDto(ActionType.REDOUBLE, redouble.seat(), null, null, null, null, null);
                case Action.PlayCard play -> new ActionDto(ActionType.PLAY_CARD, play.seat(), null, null,
                        play.card().code(), play.declaration(), null);
                case Action.AutoPlay auto ->
                        new ActionDto(ActionType.AUTO_PLAY, auto.seat(), null, null, null, null, auto.reason());
            };
        }

        Action toAction() {
            return switch (type) {
                case BID -> new Action.PlaceBid(seat, value, trump);
                case PASS -> new Action.Pass(seat);
                case DOUBLE -> new Action.Double(seat);
                case REDOUBLE -> new Action.Redouble(seat);
                case PLAY_CARD -> new Action.PlayCard(seat, Card.parse(card), declaration);
                case AUTO_PLAY -> new Action.AutoPlay(seat, reason);
            };
        }
    }

    record DealResultDto(ContractDto contract, boolean made, DealResult.Line line, TeamResultDto ns,
            TeamResultDto ew) {

        static DealResultDto of(DealResult result) {
            return new DealResultDto(ContractDto.of(result.contract()), result.made(), result.line(),
                    TeamResultDto.of(result.ns()), TeamResultDto.of(result.ew()));
        }

        DealResult toResult() {
            return new DealResult(contract.toContract(), made, line, ns.toTeam(), ew.toTeam());
        }
    }

    record TeamResultDto(int cardPoints, int rounded, int belote, int points) {

        static TeamResultDto of(DealResult.TeamResult team) {
            return new TeamResultDto(team.cardPoints(), team.rounded(), team.belote(), team.points());
        }

        DealResult.TeamResult toTeam() {
            return new DealResult.TeamResult(cardPoints, rounded, belote, points);
        }
    }
}
