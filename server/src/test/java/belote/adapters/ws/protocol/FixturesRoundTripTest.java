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

import belote.adapters.ws.protocol.Messages.Hello;
import belote.adapters.ws.protocol.Messages.Message;
import belote.adapters.ws.protocol.Messages.Ping;
import belote.adapters.ws.protocol.Messages.Rejected;
import belote.adapters.ws.protocol.Messages.Welcome;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** Every fixture in {@code protocol/fixtures/} parses into its record and serialises back to equal JSON. */
class FixturesRoundTripTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    private static final Map<String, Class<? extends Message>> EXPECTED = Map.of(
            "hello.json", Hello.class,
            "hello-with-token.json", Hello.class,
            "welcome.json", Welcome.class,
            "ping.json", Ping.class,
            "rejected.json", Rejected.class,
            "rejected-pseudo-taken.json", Rejected.class);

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
}
