package belote.adapters.ws;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class TracerWebSocketTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final String BASE64URL_TOKEN = "^[A-Za-z0-9_-]{43}$";

    @LocalServerPort
    private int port;

    private final BlockingQueue<String> received = new LinkedBlockingQueue<>();
    private WebSocketSession session;

    @BeforeEach
    void connect() throws Exception {
        session = new StandardWebSocketClient()
                .execute(new TextWebSocketHandler() {
                    @Override
                    protected void handleTextMessage(WebSocketSession s, TextMessage message) {
                        received.add(message.getPayload());
                    }
                }, "ws://localhost:" + port + "/ws")
                .get(5, TimeUnit.SECONDS);
    }

    @AfterEach
    void close() throws IOException {
        session.close();
    }

    @Test
    void helloWithoutTokenGetsWelcomeWithFreshToken() throws Exception {
        send(fixture("hello.json"));

        JsonNode welcome = next();
        assertThat(welcome.get("type").asString()).isEqualTo("welcome");
        assertThat(welcome.get("sessionToken").asString()).matches(BASE64URL_TOKEN);
        assertThat(fieldNames(welcome)).isEqualTo(fieldNames(MAPPER.readTree(fixture("welcome.json"))));
    }

    @Test
    void helloWithTokenGetsWelcomeEchoingIt() throws Exception {
        String hello = fixture("hello-with-token.json");
        String token = MAPPER.readTree(hello).get("sessionToken").asString();

        send(hello);

        assertThat(next()).isEqualTo(MAPPER.readTree(fixture("welcome.json")));
        assertThat(token).isEqualTo(MAPPER.readTree(fixture("welcome.json")).get("sessionToken").asString());
    }

    @Test
    void pingIsIgnored() throws Exception {
        send(fixture("ping.json"));
        send(fixture("hello.json"));

        assertThat(next().get("type").asString()).isEqualTo("welcome");
    }

    @Test
    void malformedMessageIsRejectedAndConnectionStaysOpen() throws Exception {
        send("not json at all");
        assertThat(next()).isEqualTo(MAPPER.readTree(fixture("rejected.json")));

        send("null");
        assertThat(next()).isEqualTo(MAPPER.readTree(fixture("rejected.json")));

        send("{\"type\":\"dance\"}");
        assertThat(next()).isEqualTo(MAPPER.readTree(fixture("rejected.json")));

        send(fixture("welcome.json"));
        assertThat(next()).isEqualTo(MAPPER.readTree(fixture("rejected.json")));

        assertThat(session.isOpen()).isTrue();
        send(fixture("hello.json"));
        assertThat(next().get("type").asString()).isEqualTo("welcome");
    }

    @Test
    void logsAreJsonAndNeverContainPseudoTokenOrPayload(CapturedOutput output) throws Exception {
        String hello = fixture("hello-with-token.json");
        JsonNode helloNode = MAPPER.readTree(hello);
        send(hello);
        next();
        send("{\"type\":\"dance\",\"secret\":\"payload-marker\"}");
        next();
        session.close();
        Thread.sleep(300);

        String logs = output.getOut();
        assertThat(logs).contains("hello accepted").contains("message rejected: BAD_MESSAGE");
        assertThat(logs).doesNotContain(helloNode.get("pseudo").asString())
                .doesNotContain(helloNode.get("sessionToken").asString())
                .doesNotContain("payload-marker");
        logs.lines().filter(line -> line.contains("TracerWebSocketHandler"))
                .forEach(line -> assertThat(line.strip()).startsWith("{").endsWith("}"));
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

    private void send(String json) throws IOException {
        session.sendMessage(new TextMessage(json));
    }

    private JsonNode next() throws InterruptedException {
        String payload = received.poll(5, TimeUnit.SECONDS);
        assertThat(payload).as("server reply").isNotNull();
        return MAPPER.readTree(payload);
    }

    private static java.util.Set<String> fieldNames(JsonNode node) {
        return new java.util.TreeSet<>(node.propertyNames());
    }

    private static String fixture(String name) throws IOException {
        return Files.readString(Path.of(System.getProperty("fixtures.dir", "../protocol/fixtures"), name));
    }
}
