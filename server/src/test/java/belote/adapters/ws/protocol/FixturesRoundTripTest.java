package belote.adapters.ws.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import belote.adapters.ws.protocol.Messages.ChangeSeat;
import belote.adapters.ws.protocol.Messages.CreateTable;
import belote.adapters.ws.protocol.Messages.DoubleBid;
import belote.adapters.ws.protocol.Messages.Hello;
import belote.adapters.ws.protocol.Messages.LeaveTable;
import belote.adapters.ws.protocol.Messages.Message;
import belote.adapters.ws.protocol.Messages.OpenTable;
import belote.adapters.ws.protocol.Messages.Pass;
import belote.adapters.ws.protocol.Messages.Ping;
import belote.adapters.ws.protocol.Messages.PlaceBid;
import belote.adapters.ws.protocol.Messages.PlayCard;
import belote.adapters.ws.protocol.Messages.RedoubleBid;
import belote.adapters.ws.protocol.Messages.Rejected;
import belote.adapters.ws.protocol.Messages.SetReady;
import belote.adapters.ws.protocol.Messages.TableCreated;
import belote.adapters.ws.protocol.Messages.TableExit;
import belote.adapters.ws.protocol.Messages.TableView;
import belote.adapters.ws.protocol.Messages.TakeSeat;
import belote.adapters.ws.protocol.Messages.Welcome;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** Every fixture in {@code protocol/fixtures/} parses into its record and serialises back to equal JSON. */
class FixturesRoundTripTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    private static final Map<String, Class<? extends Message>> EXPECTED = Map.ofEntries(
            Map.entry("hello.json", Hello.class),
            Map.entry("hello-with-token.json", Hello.class),
            Map.entry("welcome.json", Welcome.class),
            Map.entry("welcome-seated.json", Welcome.class),
            Map.entry("ping.json", Ping.class),
            Map.entry("rejected.json", Rejected.class),
            Map.entry("rejected-pseudo-taken.json", Rejected.class),
            Map.entry("create-table.json", CreateTable.class),
            Map.entry("create-table-test.json", CreateTable.class),
            Map.entry("table-created.json", TableCreated.class),
            Map.entry("open-table.json", OpenTable.class),
            Map.entry("take-seat.json", TakeSeat.class),
            Map.entry("set-ready.json", SetReady.class),
            Map.entry("place-bid.json", PlaceBid.class),
            Map.entry("pass.json", Pass.class),
            Map.entry("play-card.json", PlayCard.class),
            Map.entry("play-card-belote.json", PlayCard.class),
            Map.entry("double.json", DoubleBid.class),
            Map.entry("redouble.json", RedoubleBid.class),
            Map.entry("table-view-watcher.json", TableView.class),
            Map.entry("table-view-bidding.json", TableView.class),
            Map.entry("table-view-playing.json", TableView.class),
            Map.entry("table-view-pause-trick.json", TableView.class),
            Map.entry("table-view-pause-deal-score.json", TableView.class),
            Map.entry("table-view-game-over.json", TableView.class),
            Map.entry("table-view-auto-played.json", TableView.class),
            Map.entry("table-view-double-offered.json", TableView.class),
            Map.entry("table-view-doubled.json", TableView.class),
            Map.entry("table-view-belote.json", TableView.class),
            Map.entry("table-view-rebelote.json", TableView.class),
            Map.entry("table-view-test.json", TableView.class),
            Map.entry("rejected-unknown-table.json", Rejected.class),
            Map.entry("rejected-seat-taken.json", Rejected.class),
            Map.entry("rejected-already-seated.json", Rejected.class),
            Map.entry("rejected-not-your-seat.json", Rejected.class),
            Map.entry("rejected-game-started.json", Rejected.class),
            Map.entry("rejected-no-game.json", Rejected.class),
            Map.entry("rejected-not-your-turn.json", Rejected.class),
            Map.entry("rejected-illegal-bid.json", Rejected.class),
            Map.entry("rejected-illegal-card.json", Rejected.class),
            Map.entry("rejected-illegal-declaration.json", Rejected.class),
            Map.entry("rejected-wrong-phase.json", Rejected.class),
            Map.entry("rejected-paused.json", Rejected.class),
            Map.entry("rejected-game-over.json", Rejected.class),
            Map.entry("change-seat.json", ChangeSeat.class),
            Map.entry("leave-table.json", LeaveTable.class),
            Map.entry("table-exit-left.json", TableExit.class),
            Map.entry("table-exit-closed.json", TableExit.class),
            Map.entry("table-exit-cancelled.json", TableExit.class),
            Map.entry("rejected-table-full.json", Rejected.class));

    /** Field names that would leak hidden information (AD-6): other hands, the seed, the Rng state. */
    private static final List<String> HIDDEN_FIELDS = List.of("hands", "seed", "dealSeed", "rngCounter", "tricks");

    static Path fixturesDir() {
        return Path.of(System.getProperty("fixtures.dir", "../protocol/fixtures"));
    }

    static Stream<Path> fixtures() throws IOException {
        List<Path> files;
        try (Stream<Path> listing = Files.list(fixturesDir())) {
            files = listing.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        assertThat(files).as("fixtures in %s", fixturesDir().toAbsolutePath()).isNotEmpty();
        return files.stream();
    }

    @Test
    void everyFixtureIsMappedToARecord() throws IOException {
        List<String> names = fixtures().map(p -> p.getFileName().toString()).toList();
        assertThat(names).containsExactlyInAnyOrderElementsOf(EXPECTED.keySet());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    void fixtureRoundTrips(Path fixture) throws IOException {
        String json = Files.readString(fixture);

        Message message = MAPPER.readValue(json, Message.class);
        assertThat(message).isInstanceOf(EXPECTED.get(fixture.getFileName().toString()));

        JsonNode expected = MAPPER.readTree(json);
        JsonNode actual = MAPPER.readTree(MAPPER.writeValueAsString(message));
        assertThat(actual).isEqualTo(expected);
    }

    /**
     * AD-6: a seat's view holds only that seat's hand (at most 8 cards, no other hand, no seed); a watcher's view has
     * neither {@code seat} nor {@code game}.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    void tableViewsHoldOnlyTheirSeatsHand(Path fixture) throws IOException {
        JsonNode view = MAPPER.readTree(Files.readString(fixture));
        if (!"tableView".equals(view.get("type").asString())) {
            return;
        }
        assertThat(view.has("game")).as("game iff seat").isEqualTo(view.has("seat"));
        for (String hidden : HIDDEN_FIELDS) {
            assertThat(view.findValues(hidden)).as(hidden).isEmpty();
        }
        assertThat(view.findValues("hand")).hasSizeLessThanOrEqualTo(1);
        if (view.has("game")) {
            assertThat(view.get("game").get("hand").size()).isLessThanOrEqualTo(8);
        }
    }

    /**
     * AD-5: a seat's game carries remaining turn times only, for exactly the seats in {@code toAct}, and none when
     * {@code toAct} is empty. One fixture shows an auto-played last move.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    void turnTimesCoverExactlyTheSeatsToAct(Path fixture) throws IOException {
        JsonNode view = MAPPER.readTree(Files.readString(fixture));
        if (!view.has("game")) {
            return;
        }
        JsonNode game = view.get("game");
        List<String> toAct = game.get("toAct").valueStream().map(JsonNode::asString).sorted().toList();
        if (toAct.isEmpty()) {
            assertThat(game.has("turnRemainingMs")).isFalse();
            return;
        }
        JsonNode remaining = game.get("turnRemainingMs");
        assertThat(remaining.propertyNames().stream().sorted().toList()).isEqualTo(toAct);
        remaining.values().forEach(ms -> assertThat(ms.isIntegralNumber() && ms.asLong() >= 0).isTrue());
    }

    /**
     * AD-5: the two display pauses after the eighth trick come in a {@code DEAL_OVER} or {@code GAME_OVER} game,
     * with no seat to act and no turn time; the game that is over after them carries no pause.
     */
    @Test
    void thePausesFollowTheEighthTrickWithoutTurnTimes() throws IOException {
        for (Map.Entry<String, String> entry : Map.of("table-view-pause-trick.json", "trick",
                "table-view-pause-deal-score.json", "dealScore").entrySet()) {
            JsonNode game = MAPPER.readTree(Files.readString(fixturesDir().resolve(entry.getKey()))).get("game");
            assertThat(game.get("pause").asString()).isEqualTo(entry.getValue());
            assertThat(game.get("phase").asString()).isIn("DEAL_OVER", "GAME_OVER");
            assertThat(game.get("toAct").isEmpty()).isTrue();
            assertThat(game.has("turnRemainingMs")).isFalse();
            assertThat(game.get("recent").has("dealResult")).isTrue();
        }
        JsonNode over = MAPPER.readTree(Files.readString(fixturesDir().resolve("table-view-game-over.json")))
                .get("game");
        assertThat(over.get("phase").asString()).isEqualTo("GAME_OVER");
        assertThat(over.has("pause")).isFalse();
        assertThat(over.get("score").get("ns").asInt()).isGreaterThanOrEqualTo(1000);
    }

    @Test
    void oneFixtureShowsAnAutoPlayedMove() throws IOException {
        JsonNode view = MAPPER.readTree(Files.readString(fixturesDir().resolve("table-view-auto-played.json")));
        assertThat(view.get("game").get("recent").get("lastMove").get("auto").asBoolean()).isTrue();
    }

    /** Retro A12: every seat's game carries {@code declarations}, {@code []} when none; declarations are public. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    void everyGameCarriesTheDeclarationsOfTheDeal(Path fixture) throws IOException {
        JsonNode view = MAPPER.readTree(Files.readString(fixture));
        if (!view.has("game")) {
            return;
        }
        assertThat(view.get("game").get("declarations").isArray()).isTrue();
    }

    @Test
    void aCardPlayedWithoutDeclarationCarriesNone() throws IOException {
        PlayCard plain = (PlayCard) MAPPER.readValue(Files.readString(fixturesDir().resolve("play-card.json")),
                Message.class);
        assertThat(plain.declaration()).isNull();
        PlayCard belote = (PlayCard) MAPPER.readValue(
                Files.readString(fixturesDir().resolve("play-card-belote.json")), Message.class);
        assertThat(belote.declaration()).isEqualTo(TableViews.DeclarationKind.BELOTE);
    }

    @Test
    void aTableExitNamesItsReason() throws IOException {
        for (Map.Entry<String, Messages.ExitReason> entry : Map.of("table-exit-left.json", Messages.ExitReason.LEFT,
                "table-exit-closed.json", Messages.ExitReason.CLOSED,
                "table-exit-cancelled.json", Messages.ExitReason.CANCELLED).entrySet()) {
            TableExit exit = (TableExit) MAPPER.readValue(Files.readString(fixturesDir().resolve(entry.getKey())),
                    Message.class);
            assertThat(exit.reason()).isEqualTo(entry.getValue());
        }
    }
}
