package belote.adapters.ws;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import belote.adapters.ws.protocol.Messages;
import belote.adapters.ws.protocol.Messages.Hello;
import belote.adapters.ws.protocol.Messages.Message;
import belote.adapters.ws.protocol.Messages.Ping;
import belote.adapters.ws.protocol.Messages.Rejected;
import belote.adapters.ws.protocol.Messages.Welcome;
import belote.app.lobby.HelloReply;
import belote.app.lobby.LobbyActor;
import belote.app.lobby.LobbyMessage;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * The WebSocket adapter on {@code /ws} (AD-6, AD-9, AD-16). Every session is wrapped in a
 * {@link ConcurrentWebSocketSessionDecorator}, since the handler, the lobby and the presence sweep all send on it.
 * {@code hello} must come first ({@code ping} excepted) and only once; it is told to the {@link LobbyActor}, which
 * answers through {@link HelloReply}. A welcomed connection that closes or falls silent is reported to the lobby as
 * {@link LobbyMessage.ConnectionLost}, exactly once.
 *
 * <p>Logs carry only the opaque connection id: never a pseudo, a token or a payload (AD-7).
 */
public final class GameWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(GameWebSocketHandler.class);

    static final String BAD_MESSAGE = "BAD_MESSAGE";
    private static final int SEND_TIME_LIMIT_MS = 5_000;
    private static final int SEND_BUFFER_LIMIT_BYTES = 256 * 1024;

    private final ObjectMapper mapper;
    private final LobbyActor lobby;
    private final PresenceMonitor presence;
    private final Map<String, Connection> connections = new ConcurrentHashMap<>();

    public GameWebSocketHandler(ObjectMapper mapper, LobbyActor lobby, PresenceMonitor presence) {
        this.mapper = mapper;
        this.lobby = lobby;
        this.presence = presence;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        // AD-16: larger messages close the connection with 1009 (Tomcat resizes its buffer to the session limit).
        session.setTextMessageSizeLimit(WebSocketConfig.MAX_MESSAGE_CHARS);
        session.setBinaryMessageSizeLimit(WebSocketConfig.MAX_MESSAGE_CHARS);
        Connection connection = new Connection(session.getId(),
                new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS, SEND_BUFFER_LIMIT_BYTES));
        connections.put(connection.id, connection);
        presence.track(connection.id, () -> send(connection, new Ping()), () -> silent(connection));
        log.atInfo().addKeyValue("connId", connection.id).log("ws connection opened");
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        presence.forget(session.getId());
        Connection connection = connections.remove(session.getId());
        log.atInfo().addKeyValue("connId", session.getId()).addKeyValue("closeCode", status.getCode())
                .log("ws connection closed");
        if (connection != null) {
            connectionLost(connection);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage textMessage) {
        Connection connection = connections.get(session.getId());
        if (connection == null) {
            return;
        }
        presence.received(connection.id);
        Message message;
        try {
            message = mapper.readValue(textMessage.getPayload(), Message.class);
        } catch (JacksonException e) {
            // The exception message may quote the payload: only its class is logged.
            reject(connection, e.getClass().getSimpleName());
            return;
        }
        switch (message) {
            case null -> reject(connection, "null message");
            case Ping ignored -> {
                // Heartbeat (AD-9): any message counts as a sign of life, no reply required.
            }
            case Hello hello when hello.pseudo() != null && !hello.pseudo().isBlank() && hello.watchSeats() != null
                    && !hello.watchSeats().contains(null) -> onHello(connection, hello);
            default -> reject(connection, connection.isWelcomed() || message instanceof Hello
                    ? "unexpected " + Messages.typeOf(message) : "hello expected first");
        }
    }

    private void onHello(Connection connection, Hello hello) {
        if (!connection.beginHello()) {
            reject(connection, "second hello");
            return;
        }
        List<String> seats = hello.watchSeats().stream().map(Enum::name).toList();
        lobby.tell(new LobbyMessage.Hello(connection.id, hello.pseudo(), hello.sessionToken(), seats,
                new Reply(connection)));
    }

    /** Silent for {@code DISCONNECT_MS}: the lobby learns it first, then the server closes the connection. */
    private void silent(Connection connection) {
        log.atInfo().addKeyValue("connId", connection.id).log("ws connection silent");
        connectionLost(connection);
        try {
            connection.session.close(CloseStatus.SERVER_ERROR); // 1011
        } catch (IOException e) {
            log.atWarn().addKeyValue("connId", connection.id).addKeyValue("exceptionClass", e.getClass().getName())
                    .log("ws close failed");
        }
    }

    /** Reports a welcomed connection to the lobby as lost, at most once whatever the path (close or silence). */
    private void connectionLost(Connection connection) {
        String token = connection.closed();
        if (token != null) {
            lobby.tell(new LobbyMessage.ConnectionLost(token, connection.id));
        }
    }

    private void reject(Connection connection, String reason) {
        log.atWarn().addKeyValue("connId", connection.id).addKeyValue("reason", reason)
                .log("message rejected: BAD_MESSAGE");
        send(connection, new Rejected(null, BAD_MESSAGE));
    }

    private void send(Connection connection, Message message) {
        if (!connection.session.isOpen()) {
            return;
        }
        try {
            connection.session.sendMessage(new TextMessage(mapper.writeValueAsString(message)));
        } catch (IOException | RuntimeException e) {
            log.atWarn().addKeyValue("connId", connection.id).addKeyValue("exceptionClass", e.getClass().getName())
                    .log("ws send failed");
        }
    }

    /** {@link HelloReply} of one connection: called on the lobby's thread, sends through the decorator. */
    private final class Reply implements HelloReply {

        private final Connection connection;

        Reply(Connection connection) {
            this.connection = connection;
        }

        @Override
        public void welcome(String sessionToken) {
            if (connection.welcomed(sessionToken)) {
                send(connection, new Welcome(sessionToken));
                log.atInfo().addKeyValue("connId", connection.id).log("hello accepted");
            } else {
                // Closed while the hello was in flight: the lobby must still learn that this connection is gone.
                lobby.tell(new LobbyMessage.ConnectionLost(sessionToken, connection.id));
            }
        }

        @Override
        public void rejected(String code) {
            connection.helloRejected();
            log.atInfo().addKeyValue("connId", connection.id).addKeyValue("code", code).log("hello rejected");
            send(connection, new Rejected(null, code));
        }
    }

    /** Per-connection hello state. Touched by the handler, the lobby and the presence threads, hence synchronized. */
    private static final class Connection {

        private enum State { AWAITING_HELLO, HELLO_PENDING, WELCOMED }

        final String id;
        final WebSocketSession session;
        private State state = State.AWAITING_HELLO;
        private String token;
        private boolean gone;

        Connection(String id, WebSocketSession session) {
            this.id = id;
            this.session = session;
        }

        synchronized boolean beginHello() {
            if (state != State.AWAITING_HELLO) {
                return false;
            }
            state = State.HELLO_PENDING;
            return true;
        }

        synchronized boolean isWelcomed() {
            return state == State.WELCOMED;
        }

        /** Returns {@code false} if the connection is already gone, so the welcome must not be sent. */
        synchronized boolean welcomed(String sessionToken) {
            state = State.WELCOMED;
            token = sessionToken;
            return !gone;
        }

        synchronized void helloRejected() {
            if (state == State.HELLO_PENDING) {
                state = State.AWAITING_HELLO;
            }
        }

        /** Marks the connection gone. Returns the token owed to the lobby as ConnectionLost, at most once. */
        synchronized String closed() {
            if (gone) {
                return null;
            }
            gone = true;
            return token;
        }
    }
}
