package belote.adapters.ws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import belote.app.Timing;
import belote.app.lobby.SessionTokens;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The real WebSocket adapter over a random port. The lobby lives as long as the Spring context, which the test
 * methods share, so every test uses pseudos of its own.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class GameWebSocketTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE64URL_TOKEN = "^[A-Za-z0-9_-]{43}$";

    @LocalServerPort
    private int port;

    private final List<Client> clients = new ArrayList<>();

    @AfterEach
    void closeAll() throws IOException {
        for (Client client : clients) {
            if (client.session.isOpen()) {
                client.session.close();
            }
        }
    }

    @Test
    void helloWithoutTokenGetsWelcomeWithFreshToken() throws Exception {
        Client client = connect();
        client.send(hello("hello.json", uniquePseudo()));

        JsonNode welcome = client.next();
        assertThat(welcome.get("type").asString()).isEqualTo("welcome");
        assertThat(welcome.get("sessionToken").asString()).matches(BASE64URL_TOKEN);
        assertThat(fieldNames(welcome)).isEqualTo(fieldNames(MAPPER.readTree(fixture("welcome.json"))));
    }

    @Test
    void helloWithUnknownTokenAndFreePseudoRecreatesTheSessionWithThatToken() throws Exception {
        // A fresh token, so it is unknown to the lobby whatever other tests ran before in this context.
        String unknownToken = SessionTokens.newToken();
        Client client = connect();
        client.send(hello("hello-with-token.json", uniquePseudo(), unknownToken));

        JsonNode welcome = client.next();
        assertThat(welcome.get("sessionToken").asString()).isEqualTo(unknownToken);
        assertThat(fieldNames(welcome)).isEqualTo(fieldNames(MAPPER.readTree(fixture("welcome.json"))));
    }

    @Test
    void pseudoHeldByAnotherSessionIsRejectedAndTheConnectionStaysOpen() throws Exception {
        String pseudo = uniquePseudo();
        Client first = connect();
        first.send(hello("hello.json", pseudo));
        assertThat(first.next().get("type").asString()).isEqualTo("welcome");

        Client second = connect();
        second.send(hello("hello.json", "  " + pseudo.toUpperCase() + " "));
        assertThat(second.next()).isEqualTo(MAPPER.readTree(fixture("rejected-pseudo-taken.json")));

        assertThat(second.session.isOpen()).isTrue();
        second.send(hello("hello.json", uniquePseudo()));
        assertThat(second.next().get("type").asString()).isEqualTo("welcome");
    }

    @Test
    void secondTabOfASessionGetsTheSameTokenAndClosingOneKeepsThePseudo() throws Exception {
        String pseudo = uniquePseudo();
        Client first = connect();
        first.send(hello("hello.json", pseudo));
        String token = first.next().get("sessionToken").asString();

        Client second = connect();
        second.send(hello("hello.json", "someone else", token));
        assertThat(second.next().get("sessionToken").asString()).isEqualTo(token);

        first.session.close();
        assertThat(first.closed.get(5, TimeUnit.SECONDS)).isNotNull();

        Client third = connect();
        third.send(hello("hello.json", pseudo));
        assertThat(third.next()).isEqualTo(MAPPER.readTree(fixture("rejected-pseudo-taken.json")));
    }

    @Test
    void closedSessionKeepsItsPseudoAndIsRestoredByItsToken(CapturedOutput output) throws Exception {
        String pseudo = uniquePseudo();
        Client first = connect();
        first.send(hello("hello.json", pseudo));
        String token = first.next().get("sessionToken").asString();
        int lostBefore = count(output, "ConnectionLost");
        first.session.close();
        first.closed.get(5, TimeUnit.SECONDS);
        awaitLogCount(output, "ConnectionLost", lostBefore + 1);

        Client second = connect();
        second.send(hello("hello.json", pseudo));
        assertThat(second.next()).isEqualTo(MAPPER.readTree(fixture("rejected-pseudo-taken.json")));
        second.send(hello("hello.json", pseudo, token));
        int restoredBefore = count(output, "ConnectionRestored");
        assertThat(second.next().get("sessionToken").asString()).isEqualTo(token);
        awaitLogCount(output, "ConnectionRestored", restoredBefore + 1);
    }

    @Test
    void onlyPingMayComeBeforeHelloAndHelloComesOnce() throws Exception {
        Client client = connect();
        JsonNode badMessage = MAPPER.readTree(fixture("rejected.json"));

        client.send(fixture("ping.json"));
        client.send(fixture("welcome.json"));
        assertThat(client.next()).isEqualTo(badMessage);
        client.send(hello("hello.json", "   "));
        assertThat(client.next()).isEqualTo(badMessage);

        client.send(hello("hello.json", uniquePseudo()));
        assertThat(client.next().get("type").asString()).isEqualTo("welcome");

        client.send(hello("hello.json", uniquePseudo()));
        assertThat(client.next()).isEqualTo(badMessage);
        assertThat(client.session.isOpen()).isTrue();
    }

    @Test
    void malformedMessageIsRejectedAndConnectionStaysOpen() throws Exception {
        Client client = connect();
        JsonNode badMessage = MAPPER.readTree(fixture("rejected.json"));

        for (String raw : List.of("not json at all", "null", "{\"type\":\"dance\"}",
                "{\"type\":\"hello\",\"watchSeats\":[]}", "{\"type\":\"hello\",\"pseudo\":\"x\"}")) {
            client.send(raw);
            assertThat(client.next()).as(raw).isEqualTo(badMessage);
        }

        assertThat(client.session.isOpen()).isTrue();
        client.send(hello("hello.json", uniquePseudo()));
        assertThat(client.next().get("type").asString()).isEqualTo("welcome");
    }

    @Test
    void serverSendsPingEverySecond() throws Exception {
        Client client = connect();
        String ping = client.received.poll(Timing.HEARTBEAT_MS * 3, TimeUnit.MILLISECONDS);
        assertThat(ping).isNotNull();
        assertThat(MAPPER.readTree(ping)).isEqualTo(MAPPER.readTree(fixture("ping.json")));
    }

    @Test
    void silentConnectionIsClosedByTheServer(CapturedOutput output) throws Exception {
        Client client = connect();
        client.send(hello("hello.json", uniquePseudo()));
        client.next();
        int silentBefore = count(output, "ws connection silent");
        int lostBefore = count(output, "ConnectionLost");

        CloseStatus status = client.closed.get(Timing.DISCONNECT_MS + 3_000, TimeUnit.MILLISECONDS);
        assertThat(status.getCode()).isEqualTo(1011);
        awaitLogCount(output, "ws connection silent", silentBefore + 1);
        awaitLogCount(output, "ConnectionLost", lostBefore + 1);
    }

    @Test
    void foreignOrMissingOriginIsRefusedWith403() {
        assertThat(handshakeStatus("http://evil.example")).isEqualTo(403);
        assertThat(handshakeStatus("http://localhost.evil.example:" + port)).isEqualTo(403);
        assertThat(handshakeStatus(null)).isEqualTo(403);
    }

    @Test
    void publicHostOriginIsAcceptedWhateverTheSchemeOrPort() throws Exception {
        for (String origin : List.of("https://localhost", "http://LOCALHOST:5173")) {
            Client client = connect(origin);
            client.send(hello("hello.json", uniquePseudo()));
            assertThat(client.next().get("type").asString()).isEqualTo("welcome");
        }
    }

    @Test
    void messageOverFourKilobytesClosesTheConnectionWith1009() throws Exception {
        Client client = connect();
        client.send("x".repeat(WebSocketConfig.MAX_MESSAGE_CHARS));
        assertThat(client.next()).isEqualTo(MAPPER.readTree(fixture("rejected.json")));

        client.send("x".repeat(WebSocketConfig.MAX_MESSAGE_CHARS + 1));
        assertThat(client.closed.get(5, TimeUnit.SECONDS).getCode()).isEqualTo(1009);
    }

    @Test
    void logsAreJsonAndNeverContainPseudoTokenOrPayload(CapturedOutput output) throws Exception {
        String pseudo = uniquePseudo();
        Client client = connect();
        String hello = hello("hello-with-token.json", pseudo);
        String token = MAPPER.readTree(hello).get("sessionToken").asString();
        client.send(hello);
        client.next();
        Client fresh = connect();
        String freshPseudo = uniquePseudo();
        fresh.send(hello("hello.json", freshPseudo));
        String freshToken = fresh.next().get("sessionToken").asString();
        String takenPseudo = freshPseudo.toLowerCase();
        Client other = connect();
        other.send(hello("hello.json", takenPseudo));
        assertThat(other.next()).isEqualTo(MAPPER.readTree(fixture("rejected-pseudo-taken.json")));
        client.send("{\"type\":\"dance\",\"secret\":\"payload-marker\"}");
        client.next();
        int lostBefore = count(output, "ConnectionLost");
        client.session.close();
        fresh.session.close();
        awaitLogCount(output, "ConnectionLost", lostBefore + 2);
        Thread.sleep(200);

        String logs = output.getOut();
        assertThat(logs).contains("hello accepted").contains("hello rejected").contains("session created")
                .contains("message rejected: BAD_MESSAGE");
        for (String secret : List.of(pseudo, takenPseudo, freshPseudo, token, freshToken, "payload-marker")) {
            assertThat(logs).doesNotContain(secret);
        }
        logs.lines().filter(line -> line.contains("GameWebSocketHandler") || line.contains("LobbyActor"))
                .forEach(line -> assertThat(line.strip()).startsWith("{").endsWith("}"));
    }

    @Test
    void fourConnectionsCreateOpenSitGetReadyAndPlayADealThroughItsPausesToTheNextDeal() throws Exception {
        List<String> seats = List.of("N", "E", "S", "W");
        List<Client> players = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Client player = connect();
            player.keepAlive = true; // the deal and its pauses outlast DISCONNECT_MS
            player.send(hello("hello.json", uniquePseudo()));
            assertThat(player.next().get("type").asString()).isEqualTo("welcome");
            players.add(player);
        }
        Client creator = players.getFirst();
        creator.send(command("create-table.json", null, null));
        JsonNode created = creator.next();
        assertThat(fieldNames(created)).isEqualTo(fieldNames(MAPPER.readTree(fixture("table-created.json"))));
        String tableId = created.get("tableId").asString();

        for (Client player : players) {
            player.send(command("open-table.json", tableId, null));
            JsonNode view = player.next();
            assertThat(view.get("type").asString()).isEqualTo("tableView");
            // The creator is seated at N from birth (entry 6); the others watch.
            if (player == creator) {
                assertThat(view.get("seat").asString()).isEqualTo("N");
            } else {
                assertThat(view.has("seat")).isFalse();
            }
            assertThat(view.has("game")).isFalse();
        }
        for (int i = 1; i < 4; i++) {
            players.get(i).send(command("take-seat.json", tableId, seats.get(i)));
            List<JsonNode> views = nextViews(players);
            assertThat(views.get(i).get("seat").asString()).isEqualTo(seats.get(i));
        }
        players.getFirst().send(command("take-seat.json", tableId, "E"));
        assertThat(players.getFirst().next())
                .isEqualTo(rejected("rejected-already-seated.json", "c-3").put("tableId", tableId));

        List<JsonNode> views = List.of();
        for (int i = 0; i < 4; i++) {
            players.get(i).send(command("set-ready.json", tableId, seats.get(i)));
            views = nextViews(players);
        }
        Set<String> dealt = new HashSet<>();
        for (JsonNode view : views) {
            assertThat(view.get("game").get("phase").asString()).isEqualTo("BIDDING");
            view.get("game").get("hand").forEach(card -> dealt.add(card.asString()));
        }
        assertThat(dealt).as("four disjoint hands of 8").hasSize(32);

        boolean bidPlaced = false;
        boolean doubled = false;
        boolean redoubled = false;
        int declared = 0;
        boolean declarationRefused = false;
        int moves = 0;
        int autoMoves = 0;
        while (!"DEAL_OVER".equals(views.getFirst().get("game").get("phase").asString())) {
            assertThat(moves++).isLessThan(100);
            String toAct = views.getFirst().get("game").get("toAct").get(0).asString();
            for (JsonNode view : views) {
                long remaining = view.get("game").get("turnRemainingMs").get(toAct).asLong();
                assertThat(remaining).isBetween(0L, Timing.TURN_MS);
            }
            int actor = seats.indexOf(toAct);
            JsonNode legal = views.get(actor).get("game").get("legalActions");
            if (legal.size() == 1) {
                // A single legal action is played by the table at once (FR-20): take its views as they come. A lone
                // trump king or queen that may be declared comes twice, plain and declared, so it is never single.
                views = nextViews(players);
                for (JsonNode view : views) {
                    JsonNode last = view.get("game").get("recent").get("lastMove");
                    assertThat(last.get("seat").asString()).isEqualTo(toAct);
                    assertThat(last.get("auto").asBoolean()).isTrue();
                }
                autoMoves++;
                continue;
            }
            // The first bid is doubled, then redoubled, all over the wire; a card offered declared is played declared.
            JsonNode action = null;
            for (JsonNode candidate : legal) {
                String kind = candidate.get("kind").asString();
                if (kind.equals("double") || kind.equals("redouble") || candidate.has("declaration")) {
                    action = candidate;
                    break;
                }
            }
            for (JsonNode candidate : legal) {
                String kind = candidate.get("kind").asString();
                if (action == null && (kind.equals("playCard") || kind.equals(bidPlaced ? "pass" : "bid"))) {
                    action = candidate;
                }
            }
            assertThat(action).as("an action among %s", legal).isNotNull();
            String kind = action.get("kind").asString();
            ObjectNode play = (ObjectNode) MAPPER.readTree(switch (kind) {
                case "bid" -> fixture("place-bid.json");
                case "pass" -> fixture("pass.json");
                case "double" -> fixture("double.json");
                case "redouble" -> fixture("redouble.json");
                default -> fixture("play-card.json");
            });
            play.put("tableId", tableId).put("seat", seats.get(actor)).put("cmdId", "m-" + moves);
            if (action.has("value")) {
                play.put("value", action.get("value").asInt()).put("trump", action.get("trump").asString());
            }
            if (action.has("card")) {
                play.put("card", action.get("card").asString());
                if (!declarationRefused) {
                    assertDeclarationRefusals(players.get(actor), play, legal);
                    declarationRefused = true;
                }
                if (action.has("declaration")) {
                    play.put("declaration", action.get("declaration").asString());
                }
            }
            bidPlaced |= kind.equals("bid");
            players.get(actor).send(MAPPER.writeValueAsString(play));
            views = nextViews(players);
            JsonNode lastMove = views.getFirst().get("game").get("recent").get("lastMove");
            assertThat(lastMove.get("auto").asBoolean()).isFalse();
            assertThat(lastMove.get("action")).as("the move the server applied").isEqualTo(action);
            for (JsonNode view : views) {
                JsonNode game = view.get("game");
                if (kind.equals("double")) {
                    assertThat(game.get("doubler").asString()).isEqualTo(toAct);
                    assertThat(game.get("toAct").size()).as("both doubled seats").isEqualTo(2);
                } else if (kind.equals("redouble")) {
                    assertThat(game.get("phase").asString()).as("a redouble ends the bidding").isEqualTo("PLAYING");
                    assertThat(game.get("contract").get("level").asString()).isEqualTo("REDOUBLED");
                } else if (action.has("declaration")) {
                    JsonNode last = game.get("declarations").get(declared);
                    assertThat(last.get("seat").asString()).isEqualTo(toAct);
                    assertThat(last.get("declaration")).isEqualTo(action.get("declaration"));
                }
            }
            doubled |= kind.equals("double");
            redoubled |= kind.equals("redouble");
            declared += action.has("declaration") ? 1 : 0;
        }

        assertThat(declarationRefused).isTrue();
        assertThat(doubled).as("the first bid doubled over the wire").isTrue();
        assertThat(redoubled).as("then redoubled over the wire").isTrue();
        // A declared card depends on the deal (a trump king and queen in one hand); when there was one, it was checked.
        for (JsonNode view : views) {
            assertThat(view.get("game").get("declarations").size()).isEqualTo(declared);
        }
        assertThat(autoMoves).as("at least the last trick goes out on its own").isGreaterThanOrEqualTo(3);
        JsonNode score = views.getFirst().get("game").get("score");
        String dealer = views.getFirst().get("game").get("dealer").asString();
        for (JsonNode view : views) {
            assertThat(view.get("game").get("score")).isEqualTo(score);
            assertThat(view.get("game").get("recent").has("dealResult")).isTrue();
            assertThat(view.get("game").get("recent").get("lastTrick").get("plays").size()).isEqualTo(4);
            assertThat(view.get("game").get("pause").asString()).isEqualTo("trick");
            assertThat(view.get("game").has("turnRemainingMs")).as("no chrono in a pause").isFalse();
        }
        players.get(1).send(command("pass.json", tableId, "E"));
        assertThat(players.get(1).next()).isEqualTo(rejected("rejected-paused.json", "c-6"));

        long version = views.getFirst().get("version").asLong();
        views = nextViews(players, Timing.TRICK_DISPLAY_MS + 3_000);
        for (JsonNode view : views) {
            assertThat(view.get("version").asLong()).isEqualTo(version + 1);
            assertThat(view.get("game").get("pause").asString()).isEqualTo("dealScore");
            assertThat(view.get("game").get("phase").asString()).isEqualTo("DEAL_OVER");
        }
        views = nextViews(players, Timing.DEAL_SCORE_DISPLAY_MS + 3_000);
        String newDealer = seats.get((seats.indexOf(dealer) + 3) % 4); // N -> W -> S -> E
        String firstSpeaker = seats.get((seats.indexOf(newDealer) + 3) % 4);
        for (JsonNode view : views) {
            JsonNode game = view.get("game");
            assertThat(view.get("version").asLong()).isEqualTo(version + 2);
            assertThat(game.has("pause")).isFalse();
            assertThat(game.get("phase").asString()).isEqualTo("BIDDING");
            assertThat(game.get("dealer").asString()).isEqualTo(newDealer);
            assertThat(game.get("score")).isEqualTo(score);
            assertThat(game.get("hand").size()).isEqualTo(8);
            assertThat(game.get("turnRemainingMs").get(firstSpeaker).asLong()).isBetween(0L, Timing.TURN_MS);
        }
    }

    @Test
    void playersChangeSeatAndLeaveAndTheLastOneClosesTheTable() throws Exception {
        List<Client> players = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Client player = connect();
            player.send(hello("hello.json", uniquePseudo()));
            assertThat(player.next().get("type").asString()).isEqualTo("welcome");
            players.add(player);
        }
        Client creator = players.get(0);
        Client mover = players.get(1);
        Client watcher = players.get(2);
        creator.send(command("create-table.json", null, null));
        String tableId = creator.next().get("tableId").asString();
        for (Client player : players) {
            player.send(command("open-table.json", tableId, null));
            player.next();
        }
        mover.send(command("take-seat.json", tableId, "S"));
        nextViews(players);
        mover.send(command("set-ready.json", tableId, "S"));
        nextViews(players);

        // A seated creator cannot create another table.
        creator.send(command("create-table.json", null, null));
        assertThat(creator.next())
                .isEqualTo(rejected("rejected-already-seated.json", "c-1").put("tableId", tableId));

        ObjectNode change = (ObjectNode) MAPPER.readTree(command("change-seat.json", tableId, "S"));
        change.put("to", "E");
        mover.send(MAPPER.writeValueAsString(change));
        List<JsonNode> views = nextViews(players);
        assertThat(views.get(1).get("seat").asString()).isEqualTo("E");
        JsonNode east = views.get(2).get("seats").get(1);
        assertThat(east.get("ready").asBoolean()).as("a move clears Prêt").isFalse();
        assertThat(views.get(2).get("seats").get(2).has("pseudo")).isFalse();
        mover.send(MAPPER.writeValueAsString(change.put("cmdId", "c-9").put("seat", "E").put("to", "N")));
        assertThat(mover.next()).isEqualTo(rejected("rejected-seat-taken.json", "c-9"));

        mover.send(command("leave-table.json", tableId, "E"));
        assertThat(mover.next()).isEqualTo(((ObjectNode) MAPPER.readTree(fixture("table-exit-left.json")))
                .put("tableId", tableId));
        assertThat(nextViews(List.of(creator, watcher)).getFirst().get("seats").get(1).has("pseudo")).isFalse();

        creator.send(command("leave-table.json", tableId, "N"));
        assertThat(creator.next()).isEqualTo(((ObjectNode) MAPPER.readTree(fixture("table-exit-left.json")))
                .put("tableId", tableId));
        assertThat(watcher.next()).isEqualTo(((ObjectNode) MAPPER.readTree(fixture("table-exit-closed.json")))
                .put("tableId", tableId));

        // Reopening the link is refused: by the registry once the lobby removed the table, by the closed table before.
        watcher.send(command("open-table.json", tableId, null));
        assertThat(watcher.next()).isEqualTo(rejected("rejected-unknown-table.json", "c-2"));
        // The leavers are free again.
        mover.send(command("create-table.json", null, null));
        assertThat(mover.next().get("type").asString()).isEqualTo("tableCreated");
    }

    /**
     * Entry 7: a seated session whose connection closes mid-deal comes back on a new connection with its token. Its
     * {@code welcome} names its table, and its {@code openTable} brings back its seat at the current version, with
     * the same hand as before, the same state as the other seats, which get nothing new.
     */
    @Test
    void aSeatReconnectingMidDealGetsBackItsSeatHandAndTheCurrentState() throws Exception {
        List<String> seats = List.of("N", "E", "S", "W");
        List<Client> players = new ArrayList<>();
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Client player = connect();
            player.keepAlive = true;
            player.send(hello("hello.json", uniquePseudo()));
            JsonNode welcome = player.next();
            assertThat(welcome.has("tableId")).as("a free session is named no table").isFalse();
            tokens.add(welcome.get("sessionToken").asString());
            players.add(player);
        }
        players.getFirst().send(command("create-table.json", null, null));
        String tableId = players.getFirst().next().get("tableId").asString();
        for (Client player : players) {
            player.send(command("open-table.json", tableId, null));
            player.next();
        }
        for (int i = 1; i < 4; i++) {
            players.get(i).send(command("take-seat.json", tableId, seats.get(i)));
            nextViews(players);
        }
        List<JsonNode> views = List.of();
        for (int i = 0; i < 4; i++) {
            players.get(i).send(command("set-ready.json", tableId, seats.get(i)));
            views = nextViews(players);
        }

        // Mid-deal: one bid, passes until the play, then one card on the table.
        boolean bidPlaced = false;
        boolean cardPlayed = false;
        int moves = 0;
        while (!cardPlayed) {
            assertThat(moves++).isLessThan(20);
            String toAct = views.getFirst().get("game").get("toAct").get(0).asString();
            int actor = seats.indexOf(toAct);
            JsonNode legal = views.get(actor).get("game").get("legalActions");
            if (legal.size() == 1) {
                views = nextViews(players); // played by the table at once
                continue;
            }
            String wanted = "PLAYING".equals(views.getFirst().get("game").get("phase").asString()) ? "playCard"
                    : bidPlaced ? "pass" : "bid";
            JsonNode action = null;
            for (JsonNode candidate : legal) {
                if (action == null && candidate.get("kind").asString().equals(wanted)
                        && !candidate.has("declaration")) {
                    action = candidate;
                }
            }
            assertThat(action).as("a %s among %s", wanted, legal).isNotNull();
            ObjectNode play = (ObjectNode) MAPPER.readTree(fixture(switch (wanted) {
                case "bid" -> "place-bid.json";
                case "pass" -> "pass.json";
                default -> "play-card.json";
            }));
            play.put("tableId", tableId).put("seat", toAct).put("cmdId", "m-" + moves);
            if (action.has("value")) {
                play.put("value", action.get("value").asInt()).put("trump", action.get("trump").asString());
            }
            if (action.has("card")) {
                play.put("card", action.get("card").asString());
            }
            players.get(actor).send(MAPPER.writeValueAsString(play));
            views = nextViews(players);
            bidPlaced |= wanted.equals("bid");
            cardPlayed = wanted.equals("playCard");
        }
        // Forced cards that follow are played by the table at once: wait until a seat has a choice.
        while (true) {
            String toAct = views.getFirst().get("game").get("toAct").get(0).asString();
            if (views.get(seats.indexOf(toAct)).get("game").get("legalActions").size() > 1) {
                break;
            }
            views = nextViews(players);
        }
        assertThat(views.getFirst().get("game").get("currentTrick").get("plays").size()).isPositive();

        int south = 2;
        JsonNode before = views.get(south);
        players.get(south).session.close();
        players.get(south).closed.get(5, TimeUnit.SECONDS);

        Client back = connect();
        back.keepAlive = true;
        back.send(hello("hello-with-token.json", uniquePseudo(), tokens.get(south)));
        JsonNode welcome = back.next();
        assertThat(welcome).isEqualTo(((ObjectNode) MAPPER.readTree(fixture("welcome-seated.json")))
                .put("sessionToken", tokens.get(south)).put("tableId", tableId));
        back.send(command("open-table.json", tableId, null));
        JsonNode view = back.next();

        assertThat(view.get("type").asString()).isEqualTo("tableView");
        assertThat(view.get("seat").asString()).isEqualTo("S");
        assertThat(view.get("game").get("hand")).as("the same hand").isEqualTo(before.get("game").get("hand"));
        for (int i = 0; i < 4; i++) {
            JsonNode other = views.get(i);
            assertThat(view.get("version")).isEqualTo(other.get("version"));
            assertThat(view.get("seats")).isEqualTo(other.get("seats"));
            assertThat(view.get("game").get("currentTrick")).isEqualTo(other.get("game").get("currentTrick"));
            assertThat(view.get("game").get("toAct")).isEqualTo(other.get("game").get("toAct"));
        }
        for (int i = 0; i < 4; i++) {
            if (i != south) {
                assertThat(players.get(i).next(300)).as("seat %s sees nothing new", seats.get(i)).isNull();
            }
        }

        // Seated, it may not create a table: the refusal names its table.
        back.send(command("create-table.json", null, null));
        assertThat(back.next()).isEqualTo(rejected("rejected-already-seated.json", "c-1").put("tableId", tableId));
    }

    @Test
    void aFifthSessionOpeningAFullTableIsRefused() throws Exception {
        List<Client> players = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            Client player = connect();
            player.send(hello("hello.json", uniquePseudo()));
            player.next();
            players.add(player);
        }
        players.getFirst().send(command("create-table.json", null, null));
        String tableId = players.getFirst().next().get("tableId").asString();
        List<String> seats = List.of("N", "E", "S", "W");
        // The creator, seated at N, does not open the table yet: it gets no view until it does.
        for (int i = 1; i < 4; i++) {
            players.get(i).send(command("open-table.json", tableId, null));
            players.get(i).next();
            players.get(i).send(command("take-seat.json", tableId, seats.get(i)));
            assertThat(players.get(i).next().get("seat").asString()).isEqualTo(seats.get(i));
        }

        players.get(4).send(command("open-table.json", tableId, null));
        assertThat(players.get(4).next()).isEqualTo(rejected("rejected-table-full.json", "c-2"));
        players.getFirst().send(command("open-table.json", tableId, null));
        assertThat(players.getFirst().next().get("seat").asString()).as("one's own full table").isEqualTo("N");

        // Once W leaves, the refused connection sits there: its takeSeat watches the table again and gets its views.
        players.get(3).send(command("leave-table.json", tableId, "W"));
        assertThat(players.get(3).next().get("type").asString()).isEqualTo("tableExit");
        players.get(4).send(command("take-seat.json", tableId, "W"));
        assertThat(players.get(4).next().has("seat")).as("the watcher view of its new watch").isFalse();
        assertThat(players.get(4).next().get("seat").asString()).isEqualTo("W");

        // A leaver's connection forgot the table on its exit: taking a seat there again watches it anew.
        players.get(2).send(command("leave-table.json", tableId, "S"));
        JsonNode exit = players.get(2).next();
        while (exit.get("type").asString().equals("tableView")) {
            exit = players.get(2).next(); // the views of W leaving and of the fifth sitting come first
        }
        assertThat(exit.get("type").asString()).isEqualTo("tableExit");
        players.get(2).send(command("take-seat.json", tableId, "S"));
        assertThat(players.get(2).next().has("seat")).as("the watcher view of its new watch").isFalse();
        assertThat(players.get(2).next().get("seat").asString()).isEqualTo("S");
    }

    @Test
    void tableCommandsNeedAWelcomeAndAKnownTable() throws Exception {
        Client client = connect();
        client.send(command("open-table.json", "nope", null));
        assertThat(client.next()).isEqualTo(MAPPER.readTree(fixture("rejected.json")));

        client.send(hello("hello.json", uniquePseudo()));
        client.next();
        client.send(command("open-table.json", "nope", null));
        assertThat(client.next()).isEqualTo(rejected("rejected-unknown-table.json", "c-2"));
        client.send(command("set-ready.json", "nope", "S"));
        assertThat(client.next()).isEqualTo(rejected("rejected-unknown-table.json", "c-4"));
        client.send("{\"type\":\"playCard\",\"cmdId\":\"x\",\"tableId\":\"t\",\"seat\":\"S\",\"card\":\"ZZ\"}");
        assertThat(client.next()).isEqualTo(MAPPER.readTree(fixture("rejected.json")));
        client.send(command("play-card-belote.json", "nope", null).replace("BELOTE", "FOO"));
        assertThat(client.next()).isEqualTo(MAPPER.readTree(fixture("rejected.json")));
        client.send(command("play-card-belote.json", "nope", null));
        assertThat(client.next()).isEqualTo(rejected("rejected-unknown-table.json", "c-10"));
        client.send(command("double.json", "nope", null));
        assertThat(client.next()).isEqualTo(rejected("rejected-unknown-table.json", "c-8"));
        client.send(command("redouble.json", "nope", null));
        assertThat(client.next()).isEqualTo(rejected("rejected-unknown-table.json", "c-9"));
        client.send(command("leave-table.json", "nope", null));
        assertThat(client.next()).isEqualTo(rejected("rejected-unknown-table.json", "c-5"));
        client.send(command("change-seat.json", "nope", null));
        assertThat(client.next()).isEqualTo(rejected("rejected-unknown-table.json", "c-4"));
        client.send(command("change-seat.json", "nope", null).replace(",\"to\":\"E\"", ""));
        assertThat(client.next()).as("changeSeat without to").isEqualTo(MAPPER.readTree(fixture("rejected.json")));
    }

    /**
     * Retro A8: the legal card {@code play} sent with a declaration not offered with it is refused
     * {@code ILLEGAL_DECLARATION}, with its {@code cmdId}; an unknown declaration is {@code BAD_MESSAGE}, without one.
     * Neither changes anything: no view follows.
     */
    private static void assertDeclarationRefusals(Client player, ObjectNode play, JsonNode legal) throws Exception {
        String card = play.get("card").asString();
        String declaration = "BELOTE";
        for (JsonNode candidate : legal) {
            if (candidate.has("card") && candidate.get("card").asString().equals(card)
                    && "BELOTE".equals(candidate.path("declaration").asString(null))) {
                declaration = "REBELOTE";
            }
        }
        ObjectNode declared = play.deepCopy().put("declaration", declaration).put("cmdId", "d-1");
        player.send(MAPPER.writeValueAsString(declared));
        assertThat(player.next()).isEqualTo(rejected("rejected-illegal-declaration.json", "d-1"));
        player.send(MAPPER.writeValueAsString(play.deepCopy().put("declaration", "FOO").put("cmdId", "d-2")));
        assertThat(player.next()).isEqualTo(MAPPER.readTree(fixture("rejected.json")));
    }

    /**
     * Entry 9: a test table, created with {@code test: true}, lets its seated session take more seats; each of its
     * views carries {@code test}. A connection whose hello names seats gets the views of the held seats among them,
     * and the watcher view while the session holds none of them: before E is taken, and once E is freed.
     */
    @Test
    void aTestTableIsPlayedFromSeveralTabsEachFollowingItsSeat() throws Exception {
        String pseudo = uniquePseudo();
        Client all = connect();
        all.send(hello("hello.json", pseudo));
        String token = all.next().get("sessionToken").asString();
        all.send(command("create-table-test.json", null, null));
        String tableId = all.next().get("tableId").asString();
        all.send(command("open-table.json", tableId, null));
        JsonNode first = all.next();
        assertThat(first.get("seat").asString()).isEqualTo("N");
        assertThat(first.get("test").asBoolean()).isTrue();

        // A tab that follows E only: hello with watchSeats [E].
        Client east = connect();
        ObjectNode eastHello = (ObjectNode) MAPPER.readTree(hello("hello-with-token.json", pseudo, token));
        eastHello.putArray("watchSeats").add("E");
        east.send(MAPPER.writeValueAsString(eastHello));
        assertThat(east.next().get("tableId").asString()).isEqualTo(tableId);
        east.send(command("open-table.json", tableId, null));
        JsonNode before = east.next();
        assertThat(before.has("seat")).as("the watcher view while E is not held").isFalse();
        assertThat(before.get("test").asBoolean()).isTrue();
        assertThat(east.next(300)).as("N's view is not E's").isNull();

        all.send(command("take-seat.json", tableId, "E"));
        assertThat(all.next().get("seat").asString()).isEqualTo("N");
        JsonNode eastView = all.next();
        assertThat(eastView.get("seat").asString()).isEqualTo("E");
        assertThat(eastView.get("seats").get(1).get("pseudo").asString()).isEqualTo(pseudo);
        JsonNode followed = east.next();
        assertThat(followed.get("seat").asString()).isEqualTo("E");
        assertThat(followed.get("test").asBoolean()).isTrue();
        assertThat(east.next(300)).as("only E's view").isNull();

        // E freed: the session stays at the table, and the E tab is told through the watcher view.
        all.send(command("leave-table.json", tableId, "E"));
        assertThat(all.next().get("seat").asString()).isEqualTo("N");
        assertThat(all.next(300)).as("no exit: N is still held").isNull();
        JsonNode freed = east.next();
        assertThat(freed.has("seat")).isFalse();
        assertThat(freed.get("seats").get(1).has("pseudo")).isFalse();
        all.send(command("take-seat.json", tableId, "E"));
        assertThat(all.next().get("seat").asString()).isEqualTo("N");
        assertThat(all.next().get("seat").asString()).isEqualTo("E");
        assertThat(east.next().get("seat").asString()).isEqualTo("E");

        // Elsewhere, still one table per session.
        all.send(command("create-table.json", null, null));
        assertThat(all.next()).isEqualTo(rejected("rejected-already-seated.json", "c-1").put("tableId", tableId));

        // A real table's views carry no test field.
        Client other = connect();
        other.send(hello("hello.json", uniquePseudo()));
        other.next();
        other.send(command("create-table.json", null, null));
        String realId = other.next().get("tableId").asString();
        other.send(command("open-table.json", realId, null));
        assertThat(other.next().has("test")).isFalse();
    }

    /** The next tableView of each client, in order; none may leak another hand or a seed (AD-6). */
    private static List<JsonNode> nextViews(List<Client> clients) throws InterruptedException {
        return nextViews(clients, 5_000);
    }

    /** {@link #nextViews(List)}, each awaited up to {@code timeoutMs}. */
    private static List<JsonNode> nextViews(List<Client> clients, long timeoutMs) throws InterruptedException {
        List<JsonNode> views = new ArrayList<>();
        for (Client client : clients) {
            JsonNode view = client.next(timeoutMs);
            assertThat(view).as("server view").isNotNull();
            assertThat(view.get("type").asString()).as("view").isEqualTo("tableView");
            assertThat(view.findValues("seed")).isEmpty();
            assertThat(view.findValues("hands")).isEmpty();
            views.add(view);
        }
        return views;
    }

    /** A fixture command with its table and seat replaced; {@code null} keeps the fixture's value. */
    private static String command(String fixture, String tableId, String seat) throws IOException {
        ObjectNode node = (ObjectNode) MAPPER.readTree(fixture(fixture));
        if (tableId != null) {
            node.put("tableId", tableId);
        }
        if (seat != null) {
            node.put("seat", seat);
        }
        return MAPPER.writeValueAsString(node);
    }

    private static ObjectNode rejected(String fixture, String cmdId) throws IOException {
        ObjectNode node = (ObjectNode) MAPPER.readTree(fixture(fixture));
        node.put("cmdId", cmdId);
        return node;
    }

    @Test
    void rootServesIndexHtmlOverRealHttp() throws Exception {
        // "/" goes through the Boot welcome-page forward, which MockMvc does not follow.
        try (HttpClient http = HttpClient.newHttpClient()) {
            HttpResponse<String> response = http.send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).contains("<div id=\"root\"></div>");
        }
    }

    private Client connect() throws Exception {
        return connect("http://localhost:" + port);
    }

    private Client connect(String origin) throws Exception {
        Client client = new Client();
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.add("Origin", origin);
        client.session = new StandardWebSocketClient()
                .execute(client.handler, headers, URI.create("ws://localhost:" + port + "/ws"))
                .get(5, TimeUnit.SECONDS);
        clients.add(client);
        return client;
    }

    /** Handshake status with java.net.http, which sends no Origin unless asked. */
    private int handshakeStatus(String origin) {
        try (HttpClient http = HttpClient.newHttpClient()) {
            WebSocket.Builder builder = http.newWebSocketBuilder();
            if (origin != null) {
                builder.header("Origin", origin);
            }
            CompletableFuture<WebSocket> future = builder.buildAsync(URI.create("ws://localhost:" + port + "/ws"),
                    new WebSocket.Listener() { });
            assertThatThrownBy(future::join).isInstanceOf(CompletionException.class)
                    .hasCauseInstanceOf(WebSocketHandshakeException.class);
            WebSocketHandshakeException refused = (WebSocketHandshakeException) future.handle((ws, e) -> e)
                    .join().getCause();
            return refused.getResponse().statusCode();
        }
    }

    /** Waits until {@code text} appears at least {@code expected} times: a count taken before the action. */
    private static void awaitLogCount(CapturedOutput output, String text, int expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (count(output, text) < expected && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        assertThat(count(output, text)).as("occurrences of %s", text).isGreaterThanOrEqualTo(expected);
    }

    private static int count(CapturedOutput output, String text) {
        return (int) output.getOut().lines().filter(line -> line.contains(text)).count();
    }

    private static String uniquePseudo() {
        return "P" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    /** A fixture hello with its pseudo replaced, so tests sharing the lobby do not collide. */
    private static String hello(String fixture, String pseudo) throws IOException {
        ObjectNode node = (ObjectNode) MAPPER.readTree(fixture(fixture));
        node.put("pseudo", pseudo);
        return MAPPER.writeValueAsString(node);
    }

    private static String hello(String fixture, String pseudo, String token) throws IOException {
        ObjectNode node = (ObjectNode) MAPPER.readTree(hello(fixture, pseudo));
        node.put("sessionToken", token);
        return MAPPER.writeValueAsString(node);
    }

    private static Set<String> fieldNames(JsonNode node) {
        return new TreeSet<>(node.propertyNames());
    }

    private static String fixture(String name) throws IOException {
        return Files.readString(Path.of(System.getProperty("fixtures.dir", "../protocol/fixtures"), name));
    }

    /**
     * One test connection. {@link #next()} skips the server's heartbeat pings. With {@link #keepAlive}, each server
     * ping is answered with a ping, as the real client's heartbeat does (AD-9), so a long wait does not close it.
     */
    private static final class Client {

        final BlockingQueue<String> received = new LinkedBlockingQueue<>();
        final CompletableFuture<CloseStatus> closed = new CompletableFuture<>();
        volatile boolean keepAlive;
        final TextWebSocketHandler handler = new TextWebSocketHandler() {
            @Override
            protected void handleTextMessage(WebSocketSession s, TextMessage message) throws IOException {
                if (keepAlive && "ping".equals(MAPPER.readTree(message.getPayload()).path("type").asString())) {
                    send("{\"type\":\"ping\"}");
                }
                received.add(message.getPayload());
            }

            @Override
            public void afterConnectionClosed(WebSocketSession s, CloseStatus status) {
                closed.complete(status);
            }
        };
        WebSocketSession session;

        synchronized void send(String json) throws IOException {
            session.sendMessage(new TextMessage(json));
        }

        JsonNode next() throws InterruptedException {
            JsonNode node = next(5_000);
            assertThat(node).as("server reply").isNotNull();
            return node;
        }

        /** The next message other than a ping within {@code timeoutMs}, or {@code null}. */
        JsonNode next(long timeoutMs) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
            while (true) {
                String payload = received.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
                if (payload == null) {
                    return null;
                }
                JsonNode node = MAPPER.readTree(payload);
                if (!"ping".equals(node.path("type").asString())) {
                    return node;
                }
            }
        }
    }
}
