package belote.adapters.ws;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import belote.adapters.ws.protocol.Messages;
import belote.adapters.ws.protocol.Messages.Hello;
import belote.adapters.ws.protocol.Messages.Message;
import belote.adapters.ws.protocol.Messages.Ping;
import belote.adapters.ws.protocol.Messages.Rejected;
import belote.adapters.ws.protocol.Messages.Welcome;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Provisional, stateless handler for the tracer bullet: {@code hello} gets {@code welcome}, {@code ping} is
 * ignored, anything else gets {@code rejected BAD_MESSAGE}. Story 5 replaces it with the real WebSocket adapter.
 * Logs carry only the opaque connection id: never a pseudo, a token or a payload (AD-7).
 */
@Component
public class TracerWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(TracerWebSocketHandler.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ObjectMapper mapper;

    public TracerWebSocketHandler(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        log.atInfo().addKeyValue("connId", session.getId()).log("ws connection opened");
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        log.atInfo().addKeyValue("connId", session.getId()).addKeyValue("closeCode", status.getCode())
                .log("ws connection closed");
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage textMessage) throws IOException {
        Message message;
        try {
            message = mapper.readValue(textMessage.getPayload(), Message.class);
        } catch (JacksonException e) {
            // The exception message may quote the payload: only its class is logged.
            reject(session, e.getClass().getSimpleName());
            return;
        }
        switch (message) {
            case null -> reject(session, "null message");
            case Hello hello when hello.pseudo() != null && hello.watchSeats() != null -> {
                boolean tokenProvided = hello.sessionToken() != null;
                String token = tokenProvided ? hello.sessionToken() : newSessionToken();
                send(session, new Welcome(token));
                log.atInfo().addKeyValue("connId", session.getId()).addKeyValue("tokenProvided", tokenProvided)
                        .log("hello accepted");
            }
            case Ping ignored -> {
                // Heartbeat (AD-9): no reply required.
            }
            default -> reject(session, "unexpected " + Messages.typeOf(message));
        }
    }

    private void reject(WebSocketSession session, String reason) throws IOException {
        log.atWarn().addKeyValue("connId", session.getId()).addKeyValue("reason", reason)
                .log("message rejected: BAD_MESSAGE");
        send(session, new Rejected(null, "BAD_MESSAGE"));
    }

    private void send(WebSocketSession session, Message message) throws IOException {
        session.sendMessage(new TextMessage(mapper.writeValueAsString(message)));
    }

    static String newSessionToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
