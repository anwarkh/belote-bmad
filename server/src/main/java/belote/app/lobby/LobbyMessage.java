package belote.app.lobby;

import java.util.List;
import java.util.Objects;

import belote.app.TimerToken;
import belote.app.table.TableViewSink;
import belote.domain.Seat;

/** Messages of the {@link LobbyActor}. */
public sealed interface LobbyMessage {

    /** Timer types armed by the lobby (AD-5). */
    enum Timer { SESSION_EXPIRY }

    /** A connection presents itself. {@code sessionToken} is {@code null} on a first visit. */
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

    /**
     * Session {@code sessionToken} creates a table (AD-8) and sits at N: the lobby starts its actor and publishes it.
     * A session already seated or reserved at a table is refused {@code ALREADY_SEATED}. {@code test} creates a test
     * table (FR-42), for good.
     */
    record CreateTable(String cmdId, String sessionToken, boolean test, CreateTableReply reply)
            implements LobbyMessage {

        public CreateTable {
            Objects.requireNonNull(cmdId, "cmdId");
            Objects.requireNonNull(sessionToken, "sessionToken");
            Objects.requireNonNull(reply, "reply");
        }
    }

    /**
     * Session {@code sessionToken} asks for {@code seat} at {@code tableId}. Every
     * arrival goes through the lobby (AD-8): it reserves the session for the table, then the table confirms or
     * refuses, and a refusal releases the reservation ({@link SeatReleased}). Refusals go to {@code sink}.
     */
    record TakeSeat(String cmdId, String sessionToken, String tableId, Seat seat, TableViewSink sink)
            implements LobbyMessage {

        public TakeSeat {
            Objects.requireNonNull(cmdId, "cmdId");
            Objects.requireNonNull(sessionToken, "sessionToken");
            Objects.requireNonNull(tableId, "tableId");
            Objects.requireNonNull(seat, "seat");
            Objects.requireNonNull(sink, "sink");
        }
    }

    /**
     * Sent by a table that refused a {@link TakeSeat}, or whose seated session left before the game: the lobby
     * releases the session, which may then sit at another table.
     */
    record SeatReleased(String sessionToken, String tableId) implements LobbyMessage {

        public SeatReleased {
            Objects.requireNonNull(sessionToken, "sessionToken");
            Objects.requireNonNull(tableId, "tableId");
        }
    }

    /**
     * Sent by a table each time it binds a seat to {@code sessionToken} (entry 9): the lobby records the session at
     * {@code tableId} again when it holds no table, so a {@link SeatReleased} handled after that bind (a refused or
     * left seat of the same table) cannot make it forget a seated session (AD-8).
     */
    record SeatTaken(String sessionToken, String tableId) implements LobbyMessage {

        public SeatTaken {
            Objects.requireNonNull(sessionToken, "sessionToken");
            Objects.requireNonNull(tableId, "tableId");
        }
    }

    /** Sent by a table whose last seated player left: the lobby removes it from the registry and stops its actor. */
    record TableClosed(String tableId) implements LobbyMessage {

        public TableClosed {
            Objects.requireNonNull(tableId, "tableId");
        }
    }
}
