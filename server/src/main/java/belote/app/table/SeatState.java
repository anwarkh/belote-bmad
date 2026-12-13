package belote.app.table;

import java.util.Objects;

import belote.domain.Action.AutoPlay;

/**
 * One seat of a table (AD-14). An empty seat has no session; a bound seat holds the session token it is bound to
 * (AD-7), the pseudo shown to the table and its Prêt flag. Later entries add connection, FR-21's inactivity
 * counter and the last {@code cmdId}.
 *
 * <p>{@code absences} counts the automatic moves the table played for the seat in a row (FR-47): a {@code TIMEOUT}
 * adds one, a {@code FORCED} move changes nothing, and a move the player made resets it. It is not FR-21's inactivity
 * counter and is never shown in the views. A seat is absent from {@link #ABSENT_AFTER} on.
 */
public record SeatState(String sessionToken, String pseudo, boolean ready, int absences) {

    /** The automatic moves in a row after which a seat is absent (FR-47). */
    public static final int ABSENT_AFTER = 3;

    public static final SeatState EMPTY = new SeatState(null, null, false, 0);

    public SeatState {
        if ((sessionToken == null) != (pseudo == null)) {
            throw new IllegalArgumentException("a seat is bound with both a token and a pseudo, or empty");
        }
        if (sessionToken == null && ready) {
            throw new IllegalArgumentException("an empty seat cannot be ready");
        }
        if (absences < 0) {
            throw new IllegalArgumentException("negative absences: " + absences);
        }
    }

    public static SeatState bound(String sessionToken, String pseudo) {
        return new SeatState(Objects.requireNonNull(sessionToken, "sessionToken"),
                Objects.requireNonNull(pseudo, "pseudo"), false, 0);
    }

    public boolean isEmpty() {
        return sessionToken == null;
    }

    public boolean isBoundTo(String token) {
        return sessionToken != null && sessionToken.equals(token);
    }

    public SeatState asReady() {
        return new SeatState(sessionToken, pseudo, true, absences);
    }

    /** After the table played for this seat: a {@code TIMEOUT} counts one more absence, a forced move nothing. */
    public SeatState afterAutoPlay(AutoPlay.Reason reason) {
        return reason == AutoPlay.Reason.TIMEOUT
                ? new SeatState(sessionToken, pseudo, ready, absences + 1)
                : this;
    }

    /** After a move the player made: no absence any more. */
    public SeatState afterOwnMove() {
        return absences == 0 ? this : new SeatState(sessionToken, pseudo, ready, 0);
    }

    /** Whether the table played for this seat {@link #ABSENT_AFTER} times in a row or more. */
    public boolean isAbsent() {
        return absences >= ABSENT_AFTER;
    }
}
