package belote.app.table;

import java.util.Objects;
import java.util.Set;

import belote.app.TimerToken;
import belote.domain.Action;
import belote.domain.Seat;

/** Messages of a {@link TableActor}. Commands carry the sender's {@link TableViewSink} for their refusal. */
public sealed interface TableMessage {

    /**
     * Connection {@code connId} of session {@code sessionToken} follows the table: it gets a view on each change. A
     * table whose four seats are held by other sessions refuses it with {@code TABLE_FULL}, under {@code cmdId}.
     * {@code watchSeats} are the seats of its {@code hello} (entry 9): it gets the views of the held seats among them,
     * or the watcher view when it holds none of them. Empty: every seat.
     */
    record Watch(String connId, String cmdId, String sessionToken, Set<Seat> watchSeats, TableViewSink sink)
            implements TableMessage {
        public Watch {
            Objects.requireNonNull(connId, "connId");
            Objects.requireNonNull(cmdId, "cmdId");
            Objects.requireNonNull(sessionToken, "sessionToken");
            watchSeats = Set.copyOf(Objects.requireNonNull(watchSeats, "watchSeats"));
            Objects.requireNonNull(sink, "sink");
        }

        /** A watch of every seat. */
        public Watch(String connId, String cmdId, String sessionToken, TableViewSink sink) {
            this(connId, cmdId, sessionToken, Set.of(), sink);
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
     * session, or refuses and runs {@code onRefused} so the lobby releases its reservation, before answering the sender.
     * The sitting connection is registered beforehand by its own {@link Watch}.
     */
    record TakeSeat(String cmdId, String sessionToken, String pseudo, Seat seat, TableViewSink sink,
            Runnable onRefused) implements TableMessage {
        public TakeSeat {
            Objects.requireNonNull(cmdId, "cmdId");
            Objects.requireNonNull(sessionToken, "sessionToken");
            Objects.requireNonNull(pseudo, "pseudo");
            Objects.requireNonNull(seat, "seat");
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

    /** Before the game, the session at {@code seat} moves to the free seat {@code to}, not ready. */
    record ChangeSeat(String cmdId, String sessionToken, Seat seat, Seat to, TableViewSink sink)
            implements TableMessage {
        public ChangeSeat {
            Objects.requireNonNull(cmdId, "cmdId");
            Objects.requireNonNull(sessionToken, "sessionToken");
            Objects.requireNonNull(seat, "seat");
            Objects.requireNonNull(to, "to");
            Objects.requireNonNull(sink, "sink");
        }
    }

    /** Before the game, the session at {@code seat} leaves the table; the last one to leave closes it. */
    record Leave(String cmdId, String sessionToken, Seat seat, TableViewSink sink) implements TableMessage {
        public Leave {
            Objects.requireNonNull(cmdId, "cmdId");
            Objects.requireNonNull(sessionToken, "sessionToken");
            Objects.requireNonNull(seat, "seat");
            Objects.requireNonNull(sink, "sink");
        }
    }

    /**
     * Sent by the lobby when the session expired; before the game its seat is freed, as by a {@link Leave}. During
     * the game nothing changes: the seat stays bound to the token. No sink: nobody waits for a reply.
     */
    record SessionExpired(String sessionToken) implements TableMessage {
        public SessionExpired {
            Objects.requireNonNull(sessionToken, "sessionToken");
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

    /** The kinds of timer the table tells itself (AD-5). */
    enum Timer {
        /** A seat's 15 s turn chrono ({@link belote.app.Timing#TURN_MS}). */
        TURN,
        /** The immediate move of a seat with a single legal action (FR-20). */
        FORCED,
        /** The end of a display {@link Pause} ({@link Pause#durationMs()}). */
        DISPLAY
    }

    /**
     * {@code seat}'s turn chrono ran out. Ignored unless {@code timer} is current: the table changed since it was
     * armed. Told by the {@link belote.app.Scheduler}.
     */
    record TurnTimeout(Seat seat, TimerToken<Timer> timer) implements TableMessage {
        public TurnTimeout {
            Objects.requireNonNull(seat, "seat");
            Objects.requireNonNull(timer, "timer");
        }
    }

    /**
     * The table tells itself to auto-play the seat {@link belote.domain.Engine#forcedSeat} names, as its own change
     * (AD-14). Ignored unless {@code timer} is current: a human command that came first made it stale.
     */
    record ForcedPlay(TimerToken<Timer> timer) implements TableMessage {
        public ForcedPlay {
            Objects.requireNonNull(timer, "timer");
        }
    }

    /**
     * The display pause on at {@code timer}'s version is over. Ignored unless {@code timer} is current. Told by the
     * {@link belote.app.Scheduler}.
     */
    record DisplayOver(TimerToken<Timer> timer) implements TableMessage {
        public DisplayOver {
            Objects.requireNonNull(timer, "timer");
        }
    }
}
