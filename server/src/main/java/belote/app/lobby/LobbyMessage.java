package belote.app.lobby;

import java.util.List;
import java.util.Objects;

import belote.app.TimerToken;

/** Messages of the {@link LobbyActor}. */
public sealed interface LobbyMessage {

    /** Timer types armed by the lobby (AD-5). */
    enum Timer { SESSION_EXPIRY }

    /**
     * A connection presents itself. {@code sessionToken} is {@code null} on a first visit. {@code watchSeats} are the
     * seat codes the connection follows (AD-13); the lobby only carries them until tables exist (epic 3).
     */
    record Hello(String connId, String pseudo, String sessionToken, List<String> watchSeats, HelloReply reply)
            implements LobbyMessage {

        public Hello {
            Objects.requireNonNull(connId, "connId");
            Objects.requireNonNull(pseudo, "pseudo");
            watchSeats = List.copyOf(watchSeats);
            Objects.requireNonNull(reply, "reply");
        }
    }

    /** A welcomed connection is gone: closed, or silent for {@code DISCONNECT_MS} (AD-9). */
    record ConnectionLost(String sessionToken, String connId) implements LobbyMessage {

        public ConnectionLost {
            Objects.requireNonNull(sessionToken, "sessionToken");
            Objects.requireNonNull(connId, "connId");
        }
    }

    /** The expiry timer of a session fired. Ignored unless {@code timer} still matches the session's version. */
    record SessionExpired(String sessionToken, TimerToken<Timer> timer) implements LobbyMessage {

        public SessionExpired {
            Objects.requireNonNull(sessionToken, "sessionToken");
            Objects.requireNonNull(timer, "timer");
        }
    }
}
