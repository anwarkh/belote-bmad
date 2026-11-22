package belote.adapters.ws;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import belote.app.Clock;
import belote.app.lobby.LobbyActor;
import tools.jackson.databind.ObjectMapper;

/**
 * Raw WebSocket (no STOMP) on {@code /ws} (AD-6, AD-16). The {@link OriginInterceptor} decides the handshake, so
 * Spring's own origin check is opened up. Messages over {@link #MAX_MESSAGE_CHARS} close the connection (1009): the
 * limit is set on each session by {@link GameWebSocketHandler}, not through a {@code ServletServerContainerFactoryBean},
 * which fails in a mock servlet context (MockMvc tests) where no WebSocket container exists.
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    /** AD-16: messages over 4 KB are refused. */
    public static final int MAX_MESSAGE_CHARS = 4_096;

    private final ObjectMapper mapper;
    private final LobbyActor lobby;
    private final Clock clock;
    private final String publicHost;

    public WebSocketConfig(ObjectMapper mapper, LobbyActor lobby, Clock clock,
            @Value("${belote.public-host}") String publicHost) {
        this.mapper = mapper;
        this.lobby = lobby;
        this.clock = clock;
        this.publicHost = publicHost;
    }

    @Bean(initMethod = "start", destroyMethod = "close")
    public PresenceMonitor presenceMonitor() {
        return new PresenceMonitor(clock);
    }

    @Bean
    public GameWebSocketHandler gameWebSocketHandler() {
        return new GameWebSocketHandler(mapper, lobby, presenceMonitor());
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(gameWebSocketHandler(), "/ws")
                .addInterceptors(new OriginInterceptor(publicHost))
                .setAllowedOriginPatterns("*");
    }
}
