package belote.app.table;

import java.util.Objects;

import belote.domain.Action;
import belote.domain.Seat;

/** Messages of a {@link TableActor}. Commands carry the sender's {@link TableViewSink} for their refusal. */
public sealed interface TableMessage {

    /** Connection {@code connId} of session {@code sessionToken} follows the table: it gets a view on each change. */
    record Watch(String connId, String sessionToken, TableViewSink sink) implements TableMessage {
        public Watch {
            Objects.requireNonNull(connId, "connId");
            Objects.requireNonNull(sessionToken, "sessionToken");
            Objects.requireNonNull(sink, "sink");
        }
    }

    /** Connection {@code connId} no longer follows the table (closed, silent, or watching another table). */
    record Unwatch(String connId) implements TableMessage {
        public Unwatch {
            Objects.requireNonNull(connId, "connId");
        }
    }

    /**
     * Sent by the lobby once it has reserved the session for this table (AD-8). The table confirms by seating the
     * session, or refuses and runs {@code onRefused} so the lobby releases its reservation, before answering the sender. Once
     * seated, the connection is a watcher if it was not one.
     */
    record TakeSeat(String cmdId, String sessionToken, String pseudo, Seat seat, String connId, TableViewSink sink,
            Runnable onRefused) implements TableMessage {
        public TakeSeat {
            Objects.requireNonNull(cmdId, "cmdId");
            Objects.requireNonNull(sessionToken, "sessionToken");
            Objects.requireNonNull(pseudo, "pseudo");
            Objects.requireNonNull(seat, "seat");
            Objects.requireNonNull(connId, "connId");
            Objects.requireNonNull(sink, "sink");
            Objects.requireNonNull(onRefused, "onRefused");
        }
    }

    /** {@code seat} says Prêt. The game starts once the four seats are taken and ready. */
    record SetReady(String cmdId, String sessionToken, Seat seat, TableViewSink sink) implements TableMessage {
        public SetReady {
            Objects.requireNonNull(cmdId, "cmdId");
            Objects.requireNonNull(sessionToken, "sessionToken");
            Objects.requireNonNull(seat, "seat");
            Objects.requireNonNull(sink, "sink");
        }
    }

    /** A player action for {@code seat}, judged by the engine. {@code action.seat()} must be {@code seat}. */
    record Play(String cmdId, String sessionToken, Seat seat, Action action, TableViewSink sink)
            implements TableMessage {
        public Play {
            Objects.requireNonNull(cmdId, "cmdId");
            Objects.requireNonNull(sessionToken, "sessionToken");
            Objects.requireNonNull(seat, "seat");
            Objects.requireNonNull(action, "action");
            Objects.requireNonNull(sink, "sink");
            if (action.seat() != seat || action instanceof Action.AutoPlay) {
                throw new IllegalArgumentException("a player action of the commanding seat");
            }
        }
    }
}
