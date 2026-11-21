package belote.protocol;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;

/**
 * Protocol messages (AD-6): JSON objects discriminated by {@code type}. Every message here has a fixture in
 * {@code protocol/fixtures/}. Provisional seed; story 4 moves it to its layered package.
 */
public final class Messages {

    private Messages() {
    }

    public enum Seat { N, E, S, W }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
    @JsonSubTypes({
            @JsonSubTypes.Type(Hello.class),
            @JsonSubTypes.Type(Welcome.class),
            @JsonSubTypes.Type(Ping.class),
            @JsonSubTypes.Type(Rejected.class)
    })
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public sealed interface Message permits Hello, Welcome, Ping, Rejected {
    }

    /** Client to server, first message of every connection. {@code sessionToken} is absent on a first visit. */
    @JsonTypeName("hello")
    public record Hello(String pseudo, String sessionToken, List<Seat> watchSeats) implements Message {
    }

    /** Server to client answer to {@code hello}. */
    @JsonTypeName("welcome")
    public record Welcome(String sessionToken) implements Message {
    }

    /** Heartbeat, both directions (AD-9). */
    @JsonTypeName("ping")
    public record Ping() implements Message {
    }

    /** Refusal. {@code cmdId} is absent when the refused message carried none. */
    @JsonTypeName("rejected")
    public record Rejected(String cmdId, String code) implements Message {
    }

    public static String typeOf(Message message) {
        return message.getClass().getAnnotation(JsonTypeName.class).value();
    }
}
