package belote.app.table;

import java.util.Objects;

/**
 * One seat of a table (AD-14). An empty seat has no session; a bound seat holds the session token it is bound to
 * (AD-7), the pseudo shown to the table and its Prêt flag. Later entries add connection, counters and the last
 * {@code cmdId}.
 */
public record SeatState(String sessionToken, String pseudo, boolean ready) {

    public static final SeatState EMPTY = new SeatState(null, null, false);

    public SeatState {
        if ((sessionToken == null) != (pseudo == null)) {
            throw new IllegalArgumentException("a seat is bound with both a token and a pseudo, or empty");
        }
        if (sessionToken == null && ready) {
            throw new IllegalArgumentException("an empty seat cannot be ready");
        }
    }

    public static SeatState bound(String sessionToken, String pseudo) {
        return new SeatState(Objects.requireNonNull(sessionToken, "sessionToken"),
                Objects.requireNonNull(pseudo, "pseudo"), false);
    }

    public boolean isEmpty() {
        return sessionToken == null;
    }

    public boolean isBoundTo(String token) {
        return sessionToken != null && sessionToken.equals(token);
    }

    public SeatState asReady() {
        return new SeatState(sessionToken, pseudo, true);
    }
}
