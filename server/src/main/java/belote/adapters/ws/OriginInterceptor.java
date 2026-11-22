package belote.adapters.ws;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

/**
 * Network boundary (AD-16): the handshake is refused with 403 unless its {@code Origin} header is present and its
 * host is {@code PUBLIC_HOST} (case-insensitive; scheme and port are not compared, so the dev server on another
 * port of the same host passes). The robots' exemption comes with epic 5.
 */
public final class OriginInterceptor implements HandshakeInterceptor {

    private static final Logger log = LoggerFactory.getLogger(OriginInterceptor.class);

    private final String publicHost;

    public OriginInterceptor(String publicHost) {
        this.publicHost = Objects.requireNonNull(publicHost, "publicHost").strip().toLowerCase(Locale.ROOT);
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
            Map<String, Object> attributes) {
        if (isAllowed(request.getHeaders().getFirst(HttpHeaders.ORIGIN))) {
            return true;
        }
        // The Origin value is not logged: it is client-supplied text.
        log.atWarn().log("ws handshake refused: foreign or missing Origin");
        response.setStatusCode(HttpStatus.FORBIDDEN);
        return false;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
            Exception exception) {
    }

    boolean isAllowed(String origin) {
        if (origin == null) {
            return false;
        }
        try {
            String host = new URI(origin.strip()).getHost();
            return host != null && host.toLowerCase(Locale.ROOT).equals(publicHost);
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
