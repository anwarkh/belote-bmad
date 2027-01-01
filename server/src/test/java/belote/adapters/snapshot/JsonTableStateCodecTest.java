package belote.adapters.snapshot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import belote.app.table.Pause;
import belote.app.table.SeatState;
import belote.app.table.TableState;
import belote.domain.Action;
import belote.domain.Decision;
import belote.domain.Engine;
import belote.domain.GameState;
import belote.domain.Phase;
import belote.domain.PlayerView;
import belote.domain.Rng;
import belote.domain.Seat;

class JsonTableStateCodecTest {

    private static final long SEED = 42L;

    private final JsonTableStateCodec codec = new JsonTableStateCodec();

    private static final List<SeatState> SEATED = List.of(
            new SeatState("token-N", "Camille", true, 0),
            new SeatState("token-E", "Dominique", true, 2),
            new SeatState("token-S", "Élise \"S\"", true, 3),
            new SeatState("token-W", "Wû", true, 1));

    @Test
    void schemaVersionIsOne() {
        assertThat(codec.schemaVersion()).isEqualTo(1);
    }

    @Test
    void aTableBeforeTheGameRoundTrips() {
        assertRoundTrip(new TableState(Optional.empty(), List.of(SeatState.EMPTY, SeatState.EMPTY, SeatState.EMPTY,
                SeatState.EMPTY), Optional.empty(), 0));
        assertRoundTrip(new TableState(Optional.empty(), List.of(new SeatState("token-N", "Camille", true, 0),
                SeatState.EMPTY, new SeatState("token-S", "Dominique", false, 0), SeatState.EMPTY),
                Optional.empty(), 7));
    }

    @Test
    void aTableMidBiddingWithADoubleRoundTrips() {
        GameState game = Engine.newGame(SEED);
        assertRoundTrip(table(game, Optional.empty()));
        Seat first = game.toAct().iterator().next();
        PlayerView view = Engine.viewFor(game, first);
        Action bid = view.legalActions().stream().filter(Action.PlaceBid.class::isInstance).findFirst()
                .orElseThrow();
        game = apply(game, bid);
        assertRoundTrip(table(game, Optional.empty()));
        game = apply(game, new Action.Double(first.next()));
        assertThat(game.doubler()).contains(first.next());
        assertThat(game.toAct()).hasSizeGreaterThan(1);
        assertRoundTrip(table(game, Optional.empty()));
    }

    @Test
    void everyStateOfAWholeGameRoundTripsMidTrickDuringBothPausesAndAtGameOver() {
        GameState game = Engine.newGame(SEED);
        boolean midTrick = false;
        boolean paused = false;
        boolean belote = false;
        boolean auto = false;
        int states = 0;
        for (int moves = 0; game.phase() != Phase.GAME_OVER; moves++) {
            assertThat(moves).isLessThan(10_000);
            if (game.phase() == Phase.DEAL_OVER) {
                assertRoundTrip(table(game, Optional.of(Pause.TRICK)));
                assertRoundTrip(table(game, Optional.of(Pause.DEAL_SCORE)));
                assertThat(game.recent().dealResult()).isPresent();
                paused = true;
                game = Engine.nextDeal(game, Rng.of(game.dealSeed(), game.rngCounter())).state();
            } else {
                game = apply(game, nextMove(game));
            }
            assertRoundTrip(table(game, Optional.empty()));
            states++;
            midTrick |= game.currentTrick().isPresent();
            belote |= game.recent().belote().isPresent();
            auto |= game.recent().lastMove().map(m -> m.auto()).orElse(false);
        }
        assertRoundTrip(table(game, Optional.of(Pause.TRICK)));
        assertRoundTrip(table(game, Optional.of(Pause.DEAL_SCORE)));
        assertRoundTrip(table(game, Optional.empty()));
        assertThat(game.winner()).isPresent();
        assertThat(states).isGreaterThan(100);
        assertThat(midTrick).as("a state mid-trick").isTrue();
        assertThat(paused).as("a played-out deal").isTrue();
        assertThat(auto).as("an auto-played move").isTrue();
        assertThat(belote).as("a belote declared").isTrue();
    }

    @Test
    void cardsAreEncodedAsTheirCodes() {
        GameState game = Engine.newGame(SEED);
        String payload = codec.encode(table(game, Optional.empty()));
        for (var card : game.hand(Seat.N)) {
            assertThat(payload).contains("\"" + card.code() + "\"");
        }
        assertThat(payload).doesNotContain("\"rank\"").doesNotContain("\"suit\"");
    }

    @Test
    void aPayloadThatIsNotAStateIsRefusedWithoutQuotingIt() {
        GameState game = Engine.newGame(SEED);
        String encoded = codec.encode(table(game, Optional.empty()));
        String card = "\"" + game.hand(Seat.N).getFirst().code() + "\"";
        for (String code : List.of("secretcard", "XQ")) {
            String bad = encoded.replaceFirst(card, "\"" + code + "\"");
            assertThat(bad).contains(code);
            assertThatThrownBy(() -> codec.decode(bad)).as(bad).isInstanceOf(IllegalArgumentException.class)
                    .satisfies(e -> assertThat(String.valueOf(e.getMessage())).doesNotContain(code));
        }
        for (String bad : List.of("", "not json token-N", "{}", "null",
                encoded.replace("\"version\":", "\"secret-extra\":1,\"version\":"),
                encoded.replace("\"phase\":\"BIDDING\"", "\"phase\":\"secret-phase\""),
                encoded.replace("\"phase\":\"BIDDING\"", "\"phase\":\"GAME_OVER\""))) {
            assertThatThrownBy(() -> codec.decode(bad)).as(bad).isInstanceOf(IllegalArgumentException.class)
                    .satisfies(e -> assertThat(String.valueOf(e.getMessage())).doesNotContain("token-N")
                            .doesNotContain("secret"));
        }
    }

    @Test
    void theTestFlagRoundTrips() {
        TableState test = TableState.forTest();
        assertRoundTrip(test);
        assertThat(codec.decode(codec.encode(test)).test()).isTrue();
        GameState game = Engine.newGame(7L);
        assertRoundTrip(new TableState(Optional.of(game), SEATED, Optional.empty(), 12, true));
        assertThat(codec.decode(codec.encode(table(game, Optional.empty()))).test()).isFalse();
    }

    private void assertRoundTrip(TableState state) {
        String payload = codec.encode(state);
        assertThat(codec.decode(payload)).isEqualTo(state);
        assertThat(codec.encode(codec.decode(payload))).isEqualTo(payload);
    }

    private static TableState table(GameState game, Optional<Pause> pause) {
        return new TableState(Optional.of(game), SEATED, pause, 12);
    }

    /**
     * The first speaker of a deal bids its first legal bid and the others pass; in play, North declares whatever its
     * first legal action declares, the others are played for by the engine (an auto-played move).
     */
    private static Action nextMove(GameState game) {
        Optional<Seat> forced = Engine.forcedSeat(game);
        if (forced.isPresent()) {
            return new Action.AutoPlay(forced.get(), Action.AutoPlay.Reason.FORCED);
        }
        Seat seat = game.toAct().iterator().next();
        PlayerView view = Engine.viewFor(game, seat);
        if (game.phase() == Phase.BIDDING) {
            return game.bids().isEmpty()
                    ? view.legalActions().stream().filter(Action.PlaceBid.class::isInstance).findFirst()
                            .orElseThrow()
                    : new Action.Pass(seat);
        }
        if (seat == Seat.N) {
            List<Action> declaring = new ArrayList<>(view.legalActions().stream()
                    .filter(a -> a instanceof Action.PlayCard play
                            && play.declaration() != belote.domain.Declaration.NONE)
                    .toList());
            return declaring.isEmpty() ? view.legalActions().getFirst() : declaring.getFirst();
        }
        return new Action.AutoPlay(seat, Action.AutoPlay.Reason.TIMEOUT);
    }

    private static GameState apply(GameState game, Action action) {
        Decision decision = Engine.decide(game, action, Rng.of(game.dealSeed(), game.rngCounter()));
        assertThat(decision).as("%s", action).isInstanceOf(Decision.Accepted.class);
        return ((Decision.Accepted) decision).state();
    }
}
